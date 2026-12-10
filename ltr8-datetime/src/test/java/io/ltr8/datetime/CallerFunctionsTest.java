package io.ltr8.datetime;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.datetime.SpanSyntaxException.Reason;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A caller's value and refusal functions: what each is given, that the throwing refusal is what {@code parse} uses,
 * that a reader is the parse with its functions bound, that octets read as the characters they hold, and that a
 * writer writes the text a read gives back the fields of, refusing before it writes anything.
 */
class CallerFunctionsTest {

    @Test
    void aDateIsGivenItsFields() {
        assertEquals("2026-1-31", Dates.parse("2026-01-31", (y, m, d) -> y + "-" + m + "-" + d, DateRefusal.throwing()));
        assertEquals("MONTH 5 has month 13, outside 01 to 12 in 2026-13-01",
                Dates.parse("2026-13-01", (y, m, d) -> "", (text, from, to, reason, index) -> reason + " " + index
                        + " " + DateRefusal.detail(text, from, to, reason, index) + " in " + text));
    }

    @Test
    void aTimeIsGivenItsOffsetAsWrittenAndWhetherItIsUnknown() {
        TimeValue<String> fields = (h, m, s, n, offset, unknown) -> h + ":" + m + ":" + s + "." + n + " " + offset
                + (unknown ? " unknown" : "");
        assertEquals("23:59:59.999999999 86340", Times.parse("23:59:59.999999999+23:59", fields,
                TimeRefusal.throwing()));
        assertEquals("12:0:0.0 0 unknown", Times.parse("12:00:00-00:00", fields, TimeRefusal.throwing()));
        assertEquals("12:0:0.0 0", Times.parse("12:00:00+00:00", fields, TimeRefusal.throwing()));
        assertEquals("12:0:0.500000000 -3600", Times.parse("12:00:00.5-01:00", fields, TimeRefusal.throwing()));
    }

    @Test
    void anOffsetBeyondWhatJavaTimeHoldsIsTheSameInstantAtUtc() {
        assertEquals(OffsetDateTime.of(2026, 1, 31, 1, 30, 0, 0, ZoneOffset.UTC),
                DateTimes.parse("2026-01-31T21:30:00+20:00", DateTimes::of, DateTimeRefusal.throwing()));
        assertEquals(OffsetTime.of(1, 30, 0, 0, ZoneOffset.UTC), Times.of(21, 30, 0, 0, 72_000, false));
        assertEquals(DateTimes.parse("2026-01-31T21:30:00+20:00"),
                DateTimes.of(2026, 1, 31, 21, 30, 0, 0, 72_000, false));
        assertEquals(Times.parse("21:30:00+20:00"), Times.of(21, 30, 0, 0, 72_000, false));
    }

    @Test
    void aSpanIsGivenWhatItsValueHolds() {
        DurationValue<String> duration = (seconds, nano) -> seconds + " " + nano;
        assertEquals("-2 500000000", Durations.parse("-PT1.5S", duration, DurationRefusal.throwing()));
        assertEquals("-9223372037 145224193", Durations.parse("-PT2562047H47M16.854775807S", duration,
                DurationRefusal.throwing()));
        assertEquals("1 0", Durations.parse("PT1S", duration, DurationRefusal.throwing()));
        assertEquals(Integer.valueOf(-18), Periods.parse("-P1Y6M", months -> months, PeriodRefusal.throwing()));
        assertEquals(Period.of(1, 6, 0), Periods.of(18));
        assertEquals(Period.of(-1, -6, 0), Periods.of(-18));
    }

    @Test
    void theThrowingRefusalIsWhatParseThrows() {
        assertSame(DateRefusal.throwing(), DateRefusal.<LocalDate>throwing());
        for (String text : List.of("2026-02-30", "2026-01-31T", "x")) {
            DateTimeSyntaxException expected = assertThrows(DateTimeSyntaxException.class, () -> Dates.parse(text));
            DateTimeSyntaxException given = assertThrows(DateTimeSyntaxException.class,
                    () -> Dates.parse(text, LocalDate::of, DateRefusal.throwing()));
            assertEquals(expected.getMessage(), given.getMessage());
            assertEquals(expected.index(), given.index());
        }
        DateParser bounded = Dates.parser().min(LocalDate.of(2026, 1, 1)).build();
        DateConstraintException expected = assertThrows(DateConstraintException.class,
                () -> bounded.parse("2025-12-31"));
        DateConstraintException given = assertThrows(DateConstraintException.class,
                () -> bounded.parse("2025-12-31", (y, m, d) -> "", (text, from, to, reason, index) -> "syntax"));
        assertEquals(expected.getMessage(), given.getMessage());
        assertEquals(expected.date(), given.date());
        PeriodParser stepped = Periods.parser().min(Period.ofYears(1)).build();
        assertEquals(assertThrows(PeriodConstraintException.class, () -> stepped.parse("P11M")).getMessage(),
                assertThrows(PeriodConstraintException.class, () -> stepped.parse("P11M", months -> months,
                        (text, from, to, reason, index) -> -1)).getMessage());
    }

    @Test
    void aRefusalOfOctetsIsHandedTheirCharactersAndIndexesIntoTheArray() {
        byte[] octets = "at 10:15:61Z;".getBytes(StandardCharsets.US_ASCII);
        String answer = Times.parse(octets, 3, 12, (h, m, s, n, o, u) -> "",
                (text, from, to, reason, index) -> text.subSequence(from, to) + " " + reason + " " + index);
        assertEquals("10:15:61Z SECOND 9", answer);
        assertEquals(assertThrows(DateTimeSyntaxException.class, () -> Times.parse("at 10:15:61Z;", 3, 12))
                .getMessage(), assertThrows(DateTimeSyntaxException.class, () -> Times.parse(octets, 3, 12))
                .getMessage());
    }

