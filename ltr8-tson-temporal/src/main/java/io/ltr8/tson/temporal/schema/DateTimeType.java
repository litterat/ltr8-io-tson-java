package io.ltr8.tson.temporal.schema;

import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.schema.atom.AtomCoherence;
import io.ltr8.tson.schema.atom.AtomNarrowing;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * temporal.tn's {@code temporal.datetime_type} constructor (§5.4's {@code datetime} atom, RFC 3339
 * {@code date-time}). Pure constraint values, no parsing/validation behavior -- {@code DateTimeTypeConstructor}
 * builds the atom that does the actual reading/writing.
 *
 * <p>{@code fraction_digits} constrains the value exactly as it does on {@link TimeType} (§5.5): {@code fraction_digits: N}
 * admits a value that is a whole number of 10<sup>-N</sup> seconds, whatever digits the token spells it with, and
 * {@code fraction_digits: 0} admits whole seconds only. The family carries no timezone facet -- RFC 3339 {@code
 * date-time} already makes the offset mandatory.
 *
 * <p>Also an {@link Atom} variant: {@code datetime => !temporal.datetime_type {}} is a
 * constructor-application instance (§5.5) whose resolved body is exactly {@link #UNCONSTRAINED}.
 */
@Typename(name = "temporal.datetime_type")
public record DateTimeType(TypeChain chain,
        Optional<OffsetDateTime> min, @Field("exclusive_min") Optional<OffsetDateTime> exclusiveMin,
                     Optional<OffsetDateTime> max, @Field("exclusive_max") Optional<OffsetDateTime> exclusiveMax,
                     @Field("fraction_digits") Optional<Long> fractionDigits) implements Atom {

    /** Each bound pair is folded to one bound and compared across its kinds ({@link AtomNarrowing#bound}). */
    @Override
    public boolean judgesMovesBetweenGroupOptions() {
        return true;
    }

    /**
     * Carries {@code @Record} because a second constructor exists below, and {@code ltr8-bind}'s own
     * constructor selection fails outright without it.
     */
    @Record
    public DateTimeType {
        chain = TypeChain.orEmpty(chain);
        if (min.isPresent() && exclusiveMin.isPresent()) {
            throw new IllegalArgumentException("min and exclusiveMin are mutually exclusive");
        }
        if (max.isPresent() && exclusiveMax.isPresent()) {
            throw new IllegalArgumentException("max and exclusiveMax are mutually exclusive");
        }
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public DateTimeType(Optional<OffsetDateTime> min, Optional<OffsetDateTime> exclusiveMin, Optional<OffsetDateTime> max,
            Optional<OffsetDateTime> exclusiveMax, Optional<Long> fractionDigits) {
        this(TypeChain.EMPTY, min, exclusiveMin, max, exclusiveMax, fractionDigits);
    }

    @Override
    public DateTimeType withChain(TypeChain chain) {
        return new DateTimeType(chain, min, exclusiveMin, max, exclusiveMax, fractionDigits);
    }

    /** The inclusive bounds alone, for the many callers that set neither an exclusive bound nor {@code fraction_digits}. */
    public DateTimeType(Optional<OffsetDateTime> min, Optional<OffsetDateTime> max) {
        this(min, Optional.empty(), max, Optional.empty(), Optional.empty());
    }

    /** The inclusive bounds and {@code fraction_digits}. */
    public DateTimeType(Optional<OffsetDateTime> min, Optional<OffsetDateTime> max, Optional<Long> fractionDigits) {
        this(min, Optional.empty(), max, Optional.empty(), fractionDigits);
    }

    /** {@code datetime => !temporal.datetime_type {}} -- the unconstrained datetime, §5.4's {@code !datetime}. */
    public static final DateTimeType UNCONSTRAINED =
            new DateTimeType(Optional.empty(), Optional.empty(), Optional.empty());

    /**
     * The value space's order, a datetime being the instant on the UTC timeline (§5.5):
     * {@code 2026-01-01T11:00:00+01:00} ties with {@code 2026-01-01T10:00:00Z}. Never {@code compareTo}, whose
     * tie-break on the local date-time makes the offset part of the value.
     */
    public static final Comparator<OffsetDateTime> INSTANT_ORDER = OffsetDateTime.timeLineOrder();

    /**
     * {@inheritDoc}
     *
     * <p>{@code fraction_digits} is an upper bound and may only fall (§5.5).
     */
    @Override
    public List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof DateTimeType other)) {
            return List.of("refines a datetime with " + refined.getClass().getSimpleName());
        }
        List<String> violations = new ArrayList<>();
        AtomNarrowing.checkLower(violations, AtomNarrowing.bound(min, exclusiveMin, "min", "exclusive_min"),
                AtomNarrowing.bound(other.min, other.exclusiveMin, "min", "exclusive_min"), INSTANT_ORDER);
        AtomNarrowing.checkUpper(violations, AtomNarrowing.bound(max, exclusiveMax, "max", "exclusive_max"),
                AtomNarrowing.bound(other.max, other.exclusiveMax, "max", "exclusive_max"), INSTANT_ORDER);
        AtomNarrowing.checkAtMost(violations, "fraction_digits", fractionDigits, other.fractionDigits);
        return List.copyOf(violations);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Each side is a field group ([TSON-SCHEMA] §5.11), so a range is empty either by a ceiling below
     * its floor or by the two meeting at one value an exclusive end removes.
     */
    @Override
    public List<String> coherenceCheck() {
        List<String> violations = new ArrayList<>();
        AtomCoherence.checkRange(violations, AtomNarrowing.bound(min, exclusiveMin, "min", "exclusive_min"),
                AtomNarrowing.bound(max, exclusiveMax, "max", "exclusive_max"), INSTANT_ORDER);
        FractionDigits.checkCoherent(violations, fractionDigits, "datetime");
        return List.copyOf(violations);
    }
}
