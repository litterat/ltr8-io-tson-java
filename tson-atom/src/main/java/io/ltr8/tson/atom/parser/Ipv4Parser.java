package io.ltr8.tson.atom.parser;

import io.ltr8.internet.CidrInet4Network;
import io.ltr8.internet.InternetAddress;
import io.ltr8.internet.InternetAddressConstraintException;
import io.ltr8.internet.InternetAddressParser;
import io.ltr8.internet.InternetAddressSyntaxException;
import io.ltr8.tson.atom.AtomParseException;
import io.ltr8.tson.atom.AtomType;
import io.ltr8.tson.schema.net.Ipv4Type;
import java.net.Inet4Address;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The kernel's {@code ipv4_type} constructor (§5.5's {@code ipv4} atom, RFC 3986's {@code IPv4address}): the text is
 * read by {@link InternetAddress}, never by {@code InetAddress}'s literal parsing, and {@code within}/{@code
 * excluding} are the options of an {@link InternetAddressParser} built once from the facets.
 */
public final class Ipv4Parser implements AtomTypeParser<Inet4Address> {

    /** §5.5's built-in annotation name -- {@code !ipv4}. */
    public static final String TYPENAME = "ipv4";

    /** {@code ipv4 => !net.ipv4_type {}} -- the unconstrained IPv4 address, §5.5's {@code !ipv4}. */
    public static final Ipv4Parser UNCONSTRAINED = new Ipv4Parser(List.of(), List.of());

    private final List<CidrInet4Network> within;
    private final List<CidrInet4Network> excluding;
    private final InternetAddressParser<Inet4Address, CidrInet4Network> parser;

    private Ipv4Parser(List<CidrInet4Network> within, List<CidrInet4Network> excluding) {
        this.within = within;
        this.excluding = excluding;
        this.parser = InternetAddress.ipv4Parser().within(within).excluding(excluding).build();
    }

    /** The parser {@code constraints} asks for: its lists are networks already, read by {@code cidr4}. */
    public static Ipv4Parser of(Ipv4Type constraints) {
        return new Ipv4Parser(constraints.within(), constraints.excluding());
    }

    @Override
    public Inet4Address read(String text) {
        try {
            return parser.parse(text);
        } catch (InternetAddressSyntaxException e) {
            throw new AtomParseException(
                    "'" + text + "' is not a valid IPv4 address -- expected RFC 3986's dotted-quad IPv4address "
                            + "production, no leading zeros or non-canonical forms (§5.5)", "an IPv4 address");
        } catch (InternetAddressConstraintException e) {
            throw NetworkRefusal.address(text, e.constraint(), within);
        }
    }

    @Override
    public String write(Inet4Address value) {
        return InternetAddress.text(value);
    }

    /**
     * Its own value, or the address text -- this family's wire form is text, so a component keeping the
     * spelling it validated loses nothing. The value is read first either way: a text target chooses the
     * representation, never the rules.
     */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(Inet4Address.class, target);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Ipv4Parser that && within.equals(that.within) && excluding.equals(that.excluding);
    }

    @Override
    public int hashCode() {
        return Objects.hash(within, excluding);
    }

    @Override
    public String toString() {
        return "Ipv4Parser[within=" + within + ", excluding=" + excluding + "]";
    }
}
