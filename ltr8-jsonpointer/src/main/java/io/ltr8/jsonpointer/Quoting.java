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
package io.ltr8.jsonpointer;

import java.util.Locale;

/**
 * Text a message quotes, which is text a parse refused and so may be anything: in double quotes, its first
 * {@value #BOUND} code points and then {@code ...} where more follow, so that a megabyte refused is not a megabyte
 * message. Each character of General_Category Cc, Cf, Zl, Zp or Cs, a lone surrogate among them, is escaped, so that
 * no control, format or separator character reaches a log as written; so are {@code "} and <code>&#92;</code>, so that the
 * quotation reads back as one. An escape is <code>&#92;uXXXX</code>, four uppercase hexadecimal digits, or
 * <code>&#92;u{XXXXX}</code> for a code point beyond the Basic Multilingual Plane. Every other character, the Hangul
 * fillers (Lo) and all else beyond ASCII, is written as it is. Every {@code ltr8-*} library quotes by this rule.
 */
final class Quoting {

    static final int BOUND = 40;

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private Quoting() {
    }

    static String quote(CharSequence text) {
        return quote(text, 0, text.length());
    }

    static String quote(CharSequence text, int from, int to) {
        StringBuilder out = new StringBuilder(Math.min(to - from, BOUND) + 5).append('"');
        int i = from;
        for (int n = 0; n < BOUND && i < to; n++) {
            char c = text.charAt(i);
            int cp = Character.isHighSurrogate(c) && i + 1 < to && Character.isLowSurrogate(text.charAt(i + 1))
                    ? Character.toCodePoint(c, text.charAt(i + 1)) : c;
            i += Character.charCount(cp);
            if (escaped(cp)) {
                escape(out, cp);
            } else {
                out.appendCodePoint(cp);
            }
        }
        return out.append(i < to ? "...\"" : "\"").toString();
    }

    private static boolean escaped(int cp) {
        return switch (Character.getType(cp)) {
            case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
                    Character.SURROGATE -> true;
            default -> cp == '"' || cp == '\\';
        };
    }

    private static void escape(StringBuilder out, int cp) {
        out.append("\\u");
        if (cp > 0xFFFF) {
            out.append('{').append(Integer.toHexString(cp).toUpperCase(Locale.ROOT)).append('}');
            return;
        }
        for (int shift = 12; shift >= 0; shift -= 4) {
            out.append(HEX[(cp >> shift) & 0xF]);
        }
    }
}
