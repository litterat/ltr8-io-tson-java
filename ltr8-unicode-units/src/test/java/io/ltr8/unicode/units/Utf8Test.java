package io.ltr8.unicode.units;

import static io.ltr8.unicode.units.CodePointsTest.PAIR;
import static io.ltr8.unicode.units.CodePointsTest.forms;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.unicode.units.Utf8SyntaxException.Reason;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

class Utf8Test {

    /**
     * Each refused sequence follows {@code "ab"}, so its index is 2, and precedes {@code "cd"} unless cut short; the
     * length is its maximal subpart's.
     */
    @ParameterizedTest
    @CsvSource({
            "80, INVALID_START, 1", "BF, INVALID_START, 1", "C0 80, INVALID_START, 1", "C1 BF, INVALID_START, 1",
            "C0, INVALID_START, 1", "F5 80 80 80, INVALID_START, 1", "F7, INVALID_START, 1",
            "F8 80 80 80, INVALID_START, 1", "FF, INVALID_START, 1",
            "C2 41, INVALID_CONTINUATION, 1", "E2 82 41, INVALID_CONTINUATION, 2",
            "F0 9F 98 41, INVALID_CONTINUATION, 3", "F0 9F 41, INVALID_CONTINUATION, 2", "E2 C0 80, INVALID_CONTINUATION, 1",
            "E0 80 80, INVALID_CONTINUATION, 1", "E0 9F BF, INVALID_CONTINUATION, 1", "E0 9F, INVALID_CONTINUATION, 1",
            "F0 80 80 80, INVALID_CONTINUATION, 1", "F0 8F BF BF, INVALID_CONTINUATION, 1",
            "ED A0 80, INVALID_CONTINUATION, 1", "ED BF BF, INVALID_CONTINUATION, 1", "ED B0, INVALID_CONTINUATION, 1",
            "F4 90 80 80, INVALID_CONTINUATION, 1", "F4 BF BF BF, INVALID_CONTINUATION, 1",
            "C2, TRUNCATED, 1", "E2 82, TRUNCATED, 2", "F0 9F 98, TRUNCATED, 3", "F4, TRUNCATED, 1"
    })
    void eachRefusalNamesItsReasonTheSequencesFirstOctetAndItsSubpart(String hex, Reason reason, int length) {
        byte[] octets = concat("ab".getBytes(StandardCharsets.US_ASCII), octets(hex),
                reason == Reason.TRUNCATED ? new byte[0] : "cd".getBytes(StandardCharsets.US_ASCII));
        for (Function<byte[], Utf8SyntaxException> decode : decoders()) {
            Utf8SyntaxException e = decode.apply(octets);
            assertEquals(reason, e.reason(), hex);
            assertEquals(2, e.index(), hex);
            assertEquals(length, e.length(), hex);
            assertTrue(e.getMessage().contains("at index 2"), e.getMessage());
        }
        assertFalse(Utf8.isValid(octets));
        assertFalse(Utf8.isValid(ByteBuffer.wrap(octets)));
        String message = assertThrows(Utf8SyntaxException.class, () -> Utf8.check(octets)).getMessage();
        assertEquals(reason + " 2 " + length + " " + message, Utf8.read(octets, (o, from, to) -> "read",
                (o, from, to, r, index, subpart) -> r + " " + index + " " + subpart + " "
                        + Utf8Refusal.detail(o, from, to, r, index, subpart)));
        assertEquals(reason + " 2 " + length + " " + message, Utf8.read(ByteBuffer.wrap(octets), (o, from, to) -> "read",
                (o, from, to, r, index, subpart) -> r + " " + index + " " + subpart + " "
                        + Utf8Refusal.detail(o, from, to, r, index, subpart)));
    }

    @Test
    void readHandsWellFormedOctetsToTheValueAndNothingToTheRefusal() {
        byte[] octets = "xcaf\u00E9y".getBytes(StandardCharsets.UTF_8);
        assertEquals("caf\u00E9", Utf8.read(octets, 1, octets.length - 1,
                (o, from, to) -> new String(o, from, to - from, StandardCharsets.UTF_8),
                (o, from, to, reason, index, length) -> { throw new AssertionError(reason); }));
        ByteBuffer direct = ByteBuffer.allocateDirect(octets.length).put(octets).flip().position(1);
        assertEquals("1 6", Utf8.read(direct, 1, 6, (o, from, to) -> from + " " + to,
                (o, from, to, reason, index, length) -> { throw new AssertionError(reason); }));
        assertEquals(1, direct.position());
    }

