package io.ltr8.tson.temporal.schema;

import io.ltr8.tson.schema.meta.Atom;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Atom#coherenceCheck} for the five temporal families: does a single declared body's own facets contradict
 * each other? Every test asserts the coherent case too, a check firing on a valid body being worse than one that
 * never fires.
 */
class TemporalCoherenceTest {

    private static Optional<Long> some(long value) {
        return Optional.of(value);
    }

    private static void assertCoherent(Atom atom) {
        assertEquals(List.of(), atom.coherenceCheck(), atom + " should be coherent");
    }

    private static void assertViolation(Atom atom, String fragment) {
        List<String> violations = atom.coherenceCheck();
        assertTrue(violations.stream().anyMatch(v -> v.contains(fragment)),
                () -> "expected a violation containing '" + fragment + "', got " + violations);
    }

    /** An incoherence needs two present facets, so every unconstrained instance is coherent by construction. */
    @Test
    void everyUnconstrainedInstanceIsCoherent() {
        assertCoherent(DateType.UNCONSTRAINED);
        assertCoherent(TimeType.UNCONSTRAINED);
        assertCoherent(DateTimeType.UNCONSTRAINED);
        assertCoherent(DurationType.UNCONSTRAINED);
        assertCoherent(PeriodType.UNCONSTRAINED);
    }


    @Test
    void temporalFamiliesRejectACeilingBelowTheirFloor() {
        assertViolation(new DateType(Optional.of(LocalDate.of(2030, 1, 1)), Optional.of(LocalDate.of(2020, 1, 1))),
                "min 2030-01-01 is above max 2020-01-01");
        assertCoherent(new DateType(Optional.of(LocalDate.of(2020, 1, 1)), Optional.of(LocalDate.of(2030, 1, 1))));

        assertViolation(new TimeType(Optional.of(OffsetTime.of(18, 0, 0, 0, ZoneOffset.UTC)),
                Optional.of(OffsetTime.of(9, 0, 0, 0, ZoneOffset.UTC))), "is above max");

        assertViolation(new DateTimeType(
                Optional.of(OffsetDateTime.of(2030, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC)),
                Optional.of(OffsetDateTime.of(2020, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC))), "is above max");
    }

    /**
     * Bounds written in two different offsets are comparable rather than incomparable, so the check judges
     * them instead of waving them through. Both pairs read backwards on their local times alone, and the
     * offsets are what decide them: 09:00+02:00 is 07:00 UTC, genuinely before the 08:00 UTC ceiling, while 08:00+02:00 is
     * 06:00 UTC, genuinely after the 09:00 UTC floor.
     */
    @Test
    void timeBoundsInDifferentOffsetsAreStillJudged() {
        assertCoherent(new TimeType(Optional.of(OffsetTime.of(9, 0, 0, 0, ZoneOffset.ofHours(2))),
                Optional.of(OffsetTime.of(8, 0, 0, 0, ZoneOffset.UTC))));
        assertViolation(new TimeType(Optional.of(OffsetTime.of(9, 0, 0, 0, ZoneOffset.UTC)),
                Optional.of(OffsetTime.of(8, 0, 0, 0, ZoneOffset.ofHours(2)))), "is above max");
    }

    /** The offset is a spelling (§5.5), so a floor and a ceiling at one instant pin it whatever each is written in. */
    @Test
    void aRangePinningOneInstantInTwoOffsetsIsCoherent() {
        assertCoherent(new TimeType(Optional.of(OffsetTime.parse("11:00:00+01:00")),
                Optional.of(OffsetTime.parse("10:00:00Z"))));
        assertCoherent(new TimeType(Optional.of(OffsetTime.parse("23:30:00-02:00")),
                Optional.of(OffsetTime.parse("01:30:00Z"))));
        assertCoherent(new DateTimeType(Optional.of(OffsetDateTime.parse("2026-01-01T11:00:00+01:00")),
                Optional.of(OffsetDateTime.parse("2026-01-01T10:00:00Z"))));
    }

