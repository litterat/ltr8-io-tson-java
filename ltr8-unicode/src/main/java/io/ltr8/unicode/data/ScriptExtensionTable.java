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
package io.ltr8.unicode.data;

import java.lang.Character.UnicodeScript;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The Script_Extensions property (UAX #24) of one Unicode version: the sets its {@code ScriptExtensions.txt} lists,
 * and for every other code point the JDK's Script value. Every set is built once, when the table is, and is
 * immutable, so a lookup is a binary search that allocates nothing.
 */
public final class ScriptExtensionTable {

    /** Each script's one-element set, by ordinal. */
    private static final List<Set<UnicodeScript>> SCRIPT = Arrays.stream(UnicodeScript.values())
            .map(script -> Collections.unmodifiableSet(EnumSet.of(script))).toList();

    private final int[] lows;
    private final int[] highs;

    /** By range: ranges with equal sets share one instance. */
    private final List<Set<UnicodeScript>> sets;

    /**
     * {@code sets} holds each distinct set as ISO 15924 codes separated by spaces, and {@code ranges} is flattened
     * {@code [lo0, hi0, set0, lo1, hi1, set1, ...]}, ascending and disjoint, each {@code set} an index into
     * {@code sets}.
     */
    ScriptExtensionTable(String[] sets, int[] ranges) {
        List<Set<UnicodeScript>> resolved = new ArrayList<>(sets.length);
        for (String codes : sets) {
            resolved.add(resolve(codes));
        }
        int[] lows = new int[ranges.length / 3];
        int[] highs = new int[ranges.length / 3];
        List<Set<UnicodeScript>> byRange = new ArrayList<>(ranges.length / 3);
        for (int i = 0; i < ranges.length; i += 3) {
            Set<UnicodeScript> set = resolved.get(ranges[i + 2]);
            // A set of scripts the JDK names none of leaves the default, the Script value, as the answer.
            if (!set.isEmpty()) {
                lows[byRange.size()] = ranges[i];
                highs[byRange.size()] = ranges[i + 1];
                byRange.add(set);
            }
        }
        this.lows = Arrays.copyOf(lows, byRange.size());
        this.highs = Arrays.copyOf(highs, byRange.size());
        this.sets = List.copyOf(byRange);
    }

    /**
     * The scripts {@code codes} names that the running JDK's {@link UnicodeScript} has. A forced version newer than
     * the JDK names scripts the enum lacks, and a script with no constant cannot be answered.
     */
    private static Set<UnicodeScript> resolve(String codes) {
        EnumSet<UnicodeScript> set = EnumSet.noneOf(UnicodeScript.class);
        for (String code : codes.split(" ")) {
            try {
                set.add(UnicodeScript.forName(code));
            } catch (IllegalArgumentException unknown) {
                continue;
            }
        }
        return Collections.unmodifiableSet(set);
    }

    /**
     * {@code codePoint}'s Script_Extensions: the listed set, or the one-element set of
     * {@link UnicodeScript#of(int)}; the empty set for an {@code int} that is no code point.
     */
    public Set<UnicodeScript> scriptExtensions(int codePoint) {
        if (codePoint < 0 || codePoint > Character.MAX_CODE_POINT) {
            return Set.of();
        }
        // The insertion point less one is the last range starting at or below codePoint.
        int i = Arrays.binarySearch(lows, codePoint);
        if (i < 0) {
            i = -(i + 1) - 1;
        }
        if (i >= 0 && codePoint <= highs[i]) {
            return sets.get(i);
        }
        return SCRIPT.get(UnicodeScript.of(codePoint).ordinal());
    }
}
