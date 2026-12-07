/*
 * Copyright (c) 2026, Litterat Pty Ltd. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.ltr8.unicode;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * The Unicode version UTS #39's two data files answer from: {@code IdentifierStatus.txt}
 * ({@link #isIdentifierAllowed}) and {@code confusables.txt} ({@link #skeleton}). Both change between versions for
 * characters that already existed, so this library carries them for every {@link UnicodeVersion}, and a caller
 * configures the version once, in this object, and hands it to what reads the two tables
 * ({@link ConfusableNames}, {@link IdentifierProfile#restrictedCharacter}).
 *
 * <p>{@link #runtime()} is the version of the running JDK's character data, and the one to use unless a caller has a
 * reason to pin one. {@link #ofVersion} forces a version, and <b>a forced version changes these two tables and
 * nothing else</b>: every property this library reads from the JDK -- General_Category, Script, Bidi_Class, the
 * identifier properties and normalization -- stays the JDK's whatever the version here.
 *
 * <p>There is one instance per version, immutable and safe to share between threads.
 */
public final class Unicode {

    private static final AtomicReferenceArray<Unicode> INSTANCES =
            new AtomicReferenceArray<>(UnicodeVersion.values().length);

    private final UnicodeVersion version;
    private final int[] allowed;
    private final Map<Integer, String> confusables;

    private Unicode(UnicodeVersion version) {
        this.version = version;
        this.allowed = Uts39Tables.allowed(version);
        this.confusables = Uts39Tables.confusables(version);
    }

    /**
     * The version of the running JDK's character data. The JDK states no Unicode version, and no one code point
     * proves it, since an update release may carry a character of a later version; so the first call compares the
     * JDK's General_Category at every code point with each carried version's, which costs a few milliseconds once.
     *
     * <p>A JDK that matches no carried version exactly -- one newer than every table, or one with a character
     * backported -- gets the newest version all of whose newly assigned code points it assigns, or the oldest if
     * there is none, and one warning through {@link System.Logger} naming the version used and saying how to force
     * another.
     */
    public static Unicode runtime() {
        return Detected.INSTANCE;
    }

    /** {@code version}'s tables, whatever the JDK's character data; always the same instance for a version. */
    public static Unicode ofVersion(UnicodeVersion version) {
        int index = version.ordinal();
        Unicode instance = INSTANCES.get(index);
        if (instance == null) {
            // A race builds a second instance over the same holder classes, which the JVM initialises once; the
            // first one stored is the one every caller gets.
            INSTANCES.compareAndSet(index, null, new Unicode(version));
            instance = INSTANCES.get(index);
        }
        return instance;
    }

    /** The version this answers from. */
    public UnicodeVersion version() {
        return version;
    }

    /**
     * Whether {@code codePoint} is {@code Identifier_Status=Allowed} (UTS #39 §3.1), the General Security Profile:
     * {@code XID_Continue} less the characters UTS #39 calls Obsolete, Technical, Limited_Use and Exclusion. It is
     * per character, with no cross-script judgement, so it refuses no ordinary mixed-script name. ZWNJ and ZWJ are
     * Restricted; {@link JoiningControls} admits them where they shape text. An {@code int} that is no code point
     * is not Allowed.
     */
    public boolean isIdentifierAllowed(int codePoint) {
        int i = Arrays.binarySearch(allowed, codePoint);
        // An exact hit is a range boundary -- a start at an even index, an end at an odd one -- and both are
        // inside. Otherwise the insertion point counts the entries below codePoint: inside a range it has passed
        // that range's start but not its end, so the count is odd; between ranges it is even.
        return i >= 0 || ((-(i + 1)) % 2 == 1);
    }

    /**
     * {@code skeleton(text)} (UTS #39 §4): {@code text} in NFD, each code point replaced by its mapping, and NFD
     * again. Two strings are confusable exactly when their skeletons are equal; the value itself means nothing and
     * is not for display. It is a relation, so it says nothing about one string alone: {@link ConfusableNames}
     * applies it to a set.
     */
    public String skeleton(String text) {
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD);
        // Scanned before it is built, because most names map nothing and the ones that do are the minority
        // this exists for. A name with no confusable character is its own decomposition, and NFD is
        // idempotent, so returning it is the same answer without a builder, a second normalisation or the
        // stream and capturing lambda a forEach over codePoints() costs. A caller judging every name of every
        // record it reads pays this per name, which is where that adds up.
        int first = -1;
        for (int i = 0; i < decomposed.length(); ) {
            int cp = decomposed.codePointAt(i);
            if (confusables.containsKey(cp)) {
                first = i;
                break;
            }
            i += Character.charCount(cp);
        }
        if (first < 0) {
            return decomposed;
        }
        StringBuilder mapped = new StringBuilder(decomposed.length() + 8);
        mapped.append(decomposed, 0, first);
        for (int i = first; i < decomposed.length(); ) {
            int cp = decomposed.codePointAt(i);
            String replacement = confusables.get(cp);
            if (replacement == null) {
                mapped.appendCodePoint(cp);
            } else {
                mapped.append(replacement);
            }
            i += Character.charCount(cp);
        }
        return Normalizer.normalize(mapped, Normalizer.Form.NFD);
    }

    /** {@code "Unicode 16.0"}. */
    @Override
    public String toString() {
        return "Unicode " + version;
    }

    /** The runtime instance, detected on first use: class initialisation runs the detection once and safely. */
    private static final class Detected {

        static final Unicode INSTANCE = ofVersion(VersionDetection.detect(Character::getType,
                message -> System.getLogger(Unicode.class.getName()).log(System.Logger.Level.WARNING, message)));
    }
}
