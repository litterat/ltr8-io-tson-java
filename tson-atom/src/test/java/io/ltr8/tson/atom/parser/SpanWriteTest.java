package io.ltr8.tson.atom.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.base.WriteException;
import java.time.Duration;
import java.time.Period;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * What {@code write} gives is text the same atom reads back to the same value, or a {@link WriteException}: a duration
 * in [TSON-DATA] §5.4's {@code PTnHnMnS}, a period as years and months.
 */
class SpanWriteTest {

    private static final Duration WIDEST = Duration.ofSeconds(9_223_372_036L, 854_775_807);

    static Stream<Arguments> written() {
        return Stream.of(
                Arguments.of(DurationParser.UNCONSTRAINED, Duration.ZERO, "PT0S"),
                Arguments.of(DurationParser.UNCONSTRAINED, Duration.ofMinutes(90), "PT1H30M"),
                Arguments.of(DurationParser.UNCONSTRAINED, Duration.ofDays(21), "PT504H"),
                Arguments.of(DurationParser.UNCONSTRAINED, Duration.ofSeconds(3630), "PT1H30S"),
                Arguments.of(DurationParser.UNCONSTRAINED, Duration.ofHours(-1), "-PT1H"),
                Arguments.of(DurationParser.UNCONSTRAINED, Duration.ofMillis(500), "PT0.5S"),
                Arguments.of(DurationParser.UNCONSTRAINED, Duration.ofMillis(-1500), "-PT1.5S"),
                Arguments.of(DurationParser.UNCONSTRAINED, Duration.ofNanos(1), "PT0.000000001S"),
                Arguments.of(DurationParser.UNCONSTRAINED, WIDEST, "PT2562047H47M16.854775807S"),
                Arguments.of(DurationParser.UNCONSTRAINED, WIDEST.negated(), "-PT2562047H47M16.854775807S"),
                Arguments.of(PeriodParser.UNCONSTRAINED, Period.ZERO, "P0M"),
                Arguments.of(PeriodParser.UNCONSTRAINED, Period.ofYears(1), "P1Y"),
                Arguments.of(PeriodParser.UNCONSTRAINED, Period.of(1, 6, 0), "P1Y6M"),
                Arguments.of(PeriodParser.UNCONSTRAINED, Period.ofMonths(-3), "-P3M"),
                Arguments.of(PeriodParser.UNCONSTRAINED, Period.ofMonths(Integer.MAX_VALUE).normalized(),
                        "P178956970Y7M"),
                Arguments.of(PeriodParser.UNCONSTRAINED, Period.ofMonths(Integer.MIN_VALUE).normalized(),
                        "-P178956970Y8M"));
    }

    @ParameterizedTest
    @MethodSource("written")
    <T> void aValueIsWrittenAsTextItsAtomReadsBackToIt(AtomType<T> atom, T value, String text) {
        assertEquals(text, atom.write(value));
        assertEquals(value, atom.read(atom.write(value)));
    }

    /** A period's value is its months, so {@code P18M} written is {@code P1Y6M}, which reads to the same months. */
    @Test
    void aPeriodIsWrittenByItsMonths() {
        assertEquals("P1Y6M", PeriodParser.UNCONSTRAINED.write(Period.ofMonths(18)));
        assertEquals("P11M", PeriodParser.UNCONSTRAINED.write(Period.of(1, -1, 0)));
    }

    static Stream<Arguments> unwritable() {
        return Stream.of(
                Arguments.of(DurationParser.UNCONSTRAINED, WIDEST.plusNanos(1)),
                Arguments.of(DurationParser.UNCONSTRAINED, WIDEST.negated().minusNanos(1)),
                Arguments.of(DurationParser.UNCONSTRAINED, Duration.ofSeconds(Long.MAX_VALUE, 999_999_999)),
                Arguments.of(DurationParser.UNCONSTRAINED, Duration.ofSeconds(Long.MIN_VALUE)),
                Arguments.of(DurationParser.UNCONSTRAINED, Duration.ofDays(400_000)),
                Arguments.of(PeriodParser.UNCONSTRAINED, Period.ofDays(3)),
                Arguments.of(PeriodParser.UNCONSTRAINED, Period.of(1, 2, 3)),
                Arguments.of(PeriodParser.UNCONSTRAINED, Period.of(1, Integer.MAX_VALUE, 0)),
                Arguments.of(PeriodParser.UNCONSTRAINED, Period.of(Integer.MAX_VALUE, Integer.MAX_VALUE, 0)),
                Arguments.of(PeriodParser.UNCONSTRAINED, Period.of(Integer.MIN_VALUE, -1, 0)));
    }

    /** No text of the form spells a duration past 2^63 - 1 nanoseconds, a period's days, or months past an int. */
    @ParameterizedTest
    @MethodSource("unwritable")
    <T> void aValueTheFormCannotSpellIsRefused(AtomType<T> atom, T value) {
        assertThrows(WriteException.class, () -> atom.write(value), () -> "written: " + atom.write(value));
    }

    @Test
    void theRefusalNamesTheValueAndWhatTheFormCannotWrite() {
        assertEquals("'PT2562047H47M16.854775808S' cannot be written as a duration (§5.4): its magnitude is past "
                + "9223372036.854775807 seconds, the widest a duration has", assertThrows(WriteException.class,
                        () -> DurationParser.UNCONSTRAINED.write(WIDEST.plusNanos(1))).getMessage());
        assertEquals("'P3D' cannot be written as a period (§5.4): a period is a number of months, and this one has "
                + "days", assertThrows(WriteException.class,
                        () -> PeriodParser.UNCONSTRAINED.write(Period.ofDays(3))).getMessage());
        assertEquals("'P2147483647Y2147483647M' cannot be written as a period (§5.4): its months are outside "
                + "-2147483648 to 2147483647, the months a period is read to", assertThrows(WriteException.class,
                        () -> PeriodParser.UNCONSTRAINED.write(Period.of(Integer.MAX_VALUE, Integer.MAX_VALUE, 0)))
                        .getMessage());
    }
}
