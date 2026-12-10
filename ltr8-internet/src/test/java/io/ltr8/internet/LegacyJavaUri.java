package io.ltr8.internet;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;

/**
 * The two conversions an engine held before {@link Iri#toJavaUri} -- one for a reference read under each grammar,
 * kept as they were written: the oracle {@link JavaUriConversionTest} holds the conversion to.
 */
final class LegacyJavaUri {

    private LegacyJavaUri() {
    }

    static URI uriGrammar(Iri value) {
        try {
            return new URI(value.text());
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("java.net.URI cannot hold it (" + e.getReason() + ")", e);
        }
    }

    static URI iriGrammar(Iri value) {
        try {
            return new URI(encodeSpaces(value.text()));
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("java.net.URI cannot hold it (" + e.getReason() + ")", e);
        }
    }

    private static String encodeSpaces(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i += Character.charCount(text.codePointAt(i))) {
            int c = text.codePointAt(i);
            if (c <= 0x7F || !Character.isSpaceChar(c)) {
                out.appendCodePoint(c);
                continue;
            }
            for (byte b : new String(Character.toChars(c)).getBytes(StandardCharsets.UTF_8)) {
                out.append('%').append(String.format("%02X", b & 0xFF));
            }
        }
        return out.toString();
    }
}
