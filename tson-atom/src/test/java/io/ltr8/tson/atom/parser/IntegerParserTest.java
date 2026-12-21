package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.numeric.IntegerSize;
import io.ltr8.tson.schema.numeric.IntegerType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IntegerParserTest {

    private static String token(String text) {
        return text;
    }

    private static BigInteger big(IntegerParser type, String text) {
        return (BigInteger) type.boundTo(BigInteger.class).orElseThrow().read(token(text));
    }

    // ── §7.6 form acceptance (§5.6: "only integer/based-integer forms") ────

    @Test
    void acceptsPlainDecimalIntegers() {
        IntegerParser int32 = new IntegerParser(new IntegerSize(32, true));
        assertEquals(BigInteger.valueOf(42), big(int32, "42"));
        assertEquals(BigInteger.valueOf(-42), big(int32, "-42"));
    }

    @Test
    void acceptsBasedIntegersUniformly() {
        // §5.6: "the integer atoms accept based and signed forms uniformly".
        IntegerParser uint32 = new IntegerParser(new IntegerSize(32, false));
        assertEquals(BigInteger.valueOf(0xFF00_0000L), big(uint32, "0xFF00_0000"));
    }

    @Test
    void digitSeparatorsAreStripped() {
        IntegerParser int64 = new IntegerParser(new IntegerSize(64, true));
        assertEquals(BigInteger.valueOf(1_000_000), big(int64, "1_000_000"));
    }

    @Test
    void nonNumericTokenIsAParseError() {
        // §5.6: "twelve under !int32 is a parse error".
        IntegerParser int32 = new IntegerParser(new IntegerSize(32, true));
        assertThrows(AtomParseException.class, () -> int32.read(token("twelve")));
    }

    @Test
    void floatTokenIsAParseErrorUnderAnIntegerAtom() {
        // §5.6's integer atoms accept only integer/based-integer, unlike float32/float64.
        IntegerParser int32 = new IntegerParser(new IntegerSize(32, true));
        assertThrows(AtomParseException.class, () -> int32.read(token("3.14")));
    }

    @Test
    void specialValueTokenIsAParseErrorUnderAnIntegerAtom() {
        IntegerParser int32 = new IntegerParser(new IntegerSize(32, true));
        assertThrows(AtomParseException.class, () -> int32.read(token(".inf")));
    }

    // ── fixed-width range validation ────────────────────────────────────────

    @Test
    void outOfRangeValueIsAValidationErrorNotAParseError() {
        // §5.6: "9999999999 under !int32 parses as an integer and then fails validation".
        IntegerParser int32 = new IntegerParser(new IntegerSize(32, true));
        assertThrows(AtomValidationException.class, () -> int32.read(token("9999999999")));
    }

    @Test
    void negativeValueUnderUnsignedParsesThenFailsValidation() {
        // §5.6: "the range constraint, not the lexer, enforces unsignedness".
        IntegerParser uint32 = new IntegerParser(new IntegerSize(32, false));
        assertThrows(AtomValidationException.class, () -> uint32.read(token("-10")));
    }

    @Test
    void int32BoundariesAreInclusive() {
        IntegerParser int32 = new IntegerParser(new IntegerSize(32, true));
        assertEquals(BigInteger.valueOf(Integer.MIN_VALUE), big(int32, "-2147483648"));
        assertEquals(BigInteger.valueOf(Integer.MAX_VALUE), big(int32, "2147483647"));
        assertThrows(AtomValidationException.class, () -> int32.read(token("-2147483649")));
        assertThrows(AtomValidationException.class, () -> int32.read(token("2147483648")));
    }

    @Test
    void uint32BoundariesAreInclusive() {
        IntegerParser uint32 = new IntegerParser(new IntegerSize(32, false));
        assertEquals(BigInteger.ZERO, big(uint32, "0"));
        assertEquals(BigInteger.valueOf(4_294_967_295L), big(uint32, "4294967295"));
        assertThrows(AtomValidationException.class, () -> uint32.read(token("4294967296")));
    }

    @Test
    void wideWidthsExceedingLongStillValidate() {
        IntegerParser int128 = new IntegerParser(new IntegerSize(128, true));
        BigInteger max = BigInteger.TWO.pow(127).subtract(BigInteger.ONE);
        assertEquals(max, big(int128, max.toString()));
        assertThrows(AtomValidationException.class, () -> int128.read(token(max.add(BigInteger.ONE).toString())));
    }

    // ── bound-only refinements (no size) ────────────────────────────────────

    @Test
    void positiveIntegerRejectsZeroAndNegative() {
        IntegerParser positiveInteger = IntegerParser.ofMin(BigInteger.ONE);
        assertEquals(BigInteger.ONE, big(positiveInteger, "1"));
        assertThrows(AtomValidationException.class, () -> positiveInteger.read(token("0")));
        assertThrows(AtomValidationException.class, () -> positiveInteger.read(token("-1")));
    }

    @Test
    void nonNegativeIntegerAcceptsZero() {
        IntegerParser nonNegative = IntegerParser.ofMin(BigInteger.ZERO);
        assertEquals(BigInteger.ZERO, big(nonNegative, "0"));
        assertThrows(AtomValidationException.class, () -> nonNegative.read(token("-1")));
    }

    @Test
    void negativeIntegerRejectsZeroAndPositive() {
        IntegerParser negativeInteger = IntegerParser.ofMax(BigInteger.valueOf(-1));
        assertEquals(BigInteger.valueOf(-1), big(negativeInteger, "-1"));
        assertThrows(AtomValidationException.class, () -> negativeInteger.read(token("0")));
    }

    @Test
    void nonPositiveIntegerAcceptsZero() {
        IntegerParser nonPositive = IntegerParser.ofMax(BigInteger.ZERO);
        assertEquals(BigInteger.ZERO, big(nonPositive, "0"));
        assertThrows(AtomValidationException.class, () -> nonPositive.read(token("1")));
    }

    // ── unconstrained ────────────────────────────────────────────────────────

    @ParameterizedTest
    @ValueSource(strings = {"0", "-99999999999999999999999999999", "99999999999999999999999999999"})
    void unconstrainedAcceptsAnyMagnitude(String text) {
        assertEquals(new BigInteger(text), big(IntegerParser.UNCONSTRAINED, text));
    }

    // ── read(token) narrows to the atom's own natural host type ────────────

    @Test
    void signedFixedWidthsNarrowToTheirOwnPrimitive() {
        assertEquals((byte) 42, new IntegerParser(new IntegerSize(8, true)).read(token("42")));
        assertEquals((short) 42, new IntegerParser(new IntegerSize(16, true)).read(token("42")));
        assertEquals(42, new IntegerParser(new IntegerSize(32, true)).read(token("42")));
        assertEquals(42L, new IntegerParser(new IntegerSize(64, true)).read(token("42")));
    }

    @Test
    void unsignedFixedWidthsNarrowToTheNextWiderSignedPrimitive() {
        // Java has no unsigned primitives -- unsigned n-bit needs signed (n+1)-bit's range.
        assertInstanceOf(Short.class, new IntegerParser(new IntegerSize(8, false)).read(token("200")));
        assertInstanceOf(Integer.class, new IntegerParser(new IntegerSize(16, false)).read(token("50000")));
        assertInstanceOf(Long.class, new IntegerParser(new IntegerSize(32, false)).read(token("4000000000")));
    }

    @Test
    void wideAndUnconstrainedInstancesReadAsBigInteger() {
        assertInstanceOf(BigInteger.class, new IntegerParser(new IntegerSize(128, true)).read(token("42")));
        assertInstanceOf(BigInteger.class, IntegerParser.UNCONSTRAINED.read(token("42")));
        assertInstanceOf(BigInteger.class, IntegerParser.ofMin(BigInteger.ONE).read(token("42")));
    }

    // ── read(token, target) narrows directly to a caller-supplied target ───

    @Test
    void readWithTargetSkipsTheNaturalWidthRoundTrip() {
        // !uint8 42 bound directly to an int-typed field: one call, still validated against
        // uint8's own 0..255 contract even though its natural host type is Short.
        IntegerParser uint8 = new IntegerParser(new IntegerSize(8, false));
        assertEquals(42, uint8.boundTo(int.class).orElseThrow().read(token("42")));
        assertThrows(AtomValidationException.class, () -> uint8.boundTo(int.class).orElseThrow().read(token("256")));
    }

    @Test
    void readWithTargetThrowsArithmeticExceptionWhenNarrowerThanTheAtomsOwnRange() {
        // int32's own contract permits this value; a caller requesting byte can't hold it.
        IntegerParser int32 = new IntegerParser(new IntegerSize(32, true));
        assertThrows(ArithmeticException.class, () -> int32.boundTo(byte.class).orElseThrow().read(token("200")));
    }

    @Test
    void readWithTargetAgreesAcrossEveryRepresentation() {
        IntegerParser int32 = new IntegerParser(new IntegerSize(32, true));
        assertEquals((byte) 5, int32.boundTo(byte.class).orElseThrow().read(token("5")));
        assertEquals((short) 5, int32.boundTo(short.class).orElseThrow().read(token("5")));
        assertEquals(5, int32.boundTo(int.class).orElseThrow().read(token("5")));
        assertEquals(5L, int32.boundTo(long.class).orElseThrow().read(token("5")));
        assertEquals(BigInteger.valueOf(5), int32.boundTo(BigInteger.class).orElseThrow().read(token("5")));
    }

    @Test
    void readWithTargetAcceptsBoxedAndPrimitiveClassesIdentically() {
        IntegerParser int32 = new IntegerParser(new IntegerSize(32, true));
        assertEquals(5, int32.boundTo(int.class).orElseThrow().read(token("5")));
        assertEquals(5, int32.boundTo(Integer.class).orElseThrow().read(token("5")));
    }

    // ── write() ──────────────────────────────────────────────────────────

    @Test
    void writeRoundTripsThroughRead() {
        IntegerParser int32 = new IntegerParser(new IntegerSize(32, true));
        assertEquals("42", int32.write(int32.read(token("42"))));
        assertEquals("-42", int32.write(int32.read(token("-42"))));
    }

    @Test
    void writeIgnoresOriginalBasedForm() {
        // §5.6's own equivalence rule: 0xFF and 255 bind to the same value, and write() has no way
        // (or need) to recover which form the token was originally written in.
        IntegerParser uint32 = new IntegerParser(new IntegerSize(32, false));
        assertEquals("255", uint32.write(uint32.read(token("0xFF"))));
    }

    /**
     * The standard widths' bounds are precomputed (they are constants of the type, and rebuilding them per
     * value validated was 5% of a bind read's allocation); a width outside that table computes its own. Both
     * paths must enforce the same range, so this pins the one the table does not cover.
     */
    @Test
    void anExoticWidthEnforcesItsRangeThroughTheComputedPath() {
        IntegerParser int24 = new IntegerParser(new IntegerSize(24, true));

        assertEquals(8_388_607, int24.read(token("8388607")).intValue());
        assertEquals(-8_388_608, int24.read(token("-8388608")).intValue());
        assertThrows(AtomValidationException.class, () -> int24.read(token("8388608")));
        assertThrows(AtomValidationException.class, () -> int24.read(token("-8388609")));
    }

    // ── the sparse member set (§5.6's `members`) ────────────────────────

    @Test
    void aMemberSetAdmitsItsMembersAndNothingElse() {
        IntegerParser port = members(80, 443, 8080);

        assertEquals(BigInteger.valueOf(443), big(port, "443"));
        assertThrows(AtomValidationException.class, () -> port.read(token("22")));
        // Adjacent to a member on both sides, so nothing about the set reads as a range.
        assertThrows(AtomValidationException.class, () -> port.read(token("79")));
        assertThrows(AtomValidationException.class, () -> port.read(token("81")));
    }

    @Test
    void membershipIsTheValueDenotedNotTheSpelling() {
        // [TSON-DATA] §4.3: 0x50 and 80 are one number, and the member set compares on the decoded value.
        IntegerParser port = members(80, 443, 8080);
        assertEquals(BigInteger.valueOf(80), big(port, "0x50"));
        assertEquals(BigInteger.valueOf(80), big(port, "0b101_0000"));
        assertEquals(BigInteger.valueOf(80), big(port, "+80"));
    }

    @Test
    void aRefusedMemberNamesTheSetAsTheViolatedConstraint() {
        AtomValidationException refused = assertThrows(AtomValidationException.class,
                () -> members(80, 443, 8080).read(token("22")));
        assertEquals("one of (80, 443, 8080)", refused.expected());
    }

    @Test
    void aMemberSetComposesWithTheFacetsBesideIt() {
        // §5.6: "a value must satisfy all present facets" -- the width still applies to a member that fits it.
        IntegerParser small = new IntegerParser(new IntegerType(Optional.of(new IntegerSize(BigInteger.valueOf(8), true)),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(List.of(BigInteger.valueOf(80)))));
        assertEquals(BigInteger.valueOf(80), big(small, "80"));
        assertThrows(AtomValidationException.class, () -> small.read(token("81")));
    }

    private static IntegerParser members(long... admitted) {
        return new IntegerParser(new IntegerType(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(Arrays.stream(admitted).mapToObj(BigInteger::valueOf).toList())));
    }

    /** The table is keyed by the whole size, so a signed and an unsigned width of the same bits differ. */
    @Test
    void aTabledWidthKeepsSignednessApart() {
        assertThrows(AtomValidationException.class,
                () -> new IntegerParser(new IntegerSize(8, false)).read(token("-1")));
        assertEquals(-1, new IntegerParser(new IntegerSize(8, true)).read(token("-1")).intValue());
        assertEquals(255, new IntegerParser(new IntegerSize(8, false)).read(token("255")).intValue());
        assertThrows(AtomValidationException.class,
                () -> new IntegerParser(new IntegerSize(8, true)).read(token("255")));
    }

    /** A width off the standard ladder is judged by bit length at both ends of its range. */
    @Test
    void anExoticWidthIsExactAtItsEnds() {
        IntegerParser int24 = new IntegerParser(new IntegerSize(24, true));
        assertEquals(BigInteger.valueOf(8_388_607), big(int24, "8388607"));
        assertEquals(BigInteger.valueOf(-8_388_608), big(int24, "-8388608"));
        assertThrows(AtomValidationException.class, () -> int24.read(token("8388608")));
        assertThrows(AtomValidationException.class, () -> int24.read(token("-8388609")));
        IntegerParser uint1 = new IntegerParser(new IntegerSize(1, false));
        assertEquals(1, uint1.read(token("1")).intValue());
        assertThrows(AtomValidationException.class, () -> uint1.read(token("2")));
    }

    /**
     * A width beyond {@code int} bits reads: its range is never built, so three billion bits reads a value into a
     * {@link BigInteger}, refuses one of the wrong sign, and names its range by its power of two.
     */
    @Test
    void aHugeWidthReadsWithoutBuildingItsRange() {
        BigInteger bits = BigInteger.valueOf(3_000_000_000L);
        IntegerParser wide = new IntegerParser(new IntegerSize(bits, true));
        assertInstanceOf(BigInteger.class, wide.read(token("-99999999999999999999999")));
        assertEquals(BigInteger.TEN.pow(40), big(wide, "1" + "0".repeat(40)));
        AtomValidationException refused = assertThrows(AtomValidationException.class,
                () -> new IntegerParser(new IntegerSize(bits, false)).read(token("-1")));
        assertEquals(">= 0 and <= 2^3000000000 - 1", refused.expected());
    }
}
