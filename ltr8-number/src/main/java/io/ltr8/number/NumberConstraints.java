package io.ltr8.number;

import io.ltr8.number.NumberConstraintException.Constraint;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

/**
 * A {@link NumberParser}'s bounds and {@code multipleOf}, which judge the exact value a text names whatever the read's
 * target, so that the four reads of one text agree on every verdict. Prepared once, so that a {@code long} judges in
 * {@code long} arithmetic and a {@code double} in {@code double} comparisons, falling back to the text's exact value
 * only where those cannot tell.
 */
final class NumberConstraints {

    /** A bound past it is past every {@code long}, and stands for any such bound in the {@code long} comparison. */
    private static final BigInteger PAST_LONGS = BigInteger.TEN.pow(20);
    private static final BigInteger LEAST_LONG = BigInteger.valueOf(Long.MIN_VALUE);
    private static final BigInteger GREATEST_LONG = BigInteger.valueOf(Long.MAX_VALUE);
    private static final BigInteger FIVE = BigInteger.valueOf(5);

    /** Each bound null where unset, and its constraint null with it. */
    private final BigDecimal lower;
    private final Constraint lowerConstraint;
    private final BigDecimal upper;
    private final Constraint upperConstraint;

    /** {@code multipleOf} as {@code step * 10^-stepScale}, trailing zeros stripped; {@code step} null where unset. */
    private final BigInteger step;
    private final int stepScale;
    /** The greater of the twos and the fives in {@code step}: no power of ten past it changes what it divides. */
    private final int stepTwosFives;

    /** The least and greatest {@code long} the bounds admit, each flag set where the bound admits none. */
    private final long leastLong;
    private final boolean lowerAboveLongs;
    private final long greatestLong;
    private final boolean upperBelowLongs;
    /** The integer whose multiples are the integer multiples of {@code multipleOf}, or 0 where no {@code long} holds it. */
    private final long longStep;

    /** Each bound rounded to the nearest {@code double}, as a {@code double} read rounds its text. */
    private final double lowerDouble;
    private final double upperDouble;

    private NumberConstraints(BigDecimal lower, boolean lowerExclusive, BigDecimal upper, boolean upperExclusive,
            BigDecimal multipleOf) {
        this.lower = lower;
        this.lowerConstraint = lower == null ? null : lowerExclusive ? Constraint.EXCLUSIVE_MIN : Constraint.MIN;
        this.upper = upper;
        this.upperConstraint = upper == null ? null : upperExclusive ? Constraint.EXCLUSIVE_MAX : Constraint.MAX;
        BigInteger least = lower == null ? LEAST_LONG
                : lowerExclusive ? floor(lower).add(BigInteger.ONE) : floor(lower.negate()).negate();
        BigInteger greatest = upper == null ? GREATEST_LONG
                : upperExclusive ? floor(upper.negate()).negate().subtract(BigInteger.ONE) : floor(upper);
        this.lowerAboveLongs = least.compareTo(GREATEST_LONG) > 0;
        this.leastLong = least.max(LEAST_LONG).min(GREATEST_LONG).longValue();
        this.upperBelowLongs = greatest.compareTo(LEAST_LONG) < 0;
        this.greatestLong = greatest.max(LEAST_LONG).min(GREATEST_LONG).longValue();
        this.lowerDouble = lower == null ? Double.NEGATIVE_INFINITY : lower.doubleValue();
        this.upperDouble = upper == null ? Double.POSITIVE_INFINITY : upper.doubleValue();
        if (multipleOf == null) {
            this.step = null;
            this.stepScale = 0;
            this.stepTwosFives = 0;
            this.longStep = 0;
            return;
        }
        BigDecimal stripped = multipleOf.stripTrailingZeros();
        this.step = stripped.unscaledValue();
        this.stepScale = stripped.scale();
        int twos = step.getLowestSetBit();
        int fives = 0;
        BigInteger withoutFives = step;
        BigInteger[] qr = withoutFives.divideAndRemainder(FIVE);
        while (qr[1].signum() == 0) {
            withoutFives = qr[0];
            fives++;
            qr = withoutFives.divideAndRemainder(FIVE);
        }
        this.stepTwosFives = Math.max(twos, fives);
        BigInteger integerStep;
        if (stepScale > 0) {
            // v * 10^stepScale supplies up to stepScale twos and fives of what step needs v to hold
            integerStep = withoutFives.shiftRight(Math.min(twos, stepScale))
                    .multiply(FIVE.pow(Math.max(0, fives - stepScale)));
        } else {
            integerStep = (long) stripped.precision() - stepScale > 19 ? null
                    : step.multiply(BigInteger.TEN.pow(-stepScale));
        }
        this.longStep = integerStep != null && integerStep.bitLength() < Long.SIZE ? integerStep.longValue() : 0;
    }

