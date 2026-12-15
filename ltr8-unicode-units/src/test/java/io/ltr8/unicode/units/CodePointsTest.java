package io.ltr8.unicode.units;

import static io.ltr8.unicode.units.Utf8Test.octets;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CodePointsTest {

    static final String PAIR = "😀";

    @Test
    void aLengthCountsALoneSurrogateOneInEveryCharSequence() {
        String text = "aé" + PAIR + "\uD800b\uDC00";
        for (CharSequence each : forms(text)) {
            assertEquals(6, CodePoints.length(each));
            assertEquals(1, CodePoints.length(each, 2, 4));
            // The range cuts the pair: its high half alone.
            assertEquals(2, CodePoints.length(each, 1, 3));
            assertEquals(0, CodePoints.length(each, 3, 3));
        }
    }

    @Test
    void eachMaximalSubpartOfAnIllFormedSequenceCountsOne() {
        // A, a cut three-octet sequence (one subpart), U+1F600 (one code point), a lone continuation, B.
        byte[] octets = octets("41 E2 82 F0 9F 98 80 80 42");
        assertEquals(5, CodePoints.length(octets));
        assertEquals(1, CodePoints.length(octets, 1, 3));
        // U+1F600 cut by the range: its first three octets are one subpart.
        assertEquals(1, CodePoints.length(octets, 3, 6));
        for (ByteBuffer buffer : Utf8Test.buffers(octets)) {
            buffer.position(1).limit(8);
            assertEquals(3, CodePoints.length(buffer));
            assertEquals(1, CodePoints.length(buffer, 3, 7));
            assertEquals(1, buffer.position());
            assertEquals(8, buffer.limit());
        }
    }

    @ParameterizedTest
    @CsvSource({
            "E2 82 41, 2", "F0 9F 98, 1", "F0 9F 98 41, 2", "ED A0 80, 3", "C0 80, 2", "E0 80 80, 3", "F4 90 80 80, 4",
            "F8 80 80 80, 4", "C2 C2 80, 2", "E1 80 E1 80 80, 2"
    })
    void aSubpartEndsAtTheFirstOctetTheTableDoesNotAllow(String hex, int codePoints) {
        assertEquals(codePoints, CodePoints.length(octets(hex)), hex);
    }

    @Test
    void aCodePointPairsOnlyWithinTheRange() {
        String text = "a" + PAIR + "\uDC00";
        for (CharSequence each : forms(text)) {
            assertEquals(0x1F600, CodePoints.at(each, 1, 3));
            assertEquals(0xD83D, CodePoints.at(each, 1, 2));
            assertEquals(0xDE00, CodePoints.at(each, 2, 4));
            assertEquals(0xDC00, CodePoints.at(each, 3, 4));
            assertThrows(IndexOutOfBoundsException.class, () -> CodePoints.at(each, 2, 2));
            assertThrows(IndexOutOfBoundsException.class, () -> CodePoints.at(each, 0, 5));
        }
    }

    @Test
    void theBoundsReadNoCharacterWhereTheLengthInUnitsSettlesThem() {
        CharSequence unreadable = new Unreadable(10);
        assertTrue(CodePoints.isLongerThan(unreadable, 4));
        assertFalse(CodePoints.isLongerThan(unreadable, 10));
        assertTrue(CodePoints.isShorterThan(unreadable, 11));
        assertFalse(CodePoints.isShorterThan(unreadable, 5));
    }

    @Test
    void aLimitPastEitherEndAnswersWithoutOverflow() {
        for (CharSequence each : forms("a" + PAIR)) {
            assertTrue(CodePoints.isLongerThan(each, -1));
            assertFalse(CodePoints.isLongerThan(each, Long.MAX_VALUE));
            assertFalse(CodePoints.isShorterThan(each, Long.MIN_VALUE));
            assertTrue(CodePoints.isShorterThan(each, Long.MAX_VALUE));
        }
    }

    @Test
    void aRangeOutsideTheTextIsRefusedAtEntry() {
        assertThrows(IndexOutOfBoundsException.class, () -> CodePoints.length("abc", 1, 4));
        assertThrows(IndexOutOfBoundsException.class, () -> CodePoints.length(new byte[2], 0, 3));
        assertThrows(NullPointerException.class, () -> CodePoints.isShorterThan((CharSequence) null, 0, 0, 1));
        assertThrows(NullPointerException.class, () -> CodePoints.isLongerThan((byte[]) null, 0, 0, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> CodePoints.isLongerThan(new byte[2], 1, 3, 0));
    }

    static List<CharSequence> forms(String text) {
        return List.of(text, new StringBuilder(text), CharBuffer.wrap(text));
    }

    /** A text whose length is known and whose characters may not be read. */
    record Unreadable(int length) implements CharSequence {

        @Override
        public char charAt(int index) {
            throw new AssertionError("read " + index);
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            throw new AssertionError();
        }

        @Override
        public String toString() {
            throw new AssertionError();
        }
    }
}
