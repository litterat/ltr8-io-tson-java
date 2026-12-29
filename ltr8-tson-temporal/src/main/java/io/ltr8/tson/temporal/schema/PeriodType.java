package io.ltr8.tson.temporal.schema;

import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.schema.atom.AtomCoherence;
import io.ltr8.tson.schema.atom.AtomNarrowing;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;

import java.math.BigInteger;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * temporal.tn's {@code temporal.period_type} constructor: a calendar span, as a signed integer number of months
 * ([TSON-SCHEMA] §5.5). Instance is {@code period}, in temporal.tn.
 *
 * <p>The calendar half of what one duration used to carry, and the reason {@link DurationType} can be
 * totally ordered: a month has no fixed length, so months and seconds are two value spaces rather than one
 * partially ordered one. A span that is genuinely both is a record with a field of each.
 *
 * <p>The lexical form admits a Y component, an M component, or both in that order -- no fraction, no W or D
 * component and no {@code T} part. {@code P1Y} and {@code P12M} are one value, so bounds compare the value
 * and not the token. {@code multiple_of} is a strictly positive period and ignores sign when testing.
 *
 * <p>The host type is {@link Period}, whose {@code days} is always zero here: a period read has none, and
 * {@link #coherenceCheck} refuses a facet with any. It is not {@link Comparable} --
 * for the general shape it cannot be, months and days having no common length -- so every comparison here
 * goes through {@link #months}, which is the value this family is defined on.
 */
@Typename(name = "temporal.period_type")
public record PeriodType(TypeChain chain,
        Optional<Period> min,
        @Field("exclusive_min") Optional<Period> exclusiveMin,
        Optional<Period> max,
        @Field("exclusive_max") Optional<Period> exclusiveMax,
        @Field("multiple_of") Optional<Period> multipleOf) implements Atom {

    /** Each bound pair is folded to one bound and compared across its kinds ({@link AtomNarrowing#bound}). */
    @Override
    public boolean judgesMovesBetweenGroupOptions() {
        return true;
    }

    /** {@code period => !temporal.period_type {}} -- the unconstrained period. */
    public static final PeriodType UNCONSTRAINED = new PeriodType(Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty());

    @Record
    public PeriodType {
        chain = TypeChain.orEmpty(chain);
        if (min.isPresent() && exclusiveMin.isPresent()) {
            throw new IllegalArgumentException("min and exclusiveMin are mutually exclusive");
        }
        if (max.isPresent() && exclusiveMax.isPresent()) {
            throw new IllegalArgumentException("max and exclusiveMax are mutually exclusive");
        }
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public PeriodType(Optional<Period> min, Optional<Period> exclusiveMin, Optional<Period> max,
            Optional<Period> exclusiveMax, Optional<Period> multipleOf) {
        this(TypeChain.EMPTY, min, exclusiveMin, max, exclusiveMax, multipleOf);
    }

    @Override
    public PeriodType withChain(TypeChain chain) {
        return new PeriodType(chain, min, exclusiveMin, max, exclusiveMax, multipleOf);
    }

    /** The inclusive bounds alone. */
    public PeriodType(Optional<Period> min, Optional<Period> max) {
        this(min, Optional.empty(), max, Optional.empty(), Optional.empty());
    }

    /** The value a period denotes: its total months, years counted as twelve. */
    public static BigInteger months(Period period) {
        return BigInteger.valueOf(period.toTotalMonths());
    }

    /**
     * {@inheritDoc}
     *
     * <p>Each side is a field group ([TSON-SCHEMA] §5.11), compared on {@link #months} -- the value, not the
     * token, so {@code P1Y} and {@code P12M} are one bound. {@code multiple_of} narrows when the refined step
     * is an integer multiple of the source's, sign ignored.
     */
    @Override
    public List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof PeriodType other)) {
            return List.of("refines a period with " + refined.getClass().getSimpleName());
        }
        List<String> violations = new ArrayList<>();
        AtomNarrowing.checkLower(violations, bound(min, exclusiveMin, "min", "exclusive_min"),
                bound(other.min, other.exclusiveMin, "min", "exclusive_min"));
        AtomNarrowing.checkUpper(violations, bound(max, exclusiveMax, "max", "exclusive_max"),
                bound(other.max, other.exclusiveMax, "max", "exclusive_max"));
        if (multipleOf.isPresent() && other.multipleOf.isPresent()
                && !isMultiple(other.multipleOf.get(), multipleOf.get())) {
            violations.add("multiple_of " + other.multipleOf.get() + " is not itself a multiple of the source's own "
                    + multipleOf.get());
        }
        return List.copyOf(violations);
    }

    /**
     * {@inheritDoc} <p>As {@link DurationType#coherenceCheck}, on the months a period denotes. A facet with days is
     * refused: days have no number of months, so it would be compared as some other period.
     */
    @Override
    public List<String> coherenceCheck() {
        List<String> violations = new ArrayList<>();
        checkNoDays(violations, "min", min);
        checkNoDays(violations, "exclusive_min", exclusiveMin);
        checkNoDays(violations, "max", max);
        checkNoDays(violations, "exclusive_max", exclusiveMax);
        checkNoDays(violations, "multiple_of", multipleOf);
        AtomCoherence.checkRange(violations, bound(min, exclusiveMin, "min", "exclusive_min"),
                bound(max, exclusiveMax, "max", "exclusive_max"));
        multipleOf.filter(step -> months(step).signum() <= 0).ifPresent(step ->
                violations.add("multiple_of " + step + " is not strictly positive"));
        return List.copyOf(violations);
    }

    private static void checkNoDays(List<String> out, String facet, Optional<Period> bound) {
        bound.filter(value -> value.getDays() != 0).ifPresent(value ->
                out.add(facet + " " + value + " has days, where a period is a number of months"));
    }

    /** Whether {@code value} is an integer multiple of {@code step}, sign ignored on both. */
    public static boolean isMultiple(Period value, Period step) {
        BigInteger magnitude = months(step).abs();
        return magnitude.signum() != 0 && months(value).abs().mod(magnitude).signum() == 0;
    }

    /** A bound over {@link #months}, the value space this family's ordering is defined on. */
    private static AtomNarrowing.Bound<BigInteger> bound(Optional<Period> inclusive, Optional<Period> exclusive,
            String inclusiveFacet, String exclusiveFacet) {
        return AtomNarrowing.bound(inclusive.map(PeriodType::months), exclusive.map(PeriodType::months),
                inclusiveFacet, exclusiveFacet);
    }
}