    /**
     * The constraints of these options, or null where none is set.
     *
     * @throws IllegalArgumentException as {@link NumberParser.Builder#build()} states
     */
    static NumberConstraints of(BigDecimal min, BigDecimal exclusiveMin, BigDecimal max, BigDecimal exclusiveMax,
            BigDecimal multipleOf) {
        if (min != null && exclusiveMin != null) {
            throw new IllegalArgumentException("min " + min + " and exclusiveMin " + exclusiveMin
                    + " are both set, and a lower bound is one or the other");
        }
        if (max != null && exclusiveMax != null) {
            throw new IllegalArgumentException("max " + max + " and exclusiveMax " + exclusiveMax
                    + " are both set, and an upper bound is one or the other");
        }
        if (multipleOf != null && multipleOf.signum() <= 0) {
            throw new IllegalArgumentException("multipleOf " + multipleOf + " is not greater than zero, and a step "
                    + "is");
        }
        BigDecimal lower = min != null ? min : exclusiveMin;
        BigDecimal upper = max != null ? max : exclusiveMax;
        if (lower != null && upper != null) {
            String bounds = (min != null ? "min " : "exclusiveMin ") + lower + (max != null ? " and max "
                    : " and exclusiveMax ") + upper;
            int sign = lower.compareTo(upper);
            if (sign > 0) {
                throw new IllegalArgumentException(bounds + " leave nothing between them: the lower is greater "
                        + "than the upper");
            }
            if (sign == 0 && (exclusiveMin != null || exclusiveMax != null)) {
                throw new IllegalArgumentException(bounds + " leave nothing between them: they are one value, "
                        + "which an exclusive bound excludes");
            }
            if (multipleOf != null) {
                BigInteger first = exclusiveMin != null ? quotientFloor(lower, multipleOf).add(BigInteger.ONE)
                        : quotientFloor(lower.negate(), multipleOf).negate();
                BigInteger last = exclusiveMax != null
                        ? quotientFloor(upper.negate(), multipleOf).negate().subtract(BigInteger.ONE)
                        : quotientFloor(upper, multipleOf);
                if (first.compareTo(last) > 0) {
                    throw new IllegalArgumentException(bounds + " leave no multiple of multipleOf " + multipleOf
                            + " between them");
                }
            }
        }
        if (lower == null && upper == null && multipleOf == null) {
            return null;
        }
        return new NumberConstraints(lower, exclusiveMin != null, upper, exclusiveMax != null, multipleOf);
    }

    /** The first constraint {@code value} breaks, or null; in {@code long} arithmetic. */
    Constraint judge(long value) {
        if (value < leastLong || lowerAboveLongs) {
            return lowerConstraint;
        }
        if (value > greatestLong || upperBelowLongs) {
            return upperConstraint;
        }
        if (step != null && (longStep != 0 ? value % longStep != 0 : !isMultiple(BigInteger.valueOf(value), 0))) {
            return Constraint.MULTIPLE_OF;
        }
        return null;
    }

    /**
     * Whether a {@code double} read's verdict needs its text's exact value: it is finite and {@code multipleOf} is
     * set, which no {@code double} comparison answers, or it is a bound's nearest {@code double}, which a text on
     * either side of the bound rounds to.
     */
    boolean settlesExactly(double value) {
        return Double.isFinite(value) && (step != null || lower != null && value == lowerDouble
                || upper != null && value == upperDouble);
    }

    /**
     * The first constraint a {@code double} breaks, or null, where it does not {@link #settlesExactly settle exactly}.
     * Rounding to the nearest {@code double} keeps order, so a text whose {@code double} lies to one side of a bound's
     * own lies to that side of the bound. NaN lies within no bound and is no multiple; an infinity lies beyond
     * every bound on its side.
     */
    Constraint judge(double value) {
        if (lower != null && !(value > lowerDouble)) {
            return lowerConstraint;
        }
        if (upper != null && !(value < upperDouble)) {
            return upperConstraint;
        }
        return step != null ? Constraint.MULTIPLE_OF : null;
    }

