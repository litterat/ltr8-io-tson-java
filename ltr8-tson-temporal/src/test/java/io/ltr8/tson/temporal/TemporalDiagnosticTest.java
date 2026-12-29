package io.ltr8.tson.temporal;

import io.ltr8.tson.temporal.schema.DateType;
import io.ltr8.tson.temporal.schema.TimeType;
import io.ltr8.tson.temporal.schema.DateTimeType;
import io.ltr8.tson.temporal.schema.DurationType;
import io.ltr8.tson.temporal.schema.PeriodType;
import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Period;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The exact words of the three temporal families' refusals, each with its {@code expected}. */
class TemporalDiagnosticTest {

    private static final AtomConstructors ATOMS = TsonTemporal.LIBRARY.atoms().constructors();

    private static final Optional<LocalDate> NO_DATE = Optional.empty();
    private static final Optional<OffsetTime> NO_TIME = Optional.empty();
    private static final Optional<OffsetDateTime> NO_DATE_TIME = Optional.empty();

    @Test
    void aDateOutsideEachBoundIsWordedChronologically() {
        LocalDate limit = LocalDate.of(2025, 1, 1);
        refused(ATOMS.construct(new DateType(Optional.of(limit), NO_DATE, NO_DATE, NO_DATE)), "2024-12-31",
                "\"2024-12-31\" is before the minimum 2025-01-01", ">= 2025-01-01");
        refused(ATOMS.construct(new DateType(NO_DATE, Optional.of(limit), NO_DATE, NO_DATE)), "2025-01-01",
                "\"2025-01-01\" must be strictly greater than 2025-01-01", "> 2025-01-01");
        refused(ATOMS.construct(new DateType(NO_DATE, NO_DATE, Optional.of(limit), NO_DATE)), "2025-01-02",
                "\"2025-01-02\" is after the maximum 2025-01-01", "<= 2025-01-01");
        refused(ATOMS.construct(new DateType(NO_DATE, NO_DATE, NO_DATE, Optional.of(limit))), "2025-01-01",
                "\"2025-01-01\" must be strictly less than 2025-01-01", "< 2025-01-01");
    }

    @Test
    void aTimeOutsideEachBoundIsWordedWithTheBoundAsWritten() {
        OffsetTime limit = OffsetTime.parse("10:00:00+01:00");
        refused(ATOMS.construct(new TimeType(Optional.of(limit), NO_TIME, NO_TIME, NO_TIME,
                Optional.empty())), "08:59:59Z", "\"08:59:59Z\" is before the minimum 10:00+01:00", ">= 10:00+01:00");
        refused(ATOMS.construct(new TimeType(NO_TIME, Optional.of(limit), NO_TIME, NO_TIME,
                Optional.empty())), "09:00:00Z", "\"09:00:00Z\" must be strictly greater than 10:00+01:00",
                "> 10:00+01:00");
        refused(ATOMS.construct(new TimeType(NO_TIME, NO_TIME, Optional.of(limit), NO_TIME,
                Optional.empty())), "09:00:01Z", "\"09:00:01Z\" is after the maximum 10:00+01:00", "<= 10:00+01:00");
        refused(ATOMS.construct(new TimeType(NO_TIME, NO_TIME, NO_TIME, Optional.of(limit),
                Optional.empty())), "11:00:00+02:00", "\"11:00:00+02:00\" must be strictly less than 10:00+01:00",
                "< 10:00+01:00");
    }

    @Test
    void aDateTimeOutsideEachBoundIsWordedWithTheBoundAsWritten() {
        OffsetDateTime limit = OffsetDateTime.parse("2025-01-01T01:00:00+01:00");
        refused(ATOMS.construct(new DateTimeType(Optional.of(limit), NO_DATE_TIME,
                NO_DATE_TIME, NO_DATE_TIME, Optional.empty())), "2024-12-31T23:59:59Z",
                "\"2024-12-31T23:59:59Z\" is before the minimum 2025-01-01T01:00+01:00", ">= 2025-01-01T01:00+01:00");
        refused(ATOMS.construct(new DateTimeType(NO_DATE_TIME, Optional.of(limit),
                NO_DATE_TIME, NO_DATE_TIME, Optional.empty())), "2025-01-01T00:00:00Z",
                "\"2025-01-01T00:00:00Z\" must be strictly greater than 2025-01-01T01:00+01:00",
                "> 2025-01-01T01:00+01:00");
        refused(ATOMS.construct(new DateTimeType(NO_DATE_TIME, NO_DATE_TIME,
                Optional.of(limit), NO_DATE_TIME, Optional.empty())), "2025-01-01T00:00:01Z",
                "\"2025-01-01T00:00:01Z\" is after the maximum 2025-01-01T01:00+01:00", "<= 2025-01-01T01:00+01:00");
        refused(ATOMS.construct(new DateTimeType(NO_DATE_TIME, NO_DATE_TIME, NO_DATE_TIME,
                Optional.of(limit), Optional.empty())), "2025-01-01T00:00:00z",
                "\"2025-01-01T00:00:00z\" must be strictly less than 2025-01-01T01:00+01:00",
                "< 2025-01-01T01:00+01:00");
    }

