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
package io.ltr8.unicode.identifier.data;

import java.util.HashMap;

/** UTS #39's {@code confusables.txt} of one Unicode version: each source code point's mapping. */
public final class ConfusableTable {

    // A HashMap rather than Map.copyOf: the keys run in long consecutive blocks, which an open-addressed map stores
    // as equally long runs, and a miss -- nearly every lookup -- then walks a run to its end.
    private final HashMap<Integer, String> mapping = new HashMap<>(8192);

    /** Entries {@code src>t1 t2} in hex, separated by commas and line breaks. */
    ConfusableTable(String... chunks) {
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
    }

    /** What {@code codePoint} maps to, or {@code null} when it maps to nothing. */
    public String mapping(int codePoint) {
        return mapping.get(codePoint);
    }
}
