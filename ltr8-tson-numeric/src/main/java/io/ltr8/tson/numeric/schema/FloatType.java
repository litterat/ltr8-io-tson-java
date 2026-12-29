package io.ltr8.tson.numeric.schema;

import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.schema.atom.AtomCoherence;
import io.ltr8.tson.schema.atom.AtomNarrowing;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * numeric.tn's {@code float_type} constructor (§5.6's {@code float32}/{@code float64} atoms
 * -- SQL's approximate tier, IEEE 754-2019). Pure constraint values, no parsing/validation behavior
 * -- the library's {@code FloatTypeConstructor} builds the atom that does the actual
 * reading/writing.
 *
 * <p>Also an {@link Atom} variant: {@code float32 => !numeric.float_type { format: BINARY32 } }/{@code
 * float64} are constructor-application instances (§5.5) whose resolved bodies are exactly {@link
 * #FLOAT32}/{@link #FLOAT64}.
 */
@Typename(name = "numeric.float_type")
public record FloatType(TypeChain chain,
        Format format,
        Optional<BigDecimal> min,
        @Field("exclusive_min") Optional<BigDecimal> exclusiveMin,
        Optional<BigDecimal> max,
        @Field("exclusive_max") Optional<BigDecimal> exclusiveMax,
        @Field("allow_nan") boolean allowNan,
        @Field("allow_infinity") boolean allowInfinity,
        @Field("allow_subnormal") boolean allowSubnormal,
        @Field("allow_negative_zero") boolean allowNegativeZero) implements Atom {

    /** Each bound pair is folded to one bound and compared across its kinds ({@link AtomNarrowing#bound}). */
    @Override
    public boolean judgesMovesBetweenGroupOptions() {
        return true;
    }

    /**
     * {@code numeric.ieee_format}'s two members §5.6 actually promotes to built-in annotations; numeric.tn also defines
     * BINARY16/128/256 and the decimal128-family formats, unused until a schema (Part 2) refines float_type with one
     * of them.
     */
    public enum Format {
        BINARY32("float32"), BINARY64("float64");

        private final String typeName;

        Format(String typeName) {
            this.typeName = typeName;
        }

        /** §5.6's built-in annotation name for this format, e.g. {@code !float32}. */
        public String typeName() {
            return typeName;
        }
    }

    /**
     * {@code float32 => !numeric.float_type { format: BINARY32 } }; {@code float64} is the BINARY64 twin -- every other
     * field left at its default ({@code ~ true} / absent).
     */
    public static final FloatType FLOAT32 = unconstrained(Format.BINARY32);
    public static final FloatType FLOAT64 = unconstrained(Format.BINARY64);

    private static FloatType unconstrained(Format format) {
        return new FloatType(format, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                true, true, true, true);
    }

    /** §5.6's built-in annotation name for this instance's {@link #format}, e.g. {@code !float32}. */
    public String typeName() {
        return format.typeName();
    }

    /**
     * {@inheritDoc}
     *
     * <p>The four {@code allow_*} flags are permissions: a refinement may withdraw one (turning a
     * value the source admitted into a rejected one) but never grant one back, so {@code true} under
     * a {@code false} source is the violation and every other combination narrows.
     *
     * <p>{@link #format} is left unchecked, as a selector rather than an ordered facet -- see {@link
     * ComplexType} for the reasoning and the spec citation. It is also the one facet a refinement is
     * least able to reach in practice: numeric.tn declares no unformatted {@code float} instance to
     * refine, only {@code float32}/{@code float64}, each already carrying its own format.
     */
    @Override
    public List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof FloatType other)) {
            return List.of("refines a float with " + refined.getClass().getSimpleName());
        }
        List<String> violations = new ArrayList<>();
        AtomNarrowing.checkLower(violations, AtomNarrowing.bound(min, exclusiveMin, "min", "exclusive_min"),
                AtomNarrowing.bound(other.min, other.exclusiveMin, "min", "exclusive_min"));
        AtomNarrowing.checkUpper(violations, AtomNarrowing.bound(max, exclusiveMax, "max", "exclusive_max"),
                AtomNarrowing.bound(other.max, other.exclusiveMax, "max", "exclusive_max"));
        AtomNarrowing.checkOnlyWithdraws(violations, "allow_nan", allowNan, other.allowNan);
        AtomNarrowing.checkOnlyWithdraws(violations, "allow_infinity", allowInfinity, other.allowInfinity);
        AtomNarrowing.checkOnlyWithdraws(violations, "allow_subnormal", allowSubnormal, other.allowSubnormal);
        AtomNarrowing.checkOnlyWithdraws(violations, "allow_negative_zero", allowNegativeZero, other.allowNegativeZero);
        return List.copyOf(violations);
    }

    @Record

    public FloatType {
        chain = TypeChain.orEmpty(chain);
        if (min.isPresent() && exclusiveMin.isPresent()) {
            throw new IllegalArgumentException("min and exclusiveMin are mutually exclusive");
        }
        if (max.isPresent() && exclusiveMax.isPresent()) {
            throw new IllegalArgumentException("max and exclusiveMax are mutually exclusive");
        }
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public FloatType(Format format, Optional<BigDecimal> min, Optional<BigDecimal> exclusiveMin, Optional<BigDecimal> max,
            Optional<BigDecimal> exclusiveMax, boolean allowNan, boolean allowInfinity, boolean allowSubnormal,
            boolean allowNegativeZero) {
        this(TypeChain.EMPTY, format, min, exclusiveMin, max, exclusiveMax, allowNan, allowInfinity, allowSubnormal,
                allowNegativeZero);
    }

    @Override
    public FloatType withChain(TypeChain chain) {
        return new FloatType(chain, format, min, exclusiveMin, max, exclusiveMax, allowNan, allowInfinity,
                allowSubnormal, allowNegativeZero);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Only the bounds. The four {@code allow_*} flags are independent permissions rather than a
     * range -- withdrawing all of them still leaves every ordinary finite value -- and {@link #format}
     * is a selector. A value is judged against each bound rounded once onto the format's grid
     * (numeric.tn's {@code @doc}), so a bound that rounds to an infinity is refused, and so are bounds
     * that leave no value of the grid between them once rounded, though as written they leave some.
     */
    @Override
    public List<String> coherenceCheck() {
        List<String> violations = new ArrayList<>();
        AtomNarrowing.Bound<BigDecimal> lower = AtomNarrowing.bound(min, exclusiveMin, "min", "exclusive_min");
        AtomNarrowing.Bound<BigDecimal> upper = AtomNarrowing.bound(max, exclusiveMax, "max", "exclusive_max");
        AtomCoherence.checkRange(violations, lower, upper);
        for (AtomNarrowing.Bound<BigDecimal> bound : Arrays.asList(lower, upper)) {
            if (bound != null && Double.isInfinite(rounded(bound.value()))) {
                violations.add(bound + " rounds to an infinity, past the greatest finite " + typeName());
            }
        }
        if (violations.isEmpty() && lower != null && upper != null && least(lower) > greatest(upper)) {
            violations.add(lower + " and " + upper + " leave no " + typeName() + " between them, once rounded to it");
        }
        return List.copyOf(violations);
    }

    /** The bound rounded once onto the format's grid, a binary32 never through a {@code double}. */
    private double rounded(BigDecimal bound) {
        return format == Format.BINARY32 ? bound.floatValue() : bound.doubleValue();
    }

    private double least(AtomNarrowing.Bound<BigDecimal> lower) {
        double bound = rounded(lower.value());
        return lower.inclusive() ? bound : format == Format.BINARY32 ? Math.nextUp((float) bound) : Math.nextUp(bound);
    }

    private double greatest(AtomNarrowing.Bound<BigDecimal> upper) {
        double bound = rounded(upper.value());
        return upper.inclusive() ? bound
                : format == Format.BINARY32 ? Math.nextDown((float) bound) : Math.nextDown(bound);
    }
}
