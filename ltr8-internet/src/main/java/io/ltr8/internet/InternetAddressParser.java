package io.ltr8.internet;

import io.ltr8.internet.InternetAddressConstraintException.Constraint;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads an address of one family and judges it against the networks it must lie within and those it must not:
 * from {@link InternetAddress#ipv4Parser()} or {@link InternetAddress#ipv6Parser()}. Immutable, and safe to share
 * between threads.
 *
 * <p>An address must lie inside at least one {@code within} network where that list is not empty, and inside none
 * of the {@code excluding} networks, which carve holes out of {@code within}. {@code within} is judged first.
 *
 * <p>Text is any {@link CharSequence}, read in place as {@link InternetAddress} reads it: copied only to build a
 * refusal, and taken whole or as a range {@code [from, to)}. It must not change during a call, and nothing retains
 * it after the call returns.
 *
 * @param <A> the family's address type, {@link Inet4Address} or {@link Inet6Address}
 * @param <N> the family's network type, {@link CidrInet4Network} or {@link CidrInet6Network}
 */
public final class InternetAddressParser<A extends InetAddress, N extends CidrNetwork> {

    /** The parser of every IPv4 address: no option set. */
    public static final InternetAddressParser<Inet4Address, CidrInet4Network> IPV4 =
            InternetAddress.ipv4Parser().build();

    /** The parser of every IPv6 address: no option set. */
    public static final InternetAddressParser<Inet6Address, CidrInet6Network> IPV6 =
            InternetAddress.ipv6Parser().build();

    private final AddressFamily family;
    private final List<N> within;
    private final List<N> excluding;

    private InternetAddressParser(Builder<A, N> builder) {
        this.family = builder.family;
        this.within = builder.within;
        this.excluding = builder.excluding;
    }

    /**
     * The address {@code text} names, if the options admit it.
     *
     * @throws InternetAddressSyntaxException if the text is not an address of the family
     * @throws InternetAddressConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public A parse(CharSequence text) {
        return parse(text, 0, AddressGrammar.length(text));
    }

    /**
     * The address {@code text} names over {@code [from, to)}, if the options admit it.
     *
     * @throws InternetAddressSyntaxException if the text is not an address of the family
     * @throws InternetAddressConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public A parse(CharSequence text, int from, int to) {
        byte[] octets = family.octets(text, from, to);
        Constraint broken = violation(octets);
        A address = address(octets);
        if (broken != null) {
            throw new InternetAddressConstraintException(broken, address, text, from, to);
        }
        return address;
    }

    /** The address {@code text} names, or empty where it is not one or an option refuses it. */
    public Optional<A> tryParse(CharSequence text) {
        return tryParse(text, 0, AddressGrammar.length(text));
    }

    /** The address {@code text} names over {@code [from, to)}, or empty where it is not one or is refused. */
    public Optional<A> tryParse(CharSequence text, int from, int to) {
        byte[] octets = family.tryOctets(text, from, to);
        return octets == null || violation(octets) != null ? Optional.empty() : Optional.of(address(octets));
    }

    /** Whether {@link #parse} would return an address. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, AddressGrammar.length(text));
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return an address. */
    public boolean isValid(CharSequence text, int from, int to) {
        if (within.isEmpty() && excluding.isEmpty()) {
            return family.matches(text, from, to);
        }
        byte[] octets = family.tryOctets(text, from, to);
        return octets != null && violation(octets) == null;
    }

    /** The first option {@code address} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(A address) {
        return Optional.ofNullable(violation(family.addressClass.cast(Objects.requireNonNull(address)).getAddress()));
    }

    public List<N> within() {
        return within;
    }

    public List<N> excluding() {
        return excluding;
    }

    private Constraint violation(byte[] octets) {
        if (!within.isEmpty() && !anyContains(within, octets)) {
            return Constraint.WITHIN;
        }
        return anyContains(excluding, octets) ? Constraint.EXCLUDING : null;
    }

    private static boolean anyContains(List<? extends CidrNetwork> networks, byte[] octets) {
        for (int i = 0; i < networks.size(); i++) {
            if (networks.get(i).contains(octets)) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked") // the family's address class is A
    private A address(byte[] octets) {
        return (A) family.address(octets);
    }

    /**
     * The options of an {@link InternetAddressParser}, each unset until given; a list given twice is the second.
     *
     * @param <A> the family's address type
     * @param <N> the family's network type
     */
    public static final class Builder<A extends InetAddress, N extends CidrNetwork> {

        private final AddressFamily family;
        private List<N> within = List.of();
        private List<N> excluding = List.of();

        Builder(AddressFamily family) {
            this.family = family;
        }

        /** The networks an address must lie inside one of; empty, the default, admits every address. */
        public Builder<A, N> within(List<N> networks) {
            within = List.copyOf(networks);
            return this;
        }

        /** The networks an address must lie inside none of. */
        public Builder<A, N> excluding(List<N> networks) {
            excluding = List.copyOf(networks);
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the option, where a list holds a network of the other family
         */
        public InternetAddressParser<A, N> build() {
            CidrNetworkParser.checkFamily(family, "within", within);
            CidrNetworkParser.checkFamily(family, "excluding", excluding);
            return new InternetAddressParser<>(this);
        }
    }
}
