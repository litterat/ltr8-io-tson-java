package io.ltr8.datetime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Period;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class SpanConfigurableParserTest {

    @Test
    void theReadyMadeParsersSetNoOptionAndAdmitEveryValue() {
        assertEquals(List.of(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                OptionalInt.empty(), Optional.empty()), List.of(DurationParser.ANY.min(),
                DurationParser.ANY.exclusiveMin(), DurationParser.ANY.max(), DurationParser.ANY.exclusiveMax(),
                DurationParser.ANY.fractionDigits(), DurationParser.ANY.multipleOf()));
        assertEquals(List.of(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty()), List.of(PeriodParser.ANY.min(), PeriodParser.ANY.exclusiveMin(),
                PeriodParser.ANY.max(), PeriodParser.ANY.exclusiveMax(), PeriodParser.ANY.multipleOf()));
        assertEquals(Duration.ofNanos(-Long.MAX_VALUE), DurationParser.ANY.parse("-PT9223372036.854775807S"));
        assertEquals(Period.ofMonths(Integer.MIN_VALUE).normalized(), PeriodParser.ANY.parse("-P2147483648M"));
    }

    @Test
    void theAccessorsAnswerTheOptionsGiven() {
        DurationParser durations = Durations.parser().exclusiveMin(Duration.ZERO).max(Duration.ofHours(1))
                .fractionDigits(3).multipleOf(Duration.ofMinutes(1)).multipleOf(Duration.ofMinutes(15)).build();
        assertEquals(List.of(Optional.empty(), Optional.of(Duration.ZERO), Optional.of(Duration.ofHours(1)),
                Optional.empty(), OptionalInt.of(3), Optional.of(Duration.ofMinutes(15))), List.of(durations.min(),
                durations.exclusiveMin(), durations.max(), durations.exclusiveMax(), durations.fractionDigits(),
                durations.multipleOf()));
        PeriodParser periods = Periods.parser().min(Period.ofMonths(1)).exclusiveMax(Period.ofYears(2))
                .multipleOf(Period.ofMonths(3)).build();
        assertEquals(List.of(Optional.of(Period.ofMonths(1)), Optional.empty(), Optional.empty(),
                Optional.of(Period.ofYears(2)), Optional.of(Period.ofMonths(3))), List.of(periods.min(),
                periods.exclusiveMin(), periods.max(), periods.exclusiveMax(), periods.multipleOf()));
    }

    @Test
    void eachDurationOptionRefusesAtItsEdge() {
        Duration hour = Duration.ofHours(1);
        DurationParser min = Durations.parser().min(hour).build();
        DurationParser exclusiveMin = Durations.parser().exclusiveMin(hour).build();
        DurationParser max = Durations.parser().max(hour).build();
        DurationParser exclusiveMax = Durations.parser().exclusiveMax(hour).build();
        assertEquals(hour, min.parse("PT60M"));
        assertDuration(min, "PT59M59.999999999S", DurationConstraintException.Constraint.MIN);
        assertDuration(min, "-PT2H", DurationConstraintException.Constraint.MIN);
        assertEquals(Duration.ofSeconds(3601), exclusiveMin.parse("PT3601S"));
        assertDuration(exclusiveMin, "PT1H", DurationConstraintException.Constraint.EXCLUSIVE_MIN);
        assertEquals(hour, max.parse("PT1H"));
        assertDuration(max, "P1D", DurationConstraintException.Constraint.MAX);
        assertEquals(Duration.ofMinutes(-90), exclusiveMax.parse("-PT90M"));
        assertDuration(exclusiveMax, "PT3600S", DurationConstraintException.Constraint.EXCLUSIVE_MAX);
    }

    /** {@code fractionDigits} constrains the value, {@code multipleOf} its magnitude, and each is judged in turn. */
    @Test
    void theGridAndTheStepJudgeTheValueInOrder() {
        DurationParser tenths = Durations.parser().fractionDigits(1).build();
        assertEquals(Duration.ofMillis(500), tenths.parse("PT0.50000S"));
        assertEquals(Duration.ofMillis(-500), tenths.parse("-PT0.5S"));
        assertDuration(tenths, "PT0.05S", DurationConstraintException.Constraint.FRACTION_DIGITS);
        DurationParser quarters = Durations.parser().multipleOf(Duration.ofMinutes(15)).build();
        assertEquals(Duration.ofMinutes(-30), quarters.parse("-PT30M"));
        assertDuration(quarters, "PT20M", DurationConstraintException.Constraint.MULTIPLE_OF);
        DurationParser all = Durations.parser().min(Duration.ofHours(1)).fractionDigits(0)
                .multipleOf(Duration.ofMinutes(15)).build();
        assertDuration(all, "PT1M0.5S", DurationConstraintException.Constraint.FRACTION_DIGITS);
        assertDuration(all, "PT1M", DurationConstraintException.Constraint.MIN);
        assertDuration(all, "PT61M", DurationConstraintException.Constraint.MULTIPLE_OF);
        assertEquals(Optional.of(DurationConstraintException.Constraint.MULTIPLE_OF),
                all.violation(Duration.ofMinutes(61)));
    }

    @Test
    void eachPeriodOptionComparesTheMonths() {
        PeriodParser atLeastAYear = Periods.parser().min(Period.ofMonths(12)).build();
        assertEquals(Period.ofYears(1), atLeastAYear.parse("P12M"));
        assertPeriod(atLeastAYear, "P11M", PeriodConstraintException.Constraint.MIN);
        assertPeriod(Periods.parser().exclusiveMin(Period.ofYears(1)).build(), "P12M",
                PeriodConstraintException.Constraint.EXCLUSIVE_MIN);
        assertPeriod(Periods.parser().max(Period.of(1, 6, 0)).build(), "P19M", PeriodConstraintException.Constraint.MAX);
        assertPeriod(Periods.parser().exclusiveMax(Period.ofMonths(-3)).build(), "-P3M",
                PeriodConstraintException.Constraint.EXCLUSIVE_MAX);
        PeriodParser quarters = Periods.parser().multipleOf(Period.ofMonths(3)).build();
        assertEquals(Period.of(-1, -6, 0), quarters.parse("-P18M"));
        assertPeriod(quarters, "P1Y1M", PeriodConstraintException.Constraint.MULTIPLE_OF);
        assertEquals(Optional.of(PeriodConstraintException.Constraint.MIN), atLeastAYear.violation(Period.ofMonths(11)));
        refused("period P1Y40D has days, where a period is a number of months",
                () -> atLeastAYear.violation(Period.of(1, 0, 40)));
    }

    @Test
    void theRefusalNamesTheOptionTheValueAndTheLimit() {
        DurationConstraintException duration = assertThrows(DurationConstraintException.class,
                () -> Durations.parser().multipleOf(Duration.ofMinutes(15)).build().parse("PT20M"));
        assertEquals(Duration.ofMinutes(20), duration.duration());
        assertEquals("PT20M is not a multiple of multipleOf PT15M", duration.getMessage());
        PeriodConstraintException period = assertThrows(PeriodConstraintException.class,
                () -> Periods.parser().min(Period.ofYears(1)).build().parse("P11M"));
        assertEquals(Period.ofMonths(11), period.period());
        assertEquals("P11M is before min P1Y", period.getMessage());
    }

    @Test
    void theBuilderRefusesOptionsThatAdmitNothingOrNoValueRead() {
        refused("min PT1H and exclusiveMin PT1H are both set, and a lower bound is one or the other",
                () -> Durations.parser().min(Duration.ofHours(1)).exclusiveMin(Duration.ofHours(1)).build());
        refused("min PT2H and max PT1H leave nothing between them: the lower is after the upper",
                () -> Durations.parser().min(Duration.ofHours(2)).max(Duration.ofHours(1)).build());
        refused("exclusiveMin P1Y and max P12M leave nothing between them: they are one value, which an exclusive "
                + "bound excludes", () -> Periods.parser().exclusiveMin(Period.ofYears(1)).max(Period.ofMonths(12))
                        .build());
        refused("fractionDigits is 10, outside 0 to 9, the fractional-second digits of a nanosecond",
                () -> Durations.parser().fractionDigits(10).build());
        refused("multipleOf PT0S is not greater than zero, and a step is",
                () -> Durations.parser().multipleOf(Duration.ZERO).build());
        refused("multipleOf PT-1H is not greater than zero, and a step is",
                () -> Durations.parser().multipleOf(Duration.ofHours(-1)).build());
        refused("multipleOf P-3M is not more than zero months, and a step is",
                () -> Periods.parser().multipleOf(Period.ofMonths(-3)).build());
        refused("multipleOf P3D has days, where a period is a number of months",
                () -> Periods.parser().multipleOf(Period.ofDays(3)).build());
        refused("min P1M3D has days, where a period is a number of months",
                () -> Periods.parser().min(Period.of(0, 1, 3)).build());
        refused("exclusiveMax P1Y-1D has days, where a period is a number of months",
                () -> Periods.parser().exclusiveMax(Period.of(1, 0, -1)).build());
        refused("min PT-2562047788015215H-30M-8S has a magnitude past 2^63 - 1 nanoseconds, which no duration read "
                + "has", () -> Durations.parser().min(Duration.ofSeconds(Long.MIN_VALUE)).build());
        refused("multipleOf PT2562047H47M16.854775808S has a magnitude past 2^63 - 1 nanoseconds, which no duration "
                + "read has", () -> Durations.parser().multipleOf(Duration.ofNanos(Long.MAX_VALUE).plusNanos(1))
                        .build());
        assertTrue(Durations.parser().min(Duration.ofHours(1)).max(Duration.ofHours(1)).build().isValid("PT1H"));
        assertFalse(Periods.parser().min(Period.ofYears(1)).max(Period.ofMonths(12)).build().isValid("P13M"));
        assertEquals("min", assertThrows(NullPointerException.class, () -> Durations.parser().min(null)).getMessage());
        assertEquals("multipleOf", assertThrows(NullPointerException.class,
                () -> Periods.parser().multipleOf(null)).getMessage());
    }

    private static void refused(String message, Runnable build) {
        assertEquals(message, assertThrows(IllegalArgumentException.class, build::run).getMessage());
    }

    private static void assertDuration(DurationParser parser, String text,
            DurationConstraintException.Constraint constraint) {
        DurationConstraintException thrown = assertThrows(DurationConstraintException.class, () -> parser.parse(text));
        assertEquals(constraint, thrown.constraint());
        assertEquals(Durations.parse(text), thrown.duration());
        assertEquals(Optional.of(constraint), parser.violation(Durations.parse(text)));
        assertFalse(parser.isValid(text));
        assertTrue(parser.tryParse(text).isEmpty());
    }

    private static void assertPeriod(PeriodParser parser, String text, PeriodConstraintException.Constraint constraint) {
        PeriodConstraintException thrown = assertThrows(PeriodConstraintException.class, () -> parser.parse(text));
        assertEquals(constraint, thrown.constraint());
        assertEquals(Periods.parse(text), thrown.period());
        assertEquals(Optional.of(constraint), parser.violation(Periods.parse(text)));
        assertFalse(parser.isValid(text));
        assertTrue(parser.tryParse(text).isEmpty());
    }
}
