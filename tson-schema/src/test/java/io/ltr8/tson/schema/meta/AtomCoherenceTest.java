package io.ltr8.tson.schema.meta;

import io.ltr8.number.Rational;
import io.ltr8.tson.schema.binary.BytesType;
import io.ltr8.tson.schema.numeric.ComplexType;
import io.ltr8.tson.schema.numeric.DecimalType;
import io.ltr8.tson.schema.numeric.FloatType;
import io.ltr8.tson.schema.numeric.IntegerSize;
import io.ltr8.tson.schema.numeric.IntegerType;
import io.ltr8.tson.schema.numeric.RationalType;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.unicode.RegexType;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.Normalization;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Atom#coherenceCheck} per family -- does a single declared body's own facets contradict each
 * other? The {@code constraintsCheck} tests in {@code DefinitionResolverTest} ask the other question
 * (does this refinement tighten its source?); these need no source, no resolver and no schema, so
 * they pin each family's rule directly rather than through the pipeline that calls it. {@code
 * DefinitionResolverTest} covers the wiring.
 *
 * <p>Every test asserts the coherent case too. A check that fires on a valid body is worse than one
 * that never fires, since it rejects schemas that were always fine -- so "which shapes must NOT be
 * reported" is pinned alongside "which must".
 */
class AtomCoherenceTest {

    private static Optional<Long> some(long value) {
        return Optional.of(value);
    }

    private static final Optional<Long> NONE = Optional.empty();

    private static void assertCoherent(Atom atom) {
        assertEquals(List.of(), atom.coherenceCheck(), atom + " should be coherent");
    }

    private static void assertViolation(Atom atom, String fragment) {
        List<String> violations = atom.coherenceCheck();
        assertTrue(violations.stream().anyMatch(v -> v.contains(fragment)),
                () -> "expected a violation containing '" + fragment + "', got " + violations);
    }

    // ── Nothing stated contradicts nothing ───────────────────────────────────

    /**
     * The property that keeps this check silent on every real schema: an incoherence needs two
     * present facets, so every unconstrained instance in the package -- the bodies core.tn's own
     * atoms all resolve to -- is coherent by construction.
     */
    @Test
    void everyUnconstrainedInstanceIsCoherent() {
        assertCoherent(IntegerType.UNCONSTRAINED);
        assertCoherent(TextType.UNCONSTRAINED);
        assertCoherent(RegexType.UNCONSTRAINED);
        assertCoherent(DecimalType.UNCONSTRAINED);
        assertCoherent(RationalType.UNCONSTRAINED);
        assertCoherent(ComplexType.UNCONSTRAINED);
        assertCoherent(new VoidType());
        assertCoherent(IdentifierType.IDENTIFIER);
        assertCoherent(CountType.UNCONSTRAINED);
    }

    /** One end alone is a half-open range, which is the normal way to write a floor or a ceiling. */
    @Test
    void oneBoundAloneIsNeverIncoherent() {
        assertCoherent(IntegerType.ofMin(BigInteger.ONE));
        assertCoherent(IntegerType.ofMax(BigInteger.valueOf(-1)));
        assertCoherent(new TextType(some(1), NONE, NONE, Optional.empty()));
    }

    // ── The count ────────────────────────────────────────────────────────────

    /** A count's bounds are inclusive, so a floor above its ceiling admits nothing and one at it admits one. */
    @Test
    void aCountRejectsAFloorAboveItsCeilingAndANegativeBound() {
        assertViolation(new CountType(some(5), some(3)), "min 5 is above max 3");
        assertCoherent(new CountType(some(3), some(3)));
        assertViolation(new CountType(some(-1), NONE), "min -1 is negative");
        assertViolation(new CountType(NONE, some(-1)), "max -1 is negative");
    }

    /** §5.7: a refinement raises the floor and lowers the ceiling, and a count refines a count alone. */
    @Test
    void aCountRefinementMayOnlyNarrow() {
        CountType source = new CountType(some(1), some(10));

        assertEquals(List.of(), source.constraintsCheck(new CountType(some(2), some(9))));
        assertEquals(List.of(), source.constraintsCheck(source));
        assertEquals(List.of("min 0 is below the source's own 1"), source.constraintsCheck(new CountType(some(0),
                some(10))));
        assertEquals(List.of("max 11 is above the source's own 10"), source.constraintsCheck(new CountType(some(1),
                some(11))));
        assertEquals(List.of(), CountType.UNCONSTRAINED.constraintsCheck(new CountType(some(0), some(Long.MAX_VALUE))));
        assertEquals(List.of("refines a count with IntegerType"), source.constraintsCheck(IntegerType.UNCONSTRAINED));
    }

    // ── Length families ──────────────────────────────────────────────────────

    @Test
    void textRejectsAFloorAboveItsCeiling() {
        assertViolation(new TextType(some(10), some(3), NONE, Optional.empty()),
                "min_length 10 is above max_length 3");
        assertCoherent(new TextType(some(3), some(10), NONE, Optional.empty()));
    }

