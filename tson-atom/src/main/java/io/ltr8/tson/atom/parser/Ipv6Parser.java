package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.internet.CidrInet6Network;
import io.ltr8.internet.InternetAddress;
import io.ltr8.internet.Inet6AddressRefusal;
import io.ltr8.internet.InternetAddressConstraintException;
import io.ltr8.internet.InternetAddressParser;
import io.ltr8.internet.InternetAddressSyntaxException;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.net.Ipv6Type;
import io.ltr8.unicode.units.Quote;
import java.net.Inet6Address;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The kernel's {@code ipv6_type} constructor (§5.5's {@code ipv6} atom, RFC 4291 §2.2's text representation;
 * net.tn: "Zone identifiers (RFC 4007, {@code fe80::1%eth0}) are host-local and excluded from the contract."). The
 * text is read by {@link InternetAddress}, so a dotted-quad tail is held to the same {@code dec-octet} rule as an
 * {@code ipv4}, the value is always an {@link Inet6Address}, and a value is written in RFC 5952's text.
 * {@code within}/{@code excluding} are the options of an {@link InternetAddressParser} built once from the facets.
 */
public final class Ipv6Parser implements AtomTypeParser<Inet6Address> {

    /** §5.5's built-in annotation name -- {@code !ipv6}. */
    public static final String TYPENAME = "ipv6";

    /** {@code ipv6 => !net.ipv6_type {}} -- the unconstrained IPv6 address, §5.5's {@code !ipv6}. */
    public static final Ipv6Parser UNCONSTRAINED = new Ipv6Parser(Optional.empty(), List.of());

    private final Optional<List<CidrInet6Network>> within;
    private final List<CidrInet6Network> excluding;
    private final InternetAddressParser<Inet6Address, CidrInet6Network, Inet6Address> parser;

    /** @throws IllegalStateException if {@code within} is empty, which coherence refuses */
    private Ipv6Parser(Optional<List<CidrInet6Network>> within, List<CidrInet6Network> excluding) {
        this.within = within;
        this.excluding = excluding;
        InternetAddressParser.Builder<Inet6Address, CidrInet6Network, Inet6Address> builder =
                InternetAddress.ipv6Parser().excluding(excluding);
        try {
            within.ifPresent(builder::within);
            this.parser = builder.reading(InternetAddress::inet6Address, new Refusal(within.orElse(List.of())))
                    .build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("a network list reached a reader without its coherence check", e);
        }
    }

    /** The parser {@code constraints} asks for: its lists are networks already, read by {@code cidr6}. */
    public static Ipv6Parser of(Ipv6Type constraints) {
        return new Ipv6Parser(constraints.within(), constraints.excluding());
    }

    @Override
    public Inet6Address read(String text) {
        return parser.parse(text);
    }

    @Override
    public String write(Inet6Address value) {
        return InternetAddress.text(value);
    }

    /**
     * Its own value, or the address text -- this family's wire form is text, so a component keeping the
     * spelling it validated loses nothing. The value is read first either way: a text target chooses the
     * representation, never the rules.
     */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(Inet6Address.class, target);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Ipv6Parser that && within.equals(that.within) && excluding.equals(that.excluding);
    }

    @Override
    public int hashCode() {
        return Objects.hash(within, excluding);
    }

    @Override
    public String toString() {
        return "Ipv6Parser[within=" + within + ", excluding=" + excluding + "]";
    }

    /** Each refusal as this vocabulary's diagnostic, the one exception a refused text builds. */
    private record Refusal(List<CidrInet6Network> within) implements Inet6AddressRefusal<Inet6Address> {

        @Override
        public Inet6Address syntax(CharSequence text, int from, int to, InternetAddressSyntaxException.Reason reason,
                int index) {
            throw new AtomParseException(
                    Quote.of(text, from, to) + " is not a valid IPv6 address -- expected RFC 4291 §2.2's text "
                            + "representation (§5.5)",
                    "an IPv6 address");
        }

        @Override
        public Inet6Address constraint(CharSequence text, int from, int to,
                InternetAddressConstraintException.Constraint constraint, long high, long low) {
            throw NetworkRefusal.address(text.toString(), constraint, within);
        }
    }
}
