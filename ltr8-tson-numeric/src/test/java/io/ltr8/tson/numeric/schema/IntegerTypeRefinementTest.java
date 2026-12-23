package io.ltr8.tson.numeric.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigInteger;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** {@link IntegerType#constraintsCheck} ([TSON-SCHEMA] §5.7) over its two bound groups and its width. */
class IntegerTypeRefinementTest {

    private static final Optional<BigInteger> NONE = Optional.empty();

    private static Optional<BigInteger> some(long value) {
        return Optional.of(BigInteger.valueOf(value));
    }

    private static IntegerType lower(Optional<BigInteger> min, Optional<BigInteger> exclusiveMin) {
        return new IntegerType(Optional.empty(), min, exclusiveMin, NONE, NONE, NONE);
    }

    private static IntegerType width(BigInteger bits, boolean signed) {
        return new IntegerType(new IntegerSize(bits, signed));
    }

    /** A lower bound is one of {@code min} and {@code exclusive_min}, and an exclusive one excludes its own value. */
    @Test
    void aLowerBoundIsOneOfMinOrExclusiveMinAndMovesOnlyInward() {
        assertThrows(IllegalArgumentException.class, () -> lower(some(0), some(0)));

        IntegerType aboveZero = lower(NONE, some(0));
        assertEquals(List.of(), aboveZero.constraintsCheck(lower(NONE, some(1))));
        assertEquals(List.of(), aboveZero.constraintsCheck(lower(some(1), NONE)));
        assertFalse(aboveZero.constraintsCheck(lower(some(0), NONE)).isEmpty());
        assertFalse(aboveZero.constraintsCheck(lower(NONE, some(-1))).isEmpty());
    }

    /** A width is compared by its bits however many there are, and a refinement moves only inside its source's. */
    @Test
    void aWidthMovesOnlyInsideItsSourcesWhateverItsMagnitude() {
        BigInteger huge = BigInteger.valueOf(3_000_000_000L);
        assertEquals(List.of(), width(huge, true).constraintsCheck(width(huge.subtract(BigInteger.ONE), true)));
        assertEquals(List.of(), width(huge, true).constraintsCheck(width(huge, true)));
        assertFalse(width(huge, true).constraintsCheck(width(huge.add(BigInteger.ONE), true)).isEmpty());
        assertFalse(width(huge, false).constraintsCheck(width(huge, true)).isEmpty());
    }
}
