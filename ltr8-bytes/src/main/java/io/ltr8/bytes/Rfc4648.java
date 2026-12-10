package io.ltr8.bytes;

import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;

/**
 * The one scanner behind every read and the one writer behind every {@link BytesEncoding#text}. A read is two steps:
 * {@link #count} answers from the text's length and its padding alone how many octets a valid text holds, so that a
 * parser can judge the count, and size the array, before a character is scanned; {@link #read} then scans every
 * character, writing the octets where it is given an array.
 */
final class Rfc4648 {

    private static final byte[] BASE64 =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] BASE64URL =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] BASE16 = "0123456789abcdef".getBytes(StandardCharsets.US_ASCII);

    /** Each ASCII character's value in an alphabet, or -1; a character beyond ASCII is in none. */
    private static final byte[] BASE64_VALUES = values(BASE64);
    private static final byte[] BASE64URL_VALUES = values(BASE64URL);
    private static final byte[] BASE32_VALUES = values(BASE32);
    private static final byte[] BASE16_VALUES = base16Values();

    /**
     * The octets base32's final quantum lacks, by the length of the run of padding that ends it; -1 where RFC 4648
     * §6 has no quantum ending in that many {@code =}.
     */
    private static final int[] BASE32_SHORTFALL = {0, 1, -1, 2, 3, -1, 4, -1};

    private static final char PAD = '=';

    private Rfc4648() {
    }

    private static byte[] values(byte[] alphabet) {
        byte[] values = new byte[128];
        Arrays.fill(values, (byte) -1);
        for (int i = 0; i < alphabet.length; i++) {
            values[alphabet[i]] = (byte) i;
        }
        return values;
    }

    private static byte[] base16Values() {
        byte[] values = values(BASE16);
        for (int i = 0; i < 6; i++) {
            values['A' + i] = (byte) (10 + i);
        }
        return values;
    }

    /**
     * The octets a valid text over {@code [from, to)} holds, or -1 where its length, or base32's run of padding,
     * already refuses it. Every read calls this first, so the range is checked here.
     */
    static int count(BytesEncoding encoding, CharSequence text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        int length = to - from;
        if (length % encoding.quantum != 0) {
            return -1;
        }
        return switch (encoding) {
            case BASE64, BASE64URL -> length == 0 ? 0 : length / 4 * 3 - (text.charAt(to - 1) != PAD ? 0
                    : text.charAt(to - 2) != PAD ? 1 : 2);
            case BASE32 -> {
                int pads = padding(text, from, to);
                yield pads >= BASE32_SHORTFALL.length || BASE32_SHORTFALL[pads] < 0 ? -1
                        : length / 8 * 5 - BASE32_SHORTFALL[pads];
            }
            case BASE16 -> length / 2;
        };
    }

    /**
     * The octets of a text whose {@link #count} is {@code count}, in a new array; or, where it is refused, null, or a
     * {@link BytesSyntaxException} where {@code refuse}.
     */
    static byte[] decode(BytesEncoding encoding, CharSequence text, int from, int to, int count, boolean refuse) {
        if (count < 0) {
            if (read(encoding, text, from, to, null, refuse)) {
                throw new IllegalStateException("a text whose length refuses it was read as " + encoding.label);
            }
            return null;
        }
        byte[] octets = new byte[count];
        return read(encoding, text, from, to, octets, refuse) ? octets : null;
    }

    /**
     * Whether the text over {@code [from, to)} is of {@code encoding}, its octets written to {@code octets} where that
     * is not null. Where {@code refuse}, a refusal throws instead, so that the forms that do not throw build no
     * exception and catch none.
     */
    static boolean read(BytesEncoding encoding, CharSequence text, int from, int to, byte[] octets, boolean refuse) {
        if ((to - from) % encoding.quantum != 0) {
            return refused(refuse, encoding, Reason.LENGTH, -1, text, from, to);
        }
        return switch (encoding) {
            case BASE64 -> base64(BASE64_VALUES, encoding, text, from, to, octets, refuse);
            case BASE64URL -> base64(BASE64URL_VALUES, encoding, text, from, to, octets, refuse);
            case BASE32 -> base32(text, from, to, octets, refuse);
            case BASE16 -> base16(text, from, to, octets, refuse);
        };
    }

    /**
     * From the left, a quantum at a time. A {@code =} ends the text's data: after two characters of a quantum it
     * must be followed by a second, after three it stands alone, and after none or one it is refused, since a quantum
     * of one character holds six bits, short of an octet.
     */
    private static boolean base64(byte[] values, BytesEncoding encoding, CharSequence text, int from, int to,
            byte[] octets, boolean refuse) {
        int bits = 0;
        int held = 0;
        int at = 0;
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            int value = c < values.length ? values[c] : -1;
            if (value >= 0) {
                bits = bits << 6 | value;
                if (++held == 4) {
                    if (octets != null) {
                        octets[at] = (byte) (bits >> 16);
                        octets[at + 1] = (byte) (bits >> 8);
                        octets[at + 2] = (byte) bits;
                    }
                    at += 3;
                    held = 0;
                    bits = 0;
                }
                continue;
            }
            if (c != PAD) {
                return refused(refuse, encoding, Reason.CHARACTER, i, text, from, to);
            }
            int end;
            if (held == 3) {
                end = i + 1;
                if (octets != null) {
                    octets[at] = (byte) (bits >> 10);
                    octets[at + 1] = (byte) (bits >> 2);
                }
            } else if (held == 2 && text.charAt(i + 1) == PAD) {
                end = i + 2;
                if (octets != null) {
                    octets[at] = (byte) (bits >> 4);
                }
            } else {
                return refused(refuse, encoding, Reason.PADDING, i, text, from, to);
            }
            return end == to || refused(refuse, encoding, Reason.TRAILING, end, text, from, to);
        }
        return true;
    }

    /** The run of padding that ends the text first, then its characters from the left. */
    private static boolean base32(CharSequence text, int from, int to, byte[] octets, boolean refuse) {
        int pads = padding(text, from, to);
        if (pads >= BASE32_SHORTFALL.length || BASE32_SHORTFALL[pads] < 0) {
            return refused(refuse, BytesEncoding.BASE32, Reason.PADDING, to - pads, text, from, to);
        }
        int bits = 0;
        int held = 0;
        int at = 0;
        for (int i = from, end = to - pads; i < end; i++) {
            char c = text.charAt(i);
            int value = c < BASE32_VALUES.length ? BASE32_VALUES[c] : -1;
            if (value < 0) {
                return refused(refuse, BytesEncoding.BASE32, Reason.CHARACTER, i, text, from, to);
            }
            bits = bits << 5 | value;
            held += 5;
            if (held >= 8) {
                held -= 8;
                if (octets != null) {
                    octets[at] = (byte) (bits >> held);
                }
                at++;
                bits &= (1 << held) - 1;
            }
        }
        return true;
    }

    private static boolean base16(CharSequence text, int from, int to, byte[] octets, boolean refuse) {
        int high = 0;
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            int value = c < BASE16_VALUES.length ? BASE16_VALUES[c] : -1;
            if (value < 0) {
                return refused(refuse, BytesEncoding.BASE16, Reason.CHARACTER, i, text, from, to);
            }
            if (((i - from) & 1) == 0) {
                high = value;
            } else if (octets != null) {
                octets[(i - from) >> 1] = (byte) (high << 4 | value);
            }
        }
        return true;
    }

    /** The length of the run of {@code =} that ends the text. */
    private static int padding(CharSequence text, int from, int to) {
        int end = to;
        while (end > from && text.charAt(end - 1) == PAD) {
            end--;
        }
        return to - end;
    }

    private static boolean refused(boolean refuse, BytesEncoding encoding, Reason reason, int index,
            CharSequence text, int from, int to) {
        if (refuse) {
            throw new BytesSyntaxException(encoding, reason, index, text, from, to);
        }
        return false;
    }

    /** The text of {@code [from, to)} of {@code octets}, built into an array of its exact length. */
    static String write(BytesEncoding encoding, byte[] octets, int from, int to) {
        int count = to - from;
        long length = switch (encoding) {
            case BASE64, BASE64URL -> (count + 2L) / 3 * 4;
            case BASE32 -> (count + 4L) / 5 * 8;
            case BASE16 -> count * 2L;
        };
        if (length > Integer.MAX_VALUE) {
            throw new OutOfMemoryError(count + " octets in " + encoding.label + " are longer than a String can be");
        }
        byte[] text = new byte[(int) length];
        switch (encoding) {
            case BASE64 -> writeBase64(BASE64, octets, from, to, text);
            case BASE64URL -> writeBase64(BASE64URL, octets, from, to, text);
            case BASE32 -> writeBase32(octets, from, to, text);
            case BASE16 -> writeBase16(octets, from, to, text);
        }
        return new String(text, StandardCharsets.ISO_8859_1);
    }

    private static void writeBase64(byte[] alphabet, byte[] octets, int from, int to, byte[] text) {
        int at = 0;
        int i = from;
        for (; to - i >= 3; i += 3) {
            int bits = (octets[i] & 0xFF) << 16 | (octets[i + 1] & 0xFF) << 8 | octets[i + 2] & 0xFF;
            text[at++] = alphabet[bits >>> 18];
            text[at++] = alphabet[bits >>> 12 & 0x3F];
            text[at++] = alphabet[bits >>> 6 & 0x3F];
            text[at++] = alphabet[bits & 0x3F];
        }
        if (to - i == 1) {
            int bits = octets[i] & 0xFF;
            text[at++] = alphabet[bits >>> 2];
            text[at++] = alphabet[bits << 4 & 0x3F];
            text[at++] = PAD;
            text[at] = PAD;
        } else if (to - i == 2) {
            int bits = (octets[i] & 0xFF) << 8 | octets[i + 1] & 0xFF;
            text[at++] = alphabet[bits >>> 10];
            text[at++] = alphabet[bits >>> 4 & 0x3F];
            text[at++] = alphabet[bits << 2 & 0x3F];
            text[at] = PAD;
        }
    }

    private static void writeBase32(byte[] octets, int from, int to, byte[] text) {
        int at = 0;
        int bits = 0;
        int held = 0;
        for (int i = from; i < to; i++) {
            bits = bits << 8 | octets[i] & 0xFF;
            held += 8;
            while (held >= 5) {
                held -= 5;
                text[at++] = BASE32[bits >>> held & 0x1F];
            }
            bits &= (1 << held) - 1;
        }
        if (held > 0) {
            text[at++] = BASE32[bits << (5 - held) & 0x1F];
        }
        while (at < text.length) {
            text[at++] = PAD;
        }
    }

    private static void writeBase16(byte[] octets, int from, int to, byte[] text) {
        int at = 0;
        for (int i = from; i < to; i++) {
            text[at++] = BASE16[(octets[i] & 0xFF) >>> 4];
            text[at++] = BASE16[octets[i] & 0x0F];
        }
    }
}