    @Test
    void readAnswersARefusalWithWhatTheRefusalReturnsAndTheThrowingOneThrowsWhatCheckThrows() {
        byte[] octets = {'a', (byte) 0xE2, (byte) 0x82, 'b'};
        assertEquals(Boolean.FALSE, Utf8.read(octets, (o, from, to) -> true, (o, from, to, r, i, n) -> false));
        Utf8SyntaxException thrown = assertThrows(Utf8SyntaxException.class,
                () -> Utf8.read(octets, (o, from, to) -> "", Utf8Refusal.throwing()));
        Utf8SyntaxException checked = assertThrows(Utf8SyntaxException.class, () -> Utf8.check(octets));
        assertEquals(checked.getMessage(), thrown.getMessage());
        assertEquals(List.of(checked.reason(), checked.index(), checked.length()),
                List.of(thrown.reason(), thrown.index(), thrown.length()));
        assertThrows(NullPointerException.class, () -> Utf8.read(octets, null, Utf8Refusal.throwing()));
        assertThrows(NullPointerException.class, () -> Utf8.read(octets, (o, from, to) -> "", null));
        assertThrows(IndexOutOfBoundsException.class,
                () -> Utf8.read(octets, 2, 5, (o, from, to) -> "", Utf8Refusal.throwing()));
    }

    /** The reason is the table's; the message still names the form a refused second octet would have begun. */
    @ParameterizedTest
    @CsvSource({
            "C0 80, overlong", "E0 80 80, overlong", "F0 8F BF BF, overlong", "ED A0 80, surrogate",
            "F4 90 80 80, past U+10FFFF", "F5 80 80 80, past U+10FFFF", "80, continues a sequence", "FF, never in UTF-8",
            "E2 82 41, 0x41 at index 4 does not continue"
    })
    void theMessageNamesTheFormItRefuses(String hex, String words) {
        byte[] octets = concat("ab".getBytes(StandardCharsets.US_ASCII), octets(hex));
        Utf8SyntaxException e = assertThrows(Utf8SyntaxException.class, () -> Utf8.check(octets));
        assertTrue(e.getMessage().contains(words), e.getMessage());
    }

    @Test
    void aTruncatedSubpartRunsToTheEndOfTheRange() {
        Utf8SyntaxException e = assertThrows(Utf8SyntaxException.class, () -> Utf8.check(octets("41 F0 9F 98 80"), 0, 4));
        assertEquals(Reason.TRUNCATED, e.reason());
        assertEquals(1, e.index());
        assertEquals(3, e.length());
    }

    @Test
    void checkRefusesWhatDecodeRefusesAndPassesWhatItDecodes() {
        byte[] octets = octets("FF 41 E2 82 AC 42 FF");
        Utf8.check(octets, 1, 6);
        Utf8.check(octets("41 E2 82 AC"));
        Utf8SyntaxException e = assertThrows(Utf8SyntaxException.class, () -> Utf8.check(octets));
        assertEquals(Reason.INVALID_START, e.reason());
        assertEquals(0, e.index());
        e = assertThrows(Utf8SyntaxException.class, () -> Utf8.check(octets, 1, 4));
        assertEquals(Reason.TRUNCATED, e.reason());
        assertEquals(2, e.index());
        assertEquals(2, e.length());
        for (ByteBuffer buffer : buffers(octets)) {
            buffer.position(1).limit(6);
            Utf8.check(buffer);
            Utf8.check(buffer, 2, 5);
            e = assertThrows(Utf8SyntaxException.class, () -> Utf8.check(buffer, 1, 4));
            assertEquals(Reason.TRUNCATED, e.reason());
            assertEquals(2, e.index());
            assertEquals(2, e.length());
            assertThrows(IndexOutOfBoundsException.class, () -> Utf8.check(buffer, 1, 7));
            assertEquals(1, buffer.position());
            assertEquals(6, buffer.limit());
        }
        assertThrows(IndexOutOfBoundsException.class, () -> Utf8.check(octets, 3, 2));
        assertThrows(NullPointerException.class, () -> Utf8.check((byte[]) null, 0, 0));
        assertThrows(NullPointerException.class, () -> Utf8.check((ByteBuffer) null));
    }

