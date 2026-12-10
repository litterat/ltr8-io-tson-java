package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Octets written and read back to themselves, whole and as a range, and the arrays each side keeps to itself. */
class TextTest {

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void everyLengthToSixtyFourReadsBackToItsOctets(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal());
        for (int count = 0; count <= 64; count++) {
            for (int n = 0; n < 40; n++) {
                byte[] octets = new byte[count];
                random.nextBytes(octets);
                String text = encoding.text(octets);
                assertEquals(0, text.length() % encoding.quantum);
                assertArrayEquals(octets, encoding.parse(text));
                assertArrayEquals(octets, ConfigurableParserTest.readyMade(encoding).parse(text));
            }
        }
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void aRangeOfOctetsIsWrittenAsTheOctetsItHolds(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() + 7);
        byte[] buffer = new byte[40];
        random.nextBytes(buffer);
        for (int from = 0; from <= buffer.length; from += 3) {
            for (int to = from; to <= buffer.length; to += 5) {
                assertEquals(encoding.text(Arrays.copyOfRange(buffer, from, to)), encoding.text(buffer, from, to));
            }
        }
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void eachParseReturnsANewArray(BytesEncoding encoding) {
        String text = encoding.text(new byte[] {1, 2, 3});
        byte[] first = encoding.parse(text);
        first[0] = 9;
        assertArrayEquals(new byte[] {1, 2, 3}, encoding.parse(text));
        assertNotSame(encoding.parse(""), encoding.parse(""));
    }

    @Test
    void aRangeOutsideTheOctetsIsRefusedAtEntry() {
        byte[] octets = new byte[4];
        assertThrows(IndexOutOfBoundsException.class, () -> BytesEncoding.BASE64.text(octets, 3, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> BytesEncoding.BASE64.text(octets, 0, 5));
        assertThrows(IndexOutOfBoundsException.class, () -> BytesEncoding.BASE64.text(octets, -1, 2));
        assertEquals("octets", assertThrows(NullPointerException.class,
                () -> BytesEncoding.BASE32.text(null)).getMessage());
    }

    @Test
    void base32AndBase16AreWrittenInTheirOwnCase() {
        byte[] octets = {(byte) 0xDE, (byte) 0xAD, (byte) 0xBE, (byte) 0xEF};
        assertEquals("deadbeef", BytesEncoding.BASE16.text(octets));
        assertEquals("32W353Y=", BytesEncoding.BASE32.text(octets));
        assertEquals("3q2+7w==", BytesEncoding.BASE64.text(octets));
        assertEquals("3q2-7w==", BytesEncoding.BASE64URL.text(octets));
    }

    /** RFC 4648 §3.5's non-canonical bits are read and dropped, and written back canonical. */
    @Test
    void nonCanonicalTrailingBitsAreReadAndWrittenCanonical() {
        assertArrayEquals(new byte[] {0x4D}, BytesEncoding.BASE64.parse("TR=="));
        assertEquals("TQ==", BytesEncoding.BASE64.text(BytesEncoding.BASE64.parse("TR==")));
        assertArrayEquals(new byte[] {0x4D, 0x61}, BytesEncoding.BASE64.parse("TWF="));
        assertArrayEquals(new byte[] {0x66}, BytesEncoding.BASE32.parse("MZ======"));
        assertEquals("MY======", BytesEncoding.BASE32.text(BytesEncoding.BASE32.parse("MZ======")));
    }
}
