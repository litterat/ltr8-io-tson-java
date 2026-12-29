package io.ltr8.tson.schema.atom;

import io.ltr8.number.DecimalFormat;
import io.ltr8.number.NumberConstraintException.Constraint;
import io.ltr8.number.NumberForm;
import io.ltr8.number.NumberForms;
import io.ltr8.number.NumberLimitException;
import io.ltr8.number.NumberLimitException.Limit;
import io.ltr8.number.NumberSyntaxException.Reason;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.base.policy.LimitsPolicy;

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
     * decimal128's exponents, subnormals included: the range {@code ltr8-number} reads an exact decimal in. A refusal
     * names only the end passed, and a reader is told both.
     */
    private static final int LEAST_EXPONENT = -6_176;
    private static final int GREATEST_EXPONENT = 6_144;

    /** A literal reaches {@link #exact(String)} lexed, its length counted, so its exponent is all that is refused. */
    private static final DecimalFormat EXACT = DecimalFormat.builder().allowPlusSign(true).allowLeadingPoint(true)
            .allowSeparators(true).maxLength(LimitsPolicy.MOST_NUMERIC_LITERAL_LENGTH)
            .readRefusal(new DecimalFormat.ReadRefusal() {
                @Override
                public RuntimeException syntax(CharSequence text, int from, int to, DecimalFormat format,
                        Reason reason, int index) {
                    return new IllegalStateException("a lexed number refused as " + reason + " at index " + index);
                }

                @Override
                public RuntimeException length(CharSequence text, int from, int to, DecimalFormat format,
                        Constraint constraint, long count, long bound) {
                    return new IllegalStateException("a lexed number refused by " + constraint);
                }

                @Override
                public RuntimeException bound(CharSequence text, int from, int to, DecimalFormat format,
                        Constraint constraint, BigDecimal bound) {
                    return new IllegalStateException(constraint + " refused a number read with no option set");
                }

                @Override
                public RuntimeException limit(CharSequence text, int from, int to, DecimalFormat format, Limit limit,
                        long bound, int index) {
                    return limit == Limit.EXPONENT ? exponent(bound)
                            : new IllegalStateException("a BigDecimal read refused past " + limit);
                }
            }).build();

    private NumberNarrowing() {
    }

    /**
     * The exact value of {@code literal}, an {@code integer} or {@code float} of [TSON-DATA] §7.6's grammar, such as
     * RFC 8259's {@code number}.
     *
     * @throws LimitExceededException where its exponent is outside decimal128's ({@link #exponent(long)})
     */
    public static BigDecimal exact(String literal) {
        return EXACT.readBigDecimal(literal);
    }

    /**
     * The exact value of {@code form}.
     *
     * @throws LimitExceededException where its exponent is outside decimal128's ({@link #exponent(long)})
     */
    public static BigDecimal exact(NumberForm.FloatForm form) {
        try {
            return NumberForms.toBigDecimal(form);
        } catch (NumberLimitException e) {
            throw switch (e.limit()) {
                case EXPONENT -> exponent(e.bound());
                case RANGE, WIDTH -> new IllegalStateException("a BigDecimal conversion refused past " + e.limit(), e);
            };
        }
    }

    /**
     * The refusal of a number whose leading digit's power of ten lies outside decimal128's, the exact decimals
     * {@code ltr8-number} reads: [TSON-DATA] §9.1's, since the value is not judged. Its position is the reader's to
     * state.
     *
     * @param bound the end passed, as {@link NumberLimitException#bound()} gives it
     */
    public static LimitExceededException exponent(long bound) {
        String range = LEAST_EXPONENT + " to " + GREATEST_EXPONENT;
        return new LimitExceededException("a number whose exponent lies outside " + range + ", decimal128's, the "
                + "range this processor reads; the document is not being judged", Math.toIntExact(bound),
                "an exponent from " + range, "an exponent outside " + range, null);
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