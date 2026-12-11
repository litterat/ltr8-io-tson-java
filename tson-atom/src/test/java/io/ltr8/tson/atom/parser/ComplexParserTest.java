package io.ltr8.tson.atom.parser;

import io.ltr8.tson.atom.AtomParseException;
import io.ltr8.tson.atom.AtomValidationException;
import io.ltr8.tson.atom.NumberNarrowing;
import io.ltr8.number.Complex;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ComplexParserTest {

    private static String token(String text) {
        return text;
    }

    @Test
    void aPartThisProcessorCannotHoldIsAConstraintViolation() {
        for (String text : new String[] {"1e2147483649", "1+1e2147483649i", "1e2147483649+1i"}) {
            assertEquals(NumberNarrowing.HELD, assertThrows(AtomValidationException.class,
                    () -> ComplexParser.UNCONSTRAINED.read(token(text))).expected(), text);
        }
    }

    @Test
    void acceptsTwoPartForm() {
        assertEquals(new Complex(new BigDecimal("3"), new BigDecimal("4")),
                ComplexParser.UNCONSTRAINED.read(token("3+4i")));
    }

    /**
     * A zero-led magnitude reaches the atom now: the grammar always admitted it (§7.6's {@code
     * decimal-natural} is {@code "0" / nonzero-digit ...}), and the regex it was written as did not --
     * see {@code NumberGrammarTest.complexAdmitsAZeroLedMagnitude}.
     */
    @Test
    void acceptsAZeroLedMagnitude() {
        assertEquals(new Complex(new BigDecimal("0"), new BigDecimal("0.5")),
                ComplexParser.UNCONSTRAINED.read(token("0.5i")));
        assertEquals(new Complex(new BigDecimal("0.5"), new BigDecimal("-0.25")),
                ComplexParser.UNCONSTRAINED.read(token("0.5-0.25i")));
    }

    @Test
    void acceptsNegativeRealAndImaginaryParts() {
        assertEquals(new Complex(new BigDecimal("-3.5"), new BigDecimal("-2")),
                ComplexParser.UNCONSTRAINED.read(token("-3.5-2j")));
    }

    @Test
    void acceptsImaginaryOnlyForm() {
        // Real part implicitly zero.
        assertEquals(new Complex(BigDecimal.ZERO, new BigDecimal("4")),
                ComplexParser.UNCONSTRAINED.read(token("4i")));
    }

    @Test
    void acceptsPlainIntegerAsRealOnlyComplex() {
        // §5.6: !complex accepts complex/float/integer -- a bare integer is real-only.
        assertEquals(new Complex(new BigDecimal("42"), BigDecimal.ZERO),
                ComplexParser.UNCONSTRAINED.read(token("42")));
    }

    @Test
    void acceptsPlainFloatAsRealOnlyComplex() {
        assertEquals(new Complex(new BigDecimal("3.14"), BigDecimal.ZERO),
                ComplexParser.UNCONSTRAINED.read(token("3.14")));
    }

    @Test
    void basedIntegerFormIsRejected() {
        // §5.6's accepted forms for !complex are complex/float/integer, not based-integer.
        assertThrows(AtomParseException.class, () -> ComplexParser.UNCONSTRAINED.read(token("0xFF")));
    }

    @Test
    void nonNumericTokenIsAParseError() {
        assertThrows(AtomParseException.class, () -> ComplexParser.UNCONSTRAINED.read(token("twelve")));
    }

    @Test
    void missingImagUnitOnTwoMagnitudesIsAParseError() {
        // "3+4" without a trailing i/j doesn't match the complex grammar, and isn't a bare
        // integer/float either.
        assertThrows(AtomParseException.class, () -> ComplexParser.UNCONSTRAINED.read(token("3+4")));
    }

    // ── read(token, target) via AtomType's default ──────────────────────────────────────────

    @Test
    void readWithMatchingTargetReturnsTheValue() {
        Complex expected = new Complex(new BigDecimal("3"), new BigDecimal("4"));
        assertEquals(expected, ComplexParser.UNCONSTRAINED.boundTo(Complex.class).orElseThrow().read(token("3+4i")));
    }

    @Test
    void aTargetTheFamilyDoesNotReachIsRefusedBeforeAnyValue() {
        // Empty rather than a thrown refusal: the answer does not depend on a value, so it is available
        // where the reader is built. A text target is admitted -- this family's wire form is text.
        assertTrue(ComplexParser.UNCONSTRAINED.boundTo(Integer.class).isEmpty());
        assertTrue(ComplexParser.UNCONSTRAINED.boundTo(Complex.class).isPresent());
        assertTrue(ComplexParser.UNCONSTRAINED.boundTo(String.class).isPresent());
    }

    // ── write() ──────────────────────────────────────────────────────────

    @Test
    void writeAlwaysUsesTheFullTwoPartFormWithAnExplicitMiddleSign() {
        assertEquals("3+4i", ComplexParser.UNCONSTRAINED.write(new Complex(new BigDecimal("3"), new BigDecimal("4"))));
        assertEquals("3-4i", ComplexParser.UNCONSTRAINED.write(new Complex(new BigDecimal("3"), new BigDecimal("-4"))));
        assertEquals("-3+4i", ComplexParser.UNCONSTRAINED.write(new Complex(new BigDecimal("-3"), new BigDecimal("4"))));
    }

    @Test
    void writeUsesPlainStringNotScientificNotation() {
        Complex value = new Complex(new BigDecimal("0.0001"), new BigDecimal("2000000"));
        assertEquals("0.0001+2000000i", ComplexParser.UNCONSTRAINED.write(value));
    }
}
