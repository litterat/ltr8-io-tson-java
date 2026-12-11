package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * The parse into the caller's array with the caller's refusal: what each method of the refusal is handed and when,
 * that its answer is the parse's, and that a short array is refused before anything is written. That every verdict
 * agrees with {@code parse} is {@link InputAgreementTest}'s.
 */
class CallerRefusalTest {

    private static final BytesParser FOUR = BytesEncoding.BASE16.parser().maxLength(4).build();

    /** One lambda serves a parser with no option set; a constraint, unanswered, is the library's exception. */
    @Test
    void aSyntaxLambdaLeavesTheConstraintToTheLibrary() {
        BytesRefusal lambda = (text, from, to, encoding, reason, index) -> -100 - reason.ordinal();
        byte[] destination = new byte[8];
        assertEquals(-100 - Reason.CHARACTER.ordinal(), FOUR.parse("zz", 0, 2, destination, 0, lambda));
        assertEquals(-100 - Reason.LENGTH.ordinal(), FOUR.parse("abc", 0, 3, destination, 0, lambda));
        assertEquals(3, FOUR.parse("ab", 0, 2, destination, 2, lambda));
        BytesConstraintException refused = assertThrows(BytesConstraintException.class,
                () -> FOUR.parse("aabbccddee", 0, 10, destination, 0, lambda));
        BytesConstraintException thrown = assertThrows(BytesConstraintException.class,
                () -> FOUR.parse("aabbccddee"));
        assertEquals(thrown.getMessage(), refused.getMessage());
        assertEquals(thrown.constraint(), refused.constraint());
        assertEquals(thrown.count(), refused.count());
    }

    /** The JDK's refusal reaches the caller as {@code DECODER} at -1, unless it asks for the JDK's exception. */
    @Test
    void theDecodersRefusalIsDecoderAtNoIndexOrTheJdksException() {
        String text = "A".repeat(40) + "A$AA";
        byte[] octets = text.getBytes(StandardCharsets.US_ASCII);
        BytesRefusal lambda = (sequence, from, to, encoding, reason, index) -> reason == Reason.DECODER ? index : 0;
        byte[] destination = new byte[33];
        assertEquals(-1, BytesEncoding.BASE64.parse(text, 0, text.length(), destination, 0, lambda));
        BytesRefusal cause = new BytesRefusal() {
            @Override
            public int syntax(CharSequence sequence, int from, int to, BytesEncoding encoding, Reason reason,
                    int index) {
                throw new AssertionError(reason);
            }

            @Override
            public int decoder(CharSequence sequence, int from, int to, BytesEncoding encoding,
                    IllegalArgumentException refused) {
                assertEquals("Illegal base64 character 24", refused.getMessage());
                return -7;
            }
        };
        assertEquals(-7, BytesEncoding.BASE64.parse(text, 0, text.length(), destination, 0, cause));
        String longer = "A".repeat(JdkBase64.SHORTEST_OCTETS) + "A$AA";
        byte[] longOctets = longer.getBytes(StandardCharsets.US_ASCII);
        assertEquals(-7, BytesEncoding.BASE64.parse(longOctets, 0, longOctets.length, new byte[99], 0, cause));
        assertEquals(0, BytesEncoding.BASE64.parse(octets, 0, octets.length, destination, 0, lambda),
                "octets this short are scanned, and refused for the character");
    }

