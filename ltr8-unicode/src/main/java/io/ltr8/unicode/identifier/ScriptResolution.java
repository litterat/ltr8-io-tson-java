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
package io.ltr8.unicode.identifier;

import io.ltr8.unicode.identifier.data.ScriptExtensionTable;

import java.lang.Character.UnicodeScript;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static java.lang.Character.UnicodeScript.*;

/**
 * UTS #39 §5.1's resolved script set and §5.2's restriction levels over it, by one version's rules: its
 * Script_Extensions, the writing systems §5.1 augments a set with in the revision of UTS #39 for that version, and
 * the Recommended scripts of UAX #31 Table 5 for that version.
 *
 * <p>An augmented set is a bit mask, one bit per {@link UnicodeScript} and one per writing system the enum has no
 * constant for, built once per listed set and per script. A scan intersects masks held in locals, which is why a
 * text that passes costs no allocation; ALL, the set of a character that is Common or Inherited, is every bit.
 */
final class ScriptResolution {

    private static final UnicodeScript[] SCRIPTS = UnicodeScript.values();

    private static final int HANB = SCRIPTS.length;
    private static final int HNTL = SCRIPTS.length + 1;
    private static final int JPAN = SCRIPTS.length + 2;
    private static final int KORE = SCRIPTS.length + 3;

    /** Four words, held in locals by every scan: room for the enum to grow by some eighty scripts. */
    private static final int WORDS = 4;

    static {
        if (KORE >= WORDS * Long.SIZE) {
            throw new IllegalStateException(SCRIPTS.length + " scripts and four writing systems exceed "
                    + WORDS * Long.SIZE + " bits");
        }
    }

    private final ScriptExtensionTable table;

    /** {@link #WORDS} words per listed set, by the table's index of it. */
    private final long[] listed;

    /** {@link #WORDS} words per script, by ordinal: the augmented set of a code point the table lists nothing for. */
    private final long[] script;

    /** The writing systems Highly Restrictive admits beside Latin: Jpan, Hanb and Kore. */
    private final long[] beside = new long[WORDS];

    /** The Recommended scripts Moderately Restrictive admits beside Latin: all but Latin, Cyrillic and Greek. */
    private final long[] recommended = new long[WORDS];

    ScriptResolution(UnicodeVersion version, ScriptExtensionTable table) {
        this.table = table;
        boolean hntl = hasHntl(version);
        this.listed = new long[table.listedCount() * WORDS];
        for (int i = 0; i < table.listedCount(); i++) {
            augment(table.listedSet(i), hntl, listed, i * WORDS);
        }
        this.script = new long[SCRIPTS.length * WORDS];
        for (UnicodeScript each : SCRIPTS) {
            augment(EnumSet.of(each), hntl, script, each.ordinal() * WORDS);
        }
        set(beside, JPAN);
        set(beside, HANB);
        set(beside, KORE);
        for (UnicodeScript each : recommended(version)) {
            // Common and Inherited lie in no set but ALL, which every script covers.
            if (each != LATIN && each != CYRILLIC && each != GREEK && each != COMMON && each != INHERITED) {
                set(recommended, each.ordinal());
            }
        }
    }

    /**
     * Whether §5.1 augments with Hntl, Traditional Han with Latin. UTS #39 Revision 34, for Unicode 18.0, adds it;
     * Revision 32 and those before it, for 17.0 and earlier, have Hanb, Jpan and Kore alone.
     */
    private static boolean hasHntl(UnicodeVersion version) {
        return switch (version) {
            case V15_0, V15_1, V16_0, V17_0 -> false;
            case V18_0 -> true;
        };
    }

    /**
     * UAX #31 Table 5, Recommended Scripts, as it stands for {@code version}. Revision 43, for Unicode 17.0, moves
     * Bopomofo to Table 7, Limited Use Scripts. The move changes no level's answer, since §5.1 augments Bopomofo with
     * Hanb, which Highly Restrictive admits beside Latin, but the table is the version's all the same.
     */
    static Set<UnicodeScript> recommended(UnicodeVersion version) {
        Set<UnicodeScript> scripts = EnumSet.of(COMMON, INHERITED, ARABIC, ARMENIAN, BENGALI, CYRILLIC, DEVANAGARI,
                ETHIOPIC, GEORGIAN, GREEK, GUJARATI, GURMUKHI, HANGUL, HAN, HEBREW, HIRAGANA, KATAKANA, KANNADA, KHMER,
                LAO, LATIN, MALAYALAM, MYANMAR, ORIYA, SINHALA, TAMIL, TELUGU, THAANA, THAI, TIBETAN);
        switch (version) {
            case V15_0, V15_1, V16_0 -> scripts.add(BOPOMOFO);
            case V17_0, V18_0 -> {
            }
        }
        return Collections.unmodifiableSet(scripts);
    }

    /** §5.1's augmented script set of {@code scripts}, written at {@code masks[at]}. */
    private static void augment(Set<UnicodeScript> scripts, boolean hntl, long[] masks, int at) {
        if (scripts.contains(COMMON) || scripts.contains(INHERITED)) {
            for (int w = 0; w < WORDS; w++) {
                masks[at + w] = -1L;
            }
            return;
        }
        long[] mask = new long[WORDS];
        for (UnicodeScript each : scripts) {
            set(mask, each.ordinal());
        }
        if (scripts.contains(HAN)) {
            set(mask, HANB);
            set(mask, JPAN);
            set(mask, KORE);
            if (hntl) {
                set(mask, HNTL);
            }
        }
        if (scripts.contains(HIRAGANA) || scripts.contains(KATAKANA)) {
            set(mask, JPAN);
        }
        if (scripts.contains(HANGUL)) {
            set(mask, KORE);
        }
        if (scripts.contains(BOPOMOFO)) {
            set(mask, HANB);
        }
        if (hntl && scripts.contains(LATIN)) {
            set(mask, HNTL);
        }
        System.arraycopy(mask, 0, masks, at, WORDS);
    }

