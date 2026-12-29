package io.ltr8.tson.numeric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.number.Complex;
import io.ltr8.number.Rational;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * numeric.tn's names read with no schema ([TSON-DATA] §5.6): each token as a reader hands it over, after escape
 * processing, read by name through the library alone, and the value it reads to or the refusal that turns it away.
 */
class NumericValueFormsTest {

    private static final AtomVocabulary ALONE = AtomVocabulary.of(List.of(TsonNumeric.LIBRARY.atoms()));

    /** A token outside the atom's grammar is a resolver error, a value outside its value space a validation one (§5.2). */
    private static final Class<AtomParseException> FORM = AtomParseException.class;
    private static final Class<AtomValidationException> CONSTRAINT = AtomValidationException.class;

    static Stream<Arguments> accepted() {
        return Stream.of(
                accepts("complex", "-2.5j", complex("0", "-2.5")),
                accepts("complex", "42", complex("42", "0")),
                accepts("complex", "3+4i", complex("3", "4")),
                accepts("complex", "0.5i", complex("0", "0.5")),
                accepts("complex", "0.5-0.25i", complex("0.5", "-0.25")),
                accepts("float32", "-3.5", new BigDecimal("-3.5")),
                accepts("float32", "0x.8p1", new BigDecimal("1.0")),
                accepts("float64", "12.5", new BigDecimal("12.5")),
                accepts("float64", "0x1.8p3", new BigDecimal("12.0")),
                accepts("int32", "-2147483648", new BigDecimal("-2147483648")),
                accepts("int32", "200", new BigDecimal("200")),
                accepts("uint32", "0xFF00_0000", new BigDecimal("4278190080")),
                accepts("uint32", "0", new BigDecimal("0")),
                accepts("uint64", "18446744073709551615", new BigDecimal("18446744073709551615")),
                accepts("number", "42", new BigDecimal("42")),
                accepts("number", "199.90", new BigDecimal("199.90")),
                accepts("rational", "-2/4", rational(-1, 2)),
                accepts("rational", "2/3", rational(2, 3)));
    }

    static Stream<Arguments> refused() {
        return Stream.of(
                refuses("complex", "0xFF", FORM),
                refuses("float32", "twelve", FORM),
                refuses("float64", "0xFF", FORM),
                refuses("int32", "3.14", FORM),
                refuses("int32", "twelve", FORM),
                refuses("int32", "9999999999", CONSTRAINT),
                refuses("number", "0xFF", FORM),
                refuses("number", ".inf", FORM),
                refuses("rational", "0xFF", FORM),
                refuses("rational", "1/0", FORM),
                refuses("uint32", "-10", CONSTRAINT));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("accepted")
    void readsTheValue(String name, String token, Object value) throws Throwable {
        RuntimeAtom<?, ?> atom = atom(name);
        switch (value) {
            // compareTo, not equals: scale is not part of a number's value, so 1.0 and 1 are one value.
            case BigDecimal number -> {
                BigDecimal read = (BigDecimal) read(atom, BigDecimal.class, token);
                assertEquals(0, number.compareTo(read), () -> read + " is not " + number);
            }
            case Complex complex -> {
                Complex read = (Complex) read(atom, Complex.class, token);
                assertEquals(0, complex.real().compareTo(read.real()), () -> read + " is not " + complex);
                assertEquals(0, complex.imaginary().compareTo(read.imaginary()), () -> read + " is not " + complex);
            }
            default -> assertEquals(value, read(atom, value.getClass(), token));
        }
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("refused")
    void refusesTheToken(String name, String token, Class<? extends AtomTypeException> refusal) {
        assertThrows(refusal, () -> atom(name).read(token));
    }

    private static Arguments accepts(String name, String token, Object value) {
        return Arguments.of(name, token, value);
    }

    private static Arguments refuses(String name, String token, Class<? extends AtomTypeException> refusal) {
        return Arguments.of(name, token, refusal);
    }

    private static RuntimeAtom<?, ?> atom(String name) {
        return ALONE.instance(name).orElseThrow(() -> new AssertionError("the library names no atom '" + name + "'"));
    }

    private static Object read(RuntimeAtom<?, ?> atom, Class<?> target, String token) throws Throwable {
        return TextReads.bind(atom, target).invoke((CharSequence) token);
    }

    private static Rational rational(long numerator, long denominator) {
        return new Rational(BigInteger.valueOf(numerator), BigInteger.valueOf(denominator));
    }

    private static Complex complex(String real, String imaginary) {
        return new Complex(new BigDecimal(real), new BigDecimal(imaginary));
    }
}
