package io.ltr8.internet;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.Optional;

/**
 * A host as RFC 3987's {@code ihost} names one, profiled to DNS: a {@link HostName}, an IPv4 address or an IPv6
 * address -- what a listener binds and what an allowlist names. One value, never both: a name never equals an
 * address.
 *
 * <p><b>Each member keeps its own equality.</b> A name compares by name, an address by its octets, so {@code ::1}
 * and {@code 0:0:0:0:0:0:0:1} are one value; the two address families never equal each other, so
 * {@code 127.0.0.1} and its IPv4-mapped {@code ::ffff:127.0.0.1} are two. {@link #text()} is the member's canonical
 * text: the name's U-labels, a dotted-quad, RFC 5952 text.
 *
 * <p><b>Brackets are a second spelling of an IPv6 address.</b> A URI brackets one so that it can find the port
 * after it, and operators copy {@code [::1]} out of URLs; the address is the value, so {@code [::1]} and
 * {@code ::1} are one, written back unbracketed. A zone identifier ({@code fe80::1%eth0}) is refused, as is any
 * percent-encoding.
 *
 * <p>Text is any {@link CharSequence}, read as the {@code String} it converts to: a {@code String} is not copied, and
 * any other sequence once. It must not change during a call; a {@link HostName} returned may hold that
 * {@code String}, and nothing else retains it after the call returns.
 */
public sealed interface Host permits HostName, Host.Address {

    /** The member's canonical text. */
    String text();

    /**
     * The host {@code text} names: a bracketed or bare IPv6 address, a dotted-quad, or a host name.
     *
     * @throws HostSyntaxException if it is none of them
     * @throws NullPointerException if {@code text} is null
     */
    static Host parse(CharSequence text) {
        String written = text.toString();
        Object judged = judge(written);
        if (judged instanceof HostRefusal refusal) {
            throw refusal.exception(written);
        }
        return (Host) judged;
    }

    static Optional<Host> tryParse(CharSequence text) {
        return judge(text.toString()) instanceof Host host ? Optional.of(host) : Optional.empty();
    }

    static boolean isValid(CharSequence text) {
        return judge(text.toString()) instanceof Host;
    }

    /** An IPv4 or IPv6 address as a host, compared by its family and octets. */
    record Address(InetAddress address) implements Host {

        public Address {
            if (!(address instanceof Inet4Address) && !(address instanceof Inet6Address)) {
                throw new IllegalArgumentException("not an IPv4 or IPv6 address: " + address);
            }
        }

        @Override
        public String text() {
            return address instanceof Inet4Address v4 ? InternetAddress.text(v4)
                    : InternetAddress.text((Inet6Address) address);
        }

        /** The canonical text, as {@link #text()}. */
        @Override
        public String toString() {
            return text();
        }
    }

    /** The host {@code text} names, or the {@link HostRefusal} of it. */
    private static Object judge(String text) {
        if (text.startsWith("[") || text.indexOf(':') >= 0) {
            boolean bracketed = text.startsWith("[");
            if (text.indexOf('%') >= 0) {
                return new HostRefusal(HostSyntaxException.Reason.ZONE_IDENTIFIER, text.indexOf('%'), "carries a zone "
                        + "identifier, which is local to one machine and not part of a host");
            }
            byte[] octets = bracketed && !text.endsWith("]") ? null
                    : bracketed ? AddressFamily.IPV6.tryOctets(text, 1, text.length() - 1)
                    : AddressFamily.IPV6.tryOctets(text, 0, text.length());
            if (octets == null) {
                return new HostRefusal(HostSyntaxException.Reason.NOT_IPV6, ipv6Refused(text, bracketed), "is not an "
                        + "IPv6 address, and a host holding ':' or '[' must be one");
            }
            return new Address(AddressFamily.IPV6.address(octets));
        }
        long ipv4 = AddressGrammar.ipv4(text, 0, text.length(), null, 0);
        if (ipv4 == AddressGrammar.ACCEPTED) {
            return new Address(InternetAddress.parseIpv4(text));
        }
        if (isDottedDigits(text)) {
            return new HostRefusal(HostSyntaxException.Reason.NOT_IPV4, AddressGrammar.index(ipv4), "is not an IPv4 "
                    + "address, and a host name's last label begins with a letter");
        }
        return HostName.judge(text);
    }

    /** {@link HostSyntaxException.Reason#NOT_IPV6}'s index in text refused as an IPv6 host. */
    private static int ipv6Refused(String text, boolean bracketed) {
        if (!bracketed) {
            return AddressGrammar.index(AddressGrammar.ipv6(text, 0, text.length(), null));
        }
        int close = text.indexOf(']');
        long scanned = AddressGrammar.ipv6(text, 1, close < 0 ? text.length() : close, null);
        if (scanned != AddressGrammar.ACCEPTED) {
            return AddressGrammar.index(scanned);
        }
        return close < 0 ? text.length() : close + 1;
    }

    private static boolean isDottedDigits(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!(c == '.' || (c >= '0' && c <= '9'))) {
                return false;
            }
        }
        return !text.isEmpty();
    }
}