    @Test
    void aReaderIsTheParseWithItsFunctionsBound() {
        DateTimeReader<String> reader = DateTimeParser.ANY.reader((y, mo, d, h, mi, s, n, o, u) -> y + "/" + o,
                (text, from, to, reason, index) -> reason.name());
        assertSame(DateTimeParser.ANY, reader.parser());
        assertEquals("2026/19800", reader.read("2026-01-31T10:15:30+05:30"));
        assertEquals("2026/0", reader.read("[2026-01-31T10:15:30Z]", 1, 21));
        assertEquals("2026/0", reader.read("2026-01-31T10:15:30Z".getBytes(StandardCharsets.US_ASCII), 0, 20));
        assertEquals("LEAP_SECOND", reader.read("2026-12-31T23:59:60Z"));
        assertThrows(NullPointerException.class, () -> DateParser.ANY.reader(null, DateRefusal.throwing()));
        assertThrows(NullPointerException.class, () -> DateParser.ANY.reader(LocalDate::of, null));
    }

    @Test
    void aWriterWritesWhatAReadGivesTheFieldsOf() {
        byte[] destination = new byte[40];
        Arrays.fill(destination, (byte) '#');
        int end = DateTimes.writeText(2026, 1, 31, 10, 15, 30, 250_000_000, -19_800, false, destination, 2);
        assertEquals("##2026-01-31T10:15:30.25-05:30#", new String(destination, 0, end + 1,
                StandardCharsets.US_ASCII));
        end = Times.writeText(12, 0, 0, 0, 0, true, destination, 0);
        assertEquals("12:00:00-00:00", new String(destination, 0, end, StandardCharsets.US_ASCII));
        assertEquals("12:0:0.0 0 true", Times.parse(destination, 0, end, (h, m, s, n, o, u) -> h + ":" + m + ":" + s
                + "." + n + " " + o + " " + u, TimeRefusal.throwing()));
        end = Dates.writeText(2024, 2, 29, destination, 0);
        assertEquals("2024-02-29", new String(destination, 0, end, StandardCharsets.US_ASCII));
        end = Durations.writeText(-2, 500_000_000, destination, 0);
        assertEquals("-PT1.5S", new String(destination, 0, end, StandardCharsets.US_ASCII));
        end = Durations.writeText(-9_223_372_037L, 145_224_193, destination, 0);
        assertEquals(Durations.text(Durations.LONGEST_NEGATED), new String(destination, 0, end,
                StandardCharsets.US_ASCII));
        end = Periods.writeText(Integer.MIN_VALUE, destination, 0);
        assertEquals("-P178956970Y8M", new String(destination, 0, end, StandardCharsets.US_ASCII));
    }

    @Test
    void aWriterRefusesTooLittleRoomBeforeWritingAnything() {
        byte[] destination = new byte[30];
        Arrays.fill(destination, (byte) '#');
        byte[] untouched = destination.clone();
        assertThrows(IndexOutOfBoundsException.class, () -> Dates.writeText(2026, 1, 31, destination, 21));
        assertThrows(IndexOutOfBoundsException.class, () -> DateTimes.writeText(2026, 1, 31, 10, 15, 30, 0, 0, false,
                destination, 11));
        assertThrows(IndexOutOfBoundsException.class, () -> Times.writeText(10, 15, 30, 1, 3600, false, destination,
                10));
        assertThrows(IndexOutOfBoundsException.class, () -> Durations.writeText(1, 1, destination, 20));
        assertThrows(IndexOutOfBoundsException.class, () -> Durations.writeText(1, 0, destination, -1));
        assertThrows(IndexOutOfBoundsException.class, () -> Periods.writeText(18, destination, 26));
        assertArrayEquals(untouched, destination);
        assertEquals(30, Times.writeText(10, 15, 30, 0, 0, false, destination, 21));
        assertEquals(30, Durations.writeText(1, 1, destination, 16));
    }

    @Test
    void aWriterRefusesFieldsNoReadGives() {
        byte[] destination = new byte[64];
        assertEquals("year 10000 is outside 0 to 9999", assertThrows(IllegalArgumentException.class,
                () -> Dates.writeText(10_000, 1, 1, destination, 0)).getMessage());
        assertEquals("day 29 is outside 1 to 28", assertThrows(IllegalArgumentException.class,
                () -> Dates.writeText(2026, 2, 29, destination, 0)).getMessage());
        assertThrows(IllegalArgumentException.class, () -> Times.writeText(23, 59, 60, 0, 0, false, destination, 0));
        assertThrows(IllegalArgumentException.class, () -> Times.writeText(0, 0, 0, 0, 30, false, destination, 0));
        assertThrows(IllegalArgumentException.class, () -> Times.writeText(0, 0, 0, 0, 86_400, false, destination,
                0));
        assertThrows(IllegalArgumentException.class, () -> Times.writeText(0, 0, 0, 0, 3600, true, destination, 0));
        assertThrows(IllegalArgumentException.class, () -> Durations.writeText(0, 1_000_000_000, destination, 0));
        assertThrows(IllegalArgumentException.class, () -> Durations.writeText(9_223_372_036L, 854_775_808,
                destination, 0));
        assertThrows(IllegalArgumentException.class, () -> Durations.writeText(-9_223_372_037L, 145_224_192,
                destination, 0));
        assertEquals(Reason.MAGNITUDE, assertThrows(SpanSyntaxException.class,
                () -> Durations.parse("PT9223372036.854775808S")).reason());
        assertEquals(Duration.ofSeconds(9_223_372_036L, 854_775_807), Durations.parse("PT9223372036.854775807S"));
    }
}
