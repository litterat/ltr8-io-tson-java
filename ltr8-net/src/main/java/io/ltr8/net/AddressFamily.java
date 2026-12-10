package io.ltr8.net;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Objects;

/** What the two families differ in, so that one parser class serves both. */
enum AddressFamily {

    IPV4("IPv4", 4, Inet4Address.class, CidrInet4Network.class),
    IPV6("IPv6", 16, Inet6Address.class, CidrInet6Network.class);

    final String label;
    final int octets;
    final Class<? extends InetAddress> addressClass;
    final Class<? extends CidrNetwork> networkClass;

    AddressFamily(String label, int octets, Class<? extends InetAddress> addressClass,
            Class<? extends CidrNetwork> networkClass) {
        this.label = label;
        this.octets = octets;
        this.addressClass = addressClass;
        this.networkClass = networkClass;
    }

    int bits() {
        return octets * 8;
    }

    long scan(String text, int from, int to, byte[] out) {
        return this == IPV4 ? AddressGrammar.ipv4(text, from, to, out, 0) : AddressGrammar.ipv6(text, from, to, out);
    }

    /** The octets {@code text} names, or {@code null} where it is not an address of this family. */
    byte[] tryOctets(String text) {
        byte[] out = new byte[octets];
        return scan(Objects.requireNonNull(text, "text"), 0, text.length(), out) == AddressGrammar.ACCEPTED ? out : null;
    }

    byte[] octets(String text) {
        byte[] out = new byte[octets];
        long refusal = scan(Objects.requireNonNull(text, "text"), 0, text.length(), out);
        if (refusal != AddressGrammar.ACCEPTED) {
            throw new InternetAddressSyntaxException(this, refusal, text);
        }
        return out;
    }

    boolean matches(String text) {
        return scan(Objects.requireNonNull(text, "text"), 0, text.length(), null) == AddressGrammar.ACCEPTED;
    }

    /**
     * The JDK's value for {@code octets}, which parses nothing and looks nothing up. An IPv6 address goes through
     * {@code Inet6Address.getByAddress(null, octets, -1)}: {@code InetAddress.getByAddress(byte[])} returns an
     * {@code Inet4Address} for an IPv4-mapped address ({@code ::ffff:192.0.2.1}), so one family's value would come
     * back as the other's type, unequal to itself read any other way. A scope of -1 is no scope.
     */
    InetAddress address(byte[] octets) {
        try {
            return this == IPV4 ? InetAddress.getByAddress(octets) : Inet6Address.getByAddress(null, octets, -1);
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e); // thrown only for an array of the wrong length
        }
    }

    /** The network {@code text} names, host bits unjudged; refused by {@link CidrSyntaxException}. */
    CidrNetwork network(String text) {
        byte[] prefix = new byte[octets];
        long scanned = AddressGrammar.cidr(Objects.requireNonNull(text, "text"), this, prefix);
        if (scanned < 0) {
            throw new CidrSyntaxException(this, scanned, text);
        }
        return CidrNetwork.of(prefix, (int) scanned);
    }

    /** The network {@code text} names, or {@code null}. */
    CidrNetwork tryNetwork(String text) {
        byte[] prefix = new byte[octets];
        long scanned = AddressGrammar.cidr(Objects.requireNonNull(text, "text"), this, prefix);
        return scanned < 0 ? null : CidrNetwork.of(prefix, (int) scanned);
    }

    boolean isNetwork(String text) {
        return AddressGrammar.cidr(Objects.requireNonNull(text, "text"), this, null) >= 0;
    }
}
