package io.ltr8.internet;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.Objects;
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
 * <p>The caller decides what a parse builds: {@code parse(text, value, refusal)} takes a {@link HostValue}, which
 * makes the value of a name from its range and of an address from its numbers, and a {@link HostRefusal}, and
 * {@link #reader} binds the two once. Text is any {@link CharSequence}, read in place as {@link HostName} reads it,
 * or octets read as UTF-8. It must not change during a call; a {@link HostName} returned may hold it, and nothing
 * else retains it after the call returns.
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
        return HostGrammar.read(text, 0, AddressGrammar.length(text), HostValues.HOST, HostRefusal.throwing());
    }

    static Optional<Host> tryParse(CharSequence text) {
        return HostGrammar.read(text, 0, AddressGrammar.length(text), HostValues.PRESENT, Answer.empty());
    }

    /** Whether {@code text} is a host; allocates nothing. */
    static boolean isValid(CharSequence text) {
        return HostGrammar.read(text, 0, AddressGrammar.length(text), HostValues.ADMITTED, Answer.REFUSED);
    }

    /**
     * What {@code value} makes of the host {@code text} names, and otherwise what {@code refusal} answers:
     * {@link #parse(CharSequence)} with the caller deciding what is built. Whatever either function returns or throws
     * is the parse's.
     *
     * @throws NullPointerException if an argument is null
     */
    static <T> T parse(CharSequence text, HostValue<T> value, HostRefusal<T> refusal) {
        return parse(text, 0, AddressGrammar.length(text), value, refusal);
    }

    /**
     * {@link #parse(CharSequence, HostValue, HostRefusal)} of the text {@code text} holds over {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    static <T> T parse(CharSequence text, int from, int to, HostValue<T> value, HostRefusal<T> refusal) {
        return HostGrammar.read(text, from, to, Objects.requireNonNull(value, "value"),
                Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * {@link #parse(CharSequence, HostValue, HostRefusal)} of the octets of {@code text} over {@code [from, to)}, read
     * as {@link HostNameParser#parse(byte[], int, int, HostNameValue, HostNameRefusal)} reads them.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    static <T> T parse(byte[] text, int from, int to, HostValue<T> value, HostRefusal<T> refusal) {
        return HostGrammar.read(text, from, to, Objects.requireNonNull(value, "value"),
                Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * {@code value} and {@code refusal} bound once, for a caller that reads many hosts with the same two functions.
     *
     * @throws NullPointerException if an argument is null
     */
    static <T> HostReader<T> reader(HostValue<T> value, HostRefusal<T> refusal) {
        return new HostReader<>(value, refusal);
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
}