    /**
     * The case a pairwise floor-vs-ceiling check alone would miss: neither stated facet contradicts
     * the other, but the exact {@code length} between them falls outside what they leave.
     */
    @Test
    void textRejectsAnExactLengthOutsideItsOwnBounds() {
        assertViolation(new TextType(NONE, some(3), some(5), Optional.empty()), "length 5 is above max_length 3");
        assertViolation(new TextType(some(7), NONE, some(5), Optional.empty()), "min_length 7 is above length 5");
        assertCoherent(new TextType(some(1), some(10), some(5), Optional.empty()));
    }

    /** A range admitting exactly one length is a legitimate way to pin a fixed-width text, not an incoherence. */
    @Test
    void textAcceptsARangePinningASingleLength() {
        assertCoherent(new TextType(some(5), some(5), some(5), Optional.empty()));
    }

    @Test
    void everyLengthFacetMustBeNonNegative() {
        assertViolation(new TextType(some(-1), NONE, NONE, Optional.empty()), "min_length -1 is negative");
        assertViolation(new TextType(NONE, some(-1), NONE, Optional.empty()), "max_length -1 is negative");
        assertViolation(new TextType(NONE, NONE, some(-1), Optional.empty()), "length -1 is negative");
    }

    /** A family composing {@code text_type}'s facets delegates rather than restating the rule. */
    @Test
    void theTextComposingFamiliesInheritTheSameLengthRule() {
        assertViolation(new RegexType("s", some(10), some(3), NONE, Optional.empty(), Optional.empty(),
                        Normalization.NONE),
                "min_length 10 is above max_length 3");
    }

    /** Binary carries the same two length facets, minus {@code length}, and counts decoded bytes rather than code points. */
    @Test
    void binaryRejectsAFloorAboveItsCeiling() {
        assertViolation(new BytesType(BytesType.Encoding.BASE64, java.util.Optional.empty(), some(10), some(3)),
                "min_length 10 is above max_length 3");
        assertCoherent(new BytesType(BytesType.Encoding.BASE64, java.util.Optional.empty(), some(3), some(10)));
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
     * undiagnosed: {@code IntegerParser}/{@code DecimalParser} validate with {@code
     * value.remainder(m)}, which throws on a zero divisor, so leaving it unchecked turns a read of a
     * perfectly valid document into a library-fault report.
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
     * is no width is refused here, where {@code IntegerParser} would otherwise derive a range from it.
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

    /**
     * The {@code allow_*} flags are independent permissions, not a range: withdrawing all four still
     * leaves every ordinary finite value.
     */
    @Test
    void floatWithdrawingEveryPermissionIsCoherent() {
        assertCoherent(new FloatType(FloatType.Format.BINARY64, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), false, false, false, false));
    }

    /** The IPv6 twin, over the 128 bits its own {@code @doc} names -- where a /40 is perfectly ordinary. */

    /** RFC 9562's version field is four bits, so a version past them admits no UUID. */

    // ── Families with nothing orderable to contradict ─────────────────────────

    /**
     * A selector picks among unordered alternatives, so no two selections contradict -- the same
     * reason {@link ComplexType} records for leaving them out of the narrowing check. These families
     * keep the permissive default, and a facet the wire can carry is never enough on its own.
     */
    @Test
    void selectorOnlyFamiliesHaveNothingToContradict() {
        assertCoherent(new ComplexType(ComplexType.Component.FLOAT64));
        assertCoherent(new EnumBody(List.of("A", "B")));
    }

    /** A wider exclusion covers it too -- containment, not equality, is what empties the pair. */

    /** One tile short, and the type is inhabited again -- the rule is cover, not "several exclusions". */

    /** Cover has to be reached in every {@code within} entry: one uncovered entry inhabits the type. */

    /** No {@code within} is the whole address space, so excluding it wholesale still empties the body. */

    /** A list is the set it holds: an empty {@code within} admits nothing, and an empty {@code excluding} is none. */

    /** The same walk over sixteen octets. */

    /** And the address family is not troubled by it: an uncovered address is a value there. */

    /** A member no value can reach: the grammar refuses {@code 2fast} before the member set is asked. */
    @Test
    void anIdentifierMemberOutsideTheGrammarIsIncoherent() {
        IdentifierType names = IdentifierType.IDENTIFIER.withTextConstraints(new TextType(Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(List.of("north", "2fast"))));
        assertViolation(names, "member '2fast' is not an identifier");
        assertEquals(1, names.coherenceCheck().size(), names.coherenceCheck().toString());
    }

    @Test
    void identifierMembersInsideTheGrammarAreCoherent() {
        assertCoherent(IdentifierType.IDENTIFIER.withTextConstraints(new TextType(Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(List.of("north", "south")))));
    }

}