    @Test
    void anInversionAcrossOffsetsIsRefusedWhereTheLocalTimesReadInOrder() {
        // 10:00+02:00 is 08:00 UTC, before the 09:00 UTC floor.
        assertViolation(new TimeType(Optional.of(OffsetTime.parse("09:00:00Z")),
                Optional.of(OffsetTime.parse("10:00:00+02:00"))), "is above max");
        assertViolation(new DateTimeType(Optional.of(OffsetDateTime.parse("2026-01-01T09:00:00Z")),
                Optional.of(OffsetDateTime.parse("2026-01-01T10:00:00+02:00"))), "is above max");
        assertViolation(new TimeType(Optional.empty(), Optional.of(OffsetTime.parse("11:00:00+01:00")),
                Optional.of(OffsetTime.parse("10:00:00Z")), Optional.empty(), Optional.empty()),
                "which one of them excludes");
        assertViolation(new DateTimeType(Optional.of(OffsetDateTime.parse("2026-01-01T11:00:00+01:00")), Optional.empty(),
                Optional.empty(), Optional.of(OffsetDateTime.parse("2026-01-01T10:00:00Z")), Optional.empty()),
                "which one of them excludes");
    }

    /**
     * The family that used to be the one exception. Its bounds went unjudged while a duration could carry
     * calendar components: {@code P1M} against {@code P30D} has no answer, a month having no fixed length,
     * so the pair could not be ordered and the facets it declared were decoration. Splitting the calendar
     * half into {@code period} left every duration a fixed number of seconds, and the ordinary range check
     * applies to both.
     */
    @Test
    void durationBoundsAreJudgedNowThatTheValueSpaceIsOrdered() {
        assertCoherent(new DurationType(Optional.of(Duration.ofDays(1)), Optional.of(Duration.ofDays(30))));
        assertViolation(new DurationType(Optional.of(Duration.ofDays(30)), Optional.of(Duration.ofDays(1))),
                "is above");
    }

    @Test
    void everyFractionalSecondFamilyRefusesFractionDigitsFinerThanANanosecond() {
        assertCoherent(new TimeType(Optional.empty(), Optional.empty(), some(9)));
        assertViolation(new TimeType(Optional.empty(), Optional.empty(), some(10)), "fraction_digits 10");
        assertCoherent(new DateTimeType(Optional.empty(), Optional.empty(), some(9)));
        assertViolation(new DateTimeType(Optional.empty(), Optional.empty(), some(10)), "fraction_digits 10");
        assertCoherent(new DurationType(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                some(9), Optional.empty()));
        assertViolation(new DurationType(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                some(10), Optional.empty()), "fraction_digits 10");
    }

    /** And the calendar half, on the months it denotes -- {@code P1Y} is above {@code P6M}. */
    @Test
    void periodBoundsAreJudgedOnMonths() {
        assertCoherent(new PeriodType(Optional.of(Period.ofMonths(6)), Optional.of(Period.ofYears(1))));
        assertViolation(new PeriodType(Optional.of(Period.ofYears(1)), Optional.of(Period.ofMonths(6))),
                "is above");
    }

    @Test
    void aPeriodFacetWithDaysIsRefusedRatherThanComparedAsItsMonths() {
        assertEquals(List.of("min P1M3D has days, where a period is a number of months"),
                new PeriodType(Optional.of(Period.of(0, 1, 3)), Optional.empty()).coherenceCheck());
        assertEquals(List.of("multiple_of P3D has days, where a period is a number of months"),
                new PeriodType(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                        Optional.of(Period.ofDays(3))).coherenceCheck().subList(0, 1));
        assertViolation(new PeriodType(Optional.empty(), Optional.of(Period.ofDays(-1)), Optional.empty(),
                Optional.of(Period.of(1, 0, 1)), Optional.empty()), "exclusive_max P1Y1D has days");
    }

    @Test
    void aDurationBoundPastTheMagnitudeIsReportedAtEitherEndWithoutThrowing() {
        Duration widest = Duration.ofNanos(Long.MAX_VALUE);
        assertCoherent(new DurationType(Optional.of(widest.negated()), Optional.of(widest)));
        assertViolation(new DurationType(Optional.of(Duration.ofSeconds(Long.MIN_VALUE)), Optional.empty()),
                "min PT-2562047788015215H-30M-8S is longer than the widest duration there is");
        assertViolation(new DurationType(Optional.of(widest.negated().minusNanos(1)), Optional.empty()),
                "is longer than the widest duration there is");
        assertViolation(new DurationType(Optional.empty(), Optional.of(widest.plusNanos(1))),
                "max PT2562047H47M16.854775808S is longer than the widest duration there is");
    }
}
