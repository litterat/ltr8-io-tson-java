package io.ltr8.tson.schema.net;

import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.internet.CidrInet6Network;
import io.ltr8.tson.schema.atom.AtomCoherence;
import io.ltr8.tson.schema.atom.AtomNarrowing;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * net.tn's {@code net.cidr6_type} constructor (IPv6-network constraint vocabulary, RFC 4291) --
 * {@link Cidr4Type}'s exact IPv6 counterpart, same shape, different RFC citation and prefix-length
 * family range (0-128 instead of 0-32). See {@link Cidr4Type}'s own
 * Javadoc for why {@code spec} is a flat {@link String} rather than a {@link java.net.URI} and why
 * {@code within} is an {@link Optional} and {@code excluding} a bare list, and
 * for both of this family's rules. {@code tson-compiler}'s {@code Cidr6Parser} holds one of these and does
 * the actual reading/writing.
 */
@Typename(name = "net.cidr6_type")
public record Cidr6Type(TypeChain chain,
        String spec, @Field("min_prefix") Optional<Long> minPrefix,
                         @Field("max_prefix") Optional<Long> maxPrefix,
                         Optional<List<CidrInet6Network>> within, List<CidrInet6Network> excluding) implements Atom {

    @Record

    public Cidr6Type {
        chain = TypeChain.orEmpty(chain);
        within = within != null ? within.map(List::copyOf) : Optional.empty();
        excluding = excluding != null ? List.copyOf(excluding) : List.of();
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public Cidr6Type(String spec, Optional<Long> minPrefix, Optional<Long> maxPrefix,
            Optional<List<CidrInet6Network>> within, List<CidrInet6Network> excluding) {
        this(TypeChain.EMPTY, spec, minPrefix, maxPrefix, within, excluding);
    }

    @Override
    public Cidr6Type withChain(TypeChain chain) {
        return new Cidr6Type(chain, spec, minPrefix, maxPrefix, within, excluding);
    }

    /** {@code cidr6 => !net.cidr6_type {}} -- the unconstrained IPv6 network, net.tn's own {@code !cidr6}. */
    public static final Cidr6Type UNCONSTRAINED = new Cidr6Type(
            "https://www.rfc-editor.org/rfc/rfc4291", Optional.empty(), Optional.empty(), Optional.empty(), List.of());

    /** {@inheritDoc} <p>The IPv6 twin of {@link Cidr4Type#constraintsCheck}, including its by-entry comparison of both list facets. */
    @Override
    public List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof Cidr6Type other)) {
            return List.of("refines a cidr6 with " + refined.getClass().getSimpleName());
        }
        List<String> violations = new ArrayList<>();
        AtomNarrowing.checkAtLeast(violations, "min_prefix", minPrefix, other.minPrefix);
        AtomNarrowing.checkAtMost(violations, "max_prefix", maxPrefix, other.maxPrefix);
        AtomNarrowing.checkSubset(violations, "within", within.orElse(List.of()), other.within.orElse(List.of()));
        AtomNarrowing.checkSuperset(violations, "excluding", excluding, other.excluding);
        return List.copyOf(violations);
    }

    /**
     * {@inheritDoc}
     *
     * <p>The IPv6 twin of {@link Cidr4Type#coherenceCheck} -- same two judgements, same {@code
     * within}/{@code excluding} rules, over the 128 bits net.tn's own {@code @doc} names as this
     * family's range.
     */
    @Override
    public List<String> coherenceCheck() {
        List<String> violations = new ArrayList<>();
        AtomCoherence.checkWithin(violations, "min_prefix", minPrefix, 0, PREFIX_BITS);
        AtomCoherence.checkWithin(violations, "max_prefix", maxPrefix, 0, PREFIX_BITS);
        AtomCoherence.checkOrdered(violations, "min_prefix", minPrefix, "max_prefix", maxPrefix);
        AtomCoherence.checkAdmitsAValue(violations, "network", within, excluding, minPrefix, maxPrefix, 128);
        return List.copyOf(violations);
    }

    /** An IPv6 address's width, and so the inclusive ceiling on any prefix length. */
    private static final int PREFIX_BITS = 128;
}
