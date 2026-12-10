package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * RFC 4648 §10's test vectors, both ways, for every encoding. Base64url's are base64's, whose seven texts hold no
 * {@code +} or {@code /}. §10 writes base16 in upper case, which this library reads and writes in lower case.
 */
class TestVectorTest {

    @ParameterizedTest
    @CsvSource({"'', ''", "f, Zg==", "fo, Zm8=", "foo, Zm9v", "foob, Zm9vYg==", "fooba, Zm9vYmE=",
            "foobar, Zm9vYmFy"})
    void base64(String octets, String text) {
        bothWays(BytesEncoding.BASE64, octets, text);
        bothWays(BytesEncoding.BASE64URL, octets, text);
    }

    @ParameterizedTest
    @CsvSource({"'', ''", "f, MY======", "fo, MZXQ====", "foo, MZXW6===", "foob, MZXW6YQ=", "fooba, MZXW6YTB",
            "foobar, MZXW6YTBOI======"})
    void base32(String octets, String text) {
        bothWays(BytesEncoding.BASE32, octets, text);
    }

    @ParameterizedTest
    @CsvSource({"'', ''", "f, 66", "fo, 666F", "foo, 666F6F", "foob, 666F6F62", "fooba, 666F6F6261",
            "foobar, 666F6F626172"})
    void base16(String octets, String text) {
        byte[] expected = octets.getBytes(StandardCharsets.US_ASCII);
        assertArrayEquals(expected, BytesEncoding.BASE16.parse(text));
        assertEquals(text.toLowerCase(Locale.ROOT), BytesEncoding.BASE16.text(expected));
    }

    private static void bothWays(BytesEncoding encoding, String octets, String text) {
        byte[] expected = octets.getBytes(StandardCharsets.US_ASCII);
        assertArrayEquals(expected, encoding.parse(text));
        assertEquals(text, encoding.text(expected));
    }
}
