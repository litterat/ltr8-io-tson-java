package io.ltr8.internet;

import java.util.Objects;
import java.util.Optional;

/**
 * {@link HostValue#of}'s value function, and the ones {@link Host}'s own forms read with.
 *
 * @param <T> the value the parse returns
 */
record HostValues<T>(HostNameValue<? extends T> name, Inet4AddressValue<? extends T> ipv4,
        Inet6AddressValue<? extends T> ipv6)
        implements HostValue<T> {

    static final HostValues<Host> HOST = new HostValues<>(HostName.NEW,
            address -> new Host.Address(InternetAddress.inet4Address(address)),
            (high, low) -> new Host.Address(InternetAddress.inet6Address(high, low)));

    static final HostValues<Optional<Host>> PRESENT = new HostValues<>(
            (text, from, to, idn) -> Optional.of(HostName.build(Octets.source(text), from, to, idn)),
            address -> Optional.of(HostValues.HOST.ipv4(address)),
            (high, low) -> Optional.of(HostValues.HOST.ipv6(high, low)));

    static final HostValues<Boolean> ADMITTED = new HostValues<>((text, from, to, idn) -> Boolean.TRUE,
            address -> Boolean.TRUE, (high, low) -> Boolean.TRUE);

    HostValues {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(ipv4, "ipv4");
        Objects.requireNonNull(ipv6, "ipv6");
    }

    @Override
    public T name(CharSequence text, int from, int to, boolean idn) {
        return name.of(text, from, to, idn);
    }

    @Override
    public T ipv4(int address) {
        return ipv4.of(address);
    }

    @Override
    public T ipv6(long high, long low) {
        return ipv6.of(high, low);
    }
}
