package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.internet.CidrConstraintException;
import io.ltr8.internet.CidrInet4NetworkRefusal;
import io.ltr8.internet.CidrInet4Network;
import io.ltr8.internet.CidrNetworkParser;
import io.ltr8.internet.CidrSyntaxException;
import io.ltr8.internet.InternetAddress;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.net.Cidr4Type;
import io.ltr8.unicode.units.Quote;
import java.util.Optional;

/**
 * net.tn's {@code net.cidr4_type} constructor (§5.5's {@code cidr4} atom, RFC 4632): an IPv4 address, {@code /},
 * and a prefix length of 0-32, read to a {@link CidrInet4Network}, a value rather than the text that carried it. The
 * host-bits rule and the {@code min_prefix}/{@code max_prefix}/{@code within}/{@code excluding} facets are the
 * options of a {@link CidrNetworkParser} built once from {@link #constraints()}; {@link NetworkRefusal} words each
 * refusal.
 *
 * <p><b>A round trip is exact in value, not in spelling</b>: {@link #write} renders from the octets.
 */
public final class Cidr4Parser implements AtomTypeParser<CidrInet4Network> {

    /** §5.5's built-in annotation name -- {@code !cidr4}. */
    public static final String TYPENAME = "cidr4";

    /** {@code cidr4 => !net.cidr4_type {}} -- the unconstrained IPv4 network, §5.5's {@code !cidr4}. */
    public static final Cidr4Parser UNCONSTRAINED = new Cidr4Parser(Cidr4Type.UNCONSTRAINED);

    private final Cidr4Type constraints;
    private final CidrNetworkParser<CidrInet4Network, CidrInet4Network> parser;

    /** @throws IllegalStateException if a prefix bound lies outside 0-32 or above the other, which coherence refuses */
    public Cidr4Parser(Cidr4Type constraints) {
        this.constraints = constraints;
        this.parser = NetworkRefusal.build(CidrInet4Network.parser().excluding(constraints.excluding())
                .reading(CidrInet4Network::of, new Refusal(constraints)), constraints.within(),
                constraints.minPrefix(), constraints.maxPrefix());
    }

    public Cidr4Type constraints() {
        return constraints;
    }

    @Override
    public CidrInet4Network read(String text) {
        return parser.parse(text);
    }

    @Override
    public String write(CidrInet4Network value) {
        return value.text();
    }

    /**
     * Its own value, or the CIDR text -- this family's wire form is text, so a component keeping the
     * spelling it validated loses nothing. The value is read first either way: a text target chooses the
     * representation, never the rules.
     */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(CidrInet4Network.class, target);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Cidr4Parser that && constraints.equals(that.constraints);
    }

    @Override
    public int hashCode() {
        return constraints.hashCode();
    }

    @Override
    public String toString() {
        return "Cidr4Parser[constraints=" + constraints + "]";
    }

    /** Each refusal as this vocabulary's diagnostic, the one exception a refused text builds. */
    private record Refusal(Cidr4Type constraints)
            implements CidrInet4NetworkRefusal<CidrInet4Network> {

        @Override
        public CidrInet4Network syntax(CharSequence text, int from, int to, CidrSyntaxException.Reason reason,
                int index) {
            if (reason == CidrSyntaxException.Reason.PREFIX_ABOVE_WIDTH
                    && InternetAddress.isIpv4(text, from, index - 1)) {
                throw NetworkRefusal.prefixAboveWidth(text.toString(), index, CidrInet4Network.FAMILY_BITS);
            }
            throw new AtomParseException(Quote.of(text, from, to)
                    + " is not a valid IPv4 network -- expected RFC 4632's CIDR notation, an address followed by "
                    + "'/' and a prefix length of 0-32, with zero host bits beyond the prefix (§5.5)",
                    "an IPv4 network in CIDR notation");
        }

        @Override
        public CidrInet4Network constraint(CharSequence text, int from, int to,
                CidrConstraintException.Constraint constraint, int address, int prefixLength) {
            throw NetworkRefusal.network(text.toString(), prefixLength, constraint, constraints.minPrefix(),
                    constraints.maxPrefix(), constraints.within());
        }
    }
}
