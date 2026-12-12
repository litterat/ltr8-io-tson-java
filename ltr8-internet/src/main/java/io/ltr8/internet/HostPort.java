package io.ltr8.internet;

import java.net.Inet6Address;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * A host and an optional port, RFC 3986 §3.2.2 and §3.2.3's {@code host [":" port]}: an authority with no userinfo,
 * as a listener or an allowlist names a transport endpoint -- {@code example.com:8080}, {@code [::1]:443},
 * {@code 192.0.2.1}.
 *
 * <p><b>The host is {@link Host}'s</b>, a DNS name or an address, never RFC 3986's wider {@code reg-name} or an
 * IPvFuture literal, and the two are equal as {@code Host} equates them: {@code bücher.example:80} and
 * {@code xn--bcher-kva.example:80} are one value. An IPv6 address is written in brackets, which let the port be
 * found after it; a bare one ({@code ::1}, {@code 2001:db8::1:443}) is refused, naming the brackets as the fix.
 *
 * <p><b>The port</b> is ASCII digits read as a number, leading zeros included, from 0 to 65535 (RFC 6335 §6). An
 * empty port is no port (RFC 3986 §6.2.3), so {@code example.com:} and {@code example.com} are one value.
 * {@link #text()} is the canonical text: the host's, an IPv6 address bracketed, and {@code :port} where present.
 *
 * <p>Text is any {@link CharSequence}, read in place as {@link Host} reads it, taken whole or as a range
 * {@code [from, to)}; a {@link HostPortParser} reads octets too. It must not change during a call, and nothing
 * retains it after the call returns.
 *
 * @param host the host
 * @param port the port, from 0 to 65535, or empty
 */
public record HostPort(Host host, OptionalInt port) {

    /** The value function of {@link #parse}: a parse given it builds the value itself, and judges the host once. */
    static final HostPortValue<HostPort> NEW = new HostPortValue<>() {
        @Override
        public HostPort name(CharSequence text, int from, int to, boolean idn, int port) {
            Octets.checkRange(text, from, to);
            Object source = Octets.source(text);
            if (HostName.judgeAny(source, from, to, null) != (idn ? HostName.IDN : HostName.LDH)) {
                throw new IllegalArgumentException(Quoting.quote(Octets.string(source, from, to)) + " is not a host "
                        + "name " + (idn ? "with" : "without") + " an internationalized label");
            }
            return build(HostName.build(source, from, to, idn), port);
        }

        @Override
        public HostPort ipv4(int address, int port) {
            return build(HostValues.HOST.ipv4(address), port);
        }

        @Override
        public HostPort ipv6(long high, long low, int port) {
            return build(HostValues.HOST.ipv6(high, low), port);
        }
    };

    /**
     * @throws IllegalArgumentException if the port is outside 0 to 65535
     * @throws NullPointerException if an argument is null
     */
    public HostPort {
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(port, "port");
        if (port.isPresent() && (port.getAsInt() < 0 || port.getAsInt() > HostPortParser.MAX)) {
            throw new IllegalArgumentException("port " + port.getAsInt() + " is outside 0-65535");
        }
    }

    /**
     * {@code host} with {@code port}.
     *
     * @throws IllegalArgumentException if the port is outside 0 to 65535
     * @throws NullPointerException if {@code host} is null
     */
    public static HostPort of(Host host, int port) {
        return new HostPort(host, OptionalInt.of(port));
    }

    /**
     * {@code host} with no port.
     *
     * @throws NullPointerException if {@code host} is null
     */
    public static HostPort of(Host host) {
        return new HostPort(host, OptionalInt.empty());
    }

    /**
     * The host and port {@code text} names, as {@link HostPortParser#ANY} reads it.
     *
     * @throws HostPortSyntaxException if it is not one
     * @throws NullPointerException if {@code text} is null
     */
    public static HostPort parse(CharSequence text) {
        return HostPortParser.ANY.parse(text);
    }

    /**
     * The host and port {@code text} names over {@code [from, to)}, as {@link HostPortParser#ANY} reads it.
     *
     * @throws HostPortSyntaxException if it is not one
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static HostPort parse(CharSequence text, int from, int to) {
        return HostPortParser.ANY.parse(text, from, to);
    }

    public static Optional<HostPort> tryParse(CharSequence text) {
        return HostPortParser.ANY.tryParse(text);
    }

    public static Optional<HostPort> tryParse(CharSequence text, int from, int to) {
        return HostPortParser.ANY.tryParse(text, from, to);
    }

    /** Whether {@code text} is a host and port; allocates nothing for a host name of letters, digits and hyphens. */
    public static boolean isValid(CharSequence text) {
        return HostPortParser.ANY.isValid(text);
    }

    public static boolean isValid(CharSequence text, int from, int to) {
        return HostPortParser.ANY.isValid(text, from, to);
    }

    /** A builder of a parser that may refuse an internationalized host name, a missing port, or a port's value. */
    public static HostPortParser.Builder parser() {
        return new HostPortParser.Builder();
    }

    /**
     * The value function {@link #parse} makes its value with: a parse given it builds the value it has judged. Called
     * directly, its {@code name} judges the text over {@code [from, to)} as {@link HostName#value()} does, and each
     * method throws an {@link IllegalArgumentException} where the port is outside -1 to 65535.
     */
    public static HostPortValue<HostPort> value() {
        return NEW;
    }

    static HostPort build(Host host, int port) {
        return new HostPort(host, port == -1 ? OptionalInt.empty() : OptionalInt.of(port));
    }

    /** The canonical text: the host's, an IPv6 address in brackets, then {@code :port} where there is one. */
    public String text() {
        String written = host instanceof Host.Address address && address.address() instanceof Inet6Address
                ? "[" + host.text() + "]" : host.text();
        return port.isPresent() ? written + ":" + port.getAsInt() : written;
    }

    /** The canonical text, as {@link #text()}. */
    @Override
    public String toString() {
        return text();
    }
}
