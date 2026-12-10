package io.ltr8.internet;

import io.ltr8.internet.MacAddressSyntaxException.Reason;
import java.util.Optional;

/**
 * The EUI-48 and EUI-64 text forms, as pure text-to-octets functions: six or eight pairs of hex digits, the first
 * the first octet. RFC 9542 §1.1 writes each octet as two hexadecimal digits and separates successive octets by a
 * hyphen, for both widths; {@code :} is read in its place, though the RFC does not write it. The text keeps one
 * separator throughout, the two being alternatives rather than a character class, so a mixed spelling
 * ({@code AA-BB:CC-DD:EE-FF}) is not an address. A text of one width is not an address of the other.
 *
 * <p>Text is any {@link CharSequence}, read in place as {@link InternetAddress} reads it: copied only to build a
 * refusal, and taken whole or as a range {@code [from, to)}. It must not change during a call, and nothing retains
 * it after the call returns.
 */
public final class MacAddress {

    private static final long ACCEPTED = -1L;

    private static final int EUI48_OCTETS = 6;

    private static final int EUI64_OCTETS = 8;

    private MacAddress() {
    }

    /**
     * The six octets of {@code text}, the first the first pair of digits.
     *
     * @throws MacAddressSyntaxException if it is not an EUI-48 address
     * @throws NullPointerException if {@code text} is null
     */
    public static byte[] parseEui48(CharSequence text) {
        return parseEui48(text, 0, AddressGrammar.length(text));
    }

    /**
     * The six octets of {@code text} over {@code [from, to)}, the first the first pair of digits.
     *
     * @throws MacAddressSyntaxException if it is not an EUI-48 address
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static byte[] parseEui48(CharSequence text, int from, int to) {
        return parse(text, from, to, EUI48_OCTETS);
    }

    public static Optional<byte[]> tryParseEui48(CharSequence text) {
        return tryParseEui48(text, 0, AddressGrammar.length(text));
    }

    public static Optional<byte[]> tryParseEui48(CharSequence text, int from, int to) {
        return tryParse(text, from, to, EUI48_OCTETS);
    }

    public static boolean isEui48(CharSequence text) {
        return isEui48(text, 0, AddressGrammar.length(text));
    }

    public static boolean isEui48(CharSequence text, int from, int to) {
        return scan(text, from, to, EUI48_OCTETS, null) == ACCEPTED;
    }

    /**
     * The eight octets of {@code text}, the first the first pair of digits.
     *
     * @throws MacAddressSyntaxException if it is not an EUI-64 address
     * @throws NullPointerException if {@code text} is null
     */
    public static byte[] parseEui64(CharSequence text) {
        return parseEui64(text, 0, AddressGrammar.length(text));
    }

    /**
     * The eight octets of {@code text} over {@code [from, to)}, the first the first pair of digits.
     *
     * @throws MacAddressSyntaxException if it is not an EUI-64 address
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static byte[] parseEui64(CharSequence text, int from, int to) {
        return parse(text, from, to, EUI64_OCTETS);
    }

    public static Optional<byte[]> tryParseEui64(CharSequence text) {
        return tryParseEui64(text, 0, AddressGrammar.length(text));
    }

    public static Optional<byte[]> tryParseEui64(CharSequence text, int from, int to) {
        return tryParse(text, from, to, EUI64_OCTETS);
    }

    public static boolean isEui64(CharSequence text) {
        return isEui64(text, 0, AddressGrammar.length(text));
    }

    public static boolean isEui64(CharSequence text, int from, int to) {
        return scan(text, from, to, EUI64_OCTETS, null) == ACCEPTED;
    }

    private static byte[] parse(CharSequence text, int from, int to, int octetCount) {
        byte[] octets = new byte[octetCount];
        long scanned = scan(text, from, to, octetCount, octets);
        if (scanned != ACCEPTED) {
            throw new MacAddressSyntaxException(Reason.values()[(int) (scanned >>> 32)], (int) scanned, octetCount,
                    text, from, to);
        }
        return octets;
    }

    private static Optional<byte[]> tryParse(CharSequence text, int from, int to, int octetCount) {
        byte[] octets = new byte[octetCount];
        return scan(text, from, to, octetCount, octets) == ACCEPTED ? Optional.of(octets) : Optional.empty();
    }

    /**
     * {@link #ACCEPTED}, or the refusal packed as {@code reason << 32 | index}. Each character up to the form's
     * length is judged before the length, so that a refusal names the same index in every port, whose strings count
     * a character outside ASCII in units of their own.
     */
    private static long scan(CharSequence text, int from, int to, int octetCount, byte[] out) {
        AddressGrammar.checkRange(text, from, to);
        int length = MacAddressSyntaxException.length(octetCount);
        int end = to - from > length ? from + length : to;
        char separator = 0;
        for (int i = from; i < end; i++) {
            char c = text.charAt(i);
            int at = i - from;
            if (at % 3 == 2) {
                if (at == 2 ? c != ':' && c != '-' : c != separator) {
                    return refusal(Reason.SEPARATOR, i);
                }
                separator = c;
                continue;
            }
            int digit = hexDigit(c);
            if (digit < 0) {
                return refusal(Reason.DIGIT, i);
            }
            if (out != null) {
                out[at / 3] = (byte) (at % 3 == 0 ? digit << 4 : out[at / 3] | digit);
            }
        }
        return to - from == length ? ACCEPTED : refusal(Reason.LENGTH, end);
    }

    private static long refusal(Reason reason, int index) {
        return (long) reason.ordinal() << 32 | index;
    }

    /** {@link Character#digit} is not used: it takes the digits of every script, a fullwidth one among them. */
    private static int hexDigit(char c) {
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
}
