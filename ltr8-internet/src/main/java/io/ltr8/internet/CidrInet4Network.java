package io.ltr8.internet;

import java.net.Inet4Address;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * An IPv4 CIDR network -- 4 prefix octets and a prefix length of 0 to 32.
 *
 * <p>See {@link CidrNetwork} for why the two families are separate types and for the value semantics both
 * share; the arithmetic itself is {@code CidrBits}, which this delegates to over its own octets.
 *
 * <p>Text is any {@link CharSequence}, read in place as {@link InternetAddress} reads it: copied only to build a
 * refusal, and taken whole or as a range {@code [from, to)}. It must not change during a call, and nothing retains
 * it after the call returns.
 */
public record CidrInet4Network(byte[] prefix, int prefixLength) implements CidrNetwork {

    /** Family width in bits -- 4 octets, so a prefix length past 32 names no network. */
    public static final int FAMILY_BITS = 32;

    public CidrInet4Network {
        Objects.requireNonNull(prefix, "prefix");
        if (prefix.length != 4) {
            throw new IllegalArgumentException(
                    "an IPv4 network has 4 prefix octets, not " + prefix.length);
        }
        if (prefixLength < 0 || prefixLength > FAMILY_BITS) {
            throw new IllegalArgumentException("prefix length " + prefixLength + " is outside 0-" + FAMILY_BITS);
        }
        prefix = prefix.clone();
    }

    /**
     * The network whose address is {@code address} and whose prefix length is {@code prefixLength}, as
     * {@link CidrInet4NetworkValue#of} receives them, so that {@code CidrInet4Network::of} is that function.
     *
     * @throws IllegalArgumentException if {@code prefixLength} is outside 0-32
     */
    public static CidrInet4Network of(int address, int prefixLength) {
        return new CidrInet4Network(Networks.octets(0, address & 0xFFFFFFFFL, 4), prefixLength);
    }

    /**
     * The network {@code text} names, its host bits unjudged: {@link #hostBitsAreZero} is that question.
     *
     * @throws CidrSyntaxException if the text is not an IPv4 address, a {@code /} and a prefix length of 0-32
     * @throws NullPointerException if {@code text} is null
     */
    public static CidrInet4Network parse(CharSequence text) {
        return parse(text, 0, AddressGrammar.length(text));
    }

    /**
     * The network {@code text} names over {@code [from, to)}, its host bits unjudged.
     *
     * @throws CidrSyntaxException if the text is not an IPv4 address, a {@code /} and a prefix length of 0-32
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static CidrInet4Network parse(CharSequence text, int from, int to) {
        return CidrNetworkParser.WELL_FORMED_IPV4.parse(text, from, to);
    }

    public static Optional<CidrInet4Network> tryParse(CharSequence text) {
        return tryParse(text, 0, AddressGrammar.length(text));
    }

    public static Optional<CidrInet4Network> tryParse(CharSequence text, int from, int to) {
        return CidrNetworkParser.WELL_FORMED_IPV4.tryParse(text, from, to);
    }

    /** Whether {@link #parse} would return a network. */
    public static boolean isWellFormed(CharSequence text) {
        return isWellFormed(text, 0, AddressGrammar.length(text));
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a network. */
    public static boolean isWellFormed(CharSequence text, int from, int to) {
        return CidrNetworkParser.WELL_FORMED_IPV4.isValid(text, from, to);
    }

    /**
     * Writes the network whose address is {@code address} and whose prefix length is {@code prefixLength}, as
     * {@link CidrInet4NetworkValue#of} receives them, into {@code destination} from {@code offset}: the text
     * {@link #text()} gives, in ASCII octets, its bits past the prefix as given.
     *
     * @return the index after the last octet written
     * @throws IllegalArgumentException if {@code prefixLength} is outside 0-32
     * @throws IndexOutOfBoundsException if {@code destination} has too few octets from {@code offset} for the text,
     *         before anything is written
     * @throws NullPointerException if {@code destination} is null
     */
    public static int writeText(int address, int prefixLength, byte[] destination, int offset) {
        checkPrefixLength(prefixLength);
        Objects.requireNonNull(destination, "destination");
        if (offset < 0 || destination.length - offset < InternetAddress.IPV4_LONGEST + 3) {
            Objects.checkFromIndexSize(offset, InternetAddress.ipv4Length(address) + 1 + (prefixLength < 10 ? 1 : 2),
                    destination.length);
        }
        return InternetAddress.writePrefixLength(prefixLength, destination,
                InternetAddress.writeIpv4(address, (Object) destination, offset));
    }

    /**
     * Appends the network whose address is {@code address} and whose prefix length is {@code prefixLength} to
     * {@code destination}, as {@link #writeText(int, int, byte[], int)} writes it.
     *
     * @throws IllegalArgumentException if {@code prefixLength} is outside 0-32
     * @throws NullPointerException if {@code destination} is null
     */
    public static void writeText(int address, int prefixLength, StringBuilder destination) {
        checkPrefixLength(prefixLength);
        InternetAddress.writePrefixLength(prefixLength, destination,
                InternetAddress.writeIpv4(address, Objects.requireNonNull(destination, "destination"), 0));
    }

    private static void checkPrefixLength(int prefixLength) {
        if (prefixLength < 0 || prefixLength > FAMILY_BITS) {
            throw new IllegalArgumentException("prefix length " + prefixLength + " is outside 0-" + FAMILY_BITS);
        }
    }

    /** A builder of a parser of IPv4 networks, which judges host bits and the options it is given. */
    public static CidrNetworkParser.Builder<CidrInet4Network> parser() {
        return new CidrNetworkParser.Builder<>(AddressFamily.IPV4);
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
    public boolean contains(Inet4Address address) {
        return CidrBits.contains(prefix, prefixLength, address.getAddress());
    }

    @Override
    public boolean contains(CidrNetwork other) {
        return other instanceof CidrInet4Network network
                && network.prefixLength >= prefixLength
                && CidrBits.contains(prefix, prefixLength, network.prefix);
    }

    @Override
    public List<CidrNetwork> halves() {
        // Split first: a single address has no halves, and CidrBits says so in those words where building
        // the lower half would instead refuse a prefix length one past the family's width.
        byte[] upper = CidrBits.upperHalf(prefix, prefixLength);
        return List.of(new CidrInet4Network(prefix, prefixLength + 1), new CidrInet4Network(upper, prefixLength + 1));
    }

    @Override
    public String text() {
        return InternetAddress.ipv4Text(prefix) + "/" + prefixLength;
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
        return other instanceof CidrInet4Network network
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
