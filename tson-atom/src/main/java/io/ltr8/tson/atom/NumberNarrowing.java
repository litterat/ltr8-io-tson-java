package io.ltr8.tson.atom;

import io.ltr8.number.NumberForm;
import io.ltr8.number.NumberForms;
import io.ltr8.unicode.units.Quote;

import java.math.BigDecimal;
import java.math.BigInteger;

/**
 * Narrows an exact intermediate value ({@link BigInteger}/{@link BigDecimal}, from {@link
 * NumberForms}) to a caller-supplied target representation. The one place this decision is made --
 * a caller whose target class is the only source of width information, and one whose own declared
 * width narrows first and asks this only to adapt the already-validated value to whatever
 * representation it was asked for, need the identical target-matching logic, so it lives here
 * once rather than once per caller.
 *
 * <p>Throws {@link ArithmeticException} when {@code target} can't hold the value exactly (e.g.
 * narrowing 200 to {@code byte}), and {@link IllegalArgumentException} when {@code target} isn't a
 * supported numeric representation at all -- since "my target is too narrow/wrong" is the caller's
 * problem to classify and report, not a concern about the text the value was read from.
 */
public final class NumberNarrowing {

    /**
     * What a number must be for this processor to hold its exact value: a decimal's scale is an {@code int}, as
     * {@link BigDecimal} holds one. A number past it is refused as a value that does not fit its host class is, and
     * not as a limit: a processor with a wider value reads the document.
     */
    public static final String HELD = "a number whose decimal scale lies in -2147483648 to 2147483647, the exact "
            + "values this processor holds";

    private NumberNarrowing() {
    }

    /**
     * The exact value of {@code form}, which {@code text} spells.
     *
     * @throws AtomValidationException where this processor cannot hold it ({@link #HELD})
     */
    public static BigDecimal exact(NumberForm.FloatForm form, String text) {
        try {
            return NumberForms.toBigDecimal(form);
        } catch (ArithmeticException e) {
            throw unheld(text);
        }
    }

    /**
     * The exact value of {@code literal}, a number {@link BigDecimal#BigDecimal(String)} reads, such as RFC 8259's.
     *
     * @throws AtomValidationException where this processor cannot hold it ({@link #HELD})
     */
    public static BigDecimal exact(String literal) {
        try {
            return new BigDecimal(literal);
        } catch (NumberFormatException e) {
            throw unheld(literal);
        }
    }

    /** The refusal of {@code text}, a number whose exact value this processor cannot hold ({@link #HELD}). */
    public static AtomValidationException unheld(String text) {
        return new AtomValidationException(Quote.of(text) + " is a number whose exact value this processor cannot "
                + "hold: its decimal scale lies outside -2147483648 to 2147483647", HELD);
    }

    public static Object narrowIntegral(BigInteger value, Class<?> target) {
        if (target == byte.class || target == Byte.class) {
            return value.byteValueExact();
        }
        if (target == short.class || target == Short.class) {
            return value.shortValueExact();
        }
        if (target == int.class || target == Integer.class) {
            return value.intValueExact();
        }
        if (target == long.class || target == Long.class) {
            return value.longValueExact();
        }
        if (target == BigInteger.class) {
            return value;
        }
        if (target == float.class || target == Float.class) {
            return value.floatValue();
        }
        if (target == double.class || target == Double.class) {
            return value.doubleValue();
        }
        if (target == BigDecimal.class) {
            return new BigDecimal(value);
        }
        throw new IllegalArgumentException("cannot represent an integer value as " + target);
    }

    /**
     * Narrows a decimal's exact value. Where {@code allowIntegralDecimals}, an integral target reads it as an integer,
     * throwing {@link ArithmeticException} where it has a fraction as where the target cannot hold it; otherwise a
     * decimal has no integral reading.
     */
    public static Object narrowDecimal(BigDecimal value, Class<?> target, boolean allowIntegralDecimals) {
        if (allowIntegralDecimals) {
            if (target == byte.class || target == Byte.class) {
                return value.byteValueExact();
            }
            if (target == short.class || target == Short.class) {
                return value.shortValueExact();
            }
            if (target == int.class || target == Integer.class) {
                return value.intValueExact();
            }
            if (target == long.class || target == Long.class) {
                return value.longValueExact();
            }
            if (target == BigInteger.class) {
                return value.toBigIntegerExact();
            }
        }
        if (target == float.class || target == Float.class) {
            return value.floatValue();
        }
        if (target == double.class || target == Double.class) {
            return value.doubleValue();
        }
        if (target == BigDecimal.class) {
            return value;
        }
        throw new IllegalArgumentException("cannot represent a float value as " + target
                + " -- write it as an integer token if an exact integral type is intended");
    }

    /**
     * Narrows an already-rounded approximate value (a {@code double}, at whatever precision its
     * source actually rounded to -- a {@code float} and a {@code double} both round through here
     * uniformly, since a float-precision value widens to {@code double} losslessly) to a target,
     * including {@code NaN}/{@code Infinity}, which {@link #narrowIntegral}/{@link #narrowDecimal}
     * never see. Unlike those two, there is no "exact fit" concept to enforce for {@code float}
     * targets -- IEEE narrowing (double to float) is inherently lossy by definition, not an error
     * condition the way an out-of-range integer narrowing is -- so this never throws {@link
     * ArithmeticException}, only {@link IllegalArgumentException} for a target that can't represent
     * the value at all ({@code BigInteger}/{@code BigDecimal} can't hold {@code NaN}/{@code
     * Infinity}; nothing but {@code float}/{@code double} can).
     */
    public static Object narrowApproximate(double value, Class<?> target) {
        if (target == double.class || target == Double.class) {
            return value;
        }
        if (target == float.class || target == Float.class) {
            return (float) value;
        }
        if (target == BigDecimal.class) {
            if (Double.isNaN(value) || Double.isInfinite(value)) {
                throw new IllegalArgumentException("cannot represent "
                        + (Double.isNaN(value) ? "NaN" : (value > 0 ? "Infinity" : "-Infinity")) + " as BigDecimal");
            }
            return new BigDecimal(value);
        }
        throw new IllegalArgumentException("cannot represent an approximate value as " + target
                + " -- only float/double/BigDecimal can represent it");
    }

    /** The targets {@link #narrowIntegral} reaches -- what an exact integral family reads into. */
    public static boolean narrowsIntegral(Class<?> target) {
        return target == byte.class || target == Byte.class || target == short.class || target == Short.class
                || target == int.class || target == Integer.class || target == long.class || target == Long.class
                || target == BigInteger.class || target == float.class || target == Float.class
                || target == double.class || target == Double.class || target == BigDecimal.class;
    }

    /** The targets {@link #narrowDecimal} reaches with the same {@code allowIntegralDecimals}. */
    public static boolean narrowsDecimal(Class<?> target, boolean allowIntegralDecimals) {
        if (allowIntegralDecimals) {
            return narrowsIntegral(target);
        }
        return target == float.class || target == Float.class || target == double.class || target == Double.class
                || target == BigDecimal.class;
    }

    /** The targets {@link #narrowApproximate} reaches -- the same three, an infinity having no exact reading. */
    public static boolean narrowsApproximate(Class<?> target) {
        return narrowsDecimal(target, false);
    }
}