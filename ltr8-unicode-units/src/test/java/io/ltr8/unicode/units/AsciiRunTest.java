package io.ltr8.unicode.units;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.ltr8.unicode.units.Utf8SyntaxException.Reason;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Every scan over octets skips ASCII eight octets at a time. Here a sequence, well-formed or not, follows a run of
 * ASCII of every length up to past two longs, within a range that starts at every offset of a long into the array.
 * The octets after the range are ASCII, which a skip reading a long past it would count, or a continuation octet,
 * which would complete a sequence the range cuts. Each answer is known from how the octets were built.
 */
class AsciiRunTest {

    /** A sequence, how the octets of each of its code points begin, and why it is refused, if it is. */
    private record Item(String hex, int[] starts, int units, Reason reason, int subpart) {

        byte[] octets() {
            return hex.isEmpty() ? new byte[0] : Utf8Test.octets(hex);
        }
    }

    private static final List<Item> ITEMS = List.of(
            new Item("", new int[0], 0, null, 0),
            new Item("C3 A9", new int[] {0}, 1, null, 0),
            new Item("E2 82 AC", new int[] {0}, 1, null, 0),
            new Item("F0 9F 98 80", new int[] {0}, 2, null, 0),
            new Item("80", new int[] {0}, 1, Reason.INVALID_START, 1),
            new Item("C0", new int[] {0}, 1, Reason.INVALID_START, 1),
            new Item("F5", new int[] {0}, 1, Reason.INVALID_START, 1),
            new Item("ED A0 80", new int[] {0, 1, 2}, 3, Reason.INVALID_CONTINUATION, 1),
            // Continued by ASCII where a run follows it, and otherwise cut short by the range's end.
            new Item("E2 82", new int[] {0}, 1, Reason.INVALID_CONTINUATION, 2));

    private static final byte[] FENCES = {'~', (byte) 0x80};

    @Test
    void aSequenceAfterAnAsciiRunOfEveryLengthIsReadAtEveryOffset() {
        for (Item item : ITEMS) {
            for (int before = 0; before <= 17; before++) {
                for (int after = 0; after <= 9; after++) {
                    for (int from = 0; from < Long.BYTES; from++) {
                        for (byte fence : FENCES) {
                            check(item, before, after, from, fence);
                        }
                    }
                }
            }
        }
    }

    private static void check(Item item, int before, int after, int from, byte fence) {
        byte[] sequence = item.octets();
        int to = from + before + sequence.length + after;
        byte[] octets = new byte[to + Long.BYTES];
        Arrays.fill(octets, fence);
        for (int i = 0; i < before; i++) {
            octets[from + i] = (byte) ('a' + i % 26);
        }
        System.arraycopy(sequence, 0, octets, from + before, sequence.length);
        for (int i = 0; i < after; i++) {
            octets[from + before + sequence.length + i] = (byte) ('A' + i % 26);
        }
        String at = item.hex() + " after " + before + ", " + after + " after it, from " + from + ", fenced by " + fence;

        List<Integer> starts = new ArrayList<>();
        for (int i = 0; i < before; i++) {
            starts.add(from + i);
        }
        for (int start : item.starts()) {
            starts.add(from + before + start);
        }
        for (int i = 0; i < after; i++) {
            starts.add(from + before + sequence.length + i);
        }
        int codePoints = starts.size();
        Reason reason = item.reason() == Reason.INVALID_CONTINUATION && item.subpart() == 2 && after == 0
                ? Reason.TRUNCATED : item.reason();
        String refusal = reason == null ? "UTF-8" : reason + " at " + (from + before) + " of " + item.subpart();
        String text = reason == null ? new String(octets, from, to - from, StandardCharsets.UTF_8) : null;

        assertEquals(refusal, Utf8.read(octets, from, to, (o, f, t) -> "UTF-8",
                (o, f, t, why, index, length) -> why + " at " + index + " of " + length), at);
        assertEquals(reason == null, Utf8.isValid(octets, from, to), at);
        if (text != null) {
            assertEquals(text, Utf8.decode(octets, from, to), at);
        }
        assertEquals(codePoints, CodePoints.length(octets, from, to), at);
        assertEquals(before + item.units() + after, Utf16.length(octets, from, to), at);
        for (long limit = codePoints - 2; limit <= codePoints + 2; limit++) {
            assertEquals(codePoints > limit, CodePoints.isLongerThan(octets, from, to, limit), at + ", " + limit);
            assertEquals(codePoints < limit, CodePoints.isShorterThan(octets, from, to, limit), at + ", " + limit);
        }
        for (int k = 0; k <= codePoints; k++) {
            assertEquals(k < codePoints ? starts.get(k) : to, Utf8.index(octets, from, to, k), at + ", " + k);
        }
        for (int index = from; index <= to; index++) {
            assertEquals(codePointIndex(starts, index, to), CodePoints.index(octets, from, to, index),
                    at + ", " + index);
        }

        for (ByteBuffer buffer : buffers(octets)) {
            String in = at + ", " + (buffer.isDirect() ? "direct" : buffer.hasArray() ? "heap" : "read-only");
            assertEquals(refusal, Utf8.read(buffer, from, to, (o, f, t) -> "UTF-8",
                    (o, f, t, why, index, length) -> why + " at " + index + " of " + length), in);
            assertEquals(reason == null, Utf8.isValid(buffer, from, to), in);
            if (text != null) {
                assertEquals(text, Utf8.decode(buffer, from, to), in);
            }
            assertEquals(codePoints, CodePoints.length(buffer, from, to), in);
            assertEquals(before + item.units() + after, Utf16.length(buffer, from, to), in);
            for (long limit = codePoints - 2; limit <= codePoints + 2; limit++) {
                assertEquals(codePoints > limit, CodePoints.isLongerThan(buffer, from, to, limit), in);
                assertEquals(codePoints < limit, CodePoints.isShorterThan(buffer, from, to, limit), in);
            }
            for (int k = 0; k <= codePoints; k++) {
                assertEquals(k < codePoints ? starts.get(k) : to, Utf8.index(buffer, from, to, k), in + ", " + k);
            }
            for (int index = from; index <= to; index++) {
                assertEquals(codePointIndex(starts, index, to), CodePoints.index(buffer, from, to, index),
                        in + ", " + index);
            }
        }
    }

    /** The index of the code point an octet index falls in, or of the one after the last at the range's end. */
    private static int codePointIndex(List<Integer> starts, int index, int to) {
        if (index == to) {
            return starts.size();
        }
        int count = 0;
        while (count < starts.size() && starts.get(count) <= index) {
            count++;
        }
        return count - 1;
    }

    /** A heap buffer with an array offset, a read-only one, which has no array, and a direct one. */
    private static List<ByteBuffer> buffers(byte[] octets) {
        ByteBuffer heap = ByteBuffer.allocate(octets.length + 3).position(3).slice().put(octets).clear();
        ByteBuffer direct = ByteBuffer.allocateDirect(octets.length).put(octets).clear();
        return List.of(heap, ByteBuffer.wrap(octets.clone()).asReadOnlyBuffer(), direct);
    }
}
