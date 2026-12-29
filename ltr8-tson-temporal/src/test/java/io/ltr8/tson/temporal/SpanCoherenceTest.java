package io.ltr8.tson.temporal;

import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.temporal.schema.DurationType;
import io.ltr8.tson.temporal.schema.PeriodType;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Period;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * An atom is built from exactly the bodies {@code tson-schema}'s coherence admits: the library's builder refuses
 * what {@link DurationType#coherenceCheck} and {@link PeriodType#coherenceCheck} refuse, and nothing else: a duration
 * past the magnitude at either end, and a period with days, among them. A check reports and never throws.
 */
class SpanCoherenceTest {

    private static final AtomConstructors ATOMS = TsonTemporal.LIBRARY.atoms().constructors();

    private static final Duration LONGEST = Duration.ofNanos(Long.MAX_VALUE);
    private static final List<Duration> DURATIONS = List.of(Duration.ZERO, Duration.ofMinutes(15),
            Duration.ofMinutes(30), Duration.ofHours(1), Duration.ofHours(-1), Duration.ofMillis(250),
            Duration.ofNanos(-1), LONGEST, LONGEST.negated(), LONGEST.plusNanos(1), LONGEST.negated().minusNanos(1),
            Duration.ofSeconds(Long.MIN_VALUE), Duration.ofSeconds(Long.MAX_VALUE, 999_999_999));
    private static final List<Period> PERIODS = List.of(Period.ZERO, Period.ofMonths(1), Period.ofMonths(3),
            Period.ofMonths(12), Period.ofYears(1), Period.ofMonths(-3), Period.ofDays(3), Period.of(0, 1, 3),
            Period.of(1, -12, 0), Period.of(Integer.MAX_VALUE, Integer.MAX_VALUE, 0));

    @Test
    void aDurationAtomIsBuiltFromExactlyTheCoherentBodies() {
        Random random = new Random(1278);
        int coherent = 0;
        for (int n = 0; n < 20_000; n++) {
            boolean exclusiveLower = random.nextBoolean();
            boolean exclusiveUpper = random.nextBoolean();
            Optional<Duration> lower = draw(random, DURATIONS);
            Optional<Duration> upper = draw(random, DURATIONS);
            Optional<Long> fractionDigits = random.nextInt(3) == 0 ? Optional.empty()
                    : Optional.of((long) random.nextInt(14) - 2);
            DurationType body = new DurationType(exclusiveLower ? Optional.empty() : lower,
                    exclusiveLower ? lower : Optional.empty(), exclusiveUpper ? Optional.empty() : upper,
                    exclusiveUpper ? upper : Optional.empty(), fractionDigits, draw(random, DURATIONS));
            if (admits(body::coherenceCheck)) {
                coherent++;
                ATOMS.construct(body);
            } else {
                assertThrows(IllegalStateException.class, () -> ATOMS.construct(body), body::toString);
            }
        }
        assertTrue(coherent > 2_000, "coherent: " + coherent);
    }

    @Test
    void aPeriodAtomIsBuiltFromExactlyTheCoherentBodies() {
        Random random = new Random(3339);
        int coherent = 0;
        for (int n = 0; n < 20_000; n++) {
            boolean exclusiveLower = random.nextBoolean();
            boolean exclusiveUpper = random.nextBoolean();
            Optional<Period> lower = draw(random, PERIODS);
            Optional<Period> upper = draw(random, PERIODS);
            PeriodType body = new PeriodType(exclusiveLower ? Optional.empty() : lower,
                    exclusiveLower ? lower : Optional.empty(), exclusiveUpper ? Optional.empty() : upper,
                    exclusiveUpper ? upper : Optional.empty(), draw(random, PERIODS));
            if (admits(body::coherenceCheck)) {
                coherent++;
                ATOMS.construct(body);
            } else {
                assertThrows(IllegalStateException.class, () -> ATOMS.construct(body), body::toString);
            }
        }
        assertTrue(coherent > 2_000, "coherent: " + coherent);
    }

    private static boolean admits(java.util.function.Supplier<List<String>> check) {
        return check.get().isEmpty();
    }

    private static <T> Optional<T> draw(Random random, List<T> pool) {
        return random.nextInt(3) == 0 ? Optional.of(pool.get(random.nextInt(pool.size()))) : Optional.empty();
    }
}
