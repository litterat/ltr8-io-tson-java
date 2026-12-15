package io.ltr8.unicode.units;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

/** Each judgement held to the JDK's decoders, over random and adversarial input. */
class AgreementTest {

    /** Lead octets at each boundary of the well-formed table, the second octets that decide them, and the rest. */
    private static final int[] ADVERSARIAL = {0x00, 0x41, 0x7F, 0x80, 0x8F, 0x90, 0x9F, 0xA0, 0xBF, 0xC0, 0xC1, 0xC2,
            0xDF, 0xE0, 0xE1, 0xEC, 0xED, 0xEE, 0xEF, 0xF0, 0xF1, 0xF3, 0xF4, 0xF5, 0xF7, 0xF8, 0xFF};

    /** ASCII, two and three octets, both halves of a pair, and the surrogates beside them. */
    private static final char[] UNITS = {'a', 'z', '\u007F', '\u0080', 'é', '߿', 'ࠀ', '€',
            '�', '￿', '\uD800', '\uD83D', '\uDBFF', '\uDC00', '\uDE00', '\uDFFF'};

    private final SplittableRandom random = new SplittableRandom(0x1F600);

    @Test
    void utf8AgreesWithTheJdksReportingDecoder() {
        for (int n = 0; n < 200_000; n++) {
            byte[] octets = octets();
            String jdk = reported(octets);
            assertEquals(jdk != null, Utf8.isValid(octets), () -> Arrays.toString(octets));
            if (jdk != null) {
                assertEquals(jdk, Utf8.decode(octets));
                assertEquals(jdk, Utf8.decode(ByteBuffer.wrap(octets).asReadOnlyBuffer()));
            } else {
                Utf8SyntaxException e = assertThrows(Utf8SyntaxException.class, () -> Utf8.decode(octets));
                // Everything before the sequence refused is well-formed, the sequence at it is not, and the JDK's
                // reporting decoder stops at it, naming its maximal subpart's length.
                assertEquals(true, reported(Arrays.copyOf(octets, e.index())) != null);
                assertEquals(0, wellFormedLength(octets, e.index(), octets.length));
                ByteBuffer in = ByteBuffer.wrap(bySection39(octets));
                CoderResult result = reporting().decode(in, CharBuffer.allocate(octets.length), true);
                assertEquals(true, result.isMalformed(), () -> Arrays.toString(octets));
                assertEquals(e.index(), in.position(), () -> Arrays.toString(octets));
                assertEquals(result.length(), e.length(), () -> Arrays.toString(octets));
            }
        }
    }

