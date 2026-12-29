package io.ltr8.tson.temporal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.RuntimeAtom;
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

    private static final AtomConstructors ATOMS = TsonTemporal.LIBRARY.atoms().constructors();
    private static final RuntimeAtom<?, ?> DURATION = ATOMS.instance("duration");
    private static final RuntimeAtom<?, ?> PERIOD = ATOMS.instance("period");

    private static final Duration WIDEST = Duration.ofSeconds(9_223_372_036L, 854_775_807);

    static Stream<Arguments> written() {
        return Stream.of(
                Arguments.of(DURATION, Duration.ZERO, "PT0S"),
                Arguments.of(DURATION, Duration.ofMinutes(90), "PT1H30M"),
                Arguments.of(DURATION, Duration.ofDays(21), "PT504H"),
                Arguments.of(DURATION, Duration.ofSeconds(3630), "PT1H30S"),
                Arguments.of(DURATION, Duration.ofHours(-1), "-PT1H"),
                Arguments.of(DURATION, Duration.ofMillis(500), "PT0.5S"),
                Arguments.of(DURATION, Duration.ofMillis(-1500), "-PT1.5S"),
                Arguments.of(DURATION, Duration.ofNanos(1), "PT0.000000001S"),
                Arguments.of(DURATION, WIDEST, "PT2562047H47M16.854775807S"),
                Arguments.of(DURATION, WIDEST.negated(), "-PT2562047H47M16.854775807S"),
                Arguments.of(PERIOD, Period.ZERO, "P0M"),
                Arguments.of(PERIOD, Period.ofYears(1), "P1Y"),
                Arguments.of(PERIOD, Period.of(1, 6, 0), "P1Y6M"),
                Arguments.of(PERIOD, Period.ofMonths(-3), "-P3M"),
                Arguments.of(PERIOD, Period.ofMonths(Integer.MAX_VALUE).normalized(),
                        "P178956970Y7M"),
                Arguments.of(PERIOD, Period.ofMonths(Integer.MIN_VALUE).normalized(),
                        "-P178956970Y8M"));
    }

    @ParameterizedTest
    @MethodSource("written")
    void aValueIsWrittenAsTextItsAtomReadsBackToIt(RuntimeAtom<?, ?> atom, Object value, String text) {
        assertEquals(text, written(atom, value));
        assertEquals(value, atom.read(written(atom, value)));
    }

    /** A period's value is its months, so {@code P18M} written is {@code P1Y6M}, which reads to the same months. */
    @Test
    void aPeriodIsWrittenByItsMonths() {
        assertEquals("P1Y6M", written(PERIOD, Period.ofMonths(18)));
        assertEquals("P11M", written(PERIOD, Period.of(1, -1, 0)));
    }

    static Stream<Arguments> unwritable() {
        return Stream.of(
                Arguments.of(DURATION, WIDEST.plusNanos(1)),
                Arguments.of(DURATION, WIDEST.negated().minusNanos(1)),
                Arguments.of(DURATION, Duration.ofSeconds(Long.MAX_VALUE, 999_999_999)),
                Arguments.of(DURATION, Duration.ofSeconds(Long.MIN_VALUE)),
                Arguments.of(DURATION, Duration.ofDays(400_000)),
                Arguments.of(PERIOD, Period.ofDays(3)),
                Arguments.of(PERIOD, Period.of(1, 2, 3)),
                Arguments.of(PERIOD, Period.of(1, Integer.MAX_VALUE, 0)),
                Arguments.of(PERIOD, Period.of(Integer.MAX_VALUE, Integer.MAX_VALUE, 0)),
                Arguments.of(PERIOD, Period.of(Integer.MIN_VALUE, -1, 0)));
    }

    /** No text of the form spells a duration past 2^63 - 1 nanoseconds, a period's days, or months past an int. */
    @ParameterizedTest
    @MethodSource("unwritable")
    void aValueTheFormCannotSpellIsRefused(RuntimeAtom<?, ?> atom, Object value) {
        assertThrows(WriteException.class, () -> written(atom, value), () -> "written: " + written(atom, value));
    }

    @SuppressWarnings("unchecked") // each source pairs an atom with a value of its natural type
    private static <T> String written(RuntimeAtom<?, T> atom, Object value) {
        StringBuilder sink = new StringBuilder();
        atom.write(sink, (T) value);
        return sink.toString();
    }
}
