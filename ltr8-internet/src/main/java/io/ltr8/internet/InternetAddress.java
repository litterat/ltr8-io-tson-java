package io.ltr8.internet;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.util.Arrays;
import java.util.Optional;

/**
 * IPv4 and IPv6 addresses read from text and written back: RFC 3986's {@code IPv4address} (four {@code dec-octet}s,
 * no leading zeros, no short or integer forms) and RFC 4291 §2.2's IPv6 text forms, written in RFC 5952's spelling.
 * The value is the JDK's {@link Inet4Address} or {@link Inet6Address}; {@link #ipv4Parser()} and
 * {@link #ipv6Parser()} add the networks an address must lie within or outside.
 *
 * <p><b>Not {@code java.net.InetAddress}'s parsing.</b> Its literal parsing is far more lenient than the RFC
 * grammars: it accepts {@code 0177.0.0.1}, the BSD short form {@code 1.2.3} and a bare 32-bit integer, the leniency
 * behind well-known SSRF filter bypasses. The text is read here, and the JDK's value is built from the octets.
 *
 * <p><b>Text is any {@link CharSequence}, read in place.</b> A parse reads it by index and copies none of it, a
 * {@code String} included, unless it refuses it; each form also takes a range {@code [from, to)} of a larger buffer.
 * The sequence must not change during a call, and nothing retains it after the call returns.
 */
public final class InternetAddress {

    private InternetAddress() {
    }

    /**
     * The IPv4 address {@code text} names.
     *
     * @throws InternetAddressSyntaxException if it is not RFC 3986's {@code IPv4address}
     * @throws NullPointerException if {@code text} is null
     */
    public static Inet4Address parseIpv4(CharSequence text) {
        return parseIpv4(text, 0, AddressGrammar.length(text));
    }

    /**
     * The IPv4 address {@code text} names over {@code [from, to)}.
     *
     * @throws InternetAddressSyntaxException if it is not RFC 3986's {@code IPv4address}
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static Inet4Address parseIpv4(CharSequence text, int from, int to) {
        return (Inet4Address) AddressFamily.IPV4.address(AddressFamily.IPV4.octets(text, from, to));
    }

    public static Optional<Inet4Address> tryParseIpv4(CharSequence text) {
        return tryParseIpv4(text, 0, AddressGrammar.length(text));
    }

    public static Optional<Inet4Address> tryParseIpv4(CharSequence text, int from, int to) {
        byte[] octets = AddressFamily.IPV4.tryOctets(text, from, to);
        return octets == null ? Optional.empty() : Optional.of((Inet4Address) AddressFamily.IPV4.address(octets));
    }

    public static boolean isIpv4(CharSequence text) {
        return isIpv4(text, 0, AddressGrammar.length(text));
    }

    public static boolean isIpv4(CharSequence text, int from, int to) {
        return AddressFamily.IPV4.matches(text, from, to);
    }

    /**
     * The IPv6 address {@code text} names, always an {@link Inet6Address}, an IPv4-mapped one included.
     *
     * @throws InternetAddressSyntaxException if it is not one of RFC 4291 §2.2's text forms
     * @throws NullPointerException if {@code text} is null
     */
    public static Inet6Address parseIpv6(CharSequence text) {
        return parseIpv6(text, 0, AddressGrammar.length(text));
    }

    /**
     * The IPv6 address {@code text} names over {@code [from, to)}, always an {@link Inet6Address}.
     *
     * @throws InternetAddressSyntaxException if it is not one of RFC 4291 §2.2's text forms
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static Inet6Address parseIpv6(CharSequence text, int from, int to) {
        return (Inet6Address) AddressFamily.IPV6.address(AddressFamily.IPV6.octets(text, from, to));
    }

    public static Optional<Inet6Address> tryParseIpv6(CharSequence text) {
        return tryParseIpv6(text, 0, AddressGrammar.length(text));
    }

    public static Optional<Inet6Address> tryParseIpv6(CharSequence text, int from, int to) {
        byte[] octets = AddressFamily.IPV6.tryOctets(text, from, to);
        return octets == null ? Optional.empty() : Optional.of((Inet6Address) AddressFamily.IPV6.address(octets));
    }

    public static boolean isIpv6(CharSequence text) {
        return isIpv6(text, 0, AddressGrammar.length(text));
    }

    public static boolean isIpv6(CharSequence text, int from, int to) {
        return AddressFamily.IPV6.matches(text, from, to);
    }

    /** {@code address} as dotted-quad text. */
    public static String text(Inet4Address address) {
        return ipv4Text(address.getAddress());
    }