    @Test
    void theMessageNamesTheReasonInWordsAndTheIndex() {
        assertEquals("not UTF-8: 0xED at index 1 begins a surrogate code point, which UTF-8 does not encode",
                assertThrows(Utf8SyntaxException.class, () -> Utf8.decode(octets("41 ED A0 80"))).getMessage());
        assertEquals("not UTF-8: 0xFF at index 0 is never in UTF-8",
                assertThrows(Utf8SyntaxException.class, () -> Utf8.decode(octets("FF"))).getMessage());
    }

    @Test
    void theBoundariesOfEachSecondOctetAreAdmitted() {
        for (String hex : List.of("C2 80", "DF BF", "E0 A0 80", "E0 BF BF", "E1 80 80", "EC BF BF", "ED 80 80",
                "ED 9F BF", "EE 80 80", "EF BF BF", "F0 90 80 80", "F0 BF BF BF", "F1 80 80 80", "F3 BF BF BF",
                "F4 80 80 80", "F4 8F BF BF")) {
            byte[] octets = octets(hex);
            assertTrue(Utf8.isValid(octets), hex);
            assertEquals(new String(octets, StandardCharsets.UTF_8), Utf8.decode(octets), hex);
        }
    }

    @Test
    void aRangeIsJudgedAloneAndItsIndexIsIntoTheArray() {
        byte[] octets = octets("FF 41 E2 82 AC 42 FF");
        assertEquals("A€B", Utf8.decode(octets, 1, 6));
        assertTrue(Utf8.isValid(octets, 1, 6));
        assertTrue(Utf8.isValid(octets, 3, 3));
        Utf8SyntaxException cut = assertThrows(Utf8SyntaxException.class, () -> Utf8.decode(octets, 1, 4));
        assertEquals(Reason.TRUNCATED, cut.reason());
        assertEquals(2, cut.index());
        Utf8SyntaxException continuation = assertThrows(Utf8SyntaxException.class, () -> Utf8.decode(octets, 3, 6));
        assertEquals(Reason.INVALID_START, continuation.reason());
        assertEquals(3, continuation.index());
        assertThrows(IndexOutOfBoundsException.class, () -> Utf8.decode(octets, 2, 8));
        assertThrows(IndexOutOfBoundsException.class, () -> Utf8.isValid(octets, 3, 2));
        assertThrows(NullPointerException.class, () -> Utf8.decode((byte[]) null, 0, 0));
    }

    @Test
    void aBufferIsReadByAbsoluteIndexWithItsPositionAndLimitUntouched() {
        byte[] octets = octets("FF 41 E2 82 AC 42 FF");
        for (ByteBuffer buffer : buffers(octets)) {
            buffer.position(1).limit(6);
            assertEquals("A€B", Utf8.decode(buffer));
            assertTrue(Utf8.isValid(buffer));
            assertEquals("€", Utf8.decode(buffer, 2, 5));
            Utf8SyntaxException e = assertThrows(Utf8SyntaxException.class, () -> Utf8.decode(buffer, 0, 2));
            assertEquals(Reason.INVALID_START, e.reason());
            assertEquals(0, e.index());
            e = assertThrows(Utf8SyntaxException.class, () -> Utf8.decode(buffer, 1, 4));
            assertEquals(Reason.TRUNCATED, e.reason());
            assertEquals(2, e.index());
            assertThrows(IndexOutOfBoundsException.class, () -> Utf8.decode(buffer, 1, 7));
            assertEquals(1, buffer.position());
            assertEquals(6, buffer.limit());
        }
    }

    @Test
    void aSlicedBuffersIndexIsItsOwnNotTheArrays() {
        ByteBuffer slice = ByteBuffer.wrap(octets("41 41 41 42 FF")).position(2).slice();
        Utf8SyntaxException e = assertThrows(Utf8SyntaxException.class, () -> Utf8.decode(slice));
        assertEquals(2, e.index());
        assertEquals("AB", Utf8.decode(slice, 0, 2));
    }

