package io.ltr8.datetime;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * The fast reading of a date, a time and a date-time agrees with the scan of one character at a time that judges
 * every refusal, and octets agree with characters: over valid texts, every single-character change of them, texts cut
 * short and lengthened, random texts near the form, and ranges inside larger buffers. Octets are held against the
 * characters they hold as Latin-1, each at its own index, to the same answer, the same exception and the same message;
 * and against the characters they encode as UTF-8, to the same verdict, reason and index within the range.
 */
class ExactFormOracleTest {

    /** Characters other than ASCII, some with a digit or a separator in their low seven or eight bits. */
    private static final String OTHERS = "°º­éİ‐−０：٠𝟏"
            + "￿";
    /** Text before the range and after it: characters that would continue the form, and ones not ASCII. */
    private static final List<List<String>> PADDING = List.of(List.of("", ""), List.of("1", "1"),
            List.of("T", ":00"), List.of("é", "é"), List.of("\"at\":\"", "\"}"));

    private enum Form {
        DATE(DateTimeGrammar::date, DateTimeGrammar::scanDate, Dates::parse, Dates::parse),
        TIME(DateTimeGrammar::time, DateTimeGrammar::scanTime, Times::parse, Times::parse),
        DATE_TIME(DateTimeGrammar::dateTime, DateTimeGrammar::scanDateTime, DateTimes::parse, DateTimes::parse),
        DURATION(SpanGrammar::duration, SpanGrammar::duration, Durations::parse, Durations::parse),
        PERIOD(SpanGrammar::period, SpanGrammar::period, Periods::parse, Periods::parse);

        final DateTimeGrammar.Scan fast;
        final DateTimeGrammar.Scan scan;
        final Parse<CharSequence> characters;
        final Parse<byte[]> octets;

        Form(DateTimeGrammar.Scan fast, DateTimeGrammar.Scan scan, Parse<CharSequence> characters,
                Parse<byte[]> octets) {
            this.fast = fast;
            this.scan = scan;
            this.characters = characters;
            this.octets = octets;
        }
    }

    @FunctionalInterface
    private interface Parse<T> {
        Object parse(T text, int from, int to);
    }

    @Test
    void validTextsAndEverySingleCharacterChange() {
        Random random = new Random(3339);
        for (Form form : Form.values()) {
            for (String valid : valid(form, random, 4)) {
                agree(form, valid);
                for (int at = 0; at < valid.length(); at++) {
                    for (char c = 0; c <= 0xFF; c++) {
                        agree(form, valid.substring(0, at) + c + valid.substring(at + 1));
                    }
                    for (int i = 0; i < OTHERS.length(); i++) {
                        agree(form, valid.substring(0, at) + OTHERS.charAt(i) + valid.substring(at + 1));
                    }
                }
            }
        }
    }

    @Test
    void textsCutShortAndLengthened() {
        Random random = new Random(8601);
        for (Form form : Form.values()) {
            for (String valid : valid(form, random, 4)) {
                for (int length = 0; length < valid.length(); length++) {
                    agree(form, valid.substring(0, length));
                    agree(form, valid.substring(valid.length() - length));
                }
                for (int at = 0; at < valid.length(); at++) {
                    agree(form, valid.substring(0, at) + valid.substring(at + 1));
                    for (String inserted : List.of("0", "9", "-", ":", ".", "T", "Z", " ", "é", "𝟏")) {
                        agree(form, valid.substring(0, at) + inserted + valid.substring(at));
                    }
                }
                for (String extra : List.of("0", "Z", "+", " ", "\n", "00", "é", "}")) {
                    agree(form, valid + extra);
                    agree(form, extra + valid);
                }
            }
        }
    }

    @Test
    void randomTextsNearTheForm() {
        Random random = new Random(1996);
        String alphabet = "0123456789012345678901234567890123456789--::..TtZz+PYMWDHS é０";
        for (Form form : Form.values()) {
            for (int n = 0; n < 10_000; n++) {
                StringBuilder text = new StringBuilder();
                if (n % 2 == 0) {
                    text.append(valid(form, random, 1).getLast());
                    for (int changes = 1 + random.nextInt(3); changes > 0; changes--) {
                        text.setCharAt(random.nextInt(text.length()), alphabet.charAt(random.nextInt(
                                alphabet.length())));
                    }
                } else {
                    for (int length = 3 + random.nextInt(34); length > 0; length--) {
                        text.append(alphabet.charAt(random.nextInt(alphabet.length())));
                    }
                }
                agree(form, text.toString());
            }
        }
    }

