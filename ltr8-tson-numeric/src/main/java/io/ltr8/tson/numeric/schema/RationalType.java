package io.ltr8.tson.numeric.schema;

import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.number.Rational;
import io.ltr8.tson.schema.atom.AtomCoherence;
import io.ltr8.tson.schema.atom.AtomNarrowing;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * numeric.tn's {@code rational_type} constructor (§5.6's {@code rational} atom). Pure
 * constraint values, no parsing/validation behavior -- the library's {@code RationalParser}
 * holds one of these and does the actual reading/writing.
 *
 * <p>Also an {@link Atom} variant: {@code rational => !numeric.rational_type {}} is a
 * constructor-application instance (§5.5) whose resolved body is exactly {@link #UNCONSTRAINED}.
 */
@Typename(name = "numeric.rational_type")
public record RationalType(TypeChain chain,
        Optional<Rational> min,
        @Field("exclusive_min") Optional<Rational> exclusiveMin,
        Optional<Rational> max,
        @Field("exclusive_max") Optional<Rational> exclusiveMax,
        @Field("multiple_of") Optional<Rational> multipleOf) implements Atom {

    /** Each bound pair is folded to one bound and compared across its kinds ({@link AtomNarrowing#bound}). */
    @Override
    public boolean judgesMovesBetweenGroupOptions() {
        return true;
    }

    /** {@code rational => !numeric.rational_type {}} -- the unconstrained rational, §5.6's {@code !rational}. */
    public static final RationalType UNCONSTRAINED = new RationalType(
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

    @Record

    public RationalType {
        chain = TypeChain.orEmpty(chain);
        if (min.isPresent() && exclusiveMin.isPresent()) {
            throw new IllegalArgumentException("min and exclusiveMin are mutually exclusive");
        }
        if (max.isPresent() && exclusiveMax.isPresent()) {
            throw new IllegalArgumentException("max and exclusiveMax are mutually exclusive");
        }
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public RationalType(Optional<Rational> min, Optional<Rational> exclusiveMin, Optional<Rational> max,
            Optional<Rational> exclusiveMax, Optional<Rational> multipleOf) {
        this(TypeChain.EMPTY, min, exclusiveMin, max, exclusiveMax, multipleOf);
    }

    @Override
    public RationalType withChain(TypeChain chain) {
        return new RationalType(chain, min, exclusiveMin, max, exclusiveMax, multipleOf);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Bounds are exact ({@link Rational} orders by cross-multiplication, so {@code 2/4} and
     * {@code 1/2} compare equal and either may restate the other). A refined {@code multiple_of}
     * narrows when it is an integer multiple of the source's: {@code a/b} steps by {@code c/d}
     * exactly when {@code a*d} divides evenly by {@code b*c}.
     */
    @Override
    public List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof RationalType other)) {
            return List.of("refines a rational with " + refined.getClass().getSimpleName());
        }
        List<String> violations = new ArrayList<>();
        AtomNarrowing.checkLower(violations, AtomNarrowing.bound(min, exclusiveMin, "min", "exclusive_min"),
                AtomNarrowing.bound(other.min, other.exclusiveMin, "min", "exclusive_min"));
        AtomNarrowing.checkUpper(violations, AtomNarrowing.bound(max, exclusiveMax, "max", "exclusive_max"),
                AtomNarrowing.bound(other.max, other.exclusiveMax, "max", "exclusive_max"));
        if (multipleOf.isPresent() && other.multipleOf.isPresent()
                && !isIntegerMultiple(other.multipleOf.get(), multipleOf.get())) {
            violations.add("multiple_of " + other.multipleOf.get() + " is not itself a multiple of the source's own "
                    + multipleOf.get());
        }
        return List.copyOf(violations);
    }

    /** Whether {@code step} divides evenly by {@code of} -- a zero step admits nothing to check against. */
    private static boolean isIntegerMultiple(Rational step, Rational of) {
        if (of.numerator().signum() == 0) {
            return true;
        }
        BigInteger dividend = step.numerator().multiply(of.denominator());
        BigInteger divisor = step.denominator().multiply(of.numerator());
        return dividend.remainder(divisor).signum() == 0;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Bounds compare by cross-multiplication, so an incoherent pair is caught however either end
     * happens to be written -- {@code min: 3/4} above {@code max: 1/2} is the same contradiction as
     * {@code min: 6/8} above {@code max: 2/4}.
     *
     * <p>A zero {@code multiple_of} is not the crash it is for {@link IntegerType} and {@link
     * DecimalType} -- {@code RationalParser} guards its own divisor and degrades to rejecting every
     * value -- but "admits nothing" is the incoherence this check exists to name, so it is reported
     * on the same terms.
     */
    @Override
    public List<String> coherenceCheck() {
        List<String> violations = new ArrayList<>();
        AtomCoherence.checkRange(violations, AtomNarrowing.bound(min, exclusiveMin, "min", "exclusive_min"),
                AtomNarrowing.bound(max, exclusiveMax, "max", "exclusive_max"));
        AtomCoherence.checkPositiveStep(violations, "multiple_of", multipleOf, r -> r.numerator().signum());
        return List.copyOf(violations);
    }
}