    /** Heap, read-only heap (which has no accessible array) and direct, each holding {@code octets} from index 0. */
    @Test
    void aLengthCountsALoneSurrogateAndACutPairAsUFFFDsThreeOctets() {
        String text = "aé€" + PAIR + "\uD800";
        for (CharSequence each : forms(text)) {
            assertEquals(1 + 2 + 3 + 4 + 3, Utf8.length(each));
            assertEquals(3, Utf8.length(each, 3, 4));
            assertEquals(3, Utf8.length(each, 4, 5));
            assertEquals(0, Utf8.length(each, 2, 2));
        }
    }

    @Test
    void aLoneSurrogatesThreeOctetsAreNotWhatTheJdkWrites() {
        assertEquals(1, "\uD800".getBytes(StandardCharsets.UTF_8).length);
        assertEquals(3, Utf8.length("\uD800"));
    }

    @Test
    void theBoundsReadNoCharacterWhereTheLengthInUnitsSettlesThem() {
        CharSequence unreadable = new CodePointsTest.Unreadable(10);
        assertTrue(Utf8.isLongerThan(unreadable, 9));
        assertFalse(Utf8.isLongerThan(unreadable, 30));
        assertTrue(Utf8.isShorterThan(unreadable, 31));
        assertFalse(Utf8.isShorterThan(unreadable, 10));
    }

    @Test
    void aLimitPastEitherEndAnswersWithoutOverflow() {
        for (CharSequence each : forms("a" + PAIR)) {
            assertTrue(Utf8.isLongerThan(each, Long.MIN_VALUE));
            assertFalse(Utf8.isLongerThan(each, Long.MAX_VALUE));
            assertFalse(Utf8.isShorterThan(each, Long.MIN_VALUE));
            assertTrue(Utf8.isShorterThan(each, Long.MAX_VALUE));
        }
    }

