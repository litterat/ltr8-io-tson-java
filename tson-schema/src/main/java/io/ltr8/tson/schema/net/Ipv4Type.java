package io.ltr8.tson.schema.net;

import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.schema.atom.AtomCoherence;
import io.ltr8.tson.schema.atom.AtomNarrowing;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;

import io.ltr8.internet.CidrInet4Network;

import java.util.List;
import java.util.Optional;

/**
 * net.tn's {@code net.ipv4_type} constructor (IPv4 address constraint vocabulary, RFC 3986's {@code
 * IPv4address} production): network allow/deny lists, each entry a {@code cidr4}. Pure constraint values, no
 * parsing/validation behavior -- {@code tson-atom}'s {@code Ipv4Parser} does the actual reading/writing.
 *
 * <p>Same shape as {@link Cidr4Type} minus {@code min_prefix}/{@code max_prefix} (an address, not a
 * network, has no prefix length) -- see {@link Cidr4Type}'s own Javadoc for why {@code spec} is a
 * flat {@link String} rather than a {@link java.net.URI} and why {@code within} is an {@link Optional} and
 * {@code excluding} a bare list.
 */
@Typename(name = "net.ipv4_type")
public record Ipv4Type(TypeChain chain,
        String spec, Optional<List<CidrInet4Network>> within, List<CidrInet4Network> excluding) implements Atom {

    @Record

    public Ipv4Type {
        chain = TypeChain.orEmpty(chain);
        within = within != null ? within.map(List::copyOf) : Optional.empty();
        excluding = excluding != null ? List.copyOf(excluding) : List.of();
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public Ipv4Type(String spec, Optional<List<CidrInet4Network>> within, List<CidrInet4Network> excluding) {
        this(TypeChain.EMPTY, spec, within, excluding);
    }

    @Override
    public Ipv4Type withChain(TypeChain chain) {
        return new Ipv4Type(chain, spec, within, excluding);
    }

    /** {@code ipv4 => !net.ipv4_type {}} -- the unconstrained IPv4 address, net.tn's own {@code !ipv4}. */
    public static final Ipv4Type UNCONSTRAINED =
            new Ipv4Type("https://www.rfc-editor.org/rfc/rfc3986", Optional.empty(), List.of());

    /**
     * {@inheritDoc}
     *
     * <p>Two list facets pulling in opposite directions. {@code within} admits only addresses inside the
     * networks it names, so a refinement narrows by <b>shrinking</b> it to a subset; {@code excluding}
     * removes addresses, so a refinement narrows by <b>growing</b> it. {@code spec} is fixed by the
     * constructor and has nothing to compare.
     *
     * <p><b>Both are compared by entry</b>, a network equal to a network, rather than by containment, so a
     * refinement naming a strictly smaller network than the source's is refused here even though it narrows.
     * That is the conservative direction -- it refuses a legal refinement rather than admitting an illegal
     * one -- and it is what a stated relation would replace. The containment arithmetic to decide it properly does exist
     * now ({@code io.ltr8.internet.CidrNetwork}); what is missing is the spec rule saying which way a set facet
     * narrows, which [TSON-SCHEMA] §5.7 requires.
     */
    @Override
    public java.util.List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof Ipv4Type other)) {
            return java.util.List.of("refines an ipv4 with " + refined.getClass().getSimpleName());
        }
        java.util.List<String> violations = new java.util.ArrayList<>();
        AtomNarrowing.checkSubset(violations, "within", within.orElse(List.of()),
                other.within.orElse(List.of()));
        AtomNarrowing.checkSuperset(violations, "excluding", excluding, other.excluding);
        return java.util.List.copyOf(violations);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Every entry is a network already, the facets being typed {@code [cidr4]}, so what is left is to
     * judge the two <b>together</b>: an {@code excluding} list covering every network {@code
     * within} permits admits no address, and the emptiness question is exactly what this check is for. Cover
     * over a prefix tree is decidable exactly -- see {@code AtomCoherence.checkAdmitsAValue} -- so nothing is
     * approximated and no pair is left undecided.
     */
    @Override
    public java.util.List<String> coherenceCheck() {
        java.util.List<String> violations = new java.util.ArrayList<>();
        AtomCoherence.checkAdmitsAValue(violations, "address", within, excluding, 32);
        return java.util.List.copyOf(violations);
    }
}
