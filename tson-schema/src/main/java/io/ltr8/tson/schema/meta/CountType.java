package io.ltr8.tson.schema.meta;

import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.schema.atom.AtomCoherence;
import io.ltr8.tson.schema.atom.AtomNarrowing;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The kernel's {@code count_type} constructor: a number of things, 0 to 2^63-1, with inclusive {@code min} and {@code
 * max} and no other facet. Its instance {@code meta.count} types every facet that counts, so the kernel describes
 * itself without the integer family: a family of its own, never a refinement of {@code integer}, and its values are
 * a Java {@code long}.
 */
@Typename(name = "meta.count_type")
public record CountType(TypeChain chain, Optional<Long> min, Optional<Long> max) implements Atom {

    /** {@code count => !meta.count_type {}}, with an empty IS-A chain. */
    public static final CountType UNCONSTRAINED = new CountType(Optional.empty(), Optional.empty());

    /** The chain normalised: absent and empty are one list. */
    @Record
    public CountType {
        chain = TypeChain.orEmpty(chain);
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public CountType(Optional<Long> min, Optional<Long> max) {
        this(TypeChain.EMPTY, min, max);
    }

    @Override
    public CountType withChain(TypeChain chain) {
        return new CountType(chain, min, max);
    }

    @Override
    public List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof CountType other)) {
            return List.of("refines a count with " + refined.getClass().getSimpleName());
        }
        List<String> violations = new ArrayList<>();
        AtomNarrowing.checkAtLeast(violations, "min", min, other.min);
        AtomNarrowing.checkAtMost(violations, "max", max, other.max);
        return List.copyOf(violations);
    }

    /** A body built directly, never read, can hold a negative bound, which no count is. */
    @Override
    public List<String> coherenceCheck() {
        List<String> violations = new ArrayList<>();
        AtomCoherence.checkNonNegative(violations, "min", min);
        AtomCoherence.checkNonNegative(violations, "max", max);
        AtomCoherence.checkOrdered(violations, "min", min, "max", max);
        return List.copyOf(violations);
    }
}
