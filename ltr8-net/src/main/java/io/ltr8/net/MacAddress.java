package io.ltr8.net;

import io.ltr8.net.MacAddressSyntaxException.Reason;
import java.util.Objects;
import java.util.Optional;

/**
 * RFC 9542's EUI-48 text form, as a pure text-to-octets function: six pairs of hex digits separated consistently
 * by {@code :} or by {@code -}. The two separators are alternatives rather than a character class, so a mixed
 * spelling ({@code AA-BB:CC-DD:EE-FF}) is not an address.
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
    public static byte[] parseEui48(String text) {
        byte[] octets = new byte[6];
        long scanned = scan(text, octets);
        if (scanned != ACCEPTED) {
            throw new MacAddressSyntaxException(Reason.values()[(int) (scanned >>> 32)], (int) scanned, text);
        }
        return octets;
    }

    public static Optional<byte[]> tryParseEui48(String text) {
        byte[] octets = new byte[6];
        return scan(text, octets) == ACCEPTED ? Optional.of(octets) : Optional.empty();
    }

    public static boolean isEui48(String text) {
        return scan(text, null) == ACCEPTED;
    }

    /**
     * {@link #ACCEPTED}, or the refusal packed as {@code reason << 32 | index}. Each character up to the 17th is judged
     * before the length, so that a refusal names the same index in every port, whose strings count a character
     * outside ASCII in units of their own.
     */
    private static long scan(String text, byte[] out) {
        Objects.requireNonNull(text, "text");
        int end = Math.min(text.length(), LENGTH);
        char separator = 0;
        for (int i = 0; i < end; i++) {
            char c = text.charAt(i);
            if (i % 3 == 2) {
                if (i == 2 ? c != ':' && c != '-' : c != separator) {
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
                out[i / 3] = (byte) (i % 3 == 0 ? digit << 4 : out[i / 3] | digit);
            }
        }
        return text.length() == LENGTH ? ACCEPTED : refusal(Reason.LENGTH, end);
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
