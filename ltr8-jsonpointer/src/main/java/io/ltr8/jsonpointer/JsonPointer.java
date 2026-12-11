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

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A JSON Pointer, RFC 6901: a sequence of zero or more reference tokens, each a string of Unicode code points, the
 * empty string included. Immutable, equal by its tokens, and safe to share between threads.
 *
 * <p>It is written in two forms. Its <b>text</b> (§3) puts a {@code /} before each token and writes a {@code ~} in a
 * token as {@code ~0} and a {@code /} as {@code ~1}: {@code /a~1b/m~0n} is the tokens {@code a/b} and {@code m~n}. A
 * pointer has one text, so the text read and the text written are the same. Its <b>fragment</b> (§6) is the text in
 * UTF-8 with every octet RFC 3986's {@code fragment} does not admit percent-encoded: {@code /c%25d} is the token
 * {@code c%d}. The fragment is the part of a URI after its {@code #}, and does not include the {@code #}.
 *
 * <p>Text is any {@link CharSequence}, read in place by index, whole or over a range {@code [from, to)} of a larger
 * buffer, or octets in a {@code byte[]}, read in place over a range: UTF-8 for the text, ASCII for the fragment. The
 * sequence or array must not change during a call, and nothing retains it after the call returns, save that a
 * pointer parsed from a whole {@code String} holds it as its {@link #text()}. Every function refuses a null argument
 * with a {@link NullPointerException} naming it, save a fold's start value, which is the caller's.
 *
 * <p>Nothing here evaluates a pointer against a document. A caller evaluating one takes the tokens, or reads them
 * with a {@link JsonPointerValue} as they are parsed, and judges a token against an array with {@link #arrayIndex}
 * and {@link #isAfterLast}, §4's rule.
 */
public final class JsonPointer {

    /** The pointer of no tokens, whose text and fragment are empty: the whole document. */
    public static final JsonPointer EMPTY = new JsonPointer(new String[0], "");

    /** 2<sup>53</sup> - 1, which every port holds exactly in its native number, JavaScript's included. */
    private static final long MAX_ARRAY_INDEX = (1L << 53) - 1;
    private static final int MAX_ARRAY_INDEX_DIGITS = 16;
    private static final byte[] HEX = "0123456789ABCDEF".getBytes(StandardCharsets.US_ASCII);
    /**
     * The most octets one UTF-16 unit of a token is written in: in the text, 3 for a unit of the BMP past U+07FF, a
     * surrogate pair's 4 being 2 a unit; in the fragment, each of those 3 percent-encoded.
     */
    private static final int MAX_TEXT_OCTETS = 3;
    private static final int MAX_FRAGMENT_OCTETS = 9;

    private final String[] tokens;
    /** The text, held from a parse of a whole {@code String} or once {@link #text()} has made it. */
    private String text;

    JsonPointer(String[] tokens, String text) {
        this.tokens = tokens;
        this.text = text;
    }

    /**
     * The pointer of {@code tokens}, in order.
     *
     * @throws IllegalArgumentException if a token holds a surrogate that is not half of a pair, and so is not a
     *         string of code points
     * @throws NullPointerException if {@code tokens} or a token is null
     */
    public static JsonPointer of(String... tokens) {
        return ofCopy(Objects.requireNonNull(tokens, "tokens").clone());
    }

    /**
     * The pointer of {@code tokens}, in order, as {@link #of(String...)} makes it.
     *
     * @throws IllegalArgumentException if a token is not a string of code points
     * @throws NullPointerException if {@code tokens} or a token is null
     */
    public static JsonPointer of(List<String> tokens) {
        return ofCopy(Objects.requireNonNull(tokens, "tokens").toArray(new String[0]));
    }

    /** From an array no caller holds. */
    private static JsonPointer ofCopy(String[] tokens) {
        for (String token : tokens) {
            checkToken(token);
        }
        return tokens.length == 0 ? EMPTY : new JsonPointer(tokens, null);
    }

    private static String checkToken(String token) {
        Objects.requireNonNull(token, "token");
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < token.length() && Character.isLowSurrogate(token.charAt(i + 1))) {
                i++;
            } else if (Character.isSurrogate(c)) {
                throw new IllegalArgumentException("a token holds a lone surrogate at index " + i);
            }
        }
        return token;
    }

    // ---- The text, §3 ----

    /**
     * Reads a pointer from its text: empty, or each token after a {@code /}, a {@code ~} in a token written
     * {@code ~0} and a {@code /} written {@code ~1}. Every other code point stands for itself.
     *
     * @throws JsonPointerSyntaxException if the text is not a pointer: {@code START}, {@code ESCAPE}, or
     *         {@code ENCODING} for a lone surrogate, at the {@code char} index of the first refused
     * @throws NullPointerException if {@code text} is null
     */
    public static JsonPointer parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * Reads a pointer from the text {@code text} holds over {@code [from, to)}, as {@link #parse(CharSequence)} reads
     * a whole text. A refusal's index is into {@code text}, not into the range.
     *
     * @throws JsonPointerSyntaxException if the text is not a pointer
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static JsonPointer parse(CharSequence text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        long scan = PointerScanner.scanText(text, from, to);
        if (scan < 0) {
            throw refuse(text, from, to, scan);
        }
        return build(text, from, to, (int) scan);
    }

    /** The pointer {@code text} holds, or empty where {@link #parse(CharSequence)} would refuse it. */
    public static Optional<JsonPointer> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The pointer {@code text} holds over {@code [from, to)}, or empty where {@link #parse(CharSequence, int, int)}
     * would refuse it.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public static Optional<JsonPointer> tryParse(CharSequence text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        long scan = PointerScanner.scanText(text, from, to);
        return scan < 0 ? Optional.empty() : Optional.of(build(text, from, to, (int) scan));
    }

    /** Whether {@link #parse(CharSequence)} would return a pointer. */
    public static boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * Whether {@link #parse(CharSequence, int, int)} would return a pointer.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public static boolean isValid(CharSequence text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        return PointerScanner.scanText(text, from, to) >= 0;
    }

    /**
     * Reads a pointer from its text in the UTF-8 octets of {@code text} over {@code [from, to)}, read in place as
     * {@link #parse(CharSequence)} reads a {@code CharSequence}. Octets that are not well-formed UTF-8 are refused as
     * {@code ENCODING}. A refusal's index counts octets into {@code text}.
     *
     * @throws JsonPointerSyntaxException if the octets are not a pointer's text
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static JsonPointer parse(byte[] text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length);
        long scan = PointerScanner.scanText(text, from, to);
        if (scan < 0) {
            throw refuse(new Octets(text), from, to, scan);
        }
        return build(text, from, to, (int) scan);
    }

    /** The pointer the octets over {@code [from, to)} hold, or empty where {@link #parse(byte[], int, int)} refuses. */
    public static Optional<JsonPointer> tryParse(byte[] text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length);
        long scan = PointerScanner.scanText(text, from, to);
        return scan < 0 ? Optional.empty() : Optional.of(build(text, from, to, (int) scan));
    }

    /** Whether {@link #parse(byte[], int, int)} would return a pointer. */
    public static boolean isValid(byte[] text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length);
        return PointerScanner.scanText(text, from, to) >= 0;
    }

    /**
     * What {@code value} makes of the tokens of the pointer {@code text} holds, from {@code start}, and otherwise what
     * {@code refusal} answers: {@link #parse(CharSequence)} with the caller deciding what is built. The whole text is
     * judged before {@code value} is first called, and whatever either function returns or throws is the parse's.
     *
     * @param start the value of the empty pointer, which the first token is given
     * @throws NullPointerException if {@code text}, {@code value} or {@code refusal} is null
     */
    public static <T> T parse(CharSequence text, T start, JsonPointerValue<T> value, JsonPointerRefusal<T> refusal) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length(), start, value, refusal);
    }

    /**
     * {@link #parse(CharSequence, Object, JsonPointerValue, JsonPointerRefusal)} of the text {@code text} holds over
     * {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text}, {@code value} or {@code refusal} is null
     */
    public static <T> T parse(CharSequence text, int from, int to, T start, JsonPointerValue<T> value,
            JsonPointerRefusal<T> refusal) {
        return read(text, from, to, false, start, Objects.requireNonNull(value, "value"),
                Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * {@link #parse(CharSequence, Object, JsonPointerValue, JsonPointerRefusal)} of the UTF-8 octets of {@code text}
     * over {@code [from, to)}, read as {@link #parse(byte[], int, int)} reads them.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text}, {@code value} or {@code refusal} is null
     */
    public static <T> T parse(byte[] text, int from, int to, T start, JsonPointerValue<T> value,
            JsonPointerRefusal<T> refusal) {
        return read(text, from, to, false, start, Objects.requireNonNull(value, "value"),
                Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * The text's parse with {@code value} and {@code refusal} bound to it, for a caller that reads many pointers with
     * the same two functions.
     *
     * @throws NullPointerException if an argument is null
     */
    public static <T> JsonPointerReader<T> reader(JsonPointerValue<T> value, JsonPointerRefusal<T> refusal) {
        return new JsonPointerReader<>(false, value, refusal);
    }

    // ---- The fragment, §6 ----

    /**
     * Reads a pointer from a URI fragment identifier: RFC 3986's {@code fragment}, without the {@code #} before it,
     * percent-decoded to octets that must be UTF-8, which are the pointer's text. Percent-encoding is read in either
     * case, and any octet may be percent-encoded: {@code %2F} is a {@code /} and separates tokens, and {@code %7E30}
     * is the escape {@code ~0}.
     *
     * @throws JsonPointerSyntaxException if the text is not a fragment ({@code CHARACTER}, {@code PERCENT}), its
     *         octets are not UTF-8 ({@code ENCODING}) or they are not a pointer's text ({@code START},
     *         {@code ESCAPE}), at the {@code char} index of the first refused in the lowest of those layers
     * @throws NullPointerException if {@code text} is null
     */
    public static JsonPointer parseFragment(CharSequence text) {
        return parseFragment(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * Reads a pointer from the fragment {@code text} holds over {@code [from, to)}, as
     * {@link #parseFragment(CharSequence)} reads a whole one. A refusal's index is into {@code text}.
     *
     * @throws JsonPointerSyntaxException if the text is not a pointer's fragment
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static JsonPointer parseFragment(CharSequence text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        long scan = PointerScanner.scanFragment(text, from, to);
        if (scan < 0) {
            throw refuse(text, from, to, scan);
        }
        return buildFragment(text, from, to, (int) scan);
    }

    /** The pointer the fragment {@code text} holds, or empty where {@link #parseFragment(CharSequence)} refuses it. */
    public static Optional<JsonPointer> tryParseFragment(CharSequence text) {
        return tryParseFragment(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The pointer the fragment {@code text} holds over {@code [from, to)}, or empty where
     * {@link #parseFragment(CharSequence, int, int)} would refuse it.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public static Optional<JsonPointer> tryParseFragment(CharSequence text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        long scan = PointerScanner.scanFragment(text, from, to);
        return scan < 0 ? Optional.empty() : Optional.of(buildFragment(text, from, to, (int) scan));
    }

    /** Whether {@link #parseFragment(CharSequence)} would return a pointer. */
    public static boolean isValidFragment(CharSequence text) {
        return isValidFragment(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * Whether {@link #parseFragment(CharSequence, int, int)} would return a pointer.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public static boolean isValidFragment(CharSequence text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        return PointerScanner.scanFragment(text, from, to) >= 0;
    }

    /**
     * Reads a pointer from the fragment in the ASCII octets of {@code text} over {@code [from, to)}, read in place as
     * {@link #parseFragment(CharSequence)} reads a {@code CharSequence}. An octet beyond ASCII is refused as
     * {@code CHARACTER}, as a character beyond ASCII is. A refusal's index counts octets into {@code text}.
     *
     * @throws JsonPointerSyntaxException if the octets are not a pointer's fragment
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static JsonPointer parseFragment(byte[] text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length);
        long scan = PointerScanner.scanFragment(text, from, to);
        if (scan < 0) {
            throw refuse(new Octets(text), from, to, scan);
        }
        return buildFragment(text, from, to, (int) scan);
    }

    /**
     * The pointer the fragment in the octets over {@code [from, to)} holds, or empty where
     * {@link #parseFragment(byte[], int, int)} refuses it.
     */
    public static Optional<JsonPointer> tryParseFragment(byte[] text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length);
        long scan = PointerScanner.scanFragment(text, from, to);
        return scan < 0 ? Optional.empty() : Optional.of(buildFragment(text, from, to, (int) scan));
    }

    /** Whether {@link #parseFragment(byte[], int, int)} would return a pointer. */
    public static boolean isValidFragment(byte[] text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length);
        return PointerScanner.scanFragment(text, from, to) >= 0;
    }

    /**
     * {@link #parse(CharSequence, Object, JsonPointerValue, JsonPointerRefusal)} of a fragment, read as
     * {@link #parseFragment(CharSequence)} reads it.
     *
     * @throws NullPointerException if {@code text}, {@code value} or {@code refusal} is null
     */
    public static <T> T parseFragment(CharSequence text, T start, JsonPointerValue<T> value,
            JsonPointerRefusal<T> refusal) {
        return parseFragment(text, 0, Objects.requireNonNull(text, "text").length(), start, value, refusal);
    }

    /**
     * {@link #parseFragment(CharSequence, Object, JsonPointerValue, JsonPointerRefusal)} of the fragment {@code text}
     * holds over {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text}, {@code value} or {@code refusal} is null
     */
    public static <T> T parseFragment(CharSequence text, int from, int to, T start, JsonPointerValue<T> value,
            JsonPointerRefusal<T> refusal) {
        return read(text, from, to, true, start, Objects.requireNonNull(value, "value"),
                Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * {@link #parseFragment(CharSequence, Object, JsonPointerValue, JsonPointerRefusal)} of the ASCII octets of
     * {@code text} over {@code [from, to)}, read as {@link #parseFragment(byte[], int, int)} reads them.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text}, {@code value} or {@code refusal} is null
     */
    public static <T> T parseFragment(byte[] text, int from, int to, T start, JsonPointerValue<T> value,
            JsonPointerRefusal<T> refusal) {
        return read(text, from, to, true, start, Objects.requireNonNull(value, "value"),
                Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * The fragment's parse with {@code value} and {@code refusal} bound to it.
     *
     * @throws NullPointerException if an argument is null
     */
    public static <T> JsonPointerReader<T> fragmentReader(JsonPointerValue<T> value, JsonPointerRefusal<T> refusal) {
        return new JsonPointerReader<>(true, value, refusal);
    }

    // ---- The parse behind every form ----

    private static JsonPointerSyntaxException refuse(CharSequence text, int from, int to, long scan) {
        return new JsonPointerSyntaxException(PointerScanner.reason(scan), PointerScanner.index(scan), text, from, to);
    }

    /** A judged text's pointer; a whole {@code String} is held as its text, which a pointer has one of. */
    private static JsonPointer build(CharSequence text, int from, int to, int count) {
        if (count == 0) {
            return EMPTY;
        }
        String[] tokens = new String[count];
        int at = from;
        for (int k = 0; k < count; k++) {
            int start = at + 1;
            long next = PointerScanner.nextText(text, start, to);
            at = (int) next;
            tokens[k] = (next & PointerScanner.DECODE) == 0 ? text.subSequence(start, at).toString()
                    : PointerScanner.decodeText(text, start, at);
        }
        return new JsonPointer(tokens, text instanceof String whole && from == 0 && to == whole.length() ? whole : null);
    }

    private static JsonPointer build(byte[] text, int from, int to, int count) {
        if (count == 0) {
            return EMPTY;
        }
        String[] tokens = new String[count];
        int at = from;
        for (int k = 0; k < count; k++) {
            int start = at + 1;
            long next = PointerScanner.nextText(text, start, to);
            at = (int) next;
            tokens[k] = (next & PointerScanner.DECODE) == 0
                    ? new String(text, start, at - start, StandardCharsets.ISO_8859_1)
                    : PointerScanner.decodeText(text, start, at);
        }
        return new JsonPointer(tokens, null);
    }

    private static JsonPointer buildFragment(Object text, int from, int to, int count) {
        if (count == 0) {
            return EMPTY;
        }
        String[] tokens = new String[count];
        int at = from;
        for (int k = 0; k < count; k++) {
            int start = at + PointerScanner.separator(text, at, true);
            long next = PointerScanner.nextFragment(text, start, to);
            at = (int) next;
            if ((next & PointerScanner.DECODE) != 0) {
                tokens[k] = PointerScanner.decodeFragment(text, start, at);
            } else if (text instanceof byte[] octets) {
                tokens[k] = new String(octets, start, at - start, StandardCharsets.ISO_8859_1);
            } else {
                tokens[k] = ((CharSequence) text).subSequence(start, at).toString();
            }
        }
        return new JsonPointer(tokens, null);
    }

    static <T> T read(CharSequence text, int from, int to, boolean fragment, T start, JsonPointerValue<T> value,
            JsonPointerRefusal<T> refusal) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        long scan = fragment ? PointerScanner.scanFragment(text, from, to) : PointerScanner.scanText(text, from, to);
        if (scan < 0) {
            return refusal.syntax(text, from, to, PointerScanner.reason(scan), PointerScanner.index(scan));
        }
        T result = start;
        int at = from;
        while (at < to) {
            int first = at + PointerScanner.separator(text, at, fragment);
            long next = fragment ? PointerScanner.nextFragment(text, first, to)
                    : PointerScanner.nextText(text, first, to);
            at = (int) next;
            if ((next & PointerScanner.DECODE) == 0) {
                result = value.token(result, text, first, at);
            } else {
                String token = fragment ? PointerScanner.decodeFragment(text, first, at)
                        : PointerScanner.decodeText(text, first, at);
                result = value.token(result, token, 0, token.length());
            }
        }
        return result;
    }

    /** A token in place is handed as a view of the octets, made once for the call and only where one is. */
    static <T> T read(byte[] text, int from, int to, boolean fragment, T start, JsonPointerValue<T> value,
            JsonPointerRefusal<T> refusal) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length);
        long scan = fragment ? PointerScanner.scanFragment(text, from, to) : PointerScanner.scanText(text, from, to);
        if (scan < 0) {
            return refusal.syntax(new Octets(text), from, to, PointerScanner.reason(scan), PointerScanner.index(scan));
        }
        T result = start;
        Octets view = null;
        int at = from;
        while (at < to) {
            int first = at + PointerScanner.separator(text, at, fragment);
            long next = fragment ? PointerScanner.nextFragment(text, first, to)
                    : PointerScanner.nextText(text, first, to);
            at = (int) next;
            if ((next & PointerScanner.DECODE) == 0) {
                if (view == null) {
                    view = new Octets(text);
                }
                result = value.token(result, view, first, at);
            } else {
                String token = fragment ? PointerScanner.decodeFragment(text, first, at)
                        : PointerScanner.decodeText(text, first, at);
                result = value.token(result, token, 0, token.length());
            }
        }
        return result;
    }

    // ---- §4's array index ----

    /** Whether {@code token} is an array index by §4's {@code array-index}: {@code 0}, or digits not led by {@code 0}. */
    public static boolean isArrayIndex(CharSequence token) {
        return isArrayIndex(token, 0, Objects.requireNonNull(token, "token").length());
    }

    /**
     * Whether the token {@code token} holds over {@code [from, to)} is an array index by §4's {@code array-index}:
     * {@code 0}, or one or more of the digits {@code 0} to {@code 9} of ASCII, the first not {@code 0}. Of any length:
     * see {@link #arrayIndex(CharSequence, int, int)} for its value.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code token}
     */
    public static boolean isArrayIndex(CharSequence token, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(token, "token").length());
        if (from == to) {
            return false;
        }
        char first = token.charAt(from);
        if (first == '0') {
            return to - from == 1;
        }
        if (first < '1' || first > '9') {
            return false;
        }
        for (int i = from + 1; i < to; i++) {
            char c = token.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /** {@link #arrayIndex(CharSequence, int, int)} of the whole of {@code token}. */
    public static long arrayIndex(CharSequence token) {
        return arrayIndex(token, 0, Objects.requireNonNull(token, "token").length());
    }

    /**
     * The value of the array index the token {@code token} holds over {@code [from, to)}, from 0 to
     * 2<sup>53</sup> - 1, and -1 where it is not an array index or its value is greater. The bound is the greatest
     * integer every port of this library holds exactly, so an index past it is refused the same way in each; no
     * array a JSON document holds reaches it.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code token}
     */
    public static long arrayIndex(CharSequence token, int from, int to) {
        if (!isArrayIndex(token, from, to) || to - from > MAX_ARRAY_INDEX_DIGITS) {
            return -1;
        }
        long index = 0;
        for (int i = from; i < to; i++) {
            index = index * 10 + (token.charAt(i) - '0');
        }
        return index > MAX_ARRAY_INDEX ? -1 : index;
    }

    /**
     * Whether {@code token} is {@code -}, which §4 makes the element after an array's last: an element no array holds,
     * so what it means is for an application of JSON Pointer to say.
     */
    public static boolean isAfterLast(CharSequence token) {
        return isAfterLast(token, 0, Objects.requireNonNull(token, "token").length());
    }

    /**
     * Whether the token {@code token} holds over {@code [from, to)} is {@code -}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code token}
     */
    public static boolean isAfterLast(CharSequence token, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(token, "token").length());
        return to - from == 1 && token.charAt(from) == '-';
    }

    // ---- The value ----

    /** The number of reference tokens. */
    public int size() {
        return tokens.length;
    }

    /**
     * The reference token at {@code index}, from 0, decoded: no escape, no percent-encoding.
     *
     * @throws IndexOutOfBoundsException if {@code index} is not within {@link #size()}
     */
    public String token(int index) {
        return tokens[Objects.checkIndex(index, tokens.length)];
    }

    /** The reference tokens in order, decoded, as an immutable list made on each call. */
    public List<String> tokens() {
        return List.of(tokens);
    }

    /**
     * This pointer without its last token.
     *
     * @throws IllegalStateException if this pointer has no token
     */
    public JsonPointer parent() {
        if (tokens.length == 0) {
            throw new IllegalStateException("the empty pointer has no parent");
        }
        return tokens.length == 1 ? EMPTY : new JsonPointer(Arrays.copyOf(tokens, tokens.length - 1), null);
    }

    /**
     * This pointer with {@code token} after its last token.
     *
     * @throws IllegalArgumentException if {@code token} is not a string of code points
     * @throws NullPointerException if {@code token} is null
     */
    public JsonPointer child(String token) {
        String[] child = Arrays.copyOf(tokens, tokens.length + 1);
        child[tokens.length] = checkToken(token);
        return new JsonPointer(child, null);
    }

    /** The text, §3: a {@code /} before each token, {@code ~} written {@code ~0} and {@code /} written {@code ~1}. */
    public String text() {
        String held = text;
        if (held == null) {
            StringBuilder out = new StringBuilder(tokens.length * 8);
            appendText(out);
            text = held = out.toString();
        }
        return held;
    }

    /**
     * Appends the {@link #text()} to {@code destination}, which grows as it does for any append, without making the
     * text's {@code String} where this pointer does not hold it.
     *
     * @throws NullPointerException if {@code destination} is null
     */
    public void writeText(StringBuilder destination) {
        Objects.requireNonNull(destination, "destination");
        String held = text;
        if (held != null) {
            destination.append(held);
        } else {
            appendText(destination);
        }
    }

    private void appendText(StringBuilder destination) {
        for (String token : tokens) {
            destination.append('/');
            int run = 0;
            for (int i = 0; i < token.length(); i++) {
                char c = token.charAt(i);
                if (c == '~' || c == '/') {
                    destination.append(token, run, i).append('~').append(c == '~' ? '0' : '1');
                    run = i + 1;
                }
            }
            destination.append(token, run, token.length());
        }
    }

    /** The octets of the text in UTF-8: what {@link #writeText(byte[], int)} writes. */
    public int textOctets() {
        int octets = 0;
        for (String token : tokens) {
            octets++;
            for (int i = 0; i < token.length(); i++) {
                char c = token.charAt(i);
                if (c < 0x80) {
                    octets += c == '~' || c == '/' ? 2 : 1;
                } else if (c < 0x800) {
                    octets += 2;
                } else if (Character.isHighSurrogate(c)) {
                    octets += 4;
                    i++;
                } else {
                    octets += 3;
                }
            }
        }
        return octets;
    }

    /**
     * Writes the {@link #text()} in UTF-8 into {@code destination} from {@code offset}.
     *
     * @return the index after the last octet written, {@code offset + textOctets()}
     * @throws IndexOutOfBoundsException if {@code destination} holds fewer than {@link #textOctets()} octets from
     *         {@code offset}, before anything is written
     * @throws NullPointerException if {@code destination} is null
     */
    public int writeText(byte[] destination, int offset) {
        if (!roomForAny(Objects.requireNonNull(destination, "destination"), offset, MAX_TEXT_OCTETS)) {
            Objects.checkFromIndexSize(offset, textOctets(), destination.length);
        }
        int at = offset;
        for (String token : tokens) {
            destination[at++] = '/';
            for (int i = 0; i < token.length(); i++) {
                char c = token.charAt(i);
                if (c < 0x80) {
                    if (c == '~' || c == '/') {
                        destination[at++] = '~';
                        destination[at++] = (byte) (c == '~' ? '0' : '1');
                    } else {
                        destination[at++] = (byte) c;
                    }
                } else {
                    int codePoint = c;
                    if (Character.isHighSurrogate(c)) {
                        codePoint = Character.toCodePoint(c, token.charAt(++i));
                    }
                    at = writeUtf8(codePoint, destination, at);
                }
            }
        }
        return at;
    }

    /** The code point beyond ASCII in UTF-8 at {@code at}; the index after it. */
    private static int writeUtf8(int codePoint, byte[] destination, int at) {
        if (codePoint < 0x800) {
            destination[at++] = (byte) (0xC0 | codePoint >> 6);
        } else {
            if (codePoint < 0x10000) {
                destination[at++] = (byte) (0xE0 | codePoint >> 12);
            } else {
                destination[at++] = (byte) (0xF0 | codePoint >> 18);
                destination[at++] = (byte) (0x80 | codePoint >> 12 & 0x3F);
            }
            destination[at++] = (byte) (0x80 | codePoint >> 6 & 0x3F);
        }
        destination[at++] = (byte) (0x80 | codePoint & 0x3F);
        return at;
    }

    /**
     * The fragment, §6, without a {@code #}: the {@link #text()} in UTF-8, each octet RFC 3986's {@code fragment}
     * does not admit as itself percent-encoded in upper case, as RFC 3986 §2.1 recommends, and every other written
     * as it is. A fragment has many spellings; this is the one with the fewest percent-encodings.
     */
    public String fragment() {
        byte[] octets = new byte[fragmentOctets()];
        encodeFragment(octets, 0);
        return new String(octets, StandardCharsets.ISO_8859_1);
    }

    /** The octets of the {@link #fragment()}, each an ASCII character: what {@link #writeFragment} writes. */
    public int fragmentOctets() {
        int octets = 0;
        for (String token : tokens) {
            octets++;
            for (int i = 0; i < token.length(); i++) {
                char c = token.charAt(i);
                if (c < 0x80) {
                    octets += c == '~' || c == '/' ? 2 : PointerScanner.admitted(c) ? 1 : 3;
                } else if (c < 0x800) {
                    octets += 6;
                } else if (Character.isHighSurrogate(c)) {
                    octets += 12;
                    i++;
                } else {
                    octets += 9;
                }
            }
        }
        return octets;
    }

    /**
     * Writes the {@link #fragment()} as ASCII octets into {@code destination} from {@code offset}.
     *
     * @return the index after the last octet written, {@code offset + fragmentOctets()}
     * @throws IndexOutOfBoundsException if {@code destination} holds fewer than {@link #fragmentOctets()} octets from
     *         {@code offset}, before anything is written
     * @throws NullPointerException if {@code destination} is null
     */
    public int writeFragment(byte[] destination, int offset) {
        if (!roomForAny(Objects.requireNonNull(destination, "destination"), offset, MAX_FRAGMENT_OCTETS)) {
            Objects.checkFromIndexSize(offset, fragmentOctets(), destination.length);
        }
        return encodeFragment(destination, offset);
    }

    private int encodeFragment(byte[] destination, int offset) {
        int at = offset;
        for (String token : tokens) {
            destination[at++] = '/';
            for (int i = 0; i < token.length(); i++) {
                char c = token.charAt(i);
                if (c < 0x80) {
                    if (c == '~' || c == '/') {
                        destination[at++] = '~';
                        destination[at++] = (byte) (c == '~' ? '0' : '1');
                    } else if (PointerScanner.admitted(c)) {
                        destination[at++] = (byte) c;
                    } else {
                        at = writePercent(c, destination, at);
                    }
                } else {
                    int codePoint = c;
                    if (Character.isHighSurrogate(c)) {
                        codePoint = Character.toCodePoint(c, token.charAt(++i));
                    }
                    at = writePercentUtf8(codePoint, destination, at);
                }
            }
        }
        return at;
    }

    /** {@link #writeUtf8}'s octets, each percent-encoded. */
    private static int writePercentUtf8(int codePoint, byte[] destination, int at) {
        if (codePoint < 0x800) {
            at = writePercent(0xC0 | codePoint >> 6, destination, at);
        } else {
            if (codePoint < 0x10000) {
                at = writePercent(0xE0 | codePoint >> 12, destination, at);
            } else {
                at = writePercent(0xF0 | codePoint >> 18, destination, at);
                at = writePercent(0x80 | codePoint >> 12 & 0x3F, destination, at);
            }
            at = writePercent(0x80 | codePoint >> 6 & 0x3F, destination, at);
        }
        return writePercent(0x80 | codePoint & 0x3F, destination, at);
    }

    /**
     * Whether {@code destination} has room from {@code offset} for any text of these tokens' lengths, at
     * {@code perUnit} octets for each UTF-16 unit, so that a writer counts its octets only where it may not.
     */
    private boolean roomForAny(byte[] destination, int offset, int perUnit) {
        long most = 0;
        for (String token : tokens) {
            most += 1 + (long) perUnit * token.length();
        }
        return offset >= 0 && offset <= destination.length && destination.length - offset >= most;
    }

    private static int writePercent(int octet, byte[] destination, int at) {
        destination[at] = '%';
        destination[at + 1] = HEX[octet >> 4];
        destination[at + 2] = HEX[octet & 0xF];
        return at + 3;
    }

    /** Equal where {@code other} is a pointer of the same tokens in the same order. */
    @Override
    public boolean equals(Object other) {
        return other instanceof JsonPointer pointer && Arrays.equals(tokens, pointer.tokens);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(tokens);
    }

    /** The {@link #text()}. */
    @Override
    public String toString() {
        return text();
    }

    /**
     * Octets read as text, each the character of its value, so that an index into it is an index into the array. A
     * view, made for a caller's function: what it returns from {@code toString} and {@code subSequence} is a copy.
     */
    private static final class Octets implements CharSequence {

        private final byte[] octets;

        Octets(byte[] octets) {
            this.octets = octets;
        }

        @Override
        public int length() {
            return octets.length;
        }

        @Override
        public char charAt(int index) {
            return (char) (octets[index] & 0xFF);
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            Objects.checkFromToIndex(start, end, octets.length);
            return new String(octets, start, end - start, StandardCharsets.ISO_8859_1);
        }

        @Override
        public String toString() {
            return new String(octets, StandardCharsets.ISO_8859_1);
        }
    }
}