    private static void set(long[] mask, int bit) {
        mask[bit >>> 6] |= 1L << bit;
    }

    boolean admits(RestrictionLevel level, String text, int from, int to, List<Set<UnicodeScript>> alsoAdmitted) {
        if (!level.restrictsScripts()) {
            return true;
        }
        if (level == RestrictionLevel.ASCII_ONLY) {
            for (int i = from; i < to; i++) {
                if (text.charAt(i) >= 0x80) {
                    return false;
                }
            }
            return true;
        }
        if (level(text, from, to).compareTo(level) <= 0) {
            return true;
        }
        for (int i = 0; i < alsoAdmitted.size(); i++) {
            if (covers(alsoAdmitted.get(i), text, from, to)) {
                return true;
            }
        }
        return false;
    }

    /** The tightest level whose script conditions {@code text[from, to)} meets, in one scan. */
    RestrictionLevel level(String text, int from, int to) {
        int latin = LATIN.ordinal() * WORDS;
        boolean ascii = true;
        // The intersection of every augmented set, and of those without Latin: §5.2's algorithm removes the
        // entries containing Latin before it asks what covers the rest.
        long all0 = -1L, all1 = -1L, all2 = -1L, all3 = -1L;
        long rest0 = -1L, rest1 = -1L, rest2 = -1L, rest3 = -1L;
        for (int i = from; i < to; ) {
            char c = text.charAt(i);
            if (c < 0x80) {
                i++;
                if ((c | 0x20) >= 'a' && (c | 0x20) <= 'z') {
                    all0 &= script[latin];
                    all1 &= script[latin + 1];
                    all2 &= script[latin + 2];
                    all3 &= script[latin + 3];
                }
                continue;
            }
            ascii = false;
            int codePoint = text.codePointAt(i);
            i += Character.charCount(codePoint);
            int index = table.listedIndex(codePoint);
            long[] masks = index >= 0 ? listed : script;
            int at = (index >= 0 ? index : UnicodeScript.of(codePoint).ordinal()) * WORDS;
            long m0 = masks[at], m1 = masks[at + 1], m2 = masks[at + 2], m3 = masks[at + 3];
            all0 &= m0;
            all1 &= m1;
            all2 &= m2;
            all3 &= m3;
            if ((masks[at + (LATIN.ordinal() >>> 6)] & (1L << LATIN.ordinal())) == 0) {
                rest0 &= m0;
                rest1 &= m1;
                rest2 &= m2;
                rest3 &= m3;
            }
        }
        if (ascii) {
            return RestrictionLevel.ASCII_ONLY;
        }
        if ((all0 | all1 | all2 | all3) != 0) {
            return RestrictionLevel.SINGLE_SCRIPT;
        }
        if (((rest0 & beside[0]) | (rest1 & beside[1]) | (rest2 & beside[2]) | (rest3 & beside[3])) != 0) {
            return RestrictionLevel.HIGHLY_RESTRICTIVE;
        }
        if (((rest0 & recommended[0]) | (rest1 & recommended[1]) | (rest2 & recommended[2])
                | (rest3 & recommended[3])) != 0) {
            return RestrictionLevel.MODERATELY_RESTRICTIVE;
        }
        return RestrictionLevel.MINIMALLY_RESTRICTIVE;
    }

    /** Whether {@code scripts} covers {@code text[from, to)}, §5.1: it meets every character's augmented set. */
    private boolean covers(Set<UnicodeScript> scripts, String text, int from, int to) {
        for (int i = from; i < to; ) {
            int codePoint = text.codePointAt(i);
            i += Character.charCount(codePoint);
            int index = table.listedIndex(codePoint);
            long[] masks = index >= 0 ? listed : script;
            int at = (index >= 0 ? index : UnicodeScript.of(codePoint).ordinal()) * WORDS;
            if ((masks[at] & masks[at + 1] & masks[at + 2] & masks[at + 3]) == -1L) {
                if (scripts.isEmpty()) {
                    return false;
                }
                continue;
            }
            if (!meets(scripts, masks, at)) {
                return false;
            }
        }
        return true;
    }

    private static boolean meets(Set<UnicodeScript> scripts, long[] masks, int at) {
        for (int w = 0; w < WORDS; w++) {
            for (long bits = masks[at + w]; bits != 0; bits &= bits - 1) {
                int ordinal = w * Long.SIZE + Long.numberOfTrailingZeros(bits);
                if (ordinal < SCRIPTS.length && scripts.contains(SCRIPTS[ordinal])) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The union of each character's Script_Extensions, leaving out a character whose set is ALL. */
    Set<UnicodeScript> scripts(String text, int from, int to) {
        EnumSet<UnicodeScript> seen = EnumSet.noneOf(UnicodeScript.class);
        for (int i = from; i < to; ) {
            int codePoint = text.codePointAt(i);
            i += Character.charCount(codePoint);
            Set<UnicodeScript> extensions = table.scriptExtensions(codePoint);
            if (!extensions.contains(COMMON) && !extensions.contains(INHERITED)) {
                seen.addAll(extensions);
            }
        }
        return Collections.unmodifiableSet(seen);
    }
}
