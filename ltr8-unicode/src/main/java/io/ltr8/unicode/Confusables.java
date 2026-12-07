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
import java.util.Map;

/**
 * UTS #39 §4's {@code skeleton()} -- the mapping that decides whether two strings are confusable. Two names
 * are confusable exactly when their skeletons are equal.
 *
 * <p><b>It is a relation, not a property.</b> A skeleton says nothing about one name: it decides only whether
 * two collide, so it cannot reject {@code id_пользователя} or any other lone name an author legitimately wrote.
 * UTS #39 §5.2's restriction levels are the per-name alternative; they reject ordinary mixed-script names and
 * still miss whole-script confusables like {@code aec}/{@code аес}.
 *
 * <p><b>The algorithm</b> (§4): NFD the input, replace each code point by its confusable mapping, NFD again.
 * The table is {@code confusables.txt} for Unicode {@link Xid#UNICODE_VERSION}.
 *
 * <p>Being a <em>table</em> rather than a derived property, this is the one part of identifier security that costs
 * an implementation real data. A host with Unicode property escapes gets {@code XID_Start}, {@code Script}
 * and {@code General_Category} free and still ships this.
 */
public final class Confusables {

    private Confusables() {
    }

    static final Map<Integer, String> MAPPING = Uts39Tables.confusables(Uts39Tables.VERSION);

    /**
     * {@code skeleton(text)} per UTS #39 §4. Two names are confusable exactly when this returns equal
     * strings for them; the value itself is not meaningful and is never shown to an author.
     */
    public static String skeleton(String text) {
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD);
        // Scanned before it is built, because most names map nothing and the ones that do are the minority
        // this exists for. A name with no confusable character is its own decomposition, and NFD is
        // idempotent, so returning it is the same answer without a builder, a second normalisation or the
        // stream and capturing lambda a forEach over codePoints() costs. This runs per name per record on
        // the schemaless tree path, which is where that adds up.
        int first = -1;
        for (int i = 0; i < decomposed.length(); ) {
            int cp = decomposed.codePointAt(i);
            if (MAPPING.containsKey(cp)) {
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
            String replacement = MAPPING.get(cp);
            if (replacement == null) {
                mapped.appendCodePoint(cp);
            } else {
                mapped.append(replacement);
            }
            i += Character.charCount(cp);
        }
        return Normalizer.normalize(mapped, Normalizer.Form.NFD);
    }
}
