package io.ltr8.tson.numeric;

import java.math.BigInteger;
import java.util.Objects;

/**
 * A value of numeric.tn's {@code rational}: a numerator and a denominator, held as written and never reduced, which a
 * write keeps, the sign on the numerator.
 *
 * <p>Two rationals are equal where their fractions are: numeric.tn's "{@code 2/4} and {@code 1/2} are one value", which
 * the record's own equality of its parts would separate.
 *
 * <p>A record, though a schemaless bind claims a record structurally: an atom position reads one through its atom,
 * and asks nothing of how {@code ltr8-bind} would describe the class.
 *
 * @param numerator the numerator, which carries the sign
 * @param denominator the denominator, greater than zero
 */
public record TsonRational(BigInteger numerator, BigInteger denominator) {

    /** @throws IllegalArgumentException where {@code denominator} is not greater than zero, which no rational has */
    public TsonRational {
        Objects.requireNonNull(numerator, "numerator");
        Objects.requireNonNull(denominator, "denominator");
        if (denominator.signum() <= 0) {
            throw new IllegalArgumentException("a rational's denominator is greater than zero, not " + denominator);
        }
    }

    /** Both denominators are positive, so cross-multiplying compares the fractions without reducing either. */
    @Override
    public boolean equals(Object other) {
        return other instanceof TsonRational that
                && numerator.multiply(that.denominator).equals(that.numerator.multiply(denominator));
    }

    @Override
    public int hashCode() {
        BigInteger divisor = numerator.gcd(denominator);
        return 31 * numerator.divide(divisor).hashCode() + denominator.divide(divisor).hashCode();
    }

    @Override
    public String toString() {
        return numerator + "/" + denominator;
    }
}
