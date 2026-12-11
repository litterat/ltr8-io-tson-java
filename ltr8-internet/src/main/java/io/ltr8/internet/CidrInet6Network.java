package io.ltr8.internet;

import java.net.Inet6Address;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * An IPv6 CIDR network -- 16 prefix octets and a prefix length of 0 to 128.
 *
 * <p>See {@link CidrNetwork} for why the two families are separate types and for the value semantics both
 * share; the arithmetic itself is {@code CidrBits}, which this delegates to over its own octets.
 *
 * <p>Text is any {@link CharSequence}, read in place as {@link InternetAddress} reads it: copied only to build a
 * refusal, and taken whole or as a range {@code [from, to)}. It must not change during a call, and nothing retains
 * it after the call returns.
 */
public record CidrInet6Network(byte[] prefix, int prefixLength) implements CidrNetwork {

    /** Family width in bits -- 16 octets, so a prefix length past 128 names no network. */
    public static final int FAMILY_BITS = 128;

    public CidrInet6Network {
        Objects.requireNonNull(prefix, "prefix");
        if (prefix.length != 16) {
            throw new IllegalArgumentException(
                    "an IPv6 network has 16 prefix octets, not " + prefix.length);
        }
        if (prefixLength < 0 || prefixLength > FAMILY_BITS) {
            throw new IllegalArgumentException("prefix length " + prefixLength + " is outside 0-" + FAMILY_BITS);
        }
        prefix = prefix.clone();
    }

    /**
     * The network whose address's halves are {@code high} and {@code low} and whose prefix length is
     * {@code prefixLength}, as {@link CidrInet6NetworkValue#of} receives them, so that {@code CidrInet6Network::of} is
     * that function.
     *
     * @throws IllegalArgumentException if {@code prefixLength} is outside 0-128
     */
    public static CidrInet6Network of(long high, long low, int prefixLength) {
        return new CidrInet6Network(Networks.octets(high, low, 16), prefixLength);
    }

    /**
     * The network {@code text} names, its host bits unjudged: {@link #hostBitsAreZero} is that question.
     *
     * @throws CidrSyntaxException if the text is not an IPv6 address, a {@code /} and a prefix length of 0-128
     * @throws NullPointerException if {@code text} is null
     */
    public static CidrInet6Network parse(CharSequence text) {
        return parse(text, 0, AddressGrammar.length(text));
    }

    /**
     * The network {@code text} names over {@code [from, to)}, its host bits unjudged.
     *
     * @throws CidrSyntaxException if the text is not an IPv6 address, a {@code /} and a prefix length of 0-128
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static CidrInet6Network parse(CharSequence text, int from, int to) {
        return CidrNetworkParser.WELL_FORMED_IPV6.parse(text, from, to);
    }

    public static Optional<CidrInet6Network> tryParse(CharSequence text) {
        return tryParse(text, 0, AddressGrammar.length(text));
    }

    public static Optional<CidrInet6Network> tryParse(CharSequence text, int from, int to) {
        return CidrNetworkParser.WELL_FORMED_IPV6.tryParse(text, from, to);
    }

    /** Whether {@link #parse} would return a network. */
    public static boolean isWellFormed(CharSequence text) {
        return isWellFormed(text, 0, AddressGrammar.length(text));
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a network. */
    public static boolean isWellFormed(CharSequence text, int from, int to) {
        return CidrNetworkParser.WELL_FORMED_IPV6.isValid(text, from, to);
    }

    /**
     * Writes the network whose address's halves are {@code high} and {@code low} and whose prefix length is
     * {@code prefixLength}, as {@link CidrInet6NetworkValue#of} receives them, into {@code destination} from
     * {@code offset}: the text {@link #text()} gives, in ASCII octets, its bits past the prefix as given. There is no
     * {@code StringBuilder} form: appending {@link #text()} is no slower, as {@link InternetAddress} says of an address.
     *
     * @return the index after the last octet written
     * @throws IllegalArgumentException if {@code prefixLength} is outside 0-128
     * @throws IndexOutOfBoundsException if {@code destination} has too few octets from {@code offset} for the text,
     *         before anything is written
     * @throws NullPointerException if {@code destination} is null
     */
    public static int writeText(long high, long low, int prefixLength, byte[] destination, int offset) {
        checkPrefixLength(prefixLength);
        Objects.requireNonNull(destination, "destination");
        if (offset < 0 || destination.length - offset < InternetAddress.IPV6_LONGEST + 4) {
            Objects.checkFromIndexSize(offset, InternetAddress.ipv6Length(high, low) + 1
                    + (prefixLength < 10 ? 1 : prefixLength < 100 ? 2 : 3), destination.length);
        }
        return InternetAddress.writePrefixLength(prefixLength, destination,
                InternetAddress.writeIpv6(high, low, (Object) destination, offset));
    }

    private static void checkPrefixLength(int prefixLength) {
        if (prefixLength < 0 || prefixLength > FAMILY_BITS) {
            throw new IllegalArgumentException("prefix length " + prefixLength + " is outside 0-" + FAMILY_BITS);
        }
    }

    /** A builder of a parser of IPv6 networks, which judges host bits and the options it is given. */
    public static CidrNetworkParser.Builder<CidrInet6Network> parser() {
        return new CidrNetworkParser.Builder<>(AddressFamily.IPV6);
    }

    @Override
    public int familyBits() {
        return FAMILY_BITS;
    }

    @Override
    public boolean contains(byte[] address) {
        return CidrBits.contains(prefix, prefixLength, address);
    }

    /** Whether {@code address} lies inside this network. */
    public boolean contains(Inet6Address address) {
        return CidrBits.contains(prefix, prefixLength, address.getAddress());
    }

    @Override
    public boolean contains(CidrNetwork other) {
        return other instanceof CidrInet6Network network
                && network.prefixLength >= prefixLength
                && CidrBits.contains(prefix, prefixLength, network.prefix);
    }

    @Override
    public List<CidrNetwork> halves() {
        // Split first: a single address has no halves, and CidrBits says so in those words where building
        // the lower half would instead refuse a prefix length one past the family's width.
        byte[] upper = CidrBits.upperHalf(prefix, prefixLength);
        return List.of(new CidrInet6Network(prefix, prefixLength + 1), new CidrInet6Network(upper, prefixLength + 1));
    }

    @Override
    public String text() {
        return InternetAddress.ipv6Text(prefix) + "/" + prefixLength;
    }

    @Override
    public boolean hostBitsAreZero() {
        return CidrBits.hostBitsAreZero(prefix, prefixLength);
    }

    @Override
    public String toString() {
        return text();
    }

    /** Value equality over the octets, which an array component would otherwise give by identity. */
    @Override
    public boolean equals(Object other) {
        return other instanceof CidrInet6Network network
                && prefixLength == network.prefixLength
                && Arrays.equals(prefix, network.prefix);
    }

    @Override
    public int hashCode() {
        return Objects.hash(Arrays.hashCode(prefix), prefixLength);
    }

    @Override
    public byte[] prefix() {
        return prefix.clone();
    }
}
