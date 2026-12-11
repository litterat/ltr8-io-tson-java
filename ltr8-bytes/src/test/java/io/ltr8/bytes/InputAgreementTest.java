package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Every form agrees with {@link BytesParser#parse(CharSequence)} on every verdict, over a {@code String}, a
 * {@code StringBuilder}, a {@link CharBuffer} and the text's octets in a {@code byte[]}, whole and as a range of a
 * larger buffer, with no option set and with options: the octets, or the refusal's type, reason, index, constraint,
 * count and message. {@link Reason#DECODER} is given exactly where {@link JdkBase64} decodes that kind of text, and
 * a {@code CharBuffer}, which is always scanned, gives the reason and index of every other.
 */
class InputAgreementTest {

    private static final String POOL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/-_="
            + " \t\r\n.$\u0000\u007f\u0080éÿĀ中😀";

    /** A refusal of the caller's that records what it is handed and answers -1, as a caller reading no exception. */
    private static final class Recording implements BytesRefusal {

        String call;

        @Override
        public int syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index) {
            call = "syntax " + encoding + " " + reason + " " + index + " " + text.subSequence(from, to);
            return -1;
        }

        @Override
        public int constraint(CharSequence text, int from, int to, Constraint constraint, int count, long limit) {
            call = "constraint " + constraint + " " + count + " " + limit + " " + text.subSequence(from, to);
            return -1;
        }
    }

    private record Outcome(String octets, Class<?> type, Reason reason, int index, Constraint constraint, int count,
            String message) {

        Outcome shifted(int by) {
            return reason == null || index < 0 ? this : new Outcome(octets, type, reason, index + by, constraint,
                    count, message.replace("index " + index, "index " + (index + by)));
        }

        /** The outcome with no message, for text whose octets quote it otherwise. */
        Outcome unworded() {
            return new Outcome(octets, type, reason, index, constraint, count, null);
        }
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void everyFormOverEveryKindOfInputAgrees(BytesEncoding encoding) {
        Random random = new Random(1306 + encoding.ordinal());
        List<BytesParser> parsers = List.of(ConfigurableParserTest.readyMade(encoding),
                encoding.parser().minLength(2).maxLength(40).build(), encoding.parser().length(16).build());
        for (String text : texts(encoding, random)) {
            for (BytesParser parser : parsers) {
                assertAgree(parser, text);
            }
        }
    }

    private static void assertAgree(BytesParser parser, String text) {
        BytesEncoding encoding = parser.encoding();
        Outcome scanned = outcome(() -> parser.parse(CharBuffer.wrap(text)));
        assertTrue(scanned.reason != Reason.DECODER, text);
        boolean base64 = encoding == BytesEncoding.BASE64 || encoding == BytesEncoding.BASE64URL;
        boolean decodedAsText = base64 && text.length() >= JdkBase64.SHORTEST;
        boolean decodedAsOctets = base64 && text.length() >= JdkBase64.SHORTEST_OCTETS;
        Outcome asString = outcome(() -> parser.parse(text));
        assertEquals(expected(scanned, asString, decodedAsText), asString, text);
        boolean admitted = scanned.type == null;
        int count = encoding.count(text, 0, text.length());
        if (admitted) {
            assertEquals(scanned.octets.length() / 2, count, text);
        } else if ((scanned.reason == Reason.LENGTH || scanned.reason == Reason.PADDING
                && encoding == BytesEncoding.BASE32) && text.codePointCount(0, text.length()) == text.length()) {
            // The count sizes an array, so counts UTF-16 units; a text holding a surrogate pair is refused anyway.
            assertEquals(-1, count, text);
        }
        byte[] octets = octets(text);
        assertEquals(count, encoding.count(octets, 0, octets.length), text);
        // A length of octets counts octets, so octets standing for a text holding a surrogate pair are judged as the
        // text they spell, one character for each octet.
        String spelled = new String(octets, StandardCharsets.ISO_8859_1);
        Outcome scannedOctets = text.codePointCount(0, text.length()) == text.length() ? scanned
                : outcome(() -> parser.parse(CharBuffer.wrap(spelled)));
        boolean worded = text.chars().allMatch(c -> c <= 0xFF);

        for (int offset : new int[] {0, 3}) {
            String before = "x=".repeat(offset == 0 ? 0 : 1) + "é";
            String buffer = before + text + "==A";
            int from = before.length();
            int to = from + text.length();
            byte[] bufferOctets = octets(buffer);
            List<CharSequence> sequences = List.of(text, new StringBuilder(text), CharBuffer.wrap(text), buffer,
                    new StringBuilder(buffer), CharBuffer.wrap(buffer));
            for (CharSequence sequence : sequences) {
                int at = sequence.length() == text.length() ? 0 : from;
                int end = at + text.length();
                boolean decoded = decodedAsText && !(sequence instanceof CharBuffer);
                Outcome expected = expected(scanned, asString, decoded).shifted(at);
                assertEquals(expected, outcome(() -> parser.parse(sequence, at, end)), text);
                assertEquals(expected, into(parser, offset, count,
                        destination -> parser.parse(sequence, at, end, destination, offset, BytesRefusal.throwing())),
                        text);
                assertEquals(admitted, parser.isValid(sequence, at, end), text);
                assertEquals(scanned.octets, parser.tryParse(sequence, at, end).map(HexFormat.of()::formatHex)
                        .orElse(null), text);
                assertRecorded(parser, expected, sequence, at, end, offset, count);
            }
            for (byte[] array : List.of(octets, bufferOctets)) {
                int at = array.length == text.length() ? 0 : from;
                int end = at + text.length();
                Outcome expected = jdkIndexed(expected(scannedOctets, asString, decodedAsOctets).shifted(at), at);
                Outcome parsed = outcome(() -> parser.parse(array, at, end));
                assertEquals(worded ? expected : expected.unworded(), worded ? parsed : parsed.unworded(), text);
                Outcome written = into(parser, offset, count,
                        destination -> parser.parse(array, at, end, destination, offset, BytesRefusal.throwing()));
                assertEquals(worded ? expected : expected.unworded(), worded ? written : written.unworded(), text);
                assertEquals(admitted, parser.isValid(array, at, end), text);
                assertEquals(scanned.octets, parser.tryParse(array, at, end).map(HexFormat.of()::formatHex)
                        .orElse(null), text);
                Recording recording = new Recording();
                byte[] destination = new byte[Math.max(count, 0) + offset];
                int answered = parser.parse(array, at, end, destination, offset, recording);
                assertEquals(admitted ? offset + count : -1, answered, text);
                if (!admitted && worded) {
                    assertEquals(call(expected, array, at, end, parser), recording.call, text);
                }
            }
        }
        if (parser.length().isEmpty() && parser.minLength().isEmpty()) {
            BytesEncoding facade = parser.encoding();
            assertEquals(asString, outcome(() -> facade.parse(text)), text);
            assertEquals(admitted, facade.isValid(octets, 0, octets.length), text);
            assertEquals(asString, into(parser, 0, count, destination -> facade.parse(text, 0, text.length(),
                    destination, 0, BytesRefusal.throwing())), text);
        }
    }

    /** A caller's refusal is handed what the exception carries, and its answer is the parse's. */
    private static void assertRecorded(BytesParser parser, Outcome expected, CharSequence sequence, int at, int end,
            int offset, int count) {
        Recording recording = new Recording();
        byte[] destination = new byte[Math.max(count, 0) + offset];
        int answered = parser.parse(sequence, at, end, destination, offset, recording);
        if (expected.type == null) {
            assertEquals(offset + count, answered);
            assertEquals(expected.octets, HexFormat.of().formatHex(destination, offset, destination.length));
            assertEquals(null, recording.call);
            return;
        }
        assertEquals(-1, answered);
        assertEquals(call(expected, sequence, at, end, parser), recording.call);
    }

    private static String call(Outcome expected, Object sequence, int at, int end, BytesParser parser) {
        String text = sequence instanceof byte[] array ? new String(array, at, end - at,
                java.nio.charset.StandardCharsets.ISO_8859_1) : ((CharSequence) sequence).subSequence(at, end)
                        .toString();
        if (expected.type == BytesConstraintException.class) {
            long limit = switch (expected.constraint) {
                case MIN_LENGTH -> parser.minLength().orElseThrow();
                case MAX_LENGTH -> parser.maxLength().orElseThrow();
                case LENGTH -> parser.length().orElseThrow();
            };
            return "constraint " + expected.constraint + " " + expected.count + " " + limit + " " + text;
        }
        return "syntax " + parser.encoding() + " " + expected.reason + " " + expected.index + " " + text;
    }

    /**
     * The JDK decodes a range of octets in place, so an index its words name counts from the start of the array, as
     * this library's indexes do, where a range of text is copied first and counted from the range's start.
     */
    private static Outcome jdkIndexed(Outcome outcome, int at) {
        if (outcome.reason != Reason.DECODER || at == 0) {
            return outcome;
        }
        Matcher ending = Pattern.compile("ending byte at (\\d+)$").matcher(outcome.message);
        return !ending.find() ? outcome : new Outcome(null, outcome.type, outcome.reason, -1, null, -1,
                ending.replaceFirst("ending byte at " + (Integer.parseInt(ending.group(1)) + at)));
    }

    /** The scanned outcome, or where the JDK decodes the text and refuses it, the decoder's. */
    private static Outcome expected(Outcome scanned, Outcome decodedString, boolean decoded) {
        if (decoded && scanned.type == BytesSyntaxException.class && decodedString.reason == Reason.DECODER) {
            return decodedString;
        }
        return scanned;
    }

    private interface Write {
        int into(byte[] destination);
    }

    /** The parse into an array with room for the octets from {@code offset}, as the octets it wrote or its refusal. */
    private static Outcome into(BytesParser parser, int offset, int count, Write write) {
        byte[] destination = new byte[Math.max(count, 0) + offset];
        Arrays.fill(destination, (byte) 0x5A);
        Outcome outcome = outcome(() -> {
            int end = write.into(destination);
            assertEquals(destination.length, end);
            for (int i = 0; i < offset; i++) {
                assertEquals(0x5A, destination[i], "written before the offset");
            }
            return Arrays.copyOfRange(destination, offset, end);
        });
        if (outcome.type == BytesConstraintException.class) {
            byte[] untouched = new byte[destination.length];
            Arrays.fill(untouched, (byte) 0x5A);
            assertArrayEquals(untouched, destination, "written before a constraint refused the count");
        }
        return outcome;
    }

    private static Outcome outcome(Supplier<byte[]> parse) {
        try {
            return new Outcome(HexFormat.of().formatHex(parse.get()), null, null, -1, null, -1, null);
        } catch (BytesSyntaxException e) {
            return new Outcome(null, e.getClass(), e.reason(), e.index(), null, -1, e.getMessage());
        } catch (BytesConstraintException e) {
            return new Outcome(null, e.getClass(), null, -1, e.constraint(), e.count(), e.getMessage());
        }
    }

    /** An octet for each character, one beyond U+00FF as {@code ?}, so that every index is the character's. */
    static byte[] octets(String text) {
        byte[] octets = new byte[text.length()];
        for (int i = 0; i < octets.length; i++) {
            char c = text.charAt(i);
            octets[i] = (byte) (c > 0xFF ? '?' : c);
        }
        return octets;
    }

    /** Valid texts of every count to 200 octets, each changed at a place or two, and random texts. */
    private static List<String> texts(BytesEncoding encoding, Random random) {
        String alphabet = EquivalenceTest.alphabetOf(encoding);
        List<String> texts = new ArrayList<>();
        for (int n = 0; n < 600; n++) {
            byte[] octets = new byte[random.nextInt(4) == 0 ? random.nextInt(200) : random.nextInt(48)];
            random.nextBytes(octets);
            String valid = encoding.text(octets);
            texts.add(valid);
            StringBuilder changed = new StringBuilder(valid);
            for (int k = 1 + random.nextInt(2); k > 0 && !changed.isEmpty(); k--) {
                int at = random.nextInt(changed.length());
                String pool = random.nextBoolean() ? POOL : alphabet + "=";
                char c = pool.charAt(random.nextInt(pool.length()));
                switch (random.nextInt(3)) {
                    case 0 -> changed.setCharAt(at, c);
                    case 1 -> changed.insert(at, c);
                    default -> changed.deleteCharAt(at);
                }
            }
            texts.add(changed.toString());
        }
        for (int n = 0; n < 400; n++) {
            int length = encoding.quantum * random.nextInt(50);
            String text = EquivalenceTest.randomText(random, length, random.nextInt(3) == 0 ? POOL : alphabet + "=");
            texts.add(text);
        }
        return texts;
    }
}
