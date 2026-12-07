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
package io.ltr8.iregex;

/**
 * Thrown by {@link IRegex#parse} when a pattern is not an I-Regexp: outside the grammar RFC 9485 defines, or within
 * it and compiling to more than the expansion limit allows or nesting groups deeper than the nesting limit (see
 * {@link IRegex}). {@link IRegex#matches} never throws it.
 */
public final class IRegexSyntaxException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** The code points of the pattern a message shows at most. */
    private static final int EXCERPT = 64;

    private final String description;
    private final String pattern;
    private final int position;

    IRegexSyntaxException(String description, String pattern, int position) {
        super(description + " (at position " + position + " in \"" + excerpt(pattern, position) + "\")");
        this.description = description;
        this.pattern = pattern;
        this.position = position;
    }

    /**
     * {@link #description()}, then the position and the pattern, as in
     * {@code '\d' is not a valid I-Regexp escape (at position 0 in "\d{4}")}. It can be logged whatever the pattern:
     * a pattern longer than 64 code points is shown as the 64 around the position refused, each end cut off marked
     * {@code ...}, and a control character (U+0000 to U+001F and U+007F to U+009F), a line or paragraph separator
     * (U+2028, U+2029) or a lone surrogate is shown, here and in the description, as {@code \}{@code uXXXX}, its code
     * in four hexadecimal digits. The message is for reading; {@link #pattern()} is the pattern exactly as passed.
     */
    @Override
    public String getMessage() {
        return super.getMessage();
    }

    /**
     * Why the pattern was refused, without its position or the pattern, for a caller that words its own message. A
     * fragment of the pattern it quotes is shown as {@link #getMessage()} shows the pattern.
     */
    public String description() {
        return description;
    }

    /** The pattern refused, as passed to {@link IRegex#parse}. */
    public String pattern() {
        return pattern;
    }

    /**
     * The index, counted in code points from 0, of the first code point of the construct refused: the {@code \} of
     * an escape, the {@code [} of a class, the {@code (} of a group, the first character of a class range, the
     * quantifier of a piece, or the character the grammar admits nowhere. A construct cut short by the end of the
     * pattern is reported at its start, never at the end.
     */
    public int position() {
        return position;
    }

    /** {@code text} with each code point that could break or forge a line of a log shown as its escape. */
    static String show(String text) {
        StringBuilder out = new StringBuilder(text.length());
        text.codePoints().forEach(c -> show(c, out));
        return out.toString();
    }

    private static void show(int c, StringBuilder out) {
        if (c < 0x20 || (c >= 0x7F && c <= 0x9F) || c == 0x2028 || c == 0x2029
                || (c >= Character.MIN_SURROGATE && c <= Character.MAX_SURROGATE)) {
            out.append(String.format("\\u%04X", c));
        } else {
            out.appendCodePoint(c);
        }
    }

    private static String excerpt(String pattern, int position) {
        int length = pattern.codePointCount(0, pattern.length());
        int from = 0;
        int to = length;
        if (length > EXCERPT) {
            from = Math.max(0, Math.min(position - EXCERPT / 2, length - EXCERPT));
            to = from + EXCERPT;
        }
        StringBuilder out = new StringBuilder();
        if (from > 0) {
            out.append("...");
        }
        int offset = pattern.offsetByCodePoints(0, from);
        for (int i = from; i < to; i++) {
            int c = pattern.codePointAt(offset);
            show(c, out);
            offset += Character.charCount(c);
        }
        if (to < length) {
            out.append("...");
        }
        return out.toString();
    }
}
