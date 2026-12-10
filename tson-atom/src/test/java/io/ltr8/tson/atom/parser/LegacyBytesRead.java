package io.ltr8.tson.atom.parser;

import io.ltr8.tson.atom.AtomParseException;
import io.ltr8.tson.atom.AtomValidationException;
import io.ltr8.tson.schema.binary.BytesType;
import java.util.Base64;
import java.util.HexFormat;

/**
 * {@link BytesParser}'s read and write before {@code ltr8-bytes} took them over -- {@code java.util.Base64},
 * {@code java.util.HexFormat} and a base32 scan of its own, then the three length facets -- kept as the oracle its
 * verdicts and words are tested against. Test-only, and never to be fixed.
 */
final class LegacyBytesRead {

    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final boolean[] LEGAL_PADDING_COUNT = {true, true, false, true, true, false, true, false};

    private LegacyBytesRead() {
    }

    static byte[] read(BytesType constraints, String text) {
        byte[] value = switch (constraints.encoding()) {
            case BASE64 -> base64(text, Base64.getDecoder(), "base64");
            case BASE64URL -> base64(text, Base64.getUrlDecoder(), "base64url");
            case BASE32 -> base32(text);
            case HEX -> hex(text);
        };
        constraints.minLength().ifPresent(min -> {
            if (value.length < min) {
                throw new AtomValidationException(
                        "'" + text + "' decodes to " + value.length + " bytes, less than the minimum " + min,
                        "at least " + min + " bytes");
            }
        });
        constraints.maxLength().ifPresent(max -> {
            if (value.length > max) {
                throw new AtomValidationException(
                        "'" + text + "' decodes to " + value.length + " bytes, more than the maximum " + max,
                        "at most " + max + " bytes");
            }
        });
        constraints.length().ifPresent(exact -> {
            if (value.length != exact) {
                throw new AtomValidationException(
                        "'" + text + "' decodes to " + value.length + " bytes, not the required " + exact,
                        "exactly " + exact + " bytes");
            }
        });
        return value;
    }

    static String write(BytesType.Encoding encoding, byte[] value) {
        return switch (encoding) {
            case BASE64 -> Base64.getEncoder().encodeToString(value);
            case BASE64URL -> Base64.getUrlEncoder().encodeToString(value);
            case BASE32 -> base32(value);
            case HEX -> HexFormat.of().formatHex(value);
        };
    }

    private static byte[] hex(String text) {
        try {
            return HexFormat.of().parseHex(text);
        } catch (IllegalArgumentException e) {
            throw new AtomParseException("'" + text + "' is not valid hex (RFC 4648 §8, §5.3): " + e.getMessage(),
                    "a hex encoding");
        }
    }

    private static byte[] base64(String text, Base64.Decoder decoder, String schemeName) {
        if (text.length() % 4 != 0) {
            throw new AtomParseException("'" + text + "' is not a valid " + schemeName
                    + " encoding -- length must be a multiple of 4 once padded (RFC 4648, §5.3)",
                    "a " + schemeName + " encoding");
        }
        try {
            return decoder.decode(text);
        } catch (IllegalArgumentException e) {
            throw new AtomParseException(
                    "'" + text + "' is not valid " + schemeName + " (RFC 4648, §5.3): " + e.getMessage(),
                    "a " + schemeName + " encoding");
        }
    }

    private static byte[] base32(String text) {
        if (text.length() % 8 != 0) {
            throw new AtomParseException("'" + text + "' is not a valid base32 encoding -- "
                    + "length must be a multiple of 8 once padded (RFC 4648 §6, §5.3)",
                    "a base32 encoding");
        }
        int padding = 0;
        while (padding < text.length() && text.charAt(text.length() - 1 - padding) == '=') {
            padding++;
        }
        if (padding >= LEGAL_PADDING_COUNT.length || !LEGAL_PADDING_COUNT[padding]) {
            throw new AtomParseException(
                    "'" + text + "' is not a valid base32 encoding -- " + padding
                            + " padding characters is not a legal count (RFC 4648 §6)", "a base32 encoding");
        }
        int dataChars = text.length() - padding;
        byte[] output = new byte[dataChars * 5 / 8];
        long buffer = 0;
        int bitsInBuffer = 0;
        int outputIndex = 0;
        for (int i = 0; i < dataChars; i++) {
            char c = text.charAt(i);
            int value = ALPHABET.indexOf(c);
            if (value < 0) {
                throw new AtomParseException("'" + text + "' is not a valid base32 encoding -- "
                        + "'" + c + "' is not in the base32 alphabet (RFC 4648 §6)", "a base32 encoding");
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
                sb.append(ALPHABET.charAt((int) ((buffer >> bitsInBuffer) & 0x1F)));
            }
        }
        if (bitsInBuffer > 0) {
            int value = (int) ((buffer << (5 - bitsInBuffer)) & 0x1F);
            sb.append(ALPHABET.charAt(value));
        }
        while (sb.length() % 8 != 0) {
            sb.append('=');
        }
        return sb.toString();
    }
}
