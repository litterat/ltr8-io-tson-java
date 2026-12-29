package io.ltr8.tson.internet.schema;

import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Record;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.tson.schema.atom.AtomCoherence;
import io.ltr8.tson.schema.atom.AtomNarrowing;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * net.tn's {@code net.host_port_type} constructor: a host as {@link HostType} has it and an optional port. Pure
 * constraint value -- {@code HostPortTypeConstructor}'s atom does the reading, through
 * {@code io.ltr8.internet.HostPort}. {@code spec} is pinned to RFC 3986, flat and a bare {@link String}, as
 * {@link Cidr4Type}'s is.
 */
@Typename(name = "net.host_port_type")
public record HostPortType(TypeChain chain,
        String spec, @Field("refuse_idn") boolean refuseIdn,
                     @Field("refuse_no_port") boolean refuseNoPort,
                     @Field("min_port") Optional<Long> minPort,
                     @Field("max_port") Optional<Long> maxPort) implements Atom {
    /** The chain normalised: absent and empty are one list. */
    @Record
    public HostPortType {
        chain = TypeChain.orEmpty(chain);
    }

    /** This body with an empty IS-A chain -- a value no resolver has placed in one. */
    public HostPortType(String spec, boolean refuseIdn, boolean refuseNoPort, Optional<Long> minPort,
            Optional<Long> maxPort) {
        this(TypeChain.EMPTY, spec, refuseIdn, refuseNoPort, minPort, maxPort);
    }

    @Override
    public HostPortType withChain(TypeChain chain) {
        return new HostPortType(chain, spec, refuseIdn, refuseNoPort, minPort, maxPort);
    }

    /** {@code host_port_type.spec}'s pinned value. */
    public static final String SPEC = "https://www.rfc-editor.org/rfc/rfc3986";

    /** {@code host_port => !net.host_port_type {}} -- net.tn's {@code host_port}, a port optional. */
    public static final HostPortType UNCONSTRAINED = new HostPortType(SPEC, false, false, Optional.empty(),
            Optional.empty());

    /** The highest port, and so the inclusive ceiling on either bound (RFC 6335 §6). */
    private static final int MAX_PORT = 65_535;

    /**
     * {@inheritDoc}
     *
     * <p>{@link #refuseIdn} and {@link #refuseNoPort} are set but never cleared ({@link AtomNarrowing#checkFlag});
     * {@code min_port} may only rise and {@code max_port} only fall.
     */
    @Override
    public List<String> constraintsCheck(Atom refined) {
        if (!(refined instanceof HostPortType other)) {
            return List.of("refines a host_port with " + refined.getClass().getSimpleName());
        }
        List<String> violations = new ArrayList<>();
        AtomNarrowing.checkFlag(violations, "refuse_idn", refuseIdn, other.refuseIdn);
        AtomNarrowing.checkFlag(violations, "refuse_no_port", refuseNoPort, other.refuseNoPort);
        AtomNarrowing.checkAtLeast(violations, "min_port", minPort, other.minPort);
        AtomNarrowing.checkAtMost(violations, "max_port", maxPort, other.maxPort);
        return List.copyOf(violations);
    }

    /**
     * {@inheritDoc}
     *
     * <p>What {@code io.ltr8.internet.HostPortFormat}'s builder refuses: a bound outside the ports there are, and
     * {@code min_port} above {@code max_port}.
     */
    @Override
    public List<String> coherenceCheck() {
        List<String> violations = new ArrayList<>();
        AtomCoherence.checkWithin(violations, "min_port", minPort, 0, MAX_PORT);
        AtomCoherence.checkWithin(violations, "max_port", maxPort, 0, MAX_PORT);
        AtomCoherence.checkOrdered(violations, "min_port", minPort, "max_port", maxPort);
        return List.copyOf(violations);
    }
}