    /**
     * Valid texts of the form: edges of each field's range, then random fields with every fraction length, every kind
     * of offset and a lowercase separator, so that each reaches the fast reading.
     */
    private static List<String> valid(Form form, Random random, int count) {
        List<String> texts = new ArrayList<>(switch (form) {
            case DATE -> List.of("0000-01-01", "9999-12-31", "2024-02-29", "1900-02-28");
            case TIME -> List.of("00:00:00Z", "23:59:59.999999999+23:59", "12:00:00-00:00", "07:08:09z");
            case DATE_TIME -> List.of("0000-01-01T00:00:00Z", "9999-12-31t23:59:59.123456789-23:59",
                    "2000-02-29T12:30:45.5+05:30");
            case DURATION -> List.of("PT0S", "-P1DT2H3M4.5S", "P3W", "PT2562047H47M16.854775807S");
            case PERIOD -> List.of("P0M", "-P1Y6M", "P178956970Y7M", "P12M");
        });
        for (int i = 0; i < count; i++) {
            texts.add(switch (form) {
                case DATE -> date(random);
                case TIME -> time(random);
                case DATE_TIME -> date(random) + (random.nextInt(4) == 0 ? 't' : 'T') + time(random);
                case DURATION -> (random.nextBoolean() ? "-" : "") + "P" + random.nextInt(400) + "DT"
                        + random.nextInt(24) + "H" + random.nextInt(60) + "M" + random.nextInt(60) + "."
                        + random.nextInt(1000) + "S";
                case PERIOD -> (random.nextBoolean() ? "-" : "") + "P" + random.nextInt(2000) + "Y"
                        + random.nextInt(12) + "M";
            });
        }
        return texts;
    }

    private static String date(Random random) {
        int month = 1 + random.nextInt(12);
        int year = random.nextInt(10_000);
        return String.format("%04d-%02d-%02d", year, month, 1 + random.nextInt(DateTimeGrammar.lengthOfMonth(year,
                month)));
    }

    private static String time(Random random) {
        StringBuilder time = new StringBuilder(String.format("%02d:%02d:%02d", random.nextInt(24), random.nextInt(60),
                random.nextInt(60)));
        int fraction = random.nextInt(10);
        if (fraction > 0) {
            time.append('.');
            for (int i = 0; i < fraction; i++) {
                time.append((char) ('0' + random.nextInt(10)));
            }
        }
        switch (random.nextInt(4)) {
            case 0 -> time.append('Z');
            case 1 -> time.append('z');
            default -> time.append(String.format("%c%02d:%02d", random.nextBoolean() ? '+' : '-', random.nextInt(24),
                    random.nextInt(60)));
        }
        return time.toString();
    }

    private static void agree(Form form, String text) {
        for (List<String> padding : PADDING) {
            String padded = padding.get(0) + text + padding.get(1);
            int from = padding.get(0).length();
            int to = from + text.length();
            long scanned = form.scan.scan(padded, from, to);
            assertEquals(scanned, form.fast.scan(padded, from, to), () -> form + " " + padded);
            assertEquals(scanned, form.fast.scan(new StringBuilder(padded), from, to), () -> form + " " + padded);
            if (latin1(padded)) {
                byte[] octets = padded.getBytes(StandardCharsets.ISO_8859_1);
                assertEquals(scanned, form.fast.scan(octets, from, to), () -> form + " " + padded);
                assertEquals(outcome(() -> form.characters.parse(padded, from, to)),
                        outcome(() -> form.octets.parse(octets, from, to)), () -> form + " " + padded);
            }
            byte[] utf8 = padded.getBytes(StandardCharsets.UTF_8);
            int octetFrom = padding.get(0).getBytes(StandardCharsets.UTF_8).length;
            int octetTo = octetFrom + text.getBytes(StandardCharsets.UTF_8).length;
            assertEquals(relative(form, scanned, from), relative(form, form.fast.scan(utf8, octetFrom, octetTo),
                    octetFrom), () -> form + " " + padded);
        }
    }

    /** What the scan answers, with an index relative to the start of the range, read the same in both encodings. */
    private static String relative(Form form, long scanned, int from) {
        boolean span = form == Form.DURATION || form == Form.PERIOD;
        if (scanned >= 0) {
            return span || form == Form.DATE ? "admitted " + scanned : "admitted, offset at " + (scanned - from);
        }
        return span ? SpanGrammar.reason(scanned) + " at " + (SpanGrammar.index(scanned) - from)
                : DateTimeGrammar.reason(scanned) + " at " + (DateTimeGrammar.index(scanned) - from);
    }

    private static boolean latin1(String text) {
        return text.chars().allMatch(c -> c <= 0xFF);
    }

    /** The value, or the refusal with every part a caller sees of it. */
    private static String outcome(Supplier<Object> parse) {
        try {
            return "value " + parse.get();
        } catch (DateTimeSyntaxException e) {
            return e.reason() + " " + e.index() + " " + e.detail() + " | " + e.getMessage();
        } catch (SpanSyntaxException e) {
            return e.reason() + " " + e.index() + " " + e.detail() + " | " + e.getMessage();
        }
    }
}
