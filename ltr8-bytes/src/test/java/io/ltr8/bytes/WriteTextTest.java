package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The text written into the caller's array is {@link BytesEncoding#text}'s, {@link BytesEncoding#textLength} long,
 * from any range of octets to any offset, on both sides of the length the JDK's encoder writes from; nothing outside
 * it is touched, and a short array is refused before anything is written.
 */
class WriteTextTest {

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void everyRangeIsWrittenAsItsText(BytesEncoding encoding) {
        Random random = new Random(1306 + encoding.ordinal());
        byte[] octets = new byte[300];
        random.nextBytes(octets);
        for (int from : new int[] {0, 1, 7}) {
            for (int to = from; to <= octets.length; to += to < 80 ? 1 : 37) {
                int end = to;
                byte[] text = encoding.text(octets, from, to).getBytes(StandardCharsets.US_ASCII);
                assertEquals(text.length, encoding.textLength(to - from));
                for (int offset : new int[] {0, 5}) {
                    byte[] destination = new byte[offset + text.length + 3];
                    Arrays.fill(destination, (byte) '#');
                    assertEquals(offset + text.length, encoding.writeText(octets, from, end, destination, offset));
                    byte[] expected = new byte[destination.length];
                    Arrays.fill(expected, (byte) '#');
                    System.arraycopy(text, 0, expected, offset, text.length);
                    assertArrayEquals(expected, destination, () -> encoding + " [" + from + ", " + end + ")");
                }
                if (from == 0 && to == octets.length) {
                    byte[] exact = new byte[text.length];
                    assertEquals(text.length, encoding.writeText(octets, 0, to, exact, 0));
                    assertArrayEquals(text, exact);
                }
            }
        }
        byte[] whole = Arrays.copyOf(octets, JdkBase64.SHORTEST_WRITTEN + 6);
        byte[] exact = new byte[(int) encoding.textLength(whole.length)];
        encoding.writeText(whole, 0, whole.length, exact, 0);
        assertEquals(encoding.text(whole), new String(exact, StandardCharsets.US_ASCII));
    }

    @Test
    void theTextLengthIsAWholeNumberOfQuanta() {
        assertEquals(0, BytesEncoding.BASE64.textLength(0));
        assertEquals(4, BytesEncoding.BASE64URL.textLength(1));
        assertEquals(8, BytesEncoding.BASE64.textLength(4));
        assertEquals(8, BytesEncoding.BASE32.textLength(1));
        assertEquals(16, BytesEncoding.BASE32.textLength(6));
        assertEquals(10, BytesEncoding.BASE16.textLength(5));
        assertEquals(2_863_311_532L, BytesEncoding.BASE64.textLength(Integer.MAX_VALUE));
        assertEquals(3_435_973_840L, BytesEncoding.BASE32.textLength(Integer.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> BytesEncoding.BASE16.textLength(-1));
    }

    @Test
    void aShortArrayIsRefusedBeforeAnythingIsWritten() {
        byte[] octets = new byte[60];
        for (BytesEncoding encoding : BytesEncoding.values()) {
            int length = (int) encoding.textLength(octets.length);
            for (int[] room : new int[][] {{length - 1, 0}, {length, 1}, {length + 4, 5}, {length, -1}, {0, 0}}) {
                byte[] destination = new byte[room[0]];
                assertThrows(IndexOutOfBoundsException.class,
                        () -> encoding.writeText(octets, 0, octets.length, destination, room[1]), encoding::toString);
                assertArrayEquals(new byte[room[0]], destination, encoding::toString);
            }
            assertThrows(IndexOutOfBoundsException.class, () -> encoding.writeText(octets, 3, 2, new byte[99], 0));
            assertThrows(IndexOutOfBoundsException.class, () -> encoding.writeText(octets, 0, 61, new byte[99], 0));
            assertEquals("octets", assertThrows(NullPointerException.class,
                    () -> encoding.writeText(null, 0, 0, new byte[0], 0)).getMessage());
            assertEquals("destination", assertThrows(NullPointerException.class,
                    () -> encoding.writeText(octets, 0, 0, null, 0)).getMessage());
            assertEquals(0, encoding.writeText(octets, 4, 4, new byte[0], 0));
        }
    }
}
