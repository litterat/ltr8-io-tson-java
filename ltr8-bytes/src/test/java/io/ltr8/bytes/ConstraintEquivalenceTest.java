package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The builder refuses exactly the options a schema's coherence check refuses, and a parser judges a count as the
 * replaced read judged it: every option nonnegative, the minimum not above the maximum, the exact length within both;
 * and the minimum, then the maximum, then the exact length.
 */
class ConstraintEquivalenceTest {

    private static final int CONFIGURATIONS = 20_000;

    @Test
    void theBuilderRefusesWhatCoherenceRefusesAndJudgesAsTheOldRead() {
        Random random = new Random(1);
        int built = 0;
        int refused = 0;
        for (int n = 0; n < CONFIGURATIONS; n++) {
            Options options = new Options(draw(random), draw(random), draw(random));
            BytesParser.Builder builder = BytesEncoding.values()[random.nextInt(4)].parser();
            options.length.ifPresent(builder::length);
            options.minLength.ifPresent(builder::minLength);
            options.maxLength.ifPresent(builder::maxLength);
            if (!options.coherence().isEmpty()) {
                assertThrows(IllegalArgumentException.class, builder::build, options::toString);
                refused++;
                continue;
            }
            BytesParser parser = builder.build();
            built++;
            for (int count = 0; count <= 12; count++) {
                assertEquals(options.judge(count), parser.violation(new byte[count]), options + " " + count);
            }
        }
        assertEquals(CONFIGURATIONS, built + refused);
        assertTrue(built > CONFIGURATIONS / 10 && refused > CONFIGURATIONS / 10, built + " " + refused);
    }

    private static Optional<Long> draw(Random random) {
        return random.nextInt(3) == 0 ? Optional.empty() : Optional.of((long) random.nextInt(12) - 2);
    }

    private record Options(Optional<Long> length, Optional<Long> minLength, Optional<Long> maxLength) {

        /** {@code BytesType.coherenceCheck}, its violations as it lists them. */
        List<String> coherence() {
            List<String> violations = new ArrayList<>();
            minLength.filter(v -> v < 0).ifPresent(v -> violations.add("min_length " + v + " is negative"));
            maxLength.filter(v -> v < 0).ifPresent(v -> violations.add("max_length " + v + " is negative"));
            if (minLength.isPresent() && maxLength.isPresent() && minLength.get() > maxLength.get()) {
                violations.add("min_length is above max_length");
            }
            length.filter(v -> v < 0).ifPresent(v -> violations.add("length " + v + " is negative"));
            length.ifPresent(exact -> {
                minLength.filter(min -> exact < min).ifPresent(min -> violations.add("length below min_length"));
                maxLength.filter(max -> exact > max).ifPresent(max -> violations.add("length above max_length"));
            });
            return violations;
        }

        /** The replaced read's order: the minimum, the maximum, then the exact length. */
        Optional<Constraint> judge(int count) {
            if (minLength.isPresent() && count < minLength.get()) {
                return Optional.of(Constraint.MIN_LENGTH);
            }
            if (maxLength.isPresent() && count > maxLength.get()) {
                return Optional.of(Constraint.MAX_LENGTH);
            }
            if (length.isPresent() && count != length.get()) {
                return Optional.of(Constraint.LENGTH);
            }
            return Optional.empty();
        }
    }
}
