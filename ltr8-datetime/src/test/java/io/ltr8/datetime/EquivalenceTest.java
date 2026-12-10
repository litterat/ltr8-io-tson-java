package io.ltr8.datetime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import io.ltr8.datetime.DateTimeSyntaxException.Reason;
import io.ltr8.datetime.LegacyDateTimeReads.Refusal;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Every verdict of {@link LegacyDateTimeReads} is this library's: a text it accepted is accepted with an equal value,
 * the offset as written included, and a text it refused is refused for a reason of the same kind -- its regular
 * expression's refusal for one of the form, its digit count's for {@link Reason#FRACTION_LENGTH}, and
 * {@code java.time}'s for a field out of range.
 *
 * <p>But one: an offset beyond {@code -18:00} to {@code +18:00}, which the oracle refuses and this library reads at
 * UTC. For such a text the oracle reads the same text at {@code Z}, and its value moved by the offset is the one
 * expected, so that every other fault in the text is still judged as the oracle judges it.
 *
 * <p>Every value accepted is also written by {@code text}, and read back to an equal value.
 */
class EquivalenceTest {

    private static final Set<Reason> FORM = EnumSet.of(Reason.DIGIT, Reason.SEPARATOR, Reason.OFFSET, Reason.END,
            Reason.TRAILING);
    private static final Set<Reason> RANGE = EnumSet.range(Reason.MONTH, Reason.OFFSET_MINUTE);
    private static final Pattern BEYOND_EIGHTEEN_HOURS = Pattern.compile("(.*)([+-])([01][0-9]|2[0-3]):([0-5][0-9])");

    static final String[] YEARS = {"2026", "0000", "0001", "1900", "2000", "2023", "2024", "9999", "1600", "0004",
        "202", "20260", "+2026", "-2026", "\uFF12\uFF10\uFF12\uFF16", "\u0662\u0660\u0662\u0666", "20a6", ""};
    static final String[] MONTHS = {"01", "02", "00", "04", "06", "09", "11", "12", "13", "1", "012", "99", "0a",
        "\uFF10\uFF11"};
    static final String[] DAYS = {"01", "28", "29", "30", "31", "00", "32", "99", "1", "001", "3a"};
    static final String[] HOURS = {"10", "00", "23", "24", "25", "99", "1", "100", "2\u0663"};
    static final String[] MINUTES = {"00", "30", "59", "60", "61", "99", "5", "5x"};
    static final String[] SECONDS = {"00", "30", "59", "60", "61", "99", "6", "600"};
    static final String[] FRACTIONS = {"", "", "", ".", ".0", ".5", ".500", ".000000001", ".123456789", ".1234567890",
        ".0000000000", ".000000000000", ".1x", "..5", ",5", ".\u0665"};
    static final String[] OFFSETS = {"Z", "z", "+00:00", "-00:00", "+01:00", "-02:00", "+05:30", "+18:00", "-18:00",
        "+17:59", "+18:01", "-18:01", "+19:00", "+23:59", "-23:59", "+24:00", "+00:59", "+00:60", "+99:99", "+0000",
        "+00", "+00:0", "+00:000", "00:00", "", " ", "ZZ", "Z ", "UTC", "+00:00Z", "\u2212" + "01:00", "+01\uFF1A00"};
    static final String[] DATE_SEPARATORS = {"-", "-", "-", "-", "/", "", "--", "\u2010"};
    static final String[] TIME_SEPARATORS = {":", ":", ":", ":", ".", "", "::"};
    static final String[] T = {"T", "t", "T", "t", " ", "", "TT", "_", "\u00A0"};

    private static final String[] TABLE = {"2026-01-31", "0000-01-01", "0000-02-29", "0001-02-29", "9999-12-31",
        "1900-02-29", "2000-02-29", "2023-02-29", "2024-02-29", "2023-02-30", "2023-04-30", "2023-04-31",
        "2023-00-01", "2023-13-01", "2023-01-00", "2023-01-31", "2023-01-32", "+2023-01-01", "202-01-01",
        "20230-01-01", "2023-01-0", "2023-01-011", "2023/01/01", " 2023-01-01", "2023-01-01 ", "",
        "2\uFF10\uFF12\uFF13-01-01",
        "00:00:00Z", "23:59:59Z", "24:00:00Z", "23:60:00Z", "23:59:60Z", "23:59:61Z", "00:00:60Z", "12:30:60+01:00",
        "23:59:60.5Z", "12:00:00.Z", "12:00:00.0Z", "12:00:00.5Z", "12:00:00.123456789Z", "12:00:00.1234567890Z",
        "12:00:00.0000000000Z", "12:00:00z", "12:00:00+00:00", "12:00:00-00:00", "12:00:00+18:00", "12:00:00-18:00",
        "12:00:00+18:01", "12:00:00+23:59", "12:00:00-23:59", "12:00:00+24:00", "12:00:00+00:60", "12:00:00+0000",
        "12:00:00+00", "12:00:00", "12:00:00 Z", "12:00Z", "1:00:00Z", "12:00:00ZZ", "24:00:00+19:00",
        "2026-01-01T00:00:00Z", "2026-01-01t00:00:00z", "2026-01-01 00:00:00Z", "2026-01-01T24:00:00Z",
        "2026-01-01T23:59:60Z", "2026-12-31T23:59:60Z", "2026-02-30T10:00:00Z", "2026-02-30T24:00:00+19:00",
        "0000-01-01T00:00:00+18:00", "9999-12-31T23:59:59.999999999-18:00", "2026-01-01T00:00:00.1234567890Z",
        "2026-13-01T00:00:00.1234567890Z", "2026-01-01T00:00:00+18:01", "2026-01-01T", "2026-01-01T00:00:00",
        "2026-01-01T00:00:00.", "2026-01-01TT00:00:00Z", "2026-01-01T00:00:00Z\u0000", "21:30:00+20:00",
        "01:30:00-23:59", "00:00:00.5+18:01", "2026-01-01T20:00:00+20:00", "0000-01-01T00:00:00+20:00",
        "9999-12-31T23:00:00-20:00", "2026-02-29T00:00:00+20:00", "23:59:60+20:00", "24:00:00-19:00"};

    @Test
    void theHandTable() {
        int beyond = 0;
        for (String text : TABLE) {
            beyond += agreeEverywhere(text);
        }
        assertEquals(10, beyond);
    }

    @Test
    void fuzzedTextsOfDateAndTimeFields() {
        Random random = new Random(1271);
        for (int n = 0; n < 60_000; n++) {
            String date = pick(random, YEARS) + pick(random, DATE_SEPARATORS) + pick(random, MONTHS)
                    + pick(random, DATE_SEPARATORS) + pick(random, DAYS);
            String time = pick(random, HOURS) + pick(random, TIME_SEPARATORS) + pick(random, MINUTES)
                    + pick(random, TIME_SEPARATORS) + pick(random, SECONDS) + pick(random, FRACTIONS)
                    + pick(random, OFFSETS);
            for (String text : List.of(date, time, date + pick(random, T) + time)) {
                agreeEverywhere(text);
                agreeEverywhere(mutated(random, text));
            }
        }
    }

    @Test
    void fuzzedTextsOfValidFieldsOnly() {
        Random random = new Random(3339);
        int beyond = 0;
        for (int n = 0; n < 60_000; n++) {
            String date = String.format("%04d-%02d-%02d", random.nextInt(10_000), random.nextInt(14),
                    random.nextInt(33));
            String time = String.format("%02d:%02d:%02d", random.nextInt(25), random.nextInt(61), random.nextInt(62))
                    + pick(random, FRACTIONS) + (random.nextBoolean() ? pick(random, OFFSETS) : String.format(
                            "%c%02d:%02d", random.nextBoolean() ? '+' : '-', random.nextInt(25), random.nextInt(61)));
            agreeEverywhere(date);
            beyond += agreeEverywhere(time);
            beyond += agreeEverywhere(date + (random.nextBoolean() ? 'T' : 't') + time);
        }
        assertTrue(beyond > 1_000, "accepted with an offset beyond 18:00: " + beyond);
    }

    @Test
    void fuzzedTextsOfFragments() {
        String[] fragments = {"20", "26", "00", "01", "12", "13", "29", "30", "31", "60", "-", ":", "T", "t", "Z", "z",
            "+", ".", "5", "9", " ", "x", "\uFF11", "+18:00", "+19:00", "2024-02-29", "23:59:60", "\u00E9"};
        Random random = new Random(40);
        for (int n = 0; n < 100_000; n++) {
            StringBuilder text = new StringBuilder();
            int parts = random.nextInt(12);
            for (int i = 0; i < parts; i++) {
                text.append(fragments[random.nextInt(fragments.length)]);
            }
            agreeEverywhere(text.toString());
        }
    }

    private static String pick(Random random, String[] choices) {
        return random.nextInt(3) > 0 ? choices[0] : choices[random.nextInt(choices.length)];
    }

    /** One character deleted, replaced or inserted, or none. */
    private static String mutated(Random random, String text) {
        String alphabet = "0123456789-:.TtZz+ \uFF10\u0660";
        int at = random.nextInt(text.length() + 1);
        char c = alphabet.charAt(random.nextInt(alphabet.length()));
        return switch (random.nextInt(4)) {
            case 0 -> at < text.length() ? text.substring(0, at) + text.substring(at + 1) : text;
            case 1 -> at < text.length() ? text.substring(0, at) + c + text.substring(at + 1) : text;
            case 2 -> text.substring(0, at) + c + text.substring(at);
            default -> text;
        };
    }

    /** How many of the texts were accepted with an offset beyond 18:00. */
    static int agreeEverywhere(String text) {
        writtenBack(text);
        return agree(text, LegacyDateTimeReads::date, (date, seconds) -> date, Dates::parse, Dates::tryParse,
                Dates::isValid)
                + agree(text, LegacyDateTimeReads::time, OffsetTime::minusSeconds, Times::parse, Times::tryParse,
                        Times::isValid)
                + agree(text, LegacyDateTimeReads::dateTime, OffsetDateTime::minusSeconds, DateTimes::parse,
                        DateTimes::tryParse, DateTimes::isValid);
    }

    /** What is accepted is written as text read back to it, unless its UTC year has left 0000 to 9999. */
    private static void writtenBack(String text) {
        Dates.tryParse(text).ifPresent(date -> assertEquals(date, Dates.parse(Dates.text(date)), text));
        Times.tryParse(text).ifPresent(time -> assertEquals(time, Times.parse(Times.text(time)), text));
        DateTimes.tryParse(text).ifPresent(dateTime -> {
            if (dateTime.getYear() < 0 || dateTime.getYear() > 9999) {
                assertEquals(DateTimeTextException.Reason.YEAR,
                        assertThrows(DateTimeTextException.class, () -> DateTimes.text(dateTime)).reason(), text);
            } else {
                assertEquals(dateTime, DateTimes.parse(DateTimes.text(dateTime)), text);
            }
        });
    }

    /** The seconds east of UTC of an offset beyond 18:00 that ends {@code text}, or 0. */
    private static int beyondEighteenHours(Matcher offset) {
        if (!offset.matches()) {
            return 0;
        }
        int seconds = Integer.parseInt(offset.group(3)) * 3600 + Integer.parseInt(offset.group(4)) * 60;
        return seconds <= 18 * 3600 ? 0 : offset.group(2).equals("-") ? -seconds : seconds;
    }

    private static <T> int agree(String text, Function<String, T> legacy, BiFunction<T, Long, T> atUtc,
            Function<String, T> parse, Function<String, Optional<T>> tryParse, Function<String, Boolean> isValid) {
        Matcher offset = BEYOND_EIGHTEEN_HOURS.matcher(text);
        int beyond = beyondEighteenHours(offset);
        T expected;
        try {
            expected = beyond == 0 ? legacy.apply(text) : atUtc.apply(legacy.apply(offset.group(1) + "Z"), (long) beyond);
        } catch (LegacyDateTimeReads.Refused refused) {
            DateTimeSyntaxException thrown = refusal(text, parse);
            Set<Reason> kind = refused.refusal == Refusal.SHAPE ? FORM : refused.refusal == Refusal.PRECISION
                    ? EnumSet.of(Reason.FRACTION_LENGTH) : RANGE;
            assertTrue(kind.contains(thrown.reason()), () -> refused.refusal + " " + thrown.getMessage());
            assertTrue(thrown.index() >= 0 && thrown.index() <= text.length(), thrown::getMessage);
            assertFalse(isValid.apply(text), text);
            assertTrue(tryParse.apply(text).isEmpty(), text);
            return 0;
        }
        T value;
        try {
            value = parse.apply(text);
        } catch (DateTimeSyntaxException e) {
            throw new AssertionError("refused, and the oracle accepts: " + text + ": " + e.getMessage(), e);
        }
        assertEquals(expected, value, text);
        assertTrue(isValid.apply(text), text);
        assertEquals(value, tryParse.apply(text).orElseThrow(), text);
        return beyond == 0 ? 0 : 1;
    }

    private static DateTimeSyntaxException refusal(String text, Function<String, ?> parse) {
        try {
            parse.apply(text);
        } catch (DateTimeSyntaxException thrown) {
            return thrown;
        }
        return fail("accepted, and the oracle refuses: " + text);
    }
}
