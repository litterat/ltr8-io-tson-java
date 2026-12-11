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

import io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason;
import java.nio.charset.StandardCharsets;

/**
 * Judges a pointer's text, then walks the tokens of a text it has judged. The two are separate passes so that a
 * refused text is never handed to a caller's value function, and so that a pointer's array is sized once.
 *
 * <p>A judgement is a {@code long}: the token count where the text is a pointer, and otherwise a refusal, negative,
 * from {@link #refusal}. Text is a {@link CharSequence} or a {@code byte[]}; the fragment form reads both through
 * {@link #unit}, since every character it admits is ASCII and so the two differ only in what they refuse.
 */
final class PointerScanner {

    /** Set in what {@link #nextText} and {@link #nextFragment} return where a token is not written as it reads. */
    static final long DECODE = 1L << 32;

    private static final Reason[] REASONS = Reason.values();

    /** RFC 3986's {@code fragment} characters but {@code %}, as bits by code: below 64, and from 64 to 127. */
    private static final long FRAGMENT_LOW;
    private static final long FRAGMENT_HIGH;

    static {
        long low = 0;
        long high = 0;
        String admitted = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~!$&'()*+,;=:@/?";
        for (int i = 0; i < admitted.length(); i++) {
            char c = admitted.charAt(i);
            if (c < 64) {
                low |= 1L << c;
            } else {
                high |= 1L << (c - 64);
            }
        }
        FRAGMENT_LOW = low;
        FRAGMENT_HIGH = high;
    }

    private PointerScanner() {
    }

    static long refusal(Reason reason, int index) {
        return ~((long) reason.ordinal() << 32 | index);
    }

    static Reason reason(long refusal) {
        return REASONS[(int) (~refusal >>> 32)];
    }

    static int index(long refusal) {
        return (int) ~refusal;
    }

    /** Whether RFC 3986's {@code fragment} admits {@code c} as itself, not percent-encoded. */
    static boolean admitted(int c) {
        return c < 64 ? (FRAGMENT_LOW >>> c & 1) != 0 : c < 128 && (FRAGMENT_HIGH >>> (c - 64) & 1) != 0;
    }

