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
package io.ltr8.uuid;

/**
 * Thrown by {@link Uuids#parse}, and by {@link UuidRefusal#throwing()} in any parse given it, when the text is not a
 * UUID's 36-character form, and by nothing else.
 * {@link #reason()} and {@link #index()} say what was wrong and where, and are the same in every port of this
 * library; the message is for reading, and may change.
 */
public final class UuidSyntaxException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The characters of the text a message quotes at most; past that, the length alone shows what is wrong. */
    private static final int QUOTED = 40;

    /** What was wrong with the text. */
    public enum Reason {

        /**
         * Every character the text has, up to the 36th, is as the form requires, but there are fewer than 36 or
         * more. The index is of the 37th character where there are more, and the end of the text where there are
         * fewer, both into the sequence given.
         */
        LENGTH,

        /**
         * A character other than a hyphen where a hyphen belongs: the text's 9th, 14th, 19th or 24th character. Every
         * character before it is as the form requires.
         */
        SEPARATOR,

        /**
         * A character where a hexadecimal digit belongs that is not one of {@code 0}-{@code 9}, {@code a}-{@code f}
         * or {@code A}-{@code F}: a hyphen out of place, and a digit of any other script, are refused as this. Every
         * character before it is as the form requires.
         */
        DIGIT
    }

    private final Reason reason;
    private final int index;

    UuidSyntaxException(Reason reason, int index, CharSequence text, int from, int to) {
        super(message(reason, index, text, from, to));
        this.reason = reason;
        this.index = index;
    }

    /** Why the text was refused. */
    public Reason reason() {
        return reason;
    }

    /**
     * The index, from 0, of the character refused, or the one {@link Reason#LENGTH} names. It counts from the start of
     * the sequence given, so where a range of it was read the index is into the caller's own buffer. Every character
     * of the text before it is in the range U+0021 to U+007E, so its offset into the text is the same counted in
     * UTF-16 units, in code points or in UTF-8 octets.
     */
    public int index() {
        return index;
    }

    private static String message(Reason reason, int index, CharSequence text, int from, int to) {
        String quoted = " in \"" + quote(text, from, to) + "\"";
        return switch (reason) {
            case SEPARATOR -> "expected '-' at index " + index + quoted;
            case DIGIT -> "expected a hexadecimal digit at index " + index + quoted;
            case LENGTH -> "expected 36 characters, found " + (to - from) + quoted;
        };
    }

    /**
     * The first {@link #QUOTED} characters of {@code [from, to)}, each outside printable ASCII escaped, so that no
     * text can break, forge or reorder a line of a log the message is written to.
     */
    private static String quote(CharSequence text, int from, int to) {
        int end = to - from > QUOTED ? from + QUOTED : to;
        StringBuilder out = new StringBuilder(end - from + 3);
        for (int i = from; i < end; i++) {
            char c = text.charAt(i);
            if (c >= 0x20 && c <= 0x7E && c != '"' && c != '\\') {
                out.append(c);
            } else {
                out.append(String.format("\\u%04X", (int) c));
            }
        }
        if (end < to) {
            out.append("...");
        }
        return out.toString();
    }
}