    /** The first constraint {@code value} breaks, or null. */
    Constraint judge(BigDecimal value) {
        if (lower != null && broken(value.compareTo(lower), lowerConstraint)) {
            return lowerConstraint;
        }
        if (upper != null && broken(-value.compareTo(upper), upperConstraint)) {
            return upperConstraint;
        }
        return step != null && !isMultiple(value.unscaledValue(), value.scale()) ? Constraint.MULTIPLE_OF : null;
    }

    /**
     * The first constraint {@code unscaled * 10^-scale} breaks, or null: a text's exact value, whose scale an
     * exponent can carry past an {@code int}.
     */
    Constraint judge(BigInteger unscaled, long scale) {
        if (lower != null && broken(compare(unscaled, scale, lower), lowerConstraint)) {
            return lowerConstraint;
        }
        if (upper != null && broken(-compare(unscaled, scale, upper), upperConstraint)) {
            return upperConstraint;
        }
        return step != null && !isMultiple(unscaled, scale) ? Constraint.MULTIPLE_OF : null;
    }

    /** Whether a value on the {@code inside} side of a bound, by its sign, breaks it. */
    private static boolean broken(int inside, Constraint bound) {
        return bound == Constraint.EXCLUSIVE_MIN || bound == Constraint.EXCLUSIVE_MAX ? inside <= 0 : inside < 0;
    }

    /**
     * {@code a * 10^-scale} against {@code bound}, by the position of each one's leading digit before any digit is
     * multiplied out, so that an exponent costs nothing; where the two agree, their scales differ by no more than
     * their digits.
     */
    private static int compare(BigInteger a, long scale, BigDecimal bound) {
        int sign = a.signum();
        if (sign != bound.signum()) {
            return Integer.compare(sign, bound.signum());
        }
        if (sign == 0) {
            return 0;
        }
        long digits = new BigDecimal(a).precision() - scale;
        long boundDigits = (long) bound.precision() - bound.scale();
        if (digits != boundDigits) {
            return digits > boundDigits ? sign : -sign;
        }
        long shift = scale - bound.scale();
        return shift >= 0 ? a.compareTo(bound.unscaledValue().multiply(BigInteger.TEN.pow((int) shift)))
                : a.multiply(BigInteger.TEN.pow((int) -shift)).compareTo(bound.unscaledValue());
    }

    /**
     * Whether {@code a * 10^-scale} is an integer multiple of {@code multipleOf}: whether {@code step} divides
     * {@code a * 10^k}, {@code k} being the two scales' difference. Neither power of ten is multiplied out past what
     * the verdict needs, so an exponent costs nothing.
     */
    private boolean isMultiple(BigInteger a, long scale) {
        if (a.signum() == 0) {
            return true;
        }
        long k = stepScale - scale;
        if (k >= 0) {
            return a.multiply(BigInteger.TEN.pow((int) Math.min(k, stepTwosFives))).remainder(step).signum() == 0;
        }
        // step * 10^-k divides no a whose magnitude is below 10^-k
        return -k < a.bitLength() && a.remainder(step.multiply(BigInteger.TEN.pow((int) -k))).signum() == 0;
    }

    /** The greatest integer not above {@code x}, or {@link #PAST_LONGS}, signed, where {@code x} is past it. */
    private static BigInteger floor(BigDecimal x) {
        long digits = (long) x.precision() - x.scale();
        if (x.signum() == 0 || digits <= 0) {
            return x.signum() < 0 ? BigInteger.ONE.negate() : BigInteger.ZERO;
        }
        if (digits > 20) {
            return x.signum() > 0 ? PAST_LONGS : PAST_LONGS.negate();
        }
        return x.setScale(0, RoundingMode.FLOOR).toBigInteger();
    }

    /** The greatest integer not above {@code x / step}. */
    private static BigInteger quotientFloor(BigDecimal x, BigDecimal step) {
        BigDecimal[] qr = x.divideAndRemainder(step);
        BigInteger q = qr[0].toBigInteger();
        return qr[1].signum() < 0 ? q.subtract(BigInteger.ONE) : q;
    }
}