    /**
     * The pointer's form over UTF-16. A lone surrogate returns at once, being of the lowest layer; a syntax refusal
     * is held, so that a lone surrogate after it still wins.
     */
    static long scanText(CharSequence text, int from, int to) {
        if (from == to) {
            return 0;
        }
        long syntax = text.charAt(from) == '/' ? 0 : refusal(Reason.START, from);
        int count = 0;
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            if (c == '/') {
                count++;
            } else if (c == '~') {
                if (syntax == 0 && !escapeFollows(text, i, to)) {
                    syntax = refusal(Reason.ESCAPE, i);
                }
            } else if (Character.isSurrogate(c)) {
                if (Character.isHighSurrogate(c) && i + 1 < to && Character.isLowSurrogate(text.charAt(i + 1))) {
                    i++;
                } else {
                    return refusal(Reason.ENCODING, i);
                }
            }
        }
        return syntax != 0 ? syntax : count;
    }

    private static boolean escapeFollows(CharSequence text, int i, int to) {
        if (i + 1 == to) {
            return false;
        }
        char next = text.charAt(i + 1);
        return next == '0' || next == '1';
    }

    /** The pointer's form over UTF-8, as {@link #scanText(CharSequence, int, int)} reads UTF-16. */
    static long scanText(byte[] text, int from, int to) {
        if (from == to) {
            return 0;
        }
        long syntax = text[from] == '/' ? 0 : refusal(Reason.START, from);
        int count = 0;
        int i = from;
        while (i < to) {
            int b = text[i];
            if (b >= 0) {
                if (b == '/') {
                    count++;
                } else if (b == '~' && syntax == 0
                        && !(i + 1 < to && (text[i + 1] == '0' || text[i + 1] == '1'))) {
                    syntax = refusal(Reason.ESCAPE, i);
                }
                i++;
            } else {
                int length = sequence(text, i, to);
                if (length == 0) {
                    return refusal(Reason.ENCODING, i);
                }
                i += length;
            }
        }
        return syntax != 0 ? syntax : count;
    }

    /**
     * The octets of the well-formed UTF-8 sequence at {@code i}, whose first octet is not ASCII, or 0 where it is not
     * well-formed: the Unicode Standard's Table 3-7, which refuses overlong forms, encoded surrogates and code points
     * past U+10FFFF by the range of the second octet.
     */
    private static int sequence(byte[] text, int i, int to) {
        int lead = text[i] & 0xFF;
        int length = length(lead);
        if (length == 0 || to - i < length) {
            return 0;
        }
        int second = text[i + 1] & 0xFF;
        if (second < low(lead) || second > high(lead)) {
            return 0;
        }
        for (int k = 2; k < length; k++) {
            int next = text[i + k] & 0xFF;
            if (next < 0x80 || next > 0xBF) {
                return 0;
            }
        }
        return length;
    }

    /** The octets of the sequence {@code lead} begins, or 0 where no sequence begins with it. */
    private static int length(int lead) {
        if (lead < 0xC2) {
            return 0;
        }
        if (lead < 0xE0) {
            return 2;
        }
        if (lead < 0xF0) {
            return 3;
        }
        return lead < 0xF5 ? 4 : 0;
    }

    /** The least second octet after {@code lead}. */
    private static int low(int lead) {
        return lead == 0xE0 ? 0xA0 : lead == 0xF0 ? 0x90 : 0x80;
    }

    /** The greatest second octet after {@code lead}. */
    private static int high(int lead) {
        return lead == 0xED ? 0x9F : lead == 0xF4 ? 0x8F : 0xBF;
    }

    /** The character or octet at {@code i} of {@code text}, a {@link CharSequence} or a {@code byte[]}. */
    static int unit(Object text, int i) {
        return text instanceof byte[] octets ? octets[i] & 0xFF : ((CharSequence) text).charAt(i);
    }

    static int hex(int c) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        if (c >= 'a' && c <= 'f') {
            return c - 'a' + 10;
        }
        if (c >= 'A' && c <= 'F') {
            return c - 'A' + 10;
        }
        return -1;
    }

    /** The octet the {@code %} at {@code i} encodes, or a negative number where two hexadecimal digits do not follow. */
    private static int octet(Object text, int i, int to) {
        return i + 2 < to ? hex(unit(text, i + 1)) << 4 | hex(unit(text, i + 2)) : -1;
    }

    /**
     * The fragment form, in one pass over its three layers: the fragment's grammar refuses at once, being the lowest;
     * the first UTF-8 refusal and the first pointer refusal are held, the pointer's judged only while the octets so
     * far are UTF-8. A code point is judged where its first octet is written.
     */
    static long scanFragment(Object text, int from, int to) {
        long encoding = 0;
        long syntax = 0;
        int count = 0;
        int pending = 0;
        int low = 0x80;
        int high = 0xBF;
        int leadAt = -1;
        int tildeAt = -1;
        boolean first = true;
        for (int i = from; i < to; i++) {
            int at = i;
            int c = unit(text, i);
            int octet;
            if (c == '%') {
                octet = octet(text, i, to);
                if (octet < 0) {
                    return refusal(Reason.PERCENT, i);
                }
                i += 2;
            } else if (admitted(c)) {
                octet = c;
            } else {
                return refusal(Reason.CHARACTER, i);
            }
            if (encoding != 0) {
                continue;
            }
            int codePoint;
            if (pending == 0) {
                if (octet < 0x80) {
                    codePoint = octet;
                } else {
                    pending = length(octet) - 1;
                    if (pending < 0) {
                        encoding = refusal(Reason.ENCODING, at);
                    } else {
                        low = low(octet);
                        high = high(octet);
                        leadAt = at;
                    }
                    continue;
                }
            } else {
                if (octet < low || octet > high) {
                    encoding = refusal(Reason.ENCODING, leadAt);
                    continue;
                }
                low = 0x80;
                high = 0xBF;
                if (--pending > 0) {
                    continue;
                }
                // Beyond ASCII, so neither a separator, a tilde nor an escape's digit; only its place is judged.
                codePoint = 0x80;
                at = leadAt;
            }
            if (first) {
                first = false;
                if (codePoint != '/') {
                    syntax = refusal(Reason.START, from);
                }
            }
            if (tildeAt >= 0) {
                if (syntax == 0 && codePoint != '0' && codePoint != '1') {
                    syntax = refusal(Reason.ESCAPE, tildeAt);
                }
                tildeAt = -1;
            } else if (codePoint == '/') {
                count++;
            } else if (codePoint == '~') {
                tildeAt = at;
            }
        }
        if (encoding == 0 && pending > 0) {
            encoding = refusal(Reason.ENCODING, leadAt);
        }
        if (encoding != 0) {
            return encoding;
        }
        if (syntax == 0 && tildeAt >= 0) {
            syntax = refusal(Reason.ESCAPE, tildeAt);
        }
        return syntax != 0 ? syntax : count;
    }

    /** The characters of the separator at {@code at} of a judged text: 1, or 3 where a fragment writes it {@code %2F}. */
    static int separator(Object text, int at, boolean fragment) {
        return fragment && unit(text, at) == '%' ? 3 : 1;
    }

    /**
     * The end of the token from {@code at} of a judged pointer, with {@link #DECODE} where it holds an escape.
     */
    static long nextText(CharSequence text, int at, int to) {
        long decode = 0;
        for (; at < to; at++) {
            char c = text.charAt(at);
            if (c == '/') {
                break;
            }
            if (c == '~') {
                decode = DECODE;
            }
        }
        return decode | at;
    }

    /** As {@link #nextText(CharSequence, int, int)}, with {@link #DECODE} also where the token is not ASCII. */
    static long nextText(byte[] text, int at, int to) {
        long decode = 0;
        for (; at < to; at++) {
            byte b = text[at];
            if (b == '/') {
                break;
            }
            if (b == '~' || b < 0) {
                decode = DECODE;
            }
        }
        return decode | at;
    }

    /** The end of the token from {@code at} of a judged fragment, with {@link #DECODE} where it holds a % or a ~. */
    static long nextFragment(Object text, int at, int to) {
        long decode = 0;
        for (; at < to; at++) {
            int c = unit(text, at);
            if (c == '/') {
                break;
            }
            if (c == '%') {
                if (octet(text, at, to) == '/') {
                    break;
                }
                decode = DECODE;
                at += 2;
            } else if (c == '~') {
                decode = DECODE;
            }
        }
        return decode | at;
    }

    /** The token over {@code [from, to)} of a judged pointer, its escapes read. */
    static String decodeText(CharSequence text, int from, int to) {
        return unescape(text, from, to);
    }

    static String decodeText(byte[] text, int from, int to) {
        String token = new String(text, from, to - from, StandardCharsets.UTF_8);
        return token.indexOf('~') < 0 ? token : unescape(token, 0, token.length());
    }

    /** The token over {@code [from, to)} of a judged fragment, its percent-encodings and then its escapes read. */
    static String decodeFragment(Object text, int from, int to) {
        byte[] octets = new byte[to - from];
        int length = 0;
        for (int i = from; i < to; i++) {
            int c = unit(text, i);
            if (c == '%') {
                c = octet(text, i, to);
                i += 2;
            }
            octets[length++] = (byte) c;
        }
        String token = new String(octets, 0, length, StandardCharsets.UTF_8);
        return token.indexOf('~') < 0 ? token : unescape(token, 0, token.length());
    }

    /**
     * Reads {@code ~0} as {@code ~} and {@code ~1} as {@code /} from left to right, which is RFC 6901 §4's order: a
     * {@code ~01} is read as {@code ~} then {@code 1}, and never as {@code ~1}.
     */
    private static String unescape(CharSequence text, int from, int to) {
        StringBuilder token = new StringBuilder(to - from);
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            if (c == '~') {
                token.append(text.charAt(++i) == '0' ? '~' : '/');
            } else {
                token.append(c);
            }
        }
        return token.toString();
    }
}