    @Test
    void lengthsOverUtf8AgreeWithTheJdksSubstitutingDecoders() throws CharacterCodingException {
        for (int n = 0; n < 100_000; n++) {
            byte[] octets = octets();
            int from = random.nextInt(octets.length + 1);
            int to = from + random.nextInt(octets.length - from + 1);
            byte[] oracle = bySection39(octets);
            String jdk = new String(oracle, from, to - from, StandardCharsets.UTF_8);
            String replaced = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPLACE)
                    .onUnmappableCharacter(CodingErrorAction.REPLACE)
                    .decode(ByteBuffer.wrap(oracle, from, to - from)).toString();
            assertEquals(jdk, replaced);
            int codePoints = jdk.codePointCount(0, jdk.length());
            assertEquals(codePoints, CodePoints.length(octets, from, to), () -> Arrays.toString(octets));
            assertEquals(jdk.length(), Utf16.length(octets, from, to), () -> Arrays.toString(octets));
            ByteBuffer direct = ByteBuffer.allocateDirect(octets.length).put(octets).flip();
            assertEquals(codePoints, CodePoints.length(direct, from, to));
            assertEquals(jdk.length(), Utf16.length(direct, from, to));
        }
    }

    @Test
    void theBoundsAgreeWithTheLengthsAtEveryLimitAroundThem() {
        for (int n = 0; n < 20_000; n++) {
            char[] units = new char[random.nextInt(24)];
            for (int i = 0; i < units.length; i++) {
                units[i] = UNITS[random.nextInt(UNITS.length)];
            }
            String text = new String(units);
            int from = random.nextInt(units.length + 1);
            int to = from + random.nextInt(units.length - from + 1);
            String range = text.substring(from, to);
            long bytes = range.codePoints().map(c -> Character.isSurrogate((char) c) && c <= 0xFFFF ? 0xFFFD : c)
                    .mapToObj(Character::toString).reduce("", String::concat).getBytes(StandardCharsets.UTF_8).length;
            long codePoints = range.codePointCount(0, range.length());
            for (CharSequence each : CodePointsTest.forms(text)) {
                assertEquals(bytes, Utf8.length(each, from, to), range);
                assertEquals(codePoints, CodePoints.length(each, from, to), range);
                for (long limit = -2; limit <= bytes + 2; limit++) {
                    assertEquals(bytes > limit, Utf8.isLongerThan(each, from, to, limit), range + " " + limit);
                    assertEquals(bytes < limit, Utf8.isShorterThan(each, from, to, limit), range + " " + limit);
                }
                for (long limit = -2; limit <= codePoints + 2; limit++) {
                    assertEquals(codePoints > limit, CodePoints.isLongerThan(each, from, to, limit), range);
                    assertEquals(codePoints < limit, CodePoints.isShorterThan(each, from, to, limit), range);
                }
            }
        }
    }

    @Test
    void theCodePointBoundsOverUtf8AgreeWithTheLengthAtEveryLimitAroundIt() {
        for (int n = 0; n < 50_000; n++) {
            byte[] octets = octets();
            int from = random.nextInt(octets.length + 1);
            int to = from + random.nextInt(octets.length - from + 1);
            long codePoints = CodePoints.length(octets, from, to);
            ByteBuffer heap = ByteBuffer.allocate(octets.length + 3).position(3).slice().put(octets).flip();
            ByteBuffer direct = ByteBuffer.allocateDirect(octets.length).put(octets).flip();
            for (long limit = -2; limit <= codePoints + 2; limit++) {
                String at = Arrays.toString(octets) + " [" + from + ", " + to + ") " + limit;
                assertEquals(codePoints > limit, CodePoints.isLongerThan(octets, from, to, limit), at);
                assertEquals(codePoints < limit, CodePoints.isShorterThan(octets, from, to, limit), at);
                for (ByteBuffer buffer : new ByteBuffer[] {heap, direct, heap.asReadOnlyBuffer()}) {
                    assertEquals(codePoints > limit, CodePoints.isLongerThan(buffer, from, to, limit), at);
                    assertEquals(codePoints < limit, CodePoints.isShorterThan(buffer, from, to, limit), at);
                }
            }
        }
    }

    @Test
    void aQuotationOfOctetsIsTheQuotationOfWhatTheyDecodeTo() {
        for (int n = 0; n < 50_000; n++) {
            byte[] octets = octets();
            int from = random.nextInt(octets.length + 1);
            int to = from + random.nextInt(octets.length - from + 1);
            String decoded = new String(bySection39(octets), from, to - from, StandardCharsets.UTF_8);
            assertEquals(Quote.of(decoded), Quote.of(octets, from, to), () -> Arrays.toString(octets));
            ByteBuffer direct = ByteBuffer.allocateDirect(octets.length).put(octets).flip();
            assertEquals(Quote.of(decoded), Quote.of(direct, from, to), () -> Arrays.toString(octets));
        }
    }

    /** Random octets, adversarial octets, or the UTF-8 of random code points with an octet changed. */
    private byte[] octets() {
        byte[] octets = new byte[random.nextInt(12)];
        switch (random.nextInt(3)) {
            case 0 -> random.nextBytes(octets);
            case 1 -> {
                for (int i = 0; i < octets.length; i++) {
                    octets[i] = (byte) (random.nextBoolean() ? ADVERSARIAL[random.nextInt(ADVERSARIAL.length)]
                            : 0x80 + random.nextInt(0x40));
                }
            }
            default -> {
                StringBuilder text = new StringBuilder();
                for (int i = random.nextInt(5); i > 0; i--) {
                    int c = random.nextInt(0x110000);
                    text.appendCodePoint(Character.isSurrogate((char) c) && c <= 0xFFFF ? 'x' : c);
                }
                octets = text.toString().getBytes(StandardCharsets.UTF_8);
                if (octets.length > 0 && random.nextBoolean()) {
                    octets[random.nextInt(octets.length)] = (byte) ADVERSARIAL[random.nextInt(ADVERSARIAL.length)];
                }
            }
        }
        return octets;
    }

    /** The text the JDK's decoder gives where it reports no malformed input, or null. */
    private static String reported(byte[] octets) {
        try {
            return reporting().decode(ByteBuffer.wrap(octets)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    /**
     * {@code octets} with 0xFF for each 0xED before 0xA0 to 0xBF, a surrogate's encoding. The JDK substitutes one
     * U+FFFD for the whole of it, where Unicode §3.9 makes 0xED a maximal subpart of one octet, as it makes 0xFF, and
     * each octet after it another; everywhere else the JDK substitutes by §3.9.
     */
    private static byte[] bySection39(byte[] octets) {
        byte[] oracle = octets.clone();
        for (int i = 0; i + 1 < oracle.length; i++) {
            if ((oracle[i] & 0xFF) == 0xED && (oracle[i + 1] & 0xFF) >= 0xA0 && (oracle[i + 1] & 0xFF) <= 0xBF) {
                oracle[i] = (byte) 0xFF;
            }
        }
        return oracle;
    }

    private static CharsetDecoder reporting() {
        return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
    }

    /** The length of the one prefix at {@code i} the JDK decodes to a single code point, or 0 where none does. */
    private static int wellFormedLength(byte[] octets, int i, int to) {
        for (int k = 1; k <= 4 && i + k <= to; k++) {
            String decoded = reported(Arrays.copyOfRange(octets, i, i + k));
            if (decoded != null && decoded.codePointCount(0, decoded.length()) == 1) {
                return k;
            }
        }
        return 0;
    }
}
