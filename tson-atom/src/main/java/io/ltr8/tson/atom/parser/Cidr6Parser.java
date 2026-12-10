package io.ltr8.tson.atom.parser;

import io.ltr8.net.CidrConstraintException;
import io.ltr8.net.CidrInet6Network;
import io.ltr8.net.CidrNetworkParser;
import io.ltr8.net.CidrSyntaxException;
import io.ltr8.tson.atom.AtomParseException;
import io.ltr8.tson.atom.AtomType;
import io.ltr8.tson.schema.net.Cidr6Type;
import java.util.Optional;

/**
 * net.tn's {@code net.cidr6_type} constructor (§5.5's {@code cidr6} atom, RFC 4291 §2.3): an IPv6 address, {@code /},
 * and a prefix length of 0-128, read to a {@link CidrInet6Network}, a value rather than the text that carried it. The
 * host-bits rule and the {@code min_prefix}/{@code max_prefix}/{@code within}/{@code excluding} facets are the
 * options of a {@link CidrNetworkParser} built once from {@link #constraints()}; {@link NetworkRefusal} words each
 * refusal.
 *
 * <p><b>A round trip is exact in value, not in spelling</b>: {@link #write} renders from the octets.
 */
public final class Cidr6Parser implements AtomTypeParser<CidrInet6Network> {

    /** §5.5's built-in annotation name -- {@code !cidr6}. */
    public static final String TYPENAME = "cidr6";

    /** {@code cidr6 => !net.cidr6_type {}} -- the unconstrained IPv6 network, §5.5's {@code !cidr6}. */
    public static final Cidr6Parser UNCONSTRAINED = new Cidr6Parser(Cidr6Type.UNCONSTRAINED);

    private final Cidr6Type constraints;
    private final CidrNetworkParser<CidrInet6Network> parser;

    /** @throws IllegalStateException if a prefix bound lies outside 0-128 or above the other, which coherence refuses */
    public Cidr6Parser(Cidr6Type constraints) {
        this.constraints = constraints;
        this.parser = NetworkRefusal.build(CidrInet6Network.parser().within(constraints.within())
                .excluding(constraints.excluding()), constraints.minPrefix(), constraints.maxPrefix());
    }

    public Cidr6Type constraints() {
        return constraints;
    }

    @Override
    public CidrInet6Network read(String text) {
        CidrInet6Network network;
        try {
            network = CidrInet6Network.parse(text);
        } catch (CidrSyntaxException e) {
            throw NetworkRefusal.syntax(text, e, CidrInet6Network.FAMILY_BITS, new AtomParseException("'" + text
                    + "' is not a valid IPv6 network -- expected RFC 4632's CIDR notation, an address followed by "
                    + "'/' and a prefix length of 0-128, with zero host bits beyond the prefix (§5.5)",
                    "an IPv6 network in CIDR notation"));
        }
        Optional<CidrConstraintException.Constraint> broken = parser.violation(network);
        if (broken.isPresent()) {
            throw NetworkRefusal.network(text, network, broken.get(), parser);
        }
        return network;
    }

    @Override
    public String write(CidrInet6Network value) {
        return value.text();
    }

    /**
     * Its own value, or the CIDR text -- this family's wire form is text, so a component keeping the
     * spelling it validated loses nothing. The value is read first either way: a text target chooses the
     * representation, never the rules.
     */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(CidrInet6Network.class, target);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Cidr6Parser that && constraints.equals(that.constraints);
    }

    @Override
    public int hashCode() {
        return constraints.hashCode();
    }

    @Override
    public String toString() {
        return "Cidr6Parser[constraints=" + constraints + "]";
    }
}
