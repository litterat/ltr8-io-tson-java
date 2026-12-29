package io.ltr8.tson.numeric.schema;

import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.schema.atom.AtomCoherence;
import io.ltr8.tson.schema.atom.AtomNarrowing;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * numeric.tn's {@code decimal_type} constructor (§5.6's {@code number} atom -- SQL's exact
 * tier, ISO/IEC 11404 {@code scaled}). Pure constraint values, no parsing/validation behavior --
 * the library's {@code DecimalTypeConstructor} builds the atom that does the actual
 * reading/writing.
 *
 * <p>Also an {@link Atom} variant: {@code number => !numeric.decimal_type {}} is a constructor-application
 * instance (§5.5) whose resolved body is exactly {@link #UNCONSTRAINED}.
 */
@Typename(name = "numeric.decimal_type")
public record DecimalType(TypeChain chain,
        Optional<BigDecimal> min,
        @Field("exclusive_min") Optional<BigDecimal> exclusiveMin,
        Optional<BigDecimal> max,
        @Field("exclusive_max") Optional<BigDecimal> exclusiveMax,
        @Field("multiple_of") Optional<BigDecimal> multipleOf,
        @Field("total_digits") Optional<Long> totalDigits,
        @Field("fraction_digits") Optional<Long> fractionDigits,
        Optional<List<BigDecimal>> members) implements Atom {

    /** Each bound pair is folded to one bound and compared across its kinds ({@link AtomNarrowing#bound}). */
    @Override
    public boolean judgesMovesBetweenGroupOptions() {
        return true;
    }

    /** {@code number => !numeric.decimal_type {}} -- the unconstrained exact number, §5.6's {@code !number}. */
    public static final DecimalType UNCONSTRAINED = new DecimalType(
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

    /**
     * The constraint set without a member set -- every facet but {@link #members}, for the same reason
     * {@link IntegerType} carries the matching constructor.
     */
    public DecimalType(Optional<BigDecimal> min, Optional<BigDecimal> exclusiveMin, Optional<BigDecimal> max,
            Optional<BigDecimal> exclusiveMax, Optional<BigDecimal> multipleOf, Optional<Long> totalDigits,
            Optional<Long> fractionDigits) {
        this(min, exclusiveMin, max, exclusiveMax, multipleOf, totalDigits, fractionDigits, Optional.empty());
    }

    @Record
    public DecimalType {
        chain = TypeChain.orEmpty(chain);
        members = members.map(DecimalType::readMembers);
        if (min.isPresent() && exclusiveMin.isPresent()) {
            throw new IllegalArgumentException("min and exclusiveMin are mutually exclusive");
        }
        if (max.isPresent() && exclusiveMax.isPresent()) {
            throw new IllegalArgumentException("max and exclusiveMax are mutually exclusive");
        }
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public DecimalType(Optional<BigDecimal> min, Optional<BigDecimal> exclusiveMin, Optional<BigDecimal> max,
            Optional<BigDecimal> exclusiveMax, Optional<BigDecimal> multipleOf, Optional<Long> totalDigits,
            Optional<Long> fractionDigits, Optional<List<BigDecimal>> members) {
        this(TypeChain.EMPTY, min, exclusiveMin, max, exclusiveMax, multipleOf, totalDigits, fractionDigits, members);
    }

    @Override
    public DecimalType withChain(TypeChain chain) {
        return new DecimalType(chain, min, exclusiveMin, max, exclusiveMax, multipleOf, totalDigits,
                fractionDigits, members);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Both precision facets are ceilings: {@code total_digits} and {@code fraction_digits} cap
     * how much a value may carry, so a refinement may only lower them. {@code multiple_of} narrows
     * when the refined step is itself a multiple of the source's -- a 0.05 step may be tightened to
     * 0.10 (every dime is a nickel) but not to 0.02.
     *
     * <p>Comparison is by numeric value, not by scale: {@code min: 1.50} restates {@code min: 1.5}
     * rather than changing it, which is {@link java.math.BigDecimal#compareTo}'s own contract and
     * the reason equality is never used here.
     */
    @Override
    public List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof DecimalType other)) {
            return List.of("refines a decimal with " + refined.getClass().getSimpleName());
        }
        List<String> violations = new ArrayList<>();
        AtomNarrowing.checkLower(violations, AtomNarrowing.bound(min, exclusiveMin, "min", "exclusive_min"),
                AtomNarrowing.bound(other.min, other.exclusiveMin, "min", "exclusive_min"));
        AtomNarrowing.checkUpper(violations, AtomNarrowing.bound(max, exclusiveMax, "max", "exclusive_max"),
                AtomNarrowing.bound(other.max, other.exclusiveMax, "max", "exclusive_max"));
        AtomNarrowing.checkAtMost(violations, "total_digits", totalDigits, other.totalDigits);
        AtomNarrowing.checkAtMost(violations, "fraction_digits", fractionDigits, other.fractionDigits);
        if (multipleOf.isPresent() && other.multipleOf.isPresent() && multipleOf.get().signum() != 0
                && other.multipleOf.get().remainder(multipleOf.get()).compareTo(BigDecimal.ZERO) != 0) {
            violations.add("multiple_of " + other.multipleOf.get() + " is not itself a multiple of the source's own "
                    + multipleOf.get());
        }
        AtomNarrowing.checkSubset(violations, "members", members.orElse(List.of()), other.members.orElse(List.of()),
                (left, right) -> left.compareTo(right) == 0);
        return List.copyOf(violations);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Bounds must leave a value between them, and the two precision facets must leave a shape
     * describable: {@code fraction_digits} counts digits after the point out of the {@code
     * total_digits} significant digits available, so a scale above the precision describes no number.
     * That is SQL's own {@code DECIMAL(precision, scale)} rule, which numeric.tn's {@code @doc} names
     * this pair after.
     *
     * <p>{@code multiple_of: 0} is unsound rather than vacuous here, exactly as for {@link
     * IntegerType} -- the atom divides by it too.
     */
    @Override
    public List<String> coherenceCheck() {
        List<String> violations = new ArrayList<>();
        AtomCoherence.checkRange(violations, AtomNarrowing.bound(min, exclusiveMin, "min", "exclusive_min"),
                AtomNarrowing.bound(max, exclusiveMax, "max", "exclusive_max"));
        AtomCoherence.checkPositiveStep(violations, "multiple_of", multipleOf, BigDecimal::signum);
        AtomCoherence.checkNonNegative(violations, "total_digits", totalDigits);
        AtomCoherence.checkNonNegative(violations, "fraction_digits", fractionDigits);
        AtomCoherence.checkOrdered(violations, "fraction_digits", fractionDigits, "total_digits", totalDigits);
        AtomCoherence.checkMembers(violations, members.orElse(List.of()),
                AtomNarrowing.bound(min, exclusiveMin, "min", "exclusive_min"),
                AtomNarrowing.bound(max, exclusiveMax, "max", "exclusive_max"));
        return List.copyOf(violations);
    }

    /**
     * The members as a set under [TSON-DATA] §4.3's identity -- the value denoted, not the spelling -- so {@code
     * 1} and {@code 1.0} are one member and a duplicate rather than two. Each member is a {@code number}, the
     * facet's element type, and arrives as the {@link BigDecimal} that reader produced, kept exactly as written:
     * {@code 2.50} stays {@code 2.50}, §8.2's "recorded as written and compared as the value denoted", so the
     * comparison is {@code compareTo}, never {@code equals}. That one identity serves the three rules that ask
     * about a member: the read ({@code DecimalTypeConstructor}), the tightening ({@link #constraintsCheck}) and the
     * coherence check above.
     */
    private static List<BigDecimal> readMembers(List<BigDecimal> written) {
        List<BigDecimal> members = new ArrayList<>(written.size());
        for (BigDecimal member : written) {
            if (members.stream().anyMatch(seen -> seen.compareTo(member) == 0)) {
                throw new SchemaValidationException(
                        "'members' requires unique elements, '" + member + "' appears more than once");
            }
            members.add(member);
        }
        return List.copyOf(members);
    }
}
