package io.ltr8.tson.schema.net;

import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.schema.atom.AtomCoherence;
import io.ltr8.tson.schema.atom.AtomNarrowing;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;

import java.util.Optional;

/**
 * The kernel's {@code uuid_type} constructor (§5.5's {@code uuid} atom, RFC 9562). Pure
 * constraint values, no parsing/validation behavior -- {@code tson-atom}'s {@code UuidParser}
 * holds one of these and does the actual reading/writing.
 *
 * <p>Also an {@link Atom} variant: {@code uuid => !net.uuid_type {}} is a constructor-application
 * instance (§5.5) whose resolved body is exactly {@link #UNCONSTRAINED}.
 */
@Typename(name = "net.uuid_type")
public record UuidType(TypeChain chain,
        Optional<Long> version) implements Atom {
    /** The chain normalised: absent and empty are one list. */
    @Record
    public UuidType {
        chain = TypeChain.orEmpty(chain);
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public UuidType(Optional<Long> version) {
        this(TypeChain.EMPTY, version);
    }

    @Override
    public UuidType withChain(TypeChain chain) {
        return new UuidType(chain, version);
    }

    /** {@code uuid => !net.uuid_type {}} -- the unconstrained UUID, §5.5's {@code !uuid}. */
    public static final UuidType UNCONSTRAINED = new UuidType(Optional.empty());


    /**
     * {@inheritDoc}
     *
     * <p>{@code version} names a UUID layout rather than a bound: the versions are disjoint sets, not
     * progressively smaller ones, so a refinement that changes one claims an IS-A that does not hold -- no v7
     * UUID is a v4 UUID. Setting it where the source left it unset does narrow, every versioned UUID being a
     * UUID, so that stays permitted and only a change is refused ({@link
     * AtomNarrowing#checkSettableOnce}).
     */
    @Override
    public java.util.List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof UuidType other)) {
            return java.util.List.of("refines a uuid with " + refined.getClass().getSimpleName());
        }
        java.util.List<String> violations = new java.util.ArrayList<>();
        AtomNarrowing.checkSettableOnce(violations, "version", version, other.version);
        return java.util.List.copyOf(violations);
    }

    /**
     * {@inheritDoc}
     *
     * <p>{@code version} lies in 0-15, RFC 9562's four-bit version field, or the body admits no UUID
     * ([TSON-SCHEMA] §7.4).
     */
    @Override
    public java.util.List<String> coherenceCheck() {
        java.util.List<String> violations = new java.util.ArrayList<>();
        AtomCoherence.checkWithin(violations, "version", version, 0, 15);
        return java.util.List.copyOf(violations);
    }
}
