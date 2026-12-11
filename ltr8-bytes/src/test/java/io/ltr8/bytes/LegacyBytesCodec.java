package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Base64;
import java.util.HexFormat;
import java.util.function.Supplier;

/**
 * The read and write paths this library replaced, kept as the oracle its verdicts are tested against: a length check,
 * then {@link java.util.Base64}'s decoder for base64 and base64url; a length check, a count of the padding that ends
 * the text, then a scan of the rest against the alphabet for base32; {@link HexFormat} for base16; and the same three
 * sources' writers. Test-only, and never to be fixed: where it is wrong, the library reproduces it under a reason of
 * its own.
 */
final class LegacyBytesCodec {

    /** A refusal, in the words the old read gave after its own lead: the JDK's message, or its own. */
    static final class Refused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        Refused(String words) {
            super(words, null, false, false);
        }
    }

    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final boolean[] LEGAL_PADDING_COUNT = {true, true, false, true, true, false, true, false};

    /** The words of the old read's length refusal, which preceded every other judgement. */
    static final String LENGTH = "length";

    private LegacyBytesCodec() {
    }

    /**
     * That the library read {@code text} as the old read did, {@code expected} and {@code actual} each the octets as
     * hex or {@code "refused: "} and the words. The old read counted a length in UTF-16 units, where the library
     * counts code points, so a text holding a surrogate pair, refused by both, may be refused for another reason.
     */
    static void assertSameOutcome(String expected, String actual, String text, Supplier<String> message) {
        if (text.codePointCount(0, text.length()) == text.length()) {
            assertEquals(expected, actual, message);
        } else {
            assertTrue(expected.startsWith("refused: ") && actual.startsWith("refused: "), message);
        }
    }

    static byte[] decode(BytesEncoding encoding, String text) {
        return switch (encoding) {
            case BASE64 -> base64(text, Base64.getDecoder());
            case BASE64URL -> base64(text, Base64.getUrlDecoder());
            case BASE32 -> base32(text);
            case BASE16 -> base16(text);
        };
    }

    static String encode(BytesEncoding encoding, byte[] octets) {
        return switch (encoding) {
            case BASE64 -> Base64.getEncoder().encodeToString(octets);
            case BASE64URL -> Base64.getUrlEncoder().encodeToString(octets);
            case BASE32 -> base32(octets);
            case BASE16 -> HexFormat.of().formatHex(octets);
        };
    }

    private static byte[] base64(String text, Base64.Decoder decoder) {
        if (text.length() % 4 != 0) {
            throw new Refused(LENGTH);
        }
        try {
            return decoder.decode(text);
        } catch (IllegalArgumentException e) {
            throw new Refused(e.getMessage());
        }
    }

    private static byte[] base16(String text) {
        try {
            return HexFormat.of().parseHex(text);
        } catch (IllegalArgumentException e) {
            if (e.getMessage().startsWith("string length not even")) {
                throw new Refused(LENGTH);
            }
            throw new Refused(e.getMessage());
        }
    }

    private static byte[] base32(String text) {
        if (text.length() % 8 != 0) {
            throw new Refused(LENGTH);
        }
        int padding = 0;
        while (padding < text.length() && text.charAt(text.length() - 1 - padding) == '=') {
            padding++;
        }
        if (padding >= LEGAL_PADDING_COUNT.length || !LEGAL_PADDING_COUNT[padding]) {
            throw new Refused(padding + " padding characters is not a legal count");
        }
        int dataChars = text.length() - padding;
        byte[] output = new byte[dataChars * 5 / 8];
        long buffer = 0;
        int bitsInBuffer = 0;
        int outputIndex = 0;
        for (int i = 0; i < dataChars; i++) {
            char c = text.charAt(i);
            int value = BASE32.indexOf(c);
            if (value < 0) {
                throw new Refused("'" + c + "' is not in the base32 alphabet");
            }
            buffer = (buffer << 5) | value;
            bitsInBuffer += 5;
            if (bitsInBuffer >= 8) {
                bitsInBuffer -= 8;
                output[outputIndex++] = (byte) ((buffer >> bitsInBuffer) & 0xFF);
            }
        }
        return output;
    }

    private static String base32(byte[] data) {
        StringBuilder sb = new StringBuilder();
        long buffer = 0;
        int bitsInBuffer = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsInBuffer += 8;
            while (bitsInBuffer >= 5) {
                bitsInBuffer -= 5;
                sb.append(BASE32.charAt((int) ((buffer >> bitsInBuffer) & 0x1F)));
            }
        }
        if (bitsInBuffer > 0) {
            int value = (int) ((buffer << (5 - bitsInBuffer)) & 0x1F);
            sb.append(BASE32.charAt(value));
        }
        while (sb.length() % 8 != 0) {
            sb.append('=');
        }
        return sb.toString();
    }

    /**
     * The words the old read gave for the refusal the library reports as {@code refused}: what a caller replacing the
     * old read with this library rebuilds from the reason, the index and the text, and so the proof that nothing the
     * old words said is lost. Where the JDK's decoder judged the text, its words are the cause's, as they were.
     */
    static String words(BytesEncoding encoding, BytesSyntaxException refused, String text) {
        int index = refused.index();
        return switch (refused.reason()) {
            case LENGTH -> LENGTH;
            case CHARACTER -> switch (encoding) {
                // String.getBytes(ISO_8859_1) gave the JDK decoder a byte, signed, and '?' for every character
                // beyond U+00FF.
                case BASE64, BASE64URL -> "Illegal base64 character "
                        + Integer.toString(text.charAt(index) > 0xFF ? '?' : (byte) text.charAt(index), 16);
                case BASE32 -> "'" + text.charAt(index) + "' is not in the base32 alphabet";
                case BASE16 -> "not a hexadecimal digit: \"" + text.charAt(index) + "\" = " + (int) text.charAt(index);
            };
            case PADDING -> switch (encoding) {
                case BASE64, BASE64URL -> index % 4 == 1 ? "Last unit does not have enough valid bits"
                        : "Input byte array has wrong 4-byte ending unit";
                case BASE32 -> (text.length() - index) + " padding characters is not a legal count";
                case BASE16 -> throw new AssertionError("base16 has no padding");
            };
            case TRAILING -> "Input byte array has incorrect ending byte at " + index;
            case DECODER -> refused.getCause().getMessage();
        };
    }
}