    @Test
    void aValueOffTheFractionGridIsWordedByItsFamily() {
        refused(ATOMS.construct(new TimeType(NO_TIME, NO_TIME, Optional.of(3L))),
                "10:15:30.1234Z",
                "\"10:15:30.1234Z\" is not a whole number of 10^-3 seconds, which is the resolution this time admits",
                "a whole number of 10^-3 seconds");
        refused(ATOMS.construct(new DateTimeType(NO_DATE_TIME, NO_DATE_TIME,
                Optional.of(0L))), "2025-03-13T10:15:30.5Z", "\"2025-03-13T10:15:30.5Z\" is not a whole number of "
                + "10^-0 seconds, which is the resolution this datetime admits", "a whole number of 10^-0 seconds");
    }

    /** The grid is judged before the bounds, so a value breaking both is refused for its fraction. */
    @Test
    void theFractionIsJudgedBeforeTheBounds() {
        refused(ATOMS.construct(new TimeType(Optional.of(OffsetTime.parse("12:00:00Z")),
                NO_TIME, Optional.of(1L))), "10:00:00.25Z",
                "\"10:00:00.25Z\" is not a whole number of 10^-1 seconds, which is the resolution this time admits",
                "a whole number of 10^-1 seconds");
    }

    @Test
    void aTokenNotOfTheFormIsWordedByItsShape() {
        refused(ATOMS.instance("date"), "2025-3-13",
                "\"2025-3-13\" is not a valid date -- expected RFC 3339 full-date, YYYY-MM-DD (§5.4)",
                "an RFC 3339 full-date");
        refused(ATOMS.instance("time"), "10:15:30",
                "\"10:15:30\" is not a valid time -- expected RFC 3339 full-time, HH:MM:SS[.fraction](Z|+HH:MM) (§5.4)",
                "an RFC 3339 full-time");
        refused(ATOMS.instance("datetime"), "2025-03-13 10:15:30Z",
                "\"2025-03-13 10:15:30Z\" is not a valid datetime -- expected RFC 3339 date-time, "
                        + "YYYY-MM-DDTHH:MM:SS[.fraction](Z|+HH:MM) (§5.4)", "an RFC 3339 date-time");
    }

    /** A token out of form is refused for its form whatever its fields hold. */
    @Test
    void aTokenOutOfFormWithAFieldOutOfRangeIsWordedByItsShape() {
        refused(ATOMS.instance("date"), "2025-13-01x",
                "\"2025-13-01x\" is not a valid date -- expected RFC 3339 full-date, YYYY-MM-DD (§5.4)",
                "an RFC 3339 full-date");
        refused(ATOMS.instance("time"), "24:00:00.1234567890",
                "\"24:00:00.1234567890\" is not a valid time -- expected RFC 3339 full-time, "
                        + "HH:MM:SS[.fraction](Z|+HH:MM) (§5.4)", "an RFC 3339 full-time");
    }

    @Test
    void aFractionFinerThanANanosecondIsWordedByItsDigits() {
        refused(ATOMS.instance("time"), "24:00:00.1234567890Z",
                "\"24:00:00.1234567890Z\" states 10 fractional-second digits, where a time carries at most 9 -- one "
                        + "nanosecond is the finest resolution the value space admits (§5.5)",
                "at most 9 fractional-second digits");
        refused(ATOMS.instance("datetime"), "2025-02-30T10:15:30.000000000000Z",
                "\"2025-02-30T10:15:30.000000000000Z\" states 12 fractional-second digits, where a datetime carries at "
                        + "most 9 -- one nanosecond is the finest resolution the value space admits (§5.5)",
                "at most 9 fractional-second digits");
    }

