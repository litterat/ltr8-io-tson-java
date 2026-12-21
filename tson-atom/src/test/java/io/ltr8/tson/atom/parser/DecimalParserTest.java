package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import org.junit.jupiter.api.Test;
import io.ltr8.tson.schema.numeric.DecimalType;
import io.ltr8.tson.base.LimitExceededException;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DecimalParserTest {

    private static String token(String text) {
        return text;
    }

    private static DecimalParser decimalType(Optional<BigDecimal> min, Optional<BigDecimal> multipleOf,
                                             Optional<Long> totalDigits, Optional<Long> fractionDigits) {
        return new DecimalParser(min, Optional.empty(), Optional.empty(), Optional.empty(),
                multipleOf, totalDigits, fractionDigits);
    }

    // ── §7.6 form acceptance (§5.6: "!number accepts integer/float, not the special values") ──

    @Test
    void acceptsPlainIntegers() {
        assertEquals(new BigDecimal("42"), DecimalParser.UNCONSTRAINED.read(token("42")));
    }

    @Test
    void aNumberWhoseExponentIsOutsideDecimal128sIsALimitRefusal() {
        for (String text : List.of("1e9007199254740993", "1e2147483649", "-1.5e-2147483648", "1e6145", "1e-6177")) {
            LimitExceededException e = assertThrows(LimitExceededException.class,
                    () -> DecimalParser.UNCONSTRAINED.read(token(text)), text);
            assertEquals("an exponent from -6176 to 6144", e.expected());
        }
        for (String text : List.of("1e1024", "1e6144", "1e-6176", "-9.9e6144")) {
            assertEquals(new BigDecimal(text), DecimalParser.UNCONSTRAINED.read(token(text)), text);
        }
    }

    @Test
    void acceptsFloats() {
        assertEquals(new BigDecimal("199.90"), DecimalParser.UNCONSTRAINED.read(token("199.90")));
    }

    @Test
    void preservesExactlyAsWritten() {
        // §5.6: exact tier, "preserved as written" -- 199.90 keeps its trailing zero, unlike a
        // double round-trip which would normalize it away.
        assertEquals("199.90", DecimalParser.UNCONSTRAINED.read(token("199.90")).toString());
    }

    @Test
    void basedIntegerFormIsRejected() {
        // §5.6: number's accepted forms are integer/float only, not based-integer.
        assertThrows(AtomParseException.class, () -> DecimalParser.UNCONSTRAINED.read(token("0xFF")));
    }

    @Test
    void specialValuesAreRejected() {
        // §5.6: "!number, being exact, does not accept the special values."
        assertThrows(AtomParseException.class, () -> DecimalParser.UNCONSTRAINED.read(token(".inf")));
        assertThrows(AtomParseException.class, () -> DecimalParser.UNCONSTRAINED.read(token(".nan")));
    }

    @Test
    void nonNumericTokenIsAParseError() {
        assertThrows(AtomParseException.class, () -> DecimalParser.UNCONSTRAINED.read(token("twelve")));
    }

    // ── Constraint vocabulary ────────────────────────────────────────────────

    @Test
    void minRejectsBelowBound() {
        DecimalParser type = decimalType(Optional.of(new BigDecimal("0")), Optional.empty(), Optional.empty(), Optional.empty());
        assertEquals(new BigDecimal("0"), type.read(token("0")));
        assertThrows(AtomValidationException.class, () -> type.read(token("-0.01")));
    }

    @Test
    void multipleOfRejectsNonMultiples() {
        DecimalParser type = decimalType(Optional.empty(), Optional.of(new BigDecimal("0.05")), Optional.empty(), Optional.empty());
        assertEquals(new BigDecimal("0.10"), type.read(token("0.10")));
        assertThrows(AtomValidationException.class, () -> type.read(token("0.11")));
    }

    @Test
    void totalDigitsRejectsTooManySignificantDigits() {
        DecimalParser type = decimalType(Optional.empty(), Optional.empty(), Optional.of(3L), Optional.empty());
        assertEquals(new BigDecimal("123"), type.read(token("123")));
        assertThrows(AtomValidationException.class, () -> type.read(token("1234")));
    }

    @Test
    void fractionDigitsRejectsTooManyDecimalPlaces() {
        DecimalParser type = decimalType(Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(2L));
        assertEquals(new BigDecimal("1.23"), type.read(token("1.23")));
        assertThrows(AtomValidationException.class, () -> type.read(token("1.234")));
    }

    // ── the sparse member set (§5.6's `members`) ────────────────────────

    @Test
    void aMemberSetAdmitsItsMembersAndNothingElse() {
        DecimalParser price = members("1", "2.50");

        assertEquals(new BigDecimal("2.50"), price.read(token("2.50")));
        assertThrows(AtomValidationException.class, () -> price.read(token("3")));
        assertThrows(AtomValidationException.class, () -> price.read(token("2.51")));
    }

    @Test
    void membershipIsTheValueDenotedNotTheScale() {
        // BigDecimal's own equality is not [TSON-DATA] §4.3's identity: 2.50 and 2.5 are two objects and
        // one number, so the comparison is compareTo. The value read back still keeps what was written.
        DecimalParser price = members("1", "2.50");
        assertEquals(new BigDecimal("2.5"), price.read(token("2.5")));
        assertEquals(new BigDecimal("1.00"), price.read(token("1.00")));
        assertEquals(new BigDecimal("1E+2"), members("100").read(token("1E+2")));
    }

    @Test
    void aRefusedMemberNamesTheSetAsTheViolatedConstraint() {
        AtomValidationException refused = assertThrows(AtomValidationException.class,
                () -> members("1", "2.50").read(token("3")));
        assertEquals("one of (1, 2.50)", refused.expected());
    }

    @Test
    void aMemberSetComposesWithTheFacetsBesideIt() {
        // §5.6: "a value must satisfy all present facets" -- a member still has to clear the bound beside it.
        DecimalParser type = new DecimalParser(new DecimalType(Optional.of(new BigDecimal("2")), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(List.of(new BigDecimal("1"), new BigDecimal("2.50")))));
        assertEquals(new BigDecimal("2.50"), type.read(token("2.50")));
        assertThrows(AtomValidationException.class, () -> type.read(token("1")));
    }

    @Test
    void aTrailingZeroChangesNeitherMembershipNorTheDigitCounts() {
        // numeric.tn: "scale is not part of the value -- 1, 1.0 and 1.00 are one value", so no facet may see
        // the difference. 2.500 is the member 2.50, is a whole number of tenths, and has three significant
        // digits rather than four.
        DecimalParser type = new DecimalParser(new DecimalType(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of(3L), Optional.of(1L),
                Optional.of(List.of(new BigDecimal("2.50")))));
        assertEquals(new BigDecimal("2.500"), type.read(token("2.500")));
    }

    private static DecimalParser members(String... admitted) {
        return new DecimalParser(new DecimalType(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(Arrays.stream(admitted).map(BigDecimal::new).toList())));
    }

    // ── read(token, target) ──────────────────────────────────────────────────

    @Test
    void readWithTargetNarrowsToDoubleOrFloat() {
        assertEquals(199.90, DecimalParser.UNCONSTRAINED.boundTo(double.class).orElseThrow().read(token("199.90")));
        assertEquals(199.90f, DecimalParser.UNCONSTRAINED.boundTo(float.class).orElseThrow().read(token("199.90")));
    }

    @Test
    void writeRoundTripsThroughRead() {
        BigDecimal value = DecimalParser.UNCONSTRAINED.read(token("199.90"));
        assertEquals("199.90", DecimalParser.UNCONSTRAINED.write(value));
    }
}
