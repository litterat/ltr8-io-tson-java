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

/**
 * Thrown by {@link JsonPointer#parse} and {@link JsonPointer#parseFragment}, and by
 * {@link JsonPointerRefusal#throwing()} in any parse given it, when the text is not a JSON Pointer in the form read,
 * and by nothing else. {@link #reason()} and {@link #index()} say what was wrong and where, and are the same in every
 * port of this library; the message is for reading, and may change.
 *
 * <p>The text is judged in three layers, and the refusal is the first in text order of the lowest layer that refuses:
 * the fragment's own grammar ({@link Reason#CHARACTER}, {@link Reason#PERCENT}), read only in the fragment form; then
 * the encoding ({@link Reason#ENCODING}); then the pointer ({@link Reason#START}, {@link Reason#ESCAPE}).
 *
 * <p>An index counts from the start of the sequence given, so where a range of it was read the index is into the
 * caller's own buffer. Over a {@link CharSequence} it counts {@code char}s, UTF-16 code units; over octets it counts
 * octets.
 */
public final class JsonPointerSyntaxException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The characters of the text a message quotes at most; past that, the index alone shows what is wrong. */
    private static final int QUOTED = 40;

    /** What was wrong with the text, with the index each reports. */
    public enum Reason {

        /**
         * In the fragment form, a character RFC 3986's {@code fragment} does not admit: anything but a letter, a
         * digit, one of {@code -._~!$&'()*+,;=:@/?}, and a {@code %} that begins a percent-encoded octet. The
         * {@code #}, a space, and every character beyond ASCII are refused as this. The index is that character.
         */
        CHARACTER,

        /**
         * In the fragment form, a {@code %} not followed by two hexadecimal digits, of either case. The index is the
         * {@code %}.
         */
        PERCENT,

        /**
         * The text is not a sequence of Unicode code points: over a {@link CharSequence}, a surrogate that is not
         * half of a pair; over octets, and over the octets a fragment's characters and percent-encodings stand for,
         * a sequence that is not well-formed UTF-8, an overlong form or an encoded surrogate among them. The index
         * is the surrogate, or the first octet of the sequence that is not well-formed: in the fragment form, the
         * character that octet is written in, a {@code %} where it is percent-encoded.
         */
        ENCODING,

        /**
         * The pointer is not empty and its first character is not {@code /}. The index is its first character.
         */
        START,

        /**
         * A {@code ~} not followed by {@code 0} or {@code 1}, the end of the text included. The index is the
         * {@code ~}: in the fragment form, the {@code %} of a {@code ~} written {@code %7E}.
         */
        ESCAPE
    }

    private final Reason reason;
    private final int index;

    JsonPointerSyntaxException(Reason reason, int index, CharSequence text, int from, int to) {
        super(message(reason, index, text, from, to));
        this.reason = reason;
        this.index = index;
    }

    /** Why the text was refused. */
    public Reason reason() {
        return reason;
    }

    /** The index, from 0 and into the sequence given, of what the {@link Reason} names. */
    public int index() {
        return index;
    }

    private static String message(Reason reason, int index, CharSequence text, int from, int to) {
        String quoted = " in \"" + quote(text, from, to) + "\"";
        return switch (reason) {
            case CHARACTER -> "expected a character of a URI fragment at index " + index + quoted;
            case PERCENT -> "expected two hexadecimal digits after '%' at index " + index + quoted;
            case ENCODING -> "expected a Unicode character at index " + index + quoted;
            case START -> "expected '/' at index " + index + quoted;
            case ESCAPE -> "expected '0' or '1' after '~' at index " + index + quoted;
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