    /** {@code address} in RFC 5952's text, its scope, if it has one, not written. */
    public static String text(Inet6Address address) {
        return ipv6Text(address.getAddress());
    }

    /** A builder of a parser of IPv4 addresses that lie within or outside networks. */
    public static InternetAddressParser.Builder<Inet4Address, CidrInet4Network> ipv4Parser() {
        return new InternetAddressParser.Builder<>(AddressFamily.IPV4);
    }

    /** A builder of a parser of IPv6 addresses that lie within or outside networks. */
    public static InternetAddressParser.Builder<Inet6Address, CidrInet6Network> ipv6Parser() {
        return new InternetAddressParser.Builder<>(AddressFamily.IPV6);
    }

    /** {@code octets} as dotted-quad text. */
    static String ipv4Text(byte[] octets) {
        StringBuilder text = new StringBuilder(15);
        for (int i = 0; i < octets.length; i++) {
            if (i > 0) {
                text.append('.');
            }
            text.append(octets[i] & 0xFF);
        }
        return text.toString();
    }

    /**
     * {@code octets} in RFC 5952's canonical form: lowercase hex, no leading zeros in a group, and the
     * longest run of two or more zero groups replaced by {@code ::} -- the leftmost such run where two tie.
     *
     * <p>Canonical rather than the uncompressed eight-group spelling, because this is what a network writes
     * back through: {@code 2001:db8::/32} returning as {@code 2001:db8:0:0:0:0:0:0/32} would be legal and
     * useless. A non-canonical input is still normalised -- {@code 2001:0db8:0000:...} comes back compressed
     * -- which is what it means for the value to be the octets rather than the text.
     */
    static String ipv6Text(byte[] octets) {
        int[] groups = new int[8];
        for (int i = 0; i < 8; i++) {
            groups[i] = ((octets[i * 2] & 0xFF) << 8) | (octets[i * 2 + 1] & 0xFF);
        }
        // RFC 5952 §5: an IPv4-mapped address keeps its dotted tail, which is the spelling it was written
        // in and the one a reader of it expects back.
        if (groups[0] == 0 && groups[1] == 0 && groups[2] == 0 && groups[3] == 0 && groups[4] == 0
                && groups[5] == 0xFFFF) {
            return "::ffff:" + ipv4Text(Arrays.copyOfRange(octets, 12, 16));
        }
        int bestStart = -1;
        int bestLength = 1; // a run of one is never compressed, per RFC 5952 §4.2.2
        for (int i = 0; i < 8; i++) {
            if (groups[i] != 0) {
                continue;
            }
            int end = i;
            while (end < 8 && groups[end] == 0) {
                end++;
            }
            if (end - i > bestLength) {
                bestStart = i;
                bestLength = end - i;
            }
            i = end;
        }
        StringBuilder text = new StringBuilder(39);
        for (int i = 0; i < 8; i++) {
            if (bestStart >= 0 && i == bestStart) {
                // Always both colons: the run may end the address, and there is then no group after it to
                // supply the second one -- which is how `2001:db8::` came out as `2001:db8:`.
                text.append("::");
                i += bestLength - 1;
                continue;
            }
            if (text.length() > 0 && text.charAt(text.length() - 1) != ':') {
                text.append(':');
            }
            text.append(Integer.toHexString(groups[i]));
        }
        return text.toString();
    }
}
