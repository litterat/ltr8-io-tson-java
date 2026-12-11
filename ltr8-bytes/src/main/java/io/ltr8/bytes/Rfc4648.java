package io.ltr8.bytes;

import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;

/**
 * The scanner, and the writer behind every {@link BytesEncoding#text} and {@link BytesEncoding#writeText}. A read is
 * two steps: {@link #count} answers from the text's length and its padding alone how many octets a valid text holds,
 * so that a parser can judge the count, and size the array, before a character is scanned; {@link #scan} then scans
 * every character, writing the octets where it is given an array, unless {@link JdkBase64} decodes the text instead.
 *
 * <p>A scan answers {@link #ADMITTED} or a refusal packed in a {@code long}, its reason above its index, so that a
 * refusal builds nothing until a caller's function or the library's exception is given it.
 */
final class Rfc4648 {

    /** What {@link #scan} answers for a text of the encoding; no packed refusal is -1. */
    static final long ADMITTED = -1;

    private static final Reason[] REASONS = Reason.values();

    private static final byte[] BASE64 =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] BASE64URL =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] BASE16 = "0123456789abcdef".getBytes(StandardCharsets.US_ASCII);

    /**
     * Each octet's value in an alphabet, or -1; an octet beyond ASCII is in none. 256 long, so that an octet indexes
     * it unchecked, and a character below U+0100 does too.
     */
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
        byte[] values = new byte[256];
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

    static Reason reason(long refusal) {
        return REASONS[(int) (refusal >>> 32)];
    }

    static int index(long refusal) {
        return (int) refusal;
    }

    private static long refusal(Reason reason, int index) {
        return (long) reason.ordinal() << 32 | index & 0xFFFFFFFFL;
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
            case BASE32 -> base32Count(length, padding(text, from, to));
            case BASE16 -> length / 2;
        };
    }

    /** {@link #count(BytesEncoding, CharSequence, int, int)} of octets, each the character of its value. */
    static int count(BytesEncoding encoding, byte[] text, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length);
        int length = to - from;
        if (length % encoding.quantum != 0) {
            return -1;
        }
        return switch (encoding) {
            case BASE64, BASE64URL -> length == 0 ? 0 : length / 4 * 3 - (text[to - 1] != PAD ? 0
                    : text[to - 2] != PAD ? 1 : 2);
            case BASE32 -> base32Count(length, padding(text, from, to));
            case BASE16 -> length / 2;
        };
    }

    private static int base32Count(int length, int pads) {
        return pads >= BASE32_SHORTFALL.length || BASE32_SHORTFALL[pads] < 0 ? -1
                : length / 8 * 5 - BASE32_SHORTFALL[pads];
    }

    /**
     * Whether the text over {@code [from, to)} is of {@code encoding}: {@link #ADMITTED}, its octets written to
     * {@code octets} from {@code at} where that is not null, or the refusal, which {@link #inCodePoints} judges again
     * before it is given. With that, the one judge of why a text is refused.
     */
    static long scan(BytesEncoding encoding, CharSequence text, int from, int to, byte[] octets, int at) {
        if ((to - from) % encoding.quantum != 0) {
            return refusal(Reason.LENGTH, -1);
        }
        return characters(encoding, text, from, to, octets, at);
    }

    private static long characters(BytesEncoding encoding, CharSequence text, int from, int to, byte[] octets,
            int at) {
        return switch (encoding) {
            case BASE64 -> base64(BASE64_VALUES, text, from, to, octets, at);
            case BASE64URL -> base64(BASE64URL_VALUES, text, from, to, octets, at);
            case BASE32 -> base32(text, from, to, octets, at);
            case BASE16 -> base16(text, from, to, octets, at);
        };
    }

    /**
     * The refusal {@link #scan} answered, judged again with the length in code points, which a refusal states. A
     * scan judges the length in UTF-16 units, so that a text of ASCII costs nothing more and a verdict alone is
     * never counted: the two units differ only where the text holds a surrogate pair, which is refused in either.
     * Before the first character beyond ASCII the scanner answers the same in either unit, so only the length need
     * be judged again; the pair, outside every alphabet, ends the scan where the length in UTF-16 units is wrong.
     */
    static long inCodePoints(BytesEncoding encoding, CharSequence text, int from, int to, long scanned) {
        boolean whole = (to - from) % encoding.quantum == 0;
        // A String counts its own code points without reading a text of Latin-1 alone, the usual refused text.
        int count = text instanceof String s ? s.codePointCount(from, to) : Character.codePointCount(text, from, to);
        if (whole == (count % encoding.quantum == 0)) {
            return scanned;
        }
        return whole ? refusal(Reason.LENGTH, -1) : characters(encoding, text, from, to, null, 0);
    }

    /**
     * From the left, a quantum at a time. A {@code =} ends the text's data: after two characters of a quantum it
     * must be followed by a second, after three it stands alone, and after none or one it is refused, since a quantum
     * of one character holds six bits, short of an octet.
     */
    private static long base64(byte[] values, CharSequence text, int from, int to, byte[] octets, int at) {
        int bits = 0;
        int held = 0;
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
                return refusal(Reason.CHARACTER, i);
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
                return refusal(Reason.PADDING, i);
            }
            return end == to ? ADMITTED : refusal(Reason.TRAILING, end);
        }
        return ADMITTED;
    }

    /** The run of padding that ends the text first, then its characters from the left. */
    private static long base32(CharSequence text, int from, int to, byte[] octets, int at) {
        int pads = padding(text, from, to);
        if (pads >= BASE32_SHORTFALL.length || BASE32_SHORTFALL[pads] < 0) {
            return refusal(Reason.PADDING, to - pads);
        }
        int bits = 0;
        int held = 0;
        for (int i = from, end = to - pads; i < end; i++) {
            char c = text.charAt(i);
            int value = c < BASE32_VALUES.length ? BASE32_VALUES[c] : -1;
            if (value < 0) {
                return refusal(Reason.CHARACTER, i);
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
        return ADMITTED;
    }

    /** An octet at a time, its two characters judged together: twice as fast as one character at a time. */
    private static long base16(CharSequence text, int from, int to, byte[] octets, int at) {
        for (int i = from; i < to; i += 2, at++) {
            char c = text.charAt(i);
            char d = text.charAt(i + 1);
            int high = c < BASE16_VALUES.length ? BASE16_VALUES[c] : -1;
            int low = d < BASE16_VALUES.length ? BASE16_VALUES[d] : -1;
            if ((high | low) < 0) {
                return refusal(Reason.CHARACTER, high < 0 ? i : i + 1);
            }
            if (octets != null) {
                octets[at] = (byte) (high << 4 | low);
            }
        }
        return ADMITTED;
    }

    /** The length of the run of {@code =} that ends the text. */
    private static int padding(CharSequence text, int from, int to) {
        int end = to;
        while (end > from && text.charAt(end - 1) == PAD) {
            end--;
        }
        return to - end;
    }

    private static int padding(byte[] text, int from, int to) {
        int end = to;
        while (end > from && text[end - 1] == PAD) {
            end--;
        }
        return to - end;
    }

    /**
     * Whether the octets over {@code [from, to)}, a whole number of quanta, are of {@code encoding}, its octets
     * written to {@code octets} from {@code at} where that is not null. It only admits: a refusal's reason and index
     * are {@link #scan}'s, over {@link Octets}, so that this loop judges a whole quantum at a time, and an octet
     * array needs no second copy of the rules.
     */
    static boolean admits(BytesEncoding encoding, byte[] text, int from, int to, byte[] octets, int at) {
        return switch (encoding) {
            case BASE64 -> base64(BASE64_VALUES, text, from, to, octets, at);
            case BASE64URL -> base64(BASE64URL_VALUES, text, from, to, octets, at);
            case BASE32 -> base32(text, from, to, octets, at);
            case BASE16 -> base16(text, from, to, octets, at);
        };
    }

    /**
     * Every quantum but a padded last one four values, whose sign a value of -1 carries into the sum; then that last
     * one, three values and {@code =}, or two and {@code ==}.
     */
    private static boolean base64(byte[] values, byte[] text, int from, int to, byte[] octets, int at) {
        int whole = to > from && text[to - 1] == PAD ? to - 4 : to;
        for (int i = from; i < whole; i += 4, at += 3) {
            int bits = values[text[i] & 0xFF] << 18 | values[text[i + 1] & 0xFF] << 12
                    | values[text[i + 2] & 0xFF] << 6 | values[text[i + 3] & 0xFF];
            if (bits < 0) {
                return false;
            }
            if (octets != null) {
                octets[at] = (byte) (bits >> 16);
                octets[at + 1] = (byte) (bits >> 8);
                octets[at + 2] = (byte) bits;
            }
        }
        if (whole == to) {
            return true;
        }
        int bits = values[text[whole] & 0xFF] << 12 | values[text[whole + 1] & 0xFF] << 6;
        if (text[whole + 2] == PAD) {
            if (bits < 0) {
                return false;
            }
            if (octets != null) {
                octets[at] = (byte) (bits >> 10);
            }
            return true;
        }
        bits |= values[text[whole + 2] & 0xFF];
        if (bits < 0) {
            return false;
        }
        if (octets != null) {
            octets[at] = (byte) (bits >> 10);
            octets[at + 1] = (byte) (bits >> 2);
        }
        return true;
    }

    private static boolean base32(byte[] text, int from, int to, byte[] octets, int at) {
        int pads = padding(text, from, to);
        if (pads >= BASE32_SHORTFALL.length || BASE32_SHORTFALL[pads] < 0) {
            return false;
        }
        int bits = 0;
        int held = 0;
        for (int i = from, end = to - pads; i < end; i++) {
            int value = BASE32_VALUES[text[i] & 0xFF];
            if (value < 0) {
                return false;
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

    private static boolean base16(byte[] text, int from, int to, byte[] octets, int at) {
        for (int i = from; i < to; i += 2, at++) {
            int octet = BASE16_VALUES[text[i] & 0xFF] << 4 | BASE16_VALUES[text[i + 1] & 0xFF];
            if (octet < 0) {
                return false;
            }
            if (octets != null) {
                octets[at] = (byte) octet;
            }
        }
        return true;
    }

    /** The characters of the text {@code count} octets are written as: a whole number of quanta, padded. */
    static long textLength(BytesEncoding encoding, long count) {
        return switch (encoding) {
            case BASE64, BASE64URL -> (count + 2) / 3 * 4;
            case BASE32 -> (count + 4) / 5 * 8;
            case BASE16 -> count * 2;
        };
    }

    /**
     * The text of {@code [from, to)} of {@code octets}. Base64's and base64url's are {@link JdkBase64}'s, and base16's
     * {@link HexFormat}'s, each faster than a writer built here at every length: the JDK's base64 encoder is compiled
     * to vector code, and {@code HexFormat} builds its {@code String} without copying the array it writes. Base32,
     * which the JDK does not write, is built here.
     */
    static String text(BytesEncoding encoding, byte[] octets, int from, int to) {
        return switch (encoding) {
            case BASE64, BASE64URL -> JdkBase64.encode(encoding, octets, from, to);
            case BASE16 -> HexFormat.of().formatHex(octets, from, to);
            case BASE32 -> {
                long length = textLength(encoding, to - from);
                if (length > Integer.MAX_VALUE) {
                    throw new OutOfMemoryError(to - from + " octets in base32 are longer than a String can be");
                }
                byte[] text = new byte[(int) length];
                writeBase32(octets, from, to, text, 0);
                yield new String(text, StandardCharsets.ISO_8859_1);
            }
        };
    }

    /**
     * Writes the text of {@code [from, to)} of {@code octets} into {@code destination} from {@code at}, which has room
     * for it; the index after it. Base64 and base64url of {@link JdkBase64#SHORTEST_WRITTEN} octets or more are the
     * JDK's; the rest, and base32 and base16, which the JDK writes into no array of the caller's, are written here.
     */
    static int write(BytesEncoding encoding, byte[] octets, int from, int to, byte[] destination, int at) {
        return switch (encoding) {
            case BASE64, BASE64URL -> to - from >= JdkBase64.SHORTEST_WRITTEN
                    ? JdkBase64.encode(encoding, octets, from, to, destination, at)
                    : writeBase64(encoding == BytesEncoding.BASE64 ? BASE64 : BASE64URL, octets, from, to,
                            destination, at);
            case BASE32 -> writeBase32(octets, from, to, destination, at);
            case BASE16 -> writeBase16(octets, from, to, destination, at);
        };
    }

    private static int writeBase64(byte[] alphabet, byte[] octets, int from, int to, byte[] text, int at) {
        int whole = from + (to - from) / 3 * 3;
        for (int i = from; i < whole; i += 3, at += 4) {
            int bits = (octets[i] & 0xFF) << 16 | (octets[i + 1] & 0xFF) << 8 | octets[i + 2] & 0xFF;
            text[at] = alphabet[bits >>> 18];
            text[at + 1] = alphabet[bits >>> 12 & 0x3F];
            text[at + 2] = alphabet[bits >>> 6 & 0x3F];
            text[at + 3] = alphabet[bits & 0x3F];
        }
        if (whole == to) {
            return at;
        }
        int bits = (octets[whole] & 0xFF) << 16 | (whole + 1 < to ? (octets[whole + 1] & 0xFF) << 8 : 0);
        text[at] = alphabet[bits >>> 18];
        text[at + 1] = alphabet[bits >>> 12 & 0x3F];
        text[at + 2] = whole + 1 < to ? alphabet[bits >>> 6 & 0x3F] : (byte) PAD;
        text[at + 3] = PAD;
        return at + 4;
    }

    private static int writeBase32(byte[] octets, int from, int to, byte[] text, int at) {
        int end = at + (int) textLength(BytesEncoding.BASE32, to - from);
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
        while (at < end) {
            text[at++] = PAD;
        }
        return end;
    }

    private static int writeBase16(byte[] octets, int from, int to, byte[] text, int at) {
        for (int i = from; i < to; i++, at += 2) {
            text[at] = BASE16[(octets[i] & 0xFF) >>> 4];
            text[at + 1] = BASE16[octets[i] & 0xF];
        }
        return at;
    }

    /**
     * Octets read as text, each the character of its value, so that an index into it is an index into the array. A
     * view, made only where a refusal is judged or handed to a caller's function: what it returns from
     * {@code toString} and {@code subSequence} is a copy.
     */
    static final class Octets implements CharSequence {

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
