package io.ltr8.tson.atom.parser;

import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.schema.atom.AtomFamily;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.meta.CountType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The kernel's {@code meta.count}: decimal digits to a {@code long}, 0 to 2^63-1, one spelling per value, and inclusive
 * {@code min} and {@code max}.
 */
class CountParserTest {

    private static final CountParser COUNT = CountParser.UNCONSTRAINED;

    @Test
    void decimalDigitsReadToTheirValue() {
        assertEquals(0L, COUNT.read("0"));
        assertEquals(10L, COUNT.read("10"));
        assertEquals(Long.MAX_VALUE, COUNT.read("9223372036854775807"));
        assertEquals("1048576", COUNT.write(1048576L));
    }

    /** A spelling an integer admits and a count does not is outside the count's grammar, never out of its range. */
    @ParameterizedTest
    @ValueSource(strings = {"+5", "-1", "-0", "0x5", "0X5", "0o7", "0b1", "1_000", "010", "00", "1.0", "1e2", ".5",
            "", " 5", "5 ", "\uFF15", "inf", "nan", "five"})
    void everyOtherSpellingIsOutsideTheGrammar(String text) {
        AtomParseException refused = assertThrows(AtomParseException.class, () -> COUNT.read(text), text);
        assertTrue(refused.getMessage().contains("is not a count"), refused.getMessage());
    }

    /** Well-formed past 2^63-1, however many digits: the type's range, judged without summing every digit. */
    @ParameterizedTest
    @ValueSource(strings = {"9223372036854775808", "9999999999999999999", "18446744073709551616",
            "100000000000000000000000000000"})
    void aWellFormedCountPastTheCeilingIsOutOfRange(String text) {
        AtomValidationException refused = assertThrows(AtomValidationException.class, () -> COUNT.read(text), text);
        assertEquals(">= 0 and <= 9223372036854775807", refused.expected());
    }

    @Test
    void minAndMaxAreInclusive() {
        CountParser range = new CountParser(new CountType(Optional.of(1L), Optional.of(10L)));

        assertEquals(1L, range.read("1"));
        assertEquals(10L, range.read("10"));
        assertEquals(">= 1", assertThrows(AtomValidationException.class, () -> range.read("0")).expected());
        assertEquals("<= 10", assertThrows(AtomValidationException.class, () -> range.read("11")).expected());
    }

    /** Every integral target, each exact or refused; nothing else. */
    @Test
    void anIntegralTargetNarrowsExactlyAndNoOtherBinds() {
        assertEquals(7L, COUNT.boundTo(long.class).orElseThrow().read("7"));
        AtomType<?> asInt = COUNT.boundTo(Integer.class).orElseThrow();
        assertEquals(Integer.MAX_VALUE, asInt.read("2147483647"));
        assertThrows(ArithmeticException.class, () -> asInt.read("2147483648"));
        assertEquals((short) 300, COUNT.boundTo(short.class).orElseThrow().read("300"));
        assertThrows(ArithmeticException.class, () -> COUNT.boundTo(Byte.class).orElseThrow().read("128"));
        assertEquals(BigInteger.valueOf(Long.MAX_VALUE),
                COUNT.boundTo(BigInteger.class).orElseThrow().read("9223372036854775807"));

        for (Class<?> other : List.of(String.class, double.class, Double.class, float.class, BigDecimal.class,
                Number.class, Object.class)) {
            assertTrue(COUNT.boundTo(other).isEmpty(), other.getName());
        }
    }

    @Test
    void aBoundTargetKeepsTheFacets() {
        AtomType<?> asInt = new CountParser(new CountType(Optional.empty(), Optional.of(3L))).boundTo(int.class)
                .orElseThrow();

        assertThrows(AtomValidationException.class, () -> asInt.read("4"));
    }

    /** The kernel alone reads a count: the family is meta.tn's, number-form, and reads through no numeric library. */
    @Test
    void theKernelHoldsTheFamilyAsANumberForm() {
        AtomVocabulary kernel = AtomVocabulary.of(List.of(StandardLibraries.META.atoms()));

        assertInstanceOf(CountParser.class, kernel.forBody(CountType.UNCONSTRAINED).orElseThrow());
        assertEquals(AtomFamily.Form.NUMBER, kernel.familyOf(CountType.UNCONSTRAINED).orElseThrow().form());
        assertTrue(kernel.forName("count").isEmpty(), "a count has no root name");
    }
}
