package io.ltr8.tson.numeric.schema;

import io.ltr8.number.Rational;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.CountType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Atom#coherenceCheck} for numeric.tn's families, on {@code AtomCoherenceTest}'s terms: each family's rule
 * pinned directly, the coherent case beside every incoherent one.
 */
class NumericCoherenceTest {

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
        assertCoherent(IntegerType.UNCONSTRAINED);
        assertCoherent(DecimalType.UNCONSTRAINED);
        assertCoherent(RationalType.UNCONSTRAINED);
        assertCoherent(ComplexType.UNCONSTRAINED);
    }

    /** One end alone is a half-open range, which is the normal way to write a floor or a ceiling. */
    @Test
    void oneBoundAloneIsNeverIncoherent() {
        assertCoherent(IntegerType.ofMin(BigInteger.ONE));
        assertCoherent(IntegerType.ofMax(BigInteger.valueOf(-1)));
    }

    /** A count refines a count alone, an integer included. */
    @Test
    void aCountIsNotRefinedByAnInteger() {
        assertEquals(List.of("refines a count with IntegerType"),
                new CountType(some(1), some(10)).constraintsCheck(IntegerType.UNCONSTRAINED));
    }

    // ── Range families ───────────────────────────────────────────────────────

    private static IntegerType integerRange(Long min, Long exclusiveMin, Long max, Long exclusiveMax) {
        return new IntegerType(Optional.empty(), Optional.ofNullable(min).map(BigInteger::valueOf),
                Optional.ofNullable(exclusiveMin).map(BigInteger::valueOf),
                Optional.ofNullable(max).map(BigInteger::valueOf),
                Optional.ofNullable(exclusiveMax).map(BigInteger::valueOf), Optional.empty());
    }

    @Test
    void integerRejectsAFloorAboveItsCeiling() {
        assertViolation(integerRange(10L, null, 3L, null), "min 10 is above max 3");
        assertCoherent(integerRange(3L, null, 10L, null));
    }

    /**
     * Emptiness, not narrowness: bounds meeting at one value pin a constant and pass, while the same
     * meeting point with either end exclusive admits nothing.
     */
    @Test
    void integerDistinguishesAPinnedValueFromAnExcludedOne() {
        assertCoherent(integerRange(5L, null, 5L, null));
        assertViolation(integerRange(null, 5L, 5L, null), "meet at 5");
        assertViolation(integerRange(5L, null, null, 5L), "meet at 5");
    }

    /**
     * The integer family's own wrinkle: a bound can contradict the range its {@code size} implies
     * rather than another stated bound, so this is the one family where a single stated facet is
     * enough to be incoherent.
     */
    @Test
    void integerRejectsABoundOutsideTheRangeItsWidthImplies() {
        IntegerType belowAnUnsignedFloor = new IntegerType(Optional.of(new IntegerSize(BigInteger.valueOf(8), false)),
                Optional.empty(), Optional.empty(), Optional.of(BigInteger.valueOf(-5)), Optional.empty(),
                Optional.empty());
        assertViolation(belowAnUnsignedFloor, "max -5 is below the unsigned 8-bit size's floor");

        IntegerType aboveAnUnsignedCeiling = new IntegerType(Optional.of(new IntegerSize(BigInteger.valueOf(8), false)),
                Optional.of(BigInteger.valueOf(300)), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty());
        assertViolation(aboveAnUnsignedCeiling, "min 300 is above");

        IntegerType inside = new IntegerType(Optional.of(new IntegerSize(BigInteger.valueOf(8), false)),
                Optional.of(BigInteger.ZERO), Optional.empty(), Optional.of(BigInteger.valueOf(255)),
                Optional.empty(), Optional.empty());
        assertCoherent(inside);
    }

    /**
     * {@code multiple_of: 0} is the one incoherence here that is actively unsound rather than merely
     * undiagnosed: a step is judged by the remainder of a division by it, which throws on a zero divisor, so
     * leaving it unchecked turns a read of a perfectly valid document into a library-fault report.
     */
    @Test
    void aStepMustBeAUsableDivisor() {
        IntegerType zeroStep = new IntegerType(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of(BigInteger.ZERO));
        assertViolation(zeroStep, "multiple_of is zero, which divides nothing");

        IntegerType negativeStep = new IntegerType(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of(BigInteger.valueOf(-2)));
        assertViolation(negativeStep, "multiple_of -2 is negative");

        IntegerType usable = new IntegerType(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of(BigInteger.TWO));
        assertCoherent(usable);

        IntegerType wideStep = new IntegerType(Optional.of(new IntegerSize(128, false)), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(BigInteger.ONE.shiftLeft(64)));
        assertCoherent(wideStep);
    }

    /**
     * {@code integer_size.bits} is an {@code integer}, not a count, so its type admits zero and below; a width that
     * is no width is refused here, where the integer atom would otherwise derive a range from it.
     */
    @Test
    void aWidthMustBeAboveZero() {
        assertViolation(new IntegerType(new IntegerSize(0, true)), "size.bits 0 is not a width above zero");
        assertViolation(new IntegerType(new IntegerSize(-8, false)), "size.bits -8 is not a width above zero");
        assertCoherent(new IntegerType(new IntegerSize(1, false)));
    }

    @Test
    void decimalRejectsAnEmptyRangeAndAnUnusableStep() {
        assertViolation(new DecimalType(Optional.of(BigDecimal.TEN), Optional.empty(),
                Optional.of(BigDecimal.ONE), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()),
                "min 10 is above max 1");
        assertViolation(new DecimalType(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(BigDecimal.ZERO), Optional.empty(), Optional.empty()), "divides nothing");
    }

    /**
     * SQL's own {@code DECIMAL(precision, scale)} rule, which numeric.tn names this pair after: the
     * scale fits inside the precision.
     */
    @Test
    void decimalRejectsAScaleAboveItsPrecision() {
        assertViolation(new DecimalType(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), some(2), some(5)), "fraction_digits 5 is above total_digits 2");
        assertCoherent(new DecimalType(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), some(5), some(2)));
    }

    /** Bounds compare by cross-multiplication, so the contradiction is caught however either end is written. */
    @Test
    void rationalJudgesBoundsByValueNotBySpelling() {
        Rational threeQuarters = new Rational(BigInteger.valueOf(6), BigInteger.valueOf(8));
        Rational aHalf = new Rational(BigInteger.valueOf(2), BigInteger.valueOf(4));
        assertViolation(new RationalType(Optional.of(threeQuarters), Optional.empty(), Optional.of(aHalf),
                Optional.empty(), Optional.empty()), "is above max");
        assertCoherent(new RationalType(Optional.of(aHalf), Optional.empty(), Optional.of(threeQuarters),
                Optional.empty(), Optional.empty()));
    }

    @Test
    void floatRejectsAnEmptyRange() {
        assertViolation(new FloatType(FloatType.Format.BINARY64, Optional.of(BigDecimal.TEN), Optional.empty(),
                Optional.of(BigDecimal.ONE), Optional.empty(), true, true, true, true), "min 10 is above max 1");
    }

    private static FloatType floatBounded(FloatType.Format format, String min, String exclusiveMin, String max,
            String exclusiveMax) {
        return new FloatType(format, decimal(min), decimal(exclusiveMin), decimal(max), decimal(exclusiveMax), true,
                true, true, true);
    }

    private static Optional<BigDecimal> decimal(String text) {
        return Optional.ofNullable(text).map(BigDecimal::new);
    }

    @Test
    void floatRejectsABoundThatRoundsToAnInfinity() {
        assertEquals(List.of("max 1E+40 rounds to an infinity, past the greatest finite float32"),
                floatBounded(FloatType.Format.BINARY32, null, null, "1e40", null).coherenceCheck());
        assertEquals(List.of("min -1E+40 rounds to an infinity, past the greatest finite float32"),
                floatBounded(FloatType.Format.BINARY32, "-1e40", null, null, null).coherenceCheck());
        assertEquals(List.of("exclusive_max 1E+999 rounds to an infinity, past the greatest finite float64"),
                floatBounded(FloatType.Format.BINARY64, null, null, null, "1e999").coherenceCheck());
        assertCoherent(floatBounded(FloatType.Format.BINARY64, null, null, "1e40", null));
        // Above the greatest float, short of the midpoint past it, so it rounds to that float.
        assertCoherent(floatBounded(FloatType.Format.BINARY32, null, null, "340282356779733661637539395458142568447",
                null));
    }

    @Test
    void floatRejectsBoundsLeavingNoValueOfTheGridOnceRounded() {
        assertEquals(List.of("min 0.1 and exclusive_max 0.10000000001 leave no float32 between them, once rounded to it"),
                floatBounded(FloatType.Format.BINARY32, "0.1", null, null, "0.10000000001").coherenceCheck());
        assertCoherent(floatBounded(FloatType.Format.BINARY64, "0.1", null, null, "0.10000000001"));
        assertCoherent(floatBounded(FloatType.Format.BINARY32, "0.1", null, "0.10000000001", null));
    }

    /**
     * The {@code allow_*} flags are independent permissions, not a range: withdrawing all four still
     * leaves every ordinary finite value.
     */
    @Test
    void floatWithdrawingEveryPermissionIsCoherent() {
        assertCoherent(new FloatType(FloatType.Format.BINARY64, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), false, false, false, false));
    }

    /** A selector picks among unordered alternatives, so no two selections contradict. */
    @Test
    void aComplexComponentHasNothingToContradict() {
        assertCoherent(new ComplexType(ComplexType.Component.FLOAT64));
    }
}
