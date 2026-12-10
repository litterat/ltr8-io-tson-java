package io.ltr8.number;

import java.math.BigInteger;
import java.util.Objects;

/**
 * An exact fraction, {@code numerator}/{@code denominator}, {@code denominator} always strictly positive (the
 * {@code rational} grammar never permits a negative or zero denominator; any sign belongs to the numerator).
 *
 * <p><b>Not normalized, but compared by value.</b> A fraction is preserved as written, so 2/4 round-trips as 2/4,
 * while equality and order operate on the value (2/4 equals 1/2). That's why this can't use the record default
 * {@code equals}/{@code hashCode} -- those are field-based ({@code 2/4} and {@code 1/2} would
 * compare unequal), so {@link #equals}/{@link #hashCode}/{@link #compareTo} are overridden to
 * compare by cross-multiplication (safe without normalizing first, since {@code denominator} is
 * always positive), while the record's own {@code numerator()}/{@code denominator()} accessors
 * still expose the exact fields as written, preserving round-trip fidelity for anything that wants
 * it (e.g. writing the text back).
 *
 * <p>This is deliberately a minimal value type, not a full arithmetic library (no {@code plus}/
 * {@code times}/reduction methods).
 */
public record Rational(BigInteger numerator, BigInteger denominator) implements Comparable<Rational> {

    public Rational {
        if (denominator.signum() <= 0) {
            throw new IllegalArgumentException("denominator must be positive, was " + denominator);
        }
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof Rational other
                && numerator.multiply(other.denominator).equals(other.numerator.multiply(denominator));
    }

    @Override
    public int hashCode() {
        // Reduced first -- equals() is value-based (2/4 == 1/2), so hashCode must agree for equal
        // values regardless of how they were originally written, per the equals/hashCode contract.
        if (numerator.signum() == 0) {
            return 0;
        }
        BigInteger gcd = numerator.gcd(denominator);
        return Objects.hash(numerator.divide(gcd), denominator.divide(gcd));
    }

    @Override
    public int compareTo(Rational other) {
        return numerator.multiply(other.denominator).compareTo(other.numerator.multiply(denominator));
    }

    @Override
    public String toString() {
        return numerator + "/" + denominator;
    }
}