    @Test
    void aRefusalsAnswerIsTheResultAndIsNotJudged() {
        BytesRefusal answering = new BytesRefusal() {
            @Override
            public int syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index) {
                return 42;
            }

            @Override
            public int constraint(CharSequence text, int from, int to, Constraint constraint, int count, long limit) {
                return 43;
            }
        };
        assertEquals(42, FOUR.parse("zz", 0, 2, new byte[1], 0, answering));
        assertEquals(43, FOUR.parse("aabbccddee", 0, 10, new byte[0], 0, answering));
        assertEquals(42, FOUR.parse("zz".getBytes(StandardCharsets.US_ASCII), 0, 2, new byte[1], 0, answering));
    }

    /** A constraint refusal is handed the count and the option, and nothing has been written for it. */
    @Test
    void aConstraintRefusalIsHandedTheCountAndTheLimitBeforeAnythingIsWritten() {
        BytesParser parser = BytesEncoding.BASE64.parser().minLength(4).build();
        byte[] destination = {9, 9, 9, 9};
        int[] handed = new int[3];
        BytesRefusal recording = new BytesRefusal() {
            @Override
            public int syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index) {
                throw new AssertionError(reason);
            }

            @Override
            public int constraint(CharSequence text, int from, int to, Constraint constraint, int count, long limit) {
                handed[0] = constraint.ordinal();
                handed[1] = count;
                handed[2] = (int) limit;
                assertEquals("TWFu", text.subSequence(from, to).toString());
                return BytesEncoding.BASE64.parse(text, from, to, destination, 0, BytesRefusal.throwing());
            }
        };
        assertEquals(3, parser.parse("<TWFu>", 1, 5, destination, 0, recording));
        assertArrayEquals(new int[] {Constraint.MIN_LENGTH.ordinal(), 3, 4}, handed);
        assertArrayEquals(new byte[] {'M', 'a', 'n', 9}, destination, "the refusal accepted, reading them itself");
    }

    /** Over octets, a refusal is handed a view whose every character is the octet at the same index. */
    @Test
    void aRefusalOverOctetsIsHandedTheOctetsAsText() {
        byte[] text = "<TWé=>".getBytes(StandardCharsets.ISO_8859_1);
        StringBuilder handed = new StringBuilder();
        BytesRefusal recording = (sequence, from, to, encoding, reason, index) -> {
            handed.append(sequence.length()).append(' ').append(sequence.subSequence(from, to)).append(' ')
                    .append(reason).append(' ').append(index).append(' ').append(sequence.charAt(index));
            return -1;
        };
        assertEquals(-1, BytesEncoding.BASE64.parse(text, 1, 5, new byte[2], 0, recording));
        assertEquals("6 TWé= CHARACTER 3 é", handed.toString());
    }

    /** The length, then the options, then the room in the array; nothing is written when the room is short. */
    @Test
    void aShortArrayIsRefusedBeforeAnythingIsWritten() {
        for (BytesEncoding encoding : BytesEncoding.values()) {
            byte[] octets = new byte[100];
            Arrays.fill(octets, (byte) 7);
            String text = encoding.text(octets);
            byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
            for (int[] room : new int[][] {{99, 0}, {100, 1}, {0, 0}, {100, -1}}) {
                byte[] destination = new byte[room[0]];
                assertThrows(IndexOutOfBoundsException.class, () -> encoding.parse(text, 0, text.length(),
                        destination, room[1], BytesRefusal.throwing()), encoding::toString);
                assertThrows(IndexOutOfBoundsException.class, () -> encoding.parse(ascii, 0, ascii.length,
                        destination, room[1], BytesRefusal.throwing()), encoding::toString);
                assertArrayEquals(new byte[room[0]], destination, encoding::toString);
            }
            byte[] none = new byte[0];
            assertEquals(Reason.LENGTH, assertThrows(BytesSyntaxException.class, () -> encoding.parse(
                    text + "A", 0, text.length() + 1, none, 0, BytesRefusal.throwing())).reason());
            assertThrows(BytesConstraintException.class, () -> encoding.parser().maxLength(99).build().parse(text, 0,
                    text.length(), none, 0, BytesRefusal.throwing()));
        }
    }

    @Test
    void aNullArgumentIsRefusedWhateverTheText() {
        BytesRefusal throwing = BytesRefusal.throwing();
        byte[] destination = new byte[3];
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> BytesParser.BASE64.parse((CharSequence) null, 0, 0, destination, 0, throwing)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> BytesEncoding.BASE64.parse((byte[]) null, 0, 0, destination, 0, throwing)).getMessage());
        assertEquals("destination", assertThrows(NullPointerException.class,
                () -> BytesParser.BASE64.parse("TWFu", 0, 4, null, 0, throwing)).getMessage());
        assertEquals("refusal", assertThrows(NullPointerException.class,
                () -> BytesParser.BASE16.parse("zz", 0, 2, destination, 0, null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> BytesEncoding.BASE16.count((byte[]) null, 0, 0)).getMessage());
        assertThrows(IndexOutOfBoundsException.class,
                () -> BytesParser.BASE64.parse("TWFu", 0, 5, destination, 0, throwing));
        assertThrows(IndexOutOfBoundsException.class, () -> BytesEncoding.BASE64.count(new byte[4], 2, 1));
    }

    @Test
    void theThrowingRefusalIsOneInstance() {
        assertSame(BytesRefusal.throwing(), BytesRefusal.throwing());
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class, () -> BytesRefusal.throwing()
                .syntax("<zz>", 1, 3, BytesEncoding.BASE16, Reason.CHARACTER, 1));
        assertEquals(assertThrows(BytesSyntaxException.class, () -> BytesEncoding.BASE16.parse("<zz>", 1, 3))
                .getMessage(), refused.getMessage());
    }

    @Test
    void theCountIsKnownFromTheLengthAndPadding() {
        assertEquals(3, BytesEncoding.BASE64.count("TWFu", 0, 4));
        assertEquals(1, BytesEncoding.BASE64.count("<TQ==>", 1, 5));
        assertEquals(1, BytesEncoding.BASE64.count("T$==", 0, 4), "a count is not a verdict");
        assertEquals(-1, BytesEncoding.BASE64.count("TWF", 0, 3));
        assertEquals(-1, BytesEncoding.BASE32.count("MZXW6Y==", 0, 8));
        assertEquals(3, BytesEncoding.BASE32.count("MZXW6===".getBytes(StandardCharsets.US_ASCII), 0, 8));
        assertEquals(2, BytesEncoding.BASE16.count("abcd".getBytes(StandardCharsets.US_ASCII), 0, 4));
        assertEquals(0, BytesEncoding.BASE16.count("", 0, 0));
    }
}
