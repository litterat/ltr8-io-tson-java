package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.numeric.FloatType;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FloatParserTest {

    private static String token(String text) {
        return text;
    }

    // ── §7.6 form acceptance (§5.6: "integer / float / hex-float / special-value") ─────────────

    @Test
    void acceptsPlainIntegerToken() {
        assertEquals(42.0, FloatParser.FLOAT64.boundTo(double.class).orElseThrow().read(token("42")));
    }

    @Test
    void acceptsDecimalFloat() {
        assertEquals(199.90, (double) FloatParser.FLOAT64.boundTo(double.class).orElseThrow().read(token("199.90")), 0.0001);
    }

    @Test
    void acceptsHexFloat() {
        // 0x1.8p3 = 1.5 * 2^3 = 12.0
        assertEquals(12.0, (double) FloatParser.FLOAT64.boundTo(double.class).orElseThrow().read(token("0x1.8p3")), 0.0);
    }

    @Test
    void acceptsHexFloatWithNoIntegerPart() {
        // 0x.8p1 = 0.5 * 2^1 = 1.0
        assertEquals(1.0, (double) FloatParser.FLOAT64.boundTo(double.class).orElseThrow().read(token("0x.8p1")), 0.0);
    }

    @Test
    void acceptsHexFloatWithUnderscoreSeparators() {
        // 0x1_8.0p0: digits "1_8" strip to "18" (hex) = 24.0, * 2^0 = 24.0
        assertEquals(24.0, (double) FloatParser.FLOAT64.boundTo(double.class).orElseThrow().read(token("0x1_8.0p0")), 0.0);
    }

    @Test
    void basedIntegerFormIsRejected() {
        // §5.6: float atoms accept integer/float/hex-float/special-value, not based-integer.
        assertThrows(AtomParseException.class, () -> FloatParser.FLOAT64.read(token("0xFF")));
    }

    @Test
    void nonNumericTokenIsAParseError() {
        assertThrows(AtomParseException.class, () -> FloatParser.FLOAT64.read(token("twelve")));
    }

    // ── Special values (§5.6: "the float atoms... give the special values IEEE 754-2019 semantics") ──

    @Test
    void nanBindsToDouble() {
        assertTrue(Double.isNaN((double) FloatParser.FLOAT64.boundTo(double.class).orElseThrow().read(token(".nan"))));
    }

    @Test
    void positiveAndNegativeInfinityBind() {
        assertEquals(Double.POSITIVE_INFINITY, FloatParser.FLOAT64.boundTo(double.class).orElseThrow().read(token(".inf")));
        assertEquals(Double.NEGATIVE_INFINITY, FloatParser.FLOAT64.boundTo(double.class).orElseThrow().read(token("-.inf")));
    }

    @Test
    void nanRejectedWhenAllowNanFalse() {
        FloatParser strict = new FloatParser(FloatType.Format.BINARY64, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), false, true, true, true);
        assertThrows(AtomValidationException.class, () -> strict.read(token(".nan")));
    }

    @Test
    void infinityRejectedWhenAllowInfinityFalse() {
        FloatParser strict = new FloatParser(FloatType.Format.BINARY64, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), true, false, true, true);
        assertThrows(AtomValidationException.class, () -> strict.read(token(".inf")));
    }

    // ── Bounds: an exact number, judged on the value as written, before rounding (numeric.tn's float_type) ──

    private static final String JUST_ABOVE_TENTH = "0.10000000000000000001";
    private static final String JUST_BELOW_TENTH = "0.09999999999999999999";

    private static FloatParser bounded(FloatType.Format format, String min, String exclusiveMin, String max,
            String exclusiveMax) {
        return new FloatParser(format, decimal(min), decimal(exclusiveMin), decimal(max), decimal(exclusiveMax),
                true, true, true, true);
    }

    private static Optional<BigDecimal> decimal(String text) {
        return Optional.ofNullable(text).map(BigDecimal::new);
    }

    @Test
    void float32MaxAdmitsTheTextAtTheBoundThoughItsFloatIsAbove() {
        // (double) 0.1f is above 0.1: a bound judged on the rounded value refuses the text the bound itself writes.
        assertEquals(0.1f, bounded(FloatType.Format.BINARY32, null, null, "0.1", null).read("0.1"));
    }

    @Test
    void float64MaxRefusesATextAboveItThatRoundsOntoIt() {
        AtomValidationException refused = assertThrows(AtomValidationException.class,
                () -> bounded(FloatType.Format.BINARY64, null, null, "0.1", null).read(JUST_ABOVE_TENTH));
        assertEquals("\"" + JUST_ABOVE_TENTH + "\" is greater than the maximum 0.1", refused.getMessage());
        assertEquals("<= 0.1", refused.expected());
    }

    @Test
    void nanIsOutsideEveryBoundWhateverAllowNanSays() {
        AtomValidationException refused = assertThrows(AtomValidationException.class,
                () -> bounded(FloatType.Format.BINARY64, "0", null, null, null).read(".nan"));
        assertEquals(">= 0", refused.expected());
        assertThrows(AtomValidationException.class,
                () -> bounded(FloatType.Format.BINARY64, null, null, null, "1").read(".nan"));
        assertThrows(AtomValidationException.class,
                () -> bounded(FloatType.Format.BINARY32, null, "0", null, null).read(".nan"));
    }

    @Test
    void positiveInfinityIsAboveEveryUpperBound() {
        assertThrows(AtomValidationException.class,
                () -> bounded(FloatType.Format.BINARY64, null, null, "1e300", null).read("+.inf"));
        assertThrows(AtomValidationException.class,
                () -> bounded(FloatType.Format.BINARY32, null, null, "1e300", null).read(".inf"));
    }

    @Test
    void negativeInfinityIsBelowEveryLowerBound() {
        assertThrows(AtomValidationException.class,
                () -> bounded(FloatType.Format.BINARY64, "0", null, null, null).read("-.inf"));
        assertThrows(AtomValidationException.class,
                () -> bounded(FloatType.Format.BINARY64, null, "-1e300", null, null).read("-.inf"));
    }

    @Test
    void anInfinityMeetsTheBoundOnItsOtherSide() {
        assertEquals(Double.POSITIVE_INFINITY, bounded(FloatType.Format.BINARY64, "0", null, null, null).read(".inf"));
        assertEquals(Double.NEGATIVE_INFINITY, bounded(FloatType.Format.BINARY64, null, null, "0", null).read("-.inf"));
    }

    @Test
    void allowNanDecidesNanWhereNoBoundIsWritten() {
        FloatParser refusing = new FloatParser(FloatType.Format.BINARY64, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), false, true, true, true);
        assertEquals("\".nan\" is NaN, not permitted (allow_nan: false)",
                assertThrows(AtomValidationException.class, () -> refusing.read(".nan")).getMessage());
        assertTrue(Double.isNaN((double) FloatParser.FLOAT64.read(".nan")));
    }

    @Test
    void allowInfinityRefusesPositiveInfinityWhereNoBoundIsWritten() {
        FloatParser refusing = new FloatParser(FloatType.Format.BINARY64, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), true, false, true, true);
        assertEquals("\"+.inf\" is infinite, not permitted (allow_infinity: false)",
                assertThrows(AtomValidationException.class, () -> refusing.read("+.inf")).getMessage());
    }

    @Test
    void allowInfinityStillRefusesAnInfinityTheBoundAdmits() {
        FloatParser refusing = new FloatParser(FloatType.Format.BINARY64, Optional.of(BigDecimal.ZERO),
                Optional.empty(), Optional.empty(), Optional.empty(), true, false, true, true);
        assertThrows(AtomValidationException.class, () -> refusing.read(".inf"));
    }

    @Test
    void theBoundsAreExactForBothFormats() {
        for (FloatType.Format format : FloatType.Format.values()) {
            FloatParser max = bounded(format, null, null, "0.1", null);
            assertDoesNotThrow(() -> max.read("0.1"), format.typeName());
            assertThrows(AtomValidationException.class, () -> max.read(JUST_ABOVE_TENTH), format.typeName());

            FloatParser exclusiveMax = bounded(format, null, null, null, "0.1");
            assertEquals("\"0.1\" must be strictly less than 0.1",
                    assertThrows(AtomValidationException.class, () -> exclusiveMax.read("0.1")).getMessage());
            assertDoesNotThrow(() -> exclusiveMax.read(JUST_BELOW_TENTH), format.typeName());

            FloatParser min = bounded(format, "0.1", null, null, null);
            assertDoesNotThrow(() -> min.read("0.1"), format.typeName());
            assertEquals("\"" + JUST_BELOW_TENTH + "\" is less than the minimum 0.1",
                    assertThrows(AtomValidationException.class, () -> min.read(JUST_BELOW_TENTH)).getMessage());

            FloatParser exclusiveMin = bounded(format, null, "0.1", null, null);
            assertThrows(AtomValidationException.class, () -> exclusiveMin.read("0.1"), format.typeName());
            assertDoesNotThrow(() -> exclusiveMin.read(JUST_ABOVE_TENTH), format.typeName());
        }
    }

    @Test
    void aHexFloatIsJudgedOnItsExactValue() {
        FloatParser max = bounded(FloatType.Format.BINARY64, null, null, "1", null);
        assertEquals(1.0, max.read("0x1p0"));
        assertThrows(AtomValidationException.class, () -> max.read("0x1.0000000000001p0"));
        // Above 1 by 2^-60, so it rounds to 1.0 and only the exact value is past the bound.
        assertThrows(AtomValidationException.class, () -> max.read("0x1.000000000000001p0"));
    }

    @Test
    void aBoundedReadStillRefusesABasedIntegerAsAParseError() {
        assertThrows(AtomParseException.class,
                () -> bounded(FloatType.Format.BINARY64, null, null, "10", null).read("0xFF"));
        assertThrows(AtomParseException.class, () -> FloatParser.FLOAT64.read("0b101"));
    }

    // ── Precision / rounding ─────────────────────────────────────────────────

    @Test
    void float32NarrowsDirectlyAtItsOwnPrecisionNotViaDouble() {
        Number n = FloatParser.FLOAT32.read(token("3.14"));
        assertInstanceOf(Float.class, n);
        assertEquals(3.14f, n);
    }

    @Test
    void float64NaturalTypeIsDouble() {
        assertInstanceOf(Double.class, FloatParser.FLOAT64.read(token("3.14")));
    }

    // ── NaN/Infinity can't be represented as BigDecimal ─────────────────────

    @Test
    void nanCannotNarrowToBigDecimal() {
        assertThrows(IllegalArgumentException.class, () -> FloatParser.FLOAT64
                .boundTo(BigDecimal.class).orElseThrow().read(token(".nan")));
    }

    @Test
    void ordinaryValueNarrowsToBigDecimalAsTheRoundedValue() {
        // Not the exact "0.1" as written -- the atom's contract is approximate, so even a
        // BigDecimal target reflects the post-rounding float64 value.
        BigDecimal bd = (BigDecimal) FloatParser.FLOAT64.boundTo(BigDecimal.class).orElseThrow().read(token("0.1"));
        assertEquals(new BigDecimal(0.1), bd);
    }

    // ── Subnormal / negative zero flags (unexercised by any built-in, but implemented) ─────────

    @Test
    void subnormalRejectedWhenAllowSubnormalFalse() {
        FloatParser strict = new FloatParser(FloatType.Format.BINARY64, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), true, true, false, true);
        assertThrows(AtomValidationException.class, () -> strict.read(token("4.9e-324")));
    }

    @Test
    void negativeZeroRejectedWhenAllowNegativeZeroFalse() {
        FloatParser strict = new FloatParser(FloatType.Format.BINARY64, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), true, true, true, false);
        assertThrows(AtomValidationException.class, () -> strict.read(token("-0.0")));
    }

    @Test
    void positiveZeroIsFineWhenAllowNegativeZeroFalse() {
        FloatParser strict = new FloatParser(FloatType.Format.BINARY64, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), true, true, true, false);
        assertEquals(0.0, strict.boundTo(double.class).orElseThrow().read(token("0.0")));
    }

    // ── write() ──────────────────────────────────────────────────────────

    @Test
    void writeSpecialValuesUsesGrammarSpellingNotJavaSpelling() {
        // §7.6's special-value spelling (.nan/+.inf/-.inf) is nothing like Double#toString()'s own
        // NaN/Infinity/-Infinity.
        assertEquals(".nan", FloatParser.FLOAT64.write(Double.NaN));
        assertEquals("+.inf", FloatParser.FLOAT64.write(Double.POSITIVE_INFINITY));
        assertEquals("-.inf", FloatParser.FLOAT64.write(Double.NEGATIVE_INFINITY));
    }

    @Test
    void writeFloatFormatsAtFloatPrecisionNotWidenedToDouble() {
        // Formatted from the float itself, not float->double widened first -- widening can
        // introduce extra noise digits for a value like 0.1f that isn't exactly representable.
        float value = (float) FloatParser.FLOAT32.boundTo(float.class).orElseThrow().read(token("0.1"));
        assertEquals(Float.toString(value), FloatParser.FLOAT32.write(value));
        assertEquals("0.1", FloatParser.FLOAT32.write(value));
    }

    @Test
    void writeDoubleRoundTripsThroughRead() {
        double value = (double) FloatParser.FLOAT64.boundTo(double.class).orElseThrow().read(token("12.5"));
        assertEquals("12.5", FloatParser.FLOAT64.write(value));
    }
}
