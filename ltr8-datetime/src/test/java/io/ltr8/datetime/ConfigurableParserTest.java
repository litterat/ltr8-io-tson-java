package io.ltr8.datetime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class ConfigurableParserTest {

    private static LocalDate date(String text) {
        return Dates.parse(text);
    }

    private static OffsetTime time(String text) {
        return Times.parse(text);
    }

    private static OffsetDateTime dateTime(String text) {
        return DateTimes.parse(text);
    }

    @Test
    void theReadyMadeParsersSetNoOptionAndAdmitEveryValue() {
        assertEquals(List.of(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()),
                List.of(DateParser.ANY.min(), DateParser.ANY.exclusiveMin(), DateParser.ANY.max(),
                        DateParser.ANY.exclusiveMax()));
        assertEquals(List.of(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                OptionalInt.empty()), List.of(TimeParser.ANY.min(), TimeParser.ANY.exclusiveMin(),
                TimeParser.ANY.max(), TimeParser.ANY.exclusiveMax(), TimeParser.ANY.fractionDigits()));
        assertEquals(List.of(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                OptionalInt.empty()), List.of(DateTimeParser.ANY.min(), DateTimeParser.ANY.exclusiveMin(),
                DateTimeParser.ANY.max(), DateTimeParser.ANY.exclusiveMax(), DateTimeParser.ANY.fractionDigits()));
        assertEquals(date("0000-01-01"), DateParser.ANY.parse("0000-01-01"));
        assertEquals(time("23:59:59.999999999-18:00"), TimeParser.ANY.parse("23:59:59.999999999-18:00"));
        assertEquals(dateTime("9999-12-31T23:59:59+18:00"), DateTimeParser.ANY.parse("9999-12-31T23:59:59+18:00"));
    }

    @Test
    void theAccessorsAnswerTheOptionsGiven() {
        DateParser dates = Dates.parser().exclusiveMin(date("2000-01-01")).max(date("2000-12-31")).build();
        assertEquals(List.of(Optional.empty(), Optional.of(date("2000-01-01")), Optional.of(date("2000-12-31")),
                Optional.empty()), List.of(dates.min(), dates.exclusiveMin(), dates.max(), dates.exclusiveMax()));
        TimeParser times = Times.parser().min(time("09:00:00+01:00")).exclusiveMax(time("17:00:00Z"))
                .fractionDigits(3).build();
        assertEquals(List.of(Optional.of(time("09:00:00+01:00")), Optional.empty(), Optional.empty(),
                Optional.of(time("17:00:00Z")), OptionalInt.of(3)), List.of(times.min(), times.exclusiveMin(),
                times.max(), times.exclusiveMax(), times.fractionDigits()));
        DateTimeParser dateTimes = DateTimes.parser().min(dateTime("2026-01-01T00:00:00Z")).min(
                dateTime("2026-06-01T00:00:00+10:00")).fractionDigits(0).build();
        assertEquals(Optional.of(dateTime("2026-06-01T00:00:00+10:00")), dateTimes.min());
        assertEquals(OptionalInt.of(0), dateTimes.fractionDigits());
    }

    @Test
    void eachDateBoundRefusesAtItsEdge() {
        LocalDate limit = date("2026-01-01");
        DateParser min = Dates.parser().min(limit).build();
        DateParser exclusiveMin = Dates.parser().exclusiveMin(limit).build();
        DateParser max = Dates.parser().max(limit).build();
        DateParser exclusiveMax = Dates.parser().exclusiveMax(limit).build();
        assertEquals(limit, min.parse("2026-01-01"));
        assertDate(min, "2025-12-31", DateConstraintException.Constraint.MIN);
        assertEquals(date("2026-01-02"), exclusiveMin.parse("2026-01-02"));
        assertDate(exclusiveMin, "2026-01-01", DateConstraintException.Constraint.EXCLUSIVE_MIN);
        assertEquals(limit, max.parse("2026-01-01"));
        assertDate(max, "2026-01-02", DateConstraintException.Constraint.MAX);
        assertEquals(date("2025-12-31"), exclusiveMax.parse("2025-12-31"));
        assertDate(exclusiveMax, "2026-01-01", DateConstraintException.Constraint.EXCLUSIVE_MAX);
    }

    private static void assertDate(DateParser parser, String text, DateConstraintException.Constraint constraint) {
        DateConstraintException thrown = assertThrows(DateConstraintException.class, () -> parser.parse(text));
        assertEquals(constraint, thrown.constraint());
        assertEquals(date(text), thrown.date());
        assertEquals(Optional.of(constraint), parser.violation(date(text)));
        assertFalse(parser.isValid(text));
        assertTrue(parser.tryParse(text).isEmpty());
    }

    @Test
    void eachTimeBoundRefusesAtItsEdgeInAnyOffset() {
        OffsetTime limit = time("10:00:00+01:00");
        TimeParser min = Times.parser().min(limit).build();
        TimeParser exclusiveMin = Times.parser().exclusiveMin(limit).build();
        TimeParser max = Times.parser().max(limit).build();
        TimeParser exclusiveMax = Times.parser().exclusiveMax(limit).build();
        assertEquals(time("09:00:00Z"), min.parse("09:00:00Z"));
        assertTime(min, "08:59:59.999999999Z", TimeConstraintException.Constraint.MIN);
        assertEquals(time("09:00:00.000000001Z"), exclusiveMin.parse("09:00:00.000000001Z"));
        assertTime(exclusiveMin, "07:00:00-02:00", TimeConstraintException.Constraint.EXCLUSIVE_MIN);
        assertEquals(time("11:00:00+02:00"), max.parse("11:00:00+02:00"));
        assertTime(max, "09:00:01Z", TimeConstraintException.Constraint.MAX);
        assertEquals(time("08:59:59Z"), exclusiveMax.parse("08:59:59Z"));
        assertTime(exclusiveMax, "09:00:00z", TimeConstraintException.Constraint.EXCLUSIVE_MAX);
    }

    /** A time is its time of day in UTC, so an offset can carry it past midnight either way. */
    @Test
    void aTimeIsJudgedAsItsTimeOfDayInUtcWhichWrapsAtMidnight() {
        TimeParser beforeTwo = Times.parser().max(time("02:00:00Z")).build();
        assertEquals(time("23:30:00-02:00"), beforeTwo.parse("23:30:00-02:00"));
        assertTime(beforeTwo, "00:30:00-02:00", TimeConstraintException.Constraint.MAX);
        TimeParser afterTen = Times.parser().min(time("22:00:00Z")).build();
        assertEquals(time("01:00:00+02:00"), afterTen.parse("01:00:00+02:00"));
        assertTime(afterTen, "23:00:00+02:00", TimeConstraintException.Constraint.MIN);
        TimeParser fromMidnight = Times.parser().min(time("00:00:00+18:00")).max(time("05:59:59-18:00")).build();
        assertEquals(time("06:00:00Z"), fromMidnight.parse("06:00:00Z"));
        assertTime(fromMidnight, "05:59:59Z", TimeConstraintException.Constraint.MIN);
        assertTime(fromMidnight, "00:00:00+00:00", TimeConstraintException.Constraint.MIN);
        assertEquals(time("23:59:59Z"), fromMidnight.parse("23:59:59Z"));
    }

    private static void assertTime(TimeParser parser, String text, TimeConstraintException.Constraint constraint) {
        TimeConstraintException thrown = assertThrows(TimeConstraintException.class, () -> parser.parse(text));
        assertEquals(constraint, thrown.constraint());
        assertEquals(time(text), thrown.time());
        assertEquals(time(text).getOffset(), thrown.time().getOffset());
        assertEquals(Optional.of(constraint), parser.violation(time(text)));
        assertFalse(parser.isValid(text));
        assertTrue(parser.tryParse(text).isEmpty());
    }

    @Test
    void eachDateTimeBoundRefusesAtItsEdgeInAnyOffset() {
        OffsetDateTime limit = dateTime("2026-01-01T01:00:00+01:00");
        DateTimeParser min = DateTimes.parser().min(limit).build();
        DateTimeParser exclusiveMin = DateTimes.parser().exclusiveMin(limit).build();
        DateTimeParser max = DateTimes.parser().max(limit).build();
        DateTimeParser exclusiveMax = DateTimes.parser().exclusiveMax(limit).build();
        assertEquals(dateTime("2026-01-01T00:00:00Z"), min.parse("2026-01-01T00:00:00Z"));
        assertDateTime(min, "2025-12-31T23:59:59Z", DateTimeConstraintException.Constraint.MIN);
        assertEquals(dateTime("2025-12-31T14:00:00.1-10:00"), exclusiveMin.parse("2025-12-31T14:00:00.1-10:00"));
        assertDateTime(exclusiveMin, "2025-12-31T14:00:00-10:00", DateTimeConstraintException.Constraint.EXCLUSIVE_MIN);
        assertEquals(limit, max.parse("2026-01-01T01:00:00+01:00"));
        assertDateTime(max, "2026-01-01T00:00:01Z", DateTimeConstraintException.Constraint.MAX);
        assertEquals(dateTime("2025-12-31T23:59:59Z"), exclusiveMax.parse("2025-12-31T23:59:59Z"));
        assertDateTime(exclusiveMax, "2026-01-01T00:00:00Z", DateTimeConstraintException.Constraint.EXCLUSIVE_MAX);
    }

    private static void assertDateTime(DateTimeParser parser, String text,
            DateTimeConstraintException.Constraint constraint) {
        DateTimeConstraintException thrown = assertThrows(DateTimeConstraintException.class, () -> parser.parse(text));
        assertEquals(constraint, thrown.constraint());
        assertEquals(dateTime(text), thrown.dateTime());
        assertEquals(Optional.of(constraint), parser.violation(dateTime(text)));
        assertFalse(parser.isValid(text));
        assertTrue(parser.tryParse(text).isEmpty());
    }

    /** A value read at UTC, its offset beyond what the host holds, is judged as its UTC time of day or instant. */
    @Test
    void aValueReadAtUtcIsJudgedLikeAnyOther() {
        TimeParser beforeTwo = Times.parser().max(time("02:00:00Z")).build();
        assertEquals(time("01:30:00Z"), beforeTwo.parse("21:30:00+20:00"));
        assertTime(beforeTwo, "22:30:00+20:00", TimeConstraintException.Constraint.MAX);
        TimeParser afterOne = Times.parser().exclusiveMin(time("01:29:00Z")).build();
        assertTime(afterOne, "01:30:00-23:59", TimeConstraintException.Constraint.EXCLUSIVE_MIN);
        assertEquals(time("01:29:01Z"), afterOne.parse("01:30:01-23:59"));
        TimeParser tenths = Times.parser().fractionDigits(1).build();
        assertEquals(time("23:59:00.5Z"), tenths.parse("18:00:00.500+18:01"));
        assertTime(tenths, "18:00:00.55+18:01", TimeConstraintException.Constraint.FRACTION_DIGITS);
        DateTimeParser newYear = DateTimes.parser().min(dateTime("2026-01-01T00:00:00Z")).fractionDigits(0).build();
        assertEquals(dateTime("2026-01-01T00:00:00Z"), newYear.parse("2026-01-01T20:00:00+20:00"));
        assertDateTime(newYear, "2026-01-01T19:59:59+20:00", DateTimeConstraintException.Constraint.MIN);
        assertDateTime(newYear, "2026-01-01T20:00:00.5+20:00", DateTimeConstraintException.Constraint.FRACTION_DIGITS);
        DateTimeParser beforeYearZero = DateTimes.parser().exclusiveMax(dateTime("0000-01-01T00:00:00Z")).build();
        assertEquals(dateTime("0000-01-01T00:00:00+20:00"), beforeYearZero.parse("0000-01-01T00:00:00+20:00"));
        assertDateTime(beforeYearZero, "9999-12-31T23:00:00-20:00",
                DateTimeConstraintException.Constraint.EXCLUSIVE_MAX);
    }

    /** {@code fractionDigits} judges the value and not the digits written. */
    @Test
    void fractionDigitsJudgesTheValueNotTheSpelling() {
        TimeParser tenths = Times.parser().fractionDigits(1).build();
        assertEquals(time("12:00:00.5Z"), tenths.parse("12:00:00.500Z"));
        assertEquals(time("12:00:00Z"), tenths.parse("12:00:00.000000000Z"));
        assertTime(tenths, "12:00:00.51Z", TimeConstraintException.Constraint.FRACTION_DIGITS);
        TimeParser whole = Times.parser().fractionDigits(0).build();
        assertEquals(time("12:00:00Z"), whole.parse("12:00:00.0Z"));
        assertTime(whole, "12:00:00.000000001Z", TimeConstraintException.Constraint.FRACTION_DIGITS);
        TimeParser nanos = Times.parser().fractionDigits(9).build();
        assertEquals(time("12:00:00.123456789Z"), nanos.parse("12:00:00.123456789Z"));
        DateTimeParser millis = DateTimes.parser().fractionDigits(3).build();
        assertEquals(dateTime("2026-01-01T00:00:00.1Z"), millis.parse("2026-01-01T00:00:00.100000Z"));
        assertDateTime(millis, "2026-01-01T00:00:00.1234Z", DateTimeConstraintException.Constraint.FRACTION_DIGITS);
    }

    @Test
    void theFractionIsJudgedBeforeTheBounds() {
        TimeParser times = Times.parser().min(time("12:00:00Z")).fractionDigits(1).build();
        assertTime(times, "10:00:00.25Z", TimeConstraintException.Constraint.FRACTION_DIGITS);
        assertTime(times, "10:00:00.2Z", TimeConstraintException.Constraint.MIN);
        DateTimeParser dateTimes = DateTimes.parser().max(dateTime("2000-01-01T00:00:00Z")).fractionDigits(0).build();
        assertDateTime(dateTimes, "2026-01-01T00:00:00.5Z", DateTimeConstraintException.Constraint.FRACTION_DIGITS);
    }

    @Test
    void aTextNotOfTheFormIsASyntaxRefusalWhateverTheOptions() {
        assertThrows(DateTimeSyntaxException.class, () -> Dates.parser().max(date("2000-01-01")).build()
                .parse("2026-02-30"));
        assertThrows(DateTimeSyntaxException.class, () -> Times.parser().fractionDigits(0).build()
                .parse("12:00:00.1234567890Z"));
        assertThrows(DateTimeSyntaxException.class, () -> DateTimes.parser().build().parse("2026-01-01T23:59:60Z"));
    }

    @Test
    void theConstraintMessageNamesTheValueTheOptionAndItsLimit() {
        assertEquals("2025-12-31 is before min 2026-01-01", assertThrows(DateConstraintException.class,
                () -> Dates.parser().min(date("2026-01-01")).build().parse("2025-12-31")).getMessage());
        assertEquals("12:00:00.510Z is not a whole number of 10^-1 seconds, as fractionDigits 1 requires",
                assertThrows(TimeConstraintException.class, () -> Times.parser().fractionDigits(1).build()
                        .parse("12:00:00.51Z")).getMessage());
        assertEquals("2026-01-01T00:00Z is not before exclusiveMax 2026-01-01T01:00+01:00", assertThrows(
                DateTimeConstraintException.class, () -> DateTimes.parser().exclusiveMax(
                        dateTime("2026-01-01T01:00:00+01:00")).build().parse("2026-01-01T00:00:00Z")).getMessage());
    }

    @Test
    void theBuilderRefusesBothFormsOfOneSide() {
        assertRefused("min 2026-01-01 and exclusiveMin 2025-01-01 are both set, and a lower bound is one or the "
                + "other", () -> Dates.parser().min(date("2026-01-01")).exclusiveMin(date("2025-01-01")).build());
        assertRefused("max 12:00Z and exclusiveMax 13:00Z are both set, and an upper bound is one or the other",
                () -> Times.parser().max(time("12:00:00Z")).exclusiveMax(time("13:00:00Z")).build());
        assertRefused("max 2026-01-01T00:00Z and exclusiveMax 2026-01-01T00:00Z are both set, and an upper bound is "
                + "one or the other", () -> DateTimes.parser().max(dateTime("2026-01-01T00:00:00Z"))
                .exclusiveMax(dateTime("2026-01-01T00:00:00Z")).build());
    }

    @Test
    void theBuilderRefusesBoundsThatAdmitNothingInTheFormatsOrder() {
        assertRefused("min 2026-01-02 and max 2026-01-01 leave nothing between them: the lower is after the upper",
                () -> Dates.parser().min(date("2026-01-02")).max(date("2026-01-01")).build());
        assertRefused("exclusiveMin 2026-01-01 and max 2026-01-01 leave nothing between them: they are one value, "
                + "which an exclusive bound excludes",
                () -> Dates.parser().exclusiveMin(date("2026-01-01")).max(date("2026-01-01")).build());
        assertRefused("min 10:00+01:00 and exclusiveMax 09:00Z leave nothing between them: they are one value, "
                + "which an exclusive bound excludes",
                () -> Times.parser().min(time("10:00:00+01:00")).exclusiveMax(time("09:00:00Z")).build());
        assertRefused("min 22:00Z and max 02:00Z leave nothing between them: the lower is after the upper",
                () -> Times.parser().min(time("22:00:00Z")).max(time("02:00:00Z")).build());
        assertRefused("exclusiveMin 2026-01-01T01:00+01:00 and exclusiveMax 2026-01-01T00:00Z leave nothing between "
                + "them: they are one value, which an exclusive bound excludes", () -> DateTimes.parser()
                .exclusiveMin(dateTime("2026-01-01T01:00:00+01:00")).exclusiveMax(dateTime("2026-01-01T00:00:00Z"))
                .build());
    }

    @Test
    void boundsAtOneValueBothInclusiveAdmitThatValueInAnySpelling() {
        TimeParser noon = Times.parser().min(time("12:00:00Z")).max(time("13:00:00+01:00")).build();
        assertEquals(time("14:00:00+02:00"), noon.parse("14:00:00+02:00"));
        assertTime(noon, "12:00:00.000000001Z", TimeConstraintException.Constraint.MAX);
        DateParser one = Dates.parser().min(date("2026-01-01")).max(date("2026-01-01")).build();
        assertTrue(one.isValid("2026-01-01"));
        assertTrue(DateTimes.parser().min(dateTime("2026-01-01T00:00:00Z")).max(dateTime("2026-01-01T00:00:00Z"))
                .build().isValid("2026-01-01T02:00:00+02:00"));
    }

    @Test
    void theBuilderRefusesFractionDigitsOutsideZeroToNine() {
        assertRefused("fractionDigits is 10, outside 0 to 9, the fractional-second digits of a nanosecond",
                () -> Times.parser().fractionDigits(10).build());
        assertRefused("fractionDigits is -1, outside 0 to 9, the fractional-second digits of a nanosecond",
                () -> DateTimes.parser().fractionDigits(-1).build());
        assertEquals(OptionalInt.of(9), Times.parser().fractionDigits(9).build().fractionDigits());
        assertEquals(OptionalInt.of(0), DateTimes.parser().fractionDigits(0).build().fractionDigits());
    }

    @Test
    void theBuilderRefusesANullBound() {
        assertEquals("min", assertThrows(NullPointerException.class, () -> Dates.parser().min(null)).getMessage());
        assertEquals("exclusiveMax", assertThrows(NullPointerException.class,
                () -> Times.parser().exclusiveMax(null)).getMessage());
        assertEquals("exclusiveMin", assertThrows(NullPointerException.class,
                () -> DateTimes.parser().exclusiveMin(null)).getMessage());
        assertEquals("date", assertThrows(NullPointerException.class, () -> DateParser.ANY.violation(null))
                .getMessage());
    }

    @Test
    void theReadyMadeParsersFindNoViolation() {
        assertEquals(Optional.empty(), DateParser.ANY.violation(date("0000-01-01")));
        assertEquals(Optional.empty(), TimeParser.ANY.violation(time("23:59:59Z")));
        assertEquals(Optional.empty(), DateTimeParser.ANY.violation(dateTime("0000-01-01T00:00:00+18:00")));
    }

    private static void assertRefused(String message, Runnable build) {
        assertEquals(message, assertThrows(IllegalArgumentException.class, build::run).getMessage());
    }
}