    @Test
    void aRangeOutsideTheTextIsRefusedAtEntry() {
        assertThrows(IndexOutOfBoundsException.class, () -> Utf8.length("abc", 2, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> Utf8.isLongerThan("abc", -1, 2, 0));
    }

    /** The JDK writes U+FFFD for what it cannot decode, so a U+FFFD the octets encode is told apart from one. */
    @ParameterizedTest
    @CsvSource({
            "EF BF BD, , 0", "41 EF BF BD 42, , 0", "EF BF BD 41 C2, TRUNCATED, 4",
            "EF BF BD ED A0 80, INVALID_CONTINUATION, 3", "80 EF BF BD, INVALID_START, 0"
    })
    void aReplacementCharacterTheOctetsEncodeIsDecodedAndOneAfterItIsNotTheRefusal(String hex, Reason reason,
            int index) {
        byte[] octets = octets(hex);
        if (reason == null) {
            String text = new String(octets, StandardCharsets.UTF_8);
            assertEquals(text, Utf8.decode(octets));
            assertEquals(text, Utf8.decode(concat(octets("C2"), octets, octets("80")), 1, octets.length + 1));
            buffers(octets).forEach(buffer -> assertEquals(text, Utf8.decode(buffer)));
            return;
        }
        for (Function<byte[], Utf8SyntaxException> decoder : decoders()) {
            Utf8SyntaxException e = decoder.apply(octets);
            assertEquals(reason, e.reason(), hex);
            assertEquals(index, e.index(), hex);
        }
    }

    static List<ByteBuffer> buffers(byte[] octets) {
        ByteBuffer direct = ByteBuffer.allocateDirect(octets.length).put(octets).clear();
        return List.of(ByteBuffer.wrap(octets.clone()), ByteBuffer.wrap(octets.clone()).asReadOnlyBuffer(), direct);
    }

    private static List<Function<byte[], Utf8SyntaxException>> decoders() {
        return List.of(
                o -> assertThrows(Utf8SyntaxException.class, () -> Utf8.decode(o)),
                o -> assertThrows(Utf8SyntaxException.class, () -> Utf8.decode(o, 0, o.length)),
                o -> assertThrows(Utf8SyntaxException.class, () -> Utf8.check(o)),
                o -> buffers(o).stream()
                        .flatMap(b -> Stream.of(assertThrows(Utf8SyntaxException.class, () -> Utf8.decode(b)),
                                assertThrows(Utf8SyntaxException.class, () -> Utf8.check(b))))
                        .reduce((a, b) -> {
                            assertEquals(a.reason(), b.reason());
                            assertEquals(a.index(), b.index());
                            assertEquals(a.length(), b.length());
                            return b;
                        }).orElseThrow());
    }

    static byte[] octets(String hex) {
        String[] parts = hex.trim().split(" +");
        byte[] octets = new byte[parts.length];
        for (int i = 0; i < parts.length; i++) {
            octets[i] = (byte) Integer.parseInt(parts[i], 16);
        }
        return octets;
    }

    private static byte[] concat(byte[]... parts) {
        int length = 0;
        for (byte[] part : parts) {
            length += part.length;
        }
        byte[] all = new byte[length];
        int at = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, all, at, part.length);
            at += part.length;
        }
        return all;
    }

    @Test
    void aCodePointIndexIsTheOctetItBeginsAt() {
        String text = "aé€" + PAIR + "z";
        byte[] octets = text.getBytes(StandardCharsets.UTF_8);
        for (int k = 0, units = 0; k <= text.codePointCount(0, text.length()); k++) {
            int expected = text.substring(0, units).getBytes(StandardCharsets.UTF_8).length;
            assertEquals(expected, Utf8.index(octets, k), "code point " + k);
            units += units < text.length() ? Character.charCount(text.codePointAt(units)) : 0;
        }
        assertThrows(IndexOutOfBoundsException.class, () -> Utf8.index(octets, -1));
        assertThrows(IndexOutOfBoundsException.class, () -> Utf8.index(octets, 6));
        assertThrows(IndexOutOfBoundsException.class, () -> Utf8.index(octets, Integer.MAX_VALUE));
        assertEquals(0, Utf8.index(new byte[0], 0));
    }

    @Test
    void anOctetIndexCountsEachMaximalSubpartOne() {
        // A, a cut three-octet sequence (one subpart), U+1F600, a lone continuation, B, and the end.
        byte[] octets = octets("41 E2 82 F0 9F 98 80 80 42");
        int[] begins = {0, 1, 3, 7, 8, 9};
        for (int k = 0; k < begins.length; k++) {
            assertEquals(begins[k], Utf8.index(octets, k), "code point " + k);
        }
        assertThrows(IndexOutOfBoundsException.class, () -> Utf8.index(octets, 6));
        // ED A0 80 is three subparts, so three code points.
        assertEquals(2, Utf8.index(octets("ED A0 80"), 2));
        // The range cuts U+1F600: its first three octets are one subpart, and the index is into the array.
        assertEquals(6, Utf8.index(octets, 3, 6, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> Utf8.index(octets, 3, 6, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> Utf8.index(octets, 3, 10, 0));
        for (ByteBuffer buffer : buffers(octets)) {
            buffer.position(1).limit(8);
            assertEquals(1, Utf8.index(buffer, 0));
            assertEquals(3, Utf8.index(buffer, 1));
            assertEquals(7, Utf8.index(buffer, 2));
            assertEquals(8, Utf8.index(buffer, 3));
            assertThrows(IndexOutOfBoundsException.class, () -> Utf8.index(buffer, 4));
            assertEquals(6, Utf8.index(buffer, 3, 6, 1));
            assertEquals(1, buffer.position());
            assertEquals(8, buffer.limit());
        }
        assertThrows(NullPointerException.class, () -> Utf8.index((byte[]) null, 0));
    }

    @Test
    void aSlicedBuffersIndexIsItsOwn() {
        ByteBuffer sliced = ByteBuffer.allocate(8).position(3).slice().put(octets("41 E2 82 AC 42")).flip();
        assertEquals(4, Utf8.index(sliced, 2));
        assertEquals(1, CodePoints.index(sliced, 1));
        assertEquals(1, CodePoints.index(sliced, 3));
    }
}
