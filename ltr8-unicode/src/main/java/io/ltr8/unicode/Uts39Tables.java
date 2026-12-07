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

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * The tables of UTS #39's two data files, {@code confusables.txt} and {@code IdentifierStatus.txt}, by Unicode
 * version. Both files change between versions for characters that already existed, so each carried version has
 * its own, in a generated holder class the JVM loads only when that version is asked for; versions whose tables
 * are equal share one holder.
 */
final class Uts39Tables {

    private Uts39Tables() {
    }

    /** The Unicode version {@link Confusables} and {@link IdentifierStatus} answer from. */
    static final String VERSION = "16.0.0";

    static Map<Integer, String> confusables(String version) {
        return switch (version) {
            case "15.0.0", "15.1.0" -> Confusables15_0.MAPPING;
            case "16.0.0" -> Confusables16_0.MAPPING;
            case "17.0.0" -> Confusables17_0.MAPPING;
            case "18.0.0" -> Confusables18_0.MAPPING;
            default -> throw new IllegalArgumentException("no confusables.txt for Unicode " + version);
        };
    }

    /** {@code Identifier_Status=Allowed} as flattened inclusive ranges, ascending: {@code [lo0, hi0, ...]}. */
    static int[] allowed(String version) {
        return switch (version) {
            case "15.0.0" -> Allowed15_0.RANGES;
            case "15.1.0", "16.0.0" -> Allowed15_1.RANGES;
            case "17.0.0" -> Allowed17_0.RANGES;
            case "18.0.0" -> Allowed18_0.RANGES;
            default -> throw new IllegalArgumentException("no IdentifierStatus.txt for Unicode " + version);
        };
    }

    /** Entries {@code src>t1 t2} in hex, separated by commas and line breaks. */
    static Map<Integer, String> parseConfusables(String... chunks) {
        Map<Integer, String> mapping = new HashMap<>(8192);
        for (String chunk : chunks) {
            for (String entry : chunk.split("[,\n]")) {
                if (entry.isEmpty()) {
                    continue;
                }
                int arrow = entry.indexOf('>');
                StringBuilder target = new StringBuilder();
                for (String cp : entry.substring(arrow + 1).split(" ")) {
                    target.appendCodePoint(Integer.parseInt(cp, 16));
                }
                mapping.put(Integer.parseInt(entry.substring(0, arrow), 16), target.toString());
            }
        }
        // Kept as the HashMap it was built in. The keys run in long consecutive blocks, which an open-addressed
        // Map.copyOf stores as equally long runs, and a miss -- nearly every lookup -- then walks a run to its end.
        return Collections.unmodifiableMap(mapping);
    }
}
