package io.ltr8.bytes;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

/**
 * {@link java.util.Base64}'s codecs, whose inner loops HotSpot compiles to vector code: the path base64 and base64url
 * take where it is the faster. A text it refuses is refused for {@link BytesSyntaxException.Reason#DECODER}.
 *
 * <p>Its verdicts are {@link Rfc4648}'s because, once the length is a whole number of quanta, the JDK's decoder accepts
 * exactly the texts that scanner accepts, to the same octets, its trailing bits ignored as the scanner ignores them.
 * Its one leniency, padding left off, is a length the caller has already refused.
 */
final class JdkBase64 {

    /**
     * The shortest text, in characters, that is decoded by the JDK rather than scanned: below it the copy the JDK needs
     * costs what the scan it saves does. Measured on JDK 25, arm64, JIT warmed, MB/s of octets, scanner against JDK:
     * at 16 characters a {@code StringBuilder} 484 against 310 and a range of a {@code String} 478 against 517; at 20,
     * the JDK ahead for every kind; at 24, ahead by 1.4 to 2.8 times; from 256 octets, by 7 to 20 times.
     */
    static final int SHORTEST = 24;

    private JdkBase64() {
    }

    /**
     * Whether the JDK decodes the text. Only a {@code String}'s or a {@code StringBuilder}'s characters reach it
     * faster than they are scanned: they are copied by the JDK's own array copy, where any other sequence's would be
     * copied one {@code charAt} at a time, which costs what the scan does.
     */
    static boolean decodes(BytesEncoding encoding, CharSequence text, int from, int to) {
        return (encoding == BytesEncoding.BASE64 || encoding == BytesEncoding.BASE64URL) && to - from >= SHORTEST
                && (text instanceof String || text instanceof StringBuilder);
    }

    /**
     * The octets of a {@code String}'s or a {@code StringBuilder}'s text whose length is a whole number of quanta; or,
     * where the JDK refuses it, null, or a {@link BytesSyntaxException} where {@code refuse}.
     */
    static byte[] decode(BytesEncoding encoding, CharSequence text, int from, int to, boolean refuse) {
        Base64.Decoder decoder = encoding == BytesEncoding.BASE64 ? Base64.getDecoder() : Base64.getUrlDecoder();
        String string = text instanceof String whole ? (from == 0 && to == whole.length() ? whole
                : whole.substring(from, to)) : ((StringBuilder) text).substring(from, to);
        try {
            // ISO-8859-1 maps a character beyond ASCII to an octet no alphabet holds, and one beyond U+00FF to '?',
            // which none holds either, so the decoder refuses each.
            return decoder.decode(string.getBytes(StandardCharsets.ISO_8859_1));
        } catch (IllegalArgumentException refused) {
            // The JDK has no decode that refuses without throwing, so a tryParse catches too: the price of its speed.
            if (refuse) {
                throw new BytesSyntaxException(encoding, refused, text, from, to);
            }
            return null;
        }
    }

    /** The padded text of {@code [from, to)} of {@code octets}. */
    static String encode(BytesEncoding encoding, byte[] octets, int from, int to) {
        Base64.Encoder encoder = encoding == BytesEncoding.BASE64 ? Base64.getEncoder() : Base64.getUrlEncoder();
        return encoder.encodeToString(from == 0 && to == octets.length ? octets : Arrays.copyOfRange(octets, from, to));
    }
}
