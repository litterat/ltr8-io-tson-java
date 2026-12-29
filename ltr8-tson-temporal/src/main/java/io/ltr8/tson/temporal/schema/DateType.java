package io.ltr8.tson.temporal.schema;

import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.schema.atom.AtomCoherence;
import io.ltr8.tson.schema.atom.AtomNarrowing;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * temporal.tn's {@code temporal.date_type} constructor (§5.4's {@code date} atom, RFC 3339 {@code
 * full-date}). Pure constraint values, no parsing/validation behavior -- {@code DateTypeConstructor}
 * builds the atom that does the actual reading/writing.
 *
 * <p>Also an {@link Atom} variant: {@code date => !temporal.date_type {}} is a constructor-application
 * instance (§5.5) whose resolved body is exactly {@link #UNCONSTRAINED}.
 */
@Typename(name = "temporal.date_type")
public record DateType(TypeChain chain,
        Optional<LocalDate> min, @Field("exclusive_min") Optional<LocalDate> exclusiveMin,
                       Optional<LocalDate> max, @Field("exclusive_max") Optional<LocalDate> exclusiveMax)
        implements Atom {

    /** Each bound pair is folded to one bound and compared across its kinds ({@link AtomNarrowing#bound}). */
    @Override
    public boolean judgesMovesBetweenGroupOptions() {
        return true;
    }

    /**
     * Carries {@code @Record} because the inclusive-bounds convenience constructor below is a second
     * public one, and {@code ltr8-bind}'s constructor selection fails outright without it. Mutual exclusion
     * within each side is this constructor's: the field group ([TSON-SCHEMA] §5.11) makes it unrepresentable in
     * the schema and this makes it unconstructable here.
     */
    @Record
    public DateType {
        chain = TypeChain.orEmpty(chain);
        if (min.isPresent() && exclusiveMin.isPresent()) {
            throw new IllegalArgumentException("min and exclusiveMin are mutually exclusive");
        }
        if (max.isPresent() && exclusiveMax.isPresent()) {
            throw new IllegalArgumentException("max and exclusiveMax are mutually exclusive");
        }
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public DateType(Optional<LocalDate> min, Optional<LocalDate> exclusiveMin, Optional<LocalDate> max,
            Optional<LocalDate> exclusiveMax) {
        this(TypeChain.EMPTY, min, exclusiveMin, max, exclusiveMax);
    }

    @Override
    public DateType withChain(TypeChain chain) {
        return new DateType(chain, min, exclusiveMin, max, exclusiveMax);
    }

    /** The inclusive bounds alone, for the callers that state no exclusive one. */
    public DateType(Optional<LocalDate> min, Optional<LocalDate> max) {
        this(min, Optional.empty(), max, Optional.empty());
    }

    /** {@code date => !temporal.date_type {}} -- the unconstrained date, §5.4's {@code !date}. */
    public static final DateType UNCONSTRAINED = new DateType(Optional.empty(), Optional.empty());

    /**
     * {@inheritDoc}
     *
     * <p>Each side is a field group ([TSON-SCHEMA] §5.11), so at most one bound per side is present and
     * the pair is compared as one bound, exclusive or not -- the same fold the numeric families use, on
     * calendar order.
     */
    @Override
    public List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof DateType other)) {
            return List.of("refines a date with " + refined.getClass().getSimpleName());
        }
        List<String> violations = new ArrayList<>();
        AtomNarrowing.checkLower(violations, AtomNarrowing.bound(min, exclusiveMin, "min", "exclusive_min"),
                AtomNarrowing.bound(other.min, other.exclusiveMin, "min", "exclusive_min"));
        AtomNarrowing.checkUpper(violations, AtomNarrowing.bound(max, exclusiveMax, "max", "exclusive_max"),
                AtomNarrowing.bound(other.max, other.exclusiveMax, "max", "exclusive_max"));
        return List.copyOf(violations);
    }

    /**
     * {@inheritDoc}
     *
     * <p>A date's value space is discrete and totally ordered, so the range check is the numeric
     * families' exactly: a ceiling below its floor is empty, and so is a pair meeting at one date that
     * an exclusive end removes.
     */
    @Override
    public List<String> coherenceCheck() {
        List<String> violations = new ArrayList<>();
        AtomCoherence.checkRange(violations, AtomNarrowing.bound(min, exclusiveMin, "min", "exclusive_min"),
                AtomNarrowing.bound(max, exclusiveMax, "max", "exclusive_max"));
        return List.copyOf(violations);
    }
}
