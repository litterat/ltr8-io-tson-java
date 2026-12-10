package io.ltr8.net;

import io.ltr8.net.MacAddressSyntaxException.Reason;
import java.util.Optional;

/**
 * RFC 9542's EUI-48 text form, as a pure text-to-octets function: six pairs of hex digits separated consistently
 * by {@code :} or by {@code -}. The two separators are alternatives rather than a character class, so a mixed
 * spelling ({@code AA-BB:CC-DD:EE-FF}) is not an address.
 *
 * <p>Text is any {@link CharSequence}, read in place as {@link InternetAddress} reads it: copied only to build a
 * refusal, and taken whole or as a range {@code [from, to)}. It must not change during a call, and nothing retains
 * it after the call returns.
 */
public final class MacAddress {

    private static final long ACCEPTED = -1L;

    private static final int LENGTH = 17;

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
        byte[] octets = new byte[6];
        long scanned = scan(text, from, to, octets);
        if (scanned != ACCEPTED) {
            throw new MacAddressSyntaxException(Reason.values()[(int) (scanned >>> 32)], (int) scanned, text, from, to);
        }
        return octets;
    }

    public static Optional<byte[]> tryParseEui48(CharSequence text) {
        return tryParseEui48(text, 0, AddressGrammar.length(text));
    }

    public static Optional<byte[]> tryParseEui48(CharSequence text, int from, int to) {
        byte[] octets = new byte[6];
        return scan(text, from, to, octets) == ACCEPTED ? Optional.of(octets) : Optional.empty();
    }

    public static boolean isEui48(CharSequence text) {
        return isEui48(text, 0, AddressGrammar.length(text));
    }

    public static boolean isEui48(CharSequence text, int from, int to) {
        return scan(text, from, to, null) == ACCEPTED;
    }

    /**
     * {@link #ACCEPTED}, or the refusal packed as {@code reason << 32 | index}. Each character up to the 17th is judged
     * before the length, so that a refusal names the same index in every port, whose strings count a character
     * outside ASCII in units of their own.
     */
    private static long scan(CharSequence text, int from, int to, byte[] out) {
        AddressGrammar.checkRange(text, from, to);
        int end = to - from > LENGTH ? from + LENGTH : to;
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
        return to - from == LENGTH ? ACCEPTED : refusal(Reason.LENGTH, end);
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
