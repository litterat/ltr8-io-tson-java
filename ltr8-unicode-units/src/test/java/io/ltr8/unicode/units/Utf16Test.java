package io.ltr8.unicode.units;

import static io.ltr8.unicode.units.CodePointsTest.PAIR;
import static io.ltr8.unicode.units.CodePointsTest.forms;
import static io.ltr8.unicode.units.Utf8Test.octets;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class Utf16Test {

    @Test
    void eachMaximalSubpartOfAnIllFormedSequenceCountsOne() {
        // A, a cut three-octet sequence (one subpart), U+1F600 (two units), a lone continuation, B.
        byte[] octets = octets("41 E2 82 F0 9F 98 80 80 42");
        assertEquals(6, Utf16.length(octets));
        assertEquals(2, Utf16.length(octets, 3, 7));
        for (ByteBuffer buffer : Utf8Test.buffers(octets)) {
            buffer.position(1).limit(8);
            assertEquals(4, Utf16.length(buffer));
            assertEquals(2, Utf16.length(buffer, 3, 7));
            assertEquals(1, buffer.position());
            assertEquals(8, buffer.limit());
            assertThrows(IndexOutOfBoundsException.class, () -> Utf16.length(buffer, 0, 9));
        }
    }

    @ParameterizedTest
    @CsvSource({
            "E2 82 41, 2", "F0 9F 98, 1", "F0 9F 98 41, 2", "ED A0 80, 3", "C0 80, 2", "E0 80 80, 3", "F4 90 80 80, 4",
            "F8 80 80 80, 4", "C2 C2 80, 2", "E1 80 E1 80 80, 2"
    })
    void aSubpartEndsAtTheFirstOctetTheTableDoesNotAllow(String hex, int units) {
        assertEquals(units, Utf16.length(octets(hex)), hex);
    }

    @Test
    void aLoneSurrogateIsFoundAndAPairIsNot() {
        for (CharSequence each : forms("a" + PAIR + "b")) {
            assertEquals(-1, Utf16.loneSurrogateIndex(each));
        }
        for (CharSequence each : forms("ab\uDC00" + PAIR)) {
            assertEquals(2, Utf16.loneSurrogateIndex(each));
        }
        for (CharSequence each : forms(PAIR + "\uD800")) {
            assertEquals(2, Utf16.loneSurrogateIndex(each));
        }
        for (CharSequence each : forms("\uD800𐀀")) {
            assertEquals(0, Utf16.loneSurrogateIndex(each));
            assertEquals(-1, Utf16.loneSurrogateIndex(each, 1, 3));
        }
    }

    @Test
    void aPairTheRangeCutsLeavesItsHalfLone() {
        String text = "a" + PAIR + "b";
        for (CharSequence each : forms(text)) {
            assertEquals(-1, Utf16.loneSurrogateIndex(each, 0, 3));
            assertEquals(1, Utf16.loneSurrogateIndex(each, 0, 2));
            assertEquals(2, Utf16.loneSurrogateIndex(each, 2, 4));
            assertEquals(-1, Utf16.loneSurrogateIndex(each, 3, 4));
            assertEquals(-1, Utf16.loneSurrogateIndex(each, 2, 2));
            assertThrows(IndexOutOfBoundsException.class, () -> Utf16.loneSurrogateIndex(each, 3, 5));
        }
        assertThrows(NullPointerException.class, () -> Utf16.loneSurrogateIndex(null, 0, 0));
    }

    @Test
    void aRangeOutsideTheOctetsIsRefusedAtEntry() {
        assertThrows(NullPointerException.class, () -> Utf16.length((byte[]) null, 0, 0));
    }
}
