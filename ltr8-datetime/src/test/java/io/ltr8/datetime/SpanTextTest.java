package io.ltr8.datetime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.datetime.SpanTextException.Reason;
import java.time.Duration;
import java.time.Period;
import java.time.temporal.TemporalAmount;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** {@code text} writes what {@code parse} reads back to the same value, or refuses the value. */
class SpanTextTest {

    private static final Duration LONGEST = Duration.ofNanos(Long.MAX_VALUE);

    static Stream<Arguments> durations() {
        return Stream.of(
                Arguments.of(Duration.ZERO, "PT0S"),
                Arguments.of(Duration.ofMinutes(90), "PT1H30M"),
                Arguments.of(Duration.ofDays(21), "PT504H"),
                Arguments.of(Duration.ofDays(9).plusHours(1), "PT217H"),
                Arguments.of(Duration.ofSeconds(3630), "PT1H30S"),
                Arguments.of(Duration.ofSeconds(61), "PT1M1S"),
                Arguments.of(Duration.ofHours(-1), "-PT1H"),
                Arguments.of(Duration.ofMillis(500), "PT0.5S"),
                Arguments.of(Duration.ofMillis(-1500), "-PT1.5S"),
                Arguments.of(Duration.ofNanos(1), "PT0.000000001S"),
                Arguments.of(Duration.ofNanos(-10), "-PT0.00000001S"),
                Arguments.of(Duration.ofSeconds(10, 120_000_000), "PT10.12S"),
                Arguments.of(Duration.ofHours(100).plusNanos(1), "PT100H0.000000001S"),
                Arguments.of(LONGEST, "PT2562047H47M16.854775807S"),
                Arguments.of(LONGEST.negated(), "-PT2562047H47M16.854775807S"));
    }

    static Stream<Arguments> periods() {
        return Stream.of(
                Arguments.of(Period.ZERO, "P0M"),
                Arguments.of(Period.ofYears(1), "P1Y"),
                Arguments.of(Period.ofMonths(12), "P1Y"),
                Arguments.of(Period.ofMonths(18), "P1Y6M"),
                Arguments.of(Period.of(2, -6, 0), "P1Y6M"),
                Arguments.of(Period.ofMonths(6), "P6M"),
                Arguments.of(Period.ofMonths(-3), "-P3M"),
                Arguments.of(Period.of(-1, -6, 0), "-P1Y6M"),
                Arguments.of(Period.ofMonths(Integer.MAX_VALUE), "P178956970Y7M"),
                Arguments.of(Period.ofMonths(Integer.MIN_VALUE), "-P178956970Y8M"),
                Arguments.of(Period.of(178_956_970, 7, 0), "P178956970Y7M"));
    }

    @ParameterizedTest
    @MethodSource("durations")
    void aDurationIsWrittenAsTextReadBackToIt(Duration duration, String text) {
        assertEquals(text, Durations.text(duration));
        assertEquals(duration, Durations.parse(Durations.text(duration)));
    }

    /** What is read back is the period's months, as {@link Period#normalized()} states them. */
    @ParameterizedTest
    @MethodSource("periods")
    void aPeriodIsWrittenByItsMonthsAndReadBackToThem(Period period, String text) {
        assertEquals(text, Periods.text(period));
        assertEquals(period.normalized(), Periods.parse(Periods.text(period)));
    }

    static Stream<Arguments> unwritable() {
        return Stream.of(
                Arguments.of(LONGEST.plusNanos(1), Reason.MAGNITUDE),
                Arguments.of(LONGEST.negated().minusNanos(1), Reason.MAGNITUDE),
                Arguments.of(Duration.ofSeconds(Long.MAX_VALUE, 999_999_999), Reason.MAGNITUDE),
                Arguments.of(Duration.ofSeconds(Long.MIN_VALUE), Reason.MAGNITUDE),
                Arguments.of(Duration.ofDays(400_000), Reason.MAGNITUDE),
                Arguments.of(Period.ofDays(3), Reason.DAYS),
                Arguments.of(Period.of(1, 2, -3), Reason.DAYS),
                Arguments.of(Period.of(Integer.MAX_VALUE, Integer.MAX_VALUE, 1), Reason.DAYS),
                Arguments.of(Period.of(1, Integer.MAX_VALUE, 0), Reason.MONTHS_RANGE),
                Arguments.of(Period.of(Integer.MAX_VALUE, Integer.MAX_VALUE, 0), Reason.MONTHS_RANGE),
                Arguments.of(Period.of(-1, Integer.MIN_VALUE, 0), Reason.MONTHS_RANGE),
                Arguments.of(Period.ofYears(178_956_971), Reason.MONTHS_RANGE));
    }

    @ParameterizedTest
    @MethodSource("unwritable")
    void aValueTheFormCannotSpellIsRefusedForItsReason(TemporalAmount value, Reason reason) {
        SpanTextException thrown = assertThrows(SpanTextException.class, () -> {
            if (value instanceof Duration duration) {
                Durations.text(duration);
            } else {
                Periods.text((Period) value);
            }
        });
        assertEquals(reason, thrown.reason());
        assertSame(value, thrown.value());
    }

    @Test
    void theRefusalNamesTheValueAndWhatTheFormCannotSpell() {
        assertEquals("P3D has no text of the form: it has days, where the form's period is a number of months",
                assertThrows(SpanTextException.class, () -> Periods.text(Period.ofDays(3))).getMessage());
        assertEquals("PT2562047H47M16.854775808S has no text of the form: its magnitude is past 2^63 - 1 "
                + "nanoseconds", assertThrows(SpanTextException.class,
                        () -> Durations.text(LONGEST.plusNanos(1))).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class, () -> Durations.parse(null)).getMessage());
        assertEquals("duration", assertThrows(NullPointerException.class, () -> Durations.text(null)).getMessage());
        assertEquals("period", assertThrows(NullPointerException.class, () -> Periods.text(null)).getMessage());
    }

    @Test
    void everyDurationInTheMagnitudeIsWrittenAndReadBack() {
        Random random = new Random(1278);
        for (int n = 0; n < 100_000; n++) {
            long nanos = switch (random.nextInt(4)) {
                case 0 -> random.nextLong();
                case 1 -> random.nextLong() % 1_000_000_000_000L;
                case 2 -> (random.nextLong() % 10_000_000L) * 1_000_000_000L;
                default -> random.nextInt(1_000_000) * (long) Math.pow(10, random.nextInt(10));
            };
            if (nanos == Long.MIN_VALUE) {
                continue;
            }
            Duration duration = Duration.ofNanos(nanos);
            assertEquals(duration, Durations.parse(Durations.text(duration)), duration::toString);
        }
    }

    @Test
    void everyPeriodOfAnIntOfMonthsIsWrittenAndReadBack() {
        Random random = new Random(3339);
        for (int n = 0; n < 100_000; n++) {
            Period period = random.nextBoolean() ? Period.ofMonths(random.nextInt())
                    : Period.of(random.nextInt(2_000_001) - 1_000_000, random.nextInt(2_001) - 1_000, 0);
            assertEquals(period.normalized(), Periods.parse(Periods.text(period)), period::toString);
        }
    }
}
