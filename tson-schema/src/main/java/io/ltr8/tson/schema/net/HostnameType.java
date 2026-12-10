package io.ltr8.tson.schema.net;

import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.schema.atom.AtomNarrowing;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;

import java.util.ArrayList;
import java.util.List;

/**
 * net.tn's {@code net.hostname_type} constructor: a domain name in either label form, judged by IDNA2008. Pure
 * constraint value -- {@code tson-atom}'s {@code HostnameParser} holds one and does the reading, through
 * {@code io.ltr8.internet.HostName}.
 *
 * <p>{@code allow_idn} is the one facet: false admits only names with no internationalized label, in either
 * spelling. {@code spec} is pinned to RFC 5890, flat and a bare {@link String}, as {@link Cidr4Type}'s is.
 */
@Typename(name = "net.hostname_type")
public record HostnameType(TypeChain chain,
        String spec, @Field("allow_idn") boolean allowIdn) implements Atom {
    /** The chain normalised: absent and empty are one list. */
    @Record
    public HostnameType {
        chain = TypeChain.orEmpty(chain);
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public HostnameType(String spec, boolean allowIdn) {
        this(TypeChain.EMPTY, spec, allowIdn);
    }

    @Override
    public HostnameType withChain(TypeChain chain) {
        return new HostnameType(chain, spec, allowIdn);
    }

    /** {@code hostname_type.spec}'s pinned value. */
    public static final String SPEC = "https://www.rfc-editor.org/rfc/rfc5890";

    /** {@code hostname => !net.hostname_type {}} -- net.tn's {@code hostname}, internationalized names admitted. */
    public static final HostnameType UNCONSTRAINED = new HostnameType(SPEC, true);

    /**
     * {@inheritDoc}
     *
     * <p>{@link #allowIdn} is a permission, withdrawn but never granted back; {@code spec} is fixed in the
     * schema, so a refinement cannot move it.
     */
    @Override
    public List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof HostnameType other)) {
            return List.of("refines a hostname with " + refined.getClass().getSimpleName());
        }
        List<String> violations = new ArrayList<>();
        AtomNarrowing.checkOnlyWithdraws(violations, "allow_idn", allowIdn, other.allowIdn);
        return List.copyOf(violations);
    }
}