    /** A token of the form whose field is out of range keeps the prefix; what follows it is the reason's. */
    @Test
    void aFieldOutOfRangeIsAParseErrorUnderTheFamilysPrefix() {
        prefixed(ATOMS.instance("date"), "2023-02-29", "\"2023-02-29\" is not a valid date (§5.4): ",
                "an RFC 3339 full-date");
        prefixed(ATOMS.instance("time"), "23:59:60Z", "\"23:59:60Z\" is not a valid time (§5.4): ",
                "an RFC 3339 full-time");
        prefixed(ATOMS.instance("time"), "10:00:00+24:00",
                "\"10:00:00+24:00\" is not a valid time (§5.4): ", "an RFC 3339 full-time");
        prefixed(ATOMS.instance("datetime"), "2025-01-01T24:00:00Z",
                "\"2025-01-01T24:00:00Z\" is not a valid datetime (§5.4): ", "an RFC 3339 date-time");
    }

    @Test
    void aSliceInTheMiddleOfALongerTextReadsAsThatTextAlone() {
        RuntimeAtom<?, ?> millis = ATOMS.construct(new DateTimeType(NO_DATE_TIME, NO_DATE_TIME, NO_DATE_TIME,
                NO_DATE_TIME, Optional.of(3L)));
        RuntimeAtom<?, ?> quarterHours = ATOMS.construct(new DurationType(Optional.empty(),
                Optional.of(Duration.ofHours(1)), Optional.of(Duration.ofDays(1)), Optional.empty(), Optional.of(1L),
                Optional.of(Duration.ofMinutes(15))));
        RuntimeAtom<?, ?> quarters = ATOMS.construct(new PeriodType(Optional.empty(), Optional.of(Period.ZERO),
                Optional.of(Period.ofYears(10)), Optional.empty(), Optional.of(Period.ofMonths(3))));
        RuntimeAtom<?, ?> fromNewYear = ATOMS.construct(new DateType(Optional.of(LocalDate.of(2025, 1, 1)), NO_DATE,
                NO_DATE, NO_DATE));
        Object[][] cases = {
            {ATOMS.instance("date"), "2024-02-29"}, {ATOMS.instance("date"), "2024-02-30"},
            {ATOMS.instance("date"), "2024-2-29"}, {fromNewYear, "2024-12-31"},
            {ATOMS.instance("time"), "10:15:30.5+05:30"}, {ATOMS.instance("time"), "10:00:00+24:00"},
            {ATOMS.instance("time"), "10:15:30.1234567890Z"},
            {ATOMS.instance("datetime"), "2026-01-01T00:00:00Z"}, {millis, "2026-01-01T00:00:00.1234Z"},
            {ATOMS.instance("datetime"), "2026-01-01T00:00:00.1234567890Z"},
            {ATOMS.instance("duration"), "PT1H30M"}, {ATOMS.instance("duration"), "P1M"},
            {ATOMS.instance("duration"), "P"}, {ATOMS.instance("duration"), "PT2562047788015215H"},
            {quarterHours, "PT1H10M"}, {quarterHours, "PT30M"}, {quarterHours, "PT1H30M0.05S"},
            {ATOMS.instance("period"), "P1Y6M"}, {ATOMS.instance("period"), "P1M15D"},
            {ATOMS.instance("period"), "P2147483648M"}, {quarters, "P1Y1M"}, {quarters, "P11Y"}};
        for (Object[] c : cases) {
            RuntimeAtom<?, ?> atom = (RuntimeAtom<?, ?>) c[0];
            String text = (String) c[1];
            String longer = "t=" + text + ";";
            Object whole;
            try {
                whole = atom.read(text);
            } catch (RuntimeException refused) {
                RuntimeException slice = assertThrows(RuntimeException.class,
                        () -> atom.read(longer, 2, 2 + text.length()), text);
                assertEquals(refused.getClass(), slice.getClass(), text);
                assertEquals(refused.getMessage(), slice.getMessage(), text);
                continue;
            }
            assertEquals(whole, atom.read(longer, 2, 2 + text.length()), text);
        }
    }

    private static void refused(RuntimeAtom<?, ?> type, String text, String message, String expected) {
        AtomTypeException thrown = assertThrows(AtomTypeException.class, () -> type.read(text));
        assertEquals(message, thrown.getMessage());
        assertEquals(expected, thrown.expected());
        boolean validation = message.contains(" before ") || message.contains(" after ")
                || message.contains(" strictly ") || message.contains(" whole number ");
        assertEquals(validation ? AtomValidationException.class : AtomParseException.class, thrown.getClass());
    }

    private static void prefixed(RuntimeAtom<?, ?> type, String text, String prefix, String expected) {
        AtomParseException thrown = assertThrows(AtomParseException.class, () -> type.read(text));
        assertTrue(thrown.getMessage().startsWith(prefix), thrown.getMessage());
        assertEquals(expected, thrown.expected());
    }
}
