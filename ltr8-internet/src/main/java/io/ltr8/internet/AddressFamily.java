package io.ltr8.internet;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;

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

    long scan(CharSequence text, int from, int to, byte[] out) {
        return this == IPV4 ? AddressGrammar.ipv4(text, from, to, out, 0) : AddressGrammar.ipv6(text, from, to, out);
    }

    /** The octets {@code text} names over {@code [from, to)}, or {@code null} where it is not an address of this family. */
    byte[] tryOctets(CharSequence text, int from, int to) {
        AddressGrammar.checkRange(text, from, to);
        byte[] out = new byte[octets];
        return scan(text, from, to, out) == AddressGrammar.ACCEPTED ? out : null;
    }

    byte[] octets(CharSequence text, int from, int to) {
        AddressGrammar.checkRange(text, from, to);
        byte[] out = new byte[octets];
        long refusal = scan(text, from, to, out);
        if (refusal != AddressGrammar.ACCEPTED) {
            throw new InternetAddressSyntaxException(this, refusal, text, from, to);
        }
        return out;
    }

    boolean matches(CharSequence text, int from, int to) {
        AddressGrammar.checkRange(text, from, to);
        return scan(text, from, to, null) == AddressGrammar.ACCEPTED;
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

    /**
     * The network {@code text} names over {@code [from, to)}, host bits unjudged; refused by
     * {@link CidrSyntaxException}.
     */
    CidrNetwork network(CharSequence text, int from, int to) {
        AddressGrammar.checkRange(text, from, to);
        byte[] prefix = new byte[octets];
        long scanned = AddressGrammar.cidr(text, from, to, this, prefix);
        if (scanned < 0) {
            throw new CidrSyntaxException(this, scanned, text, from, to);
        }
        return CidrNetwork.of(prefix, (int) scanned);
    }

    /** The network {@code text} names over {@code [from, to)}, or {@code null}. */
    CidrNetwork tryNetwork(CharSequence text, int from, int to) {
        AddressGrammar.checkRange(text, from, to);
        byte[] prefix = new byte[octets];
        long scanned = AddressGrammar.cidr(text, from, to, this, prefix);
        return scanned < 0 ? null : CidrNetwork.of(prefix, (int) scanned);
    }

    boolean isNetwork(CharSequence text, int from, int to) {
        AddressGrammar.checkRange(text, from, to);
        return AddressGrammar.cidr(text, from, to, this, null) >= 0;
    }
}
