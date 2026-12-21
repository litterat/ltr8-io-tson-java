package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.internet.Host;
import io.ltr8.internet.HostName;
import io.ltr8.internet.HostValue;
import io.ltr8.internet.InternetAddress;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.base.diagnostics.HostDiagnostics;
import io.ltr8.tson.schema.net.HostType;
import io.ltr8.unicode.units.Quote;

import java.util.Optional;

/**
 * Parses against net.tn's {@code net.host_type} (net.tn's {@code host}): a host name, an IPv4 address or an IPv6
 * address, read to a {@link Host}, whose rules are {@code io.ltr8.internet}'s. A pure format check, with nothing to
 * configure. A {@code String} target receives the canonical text -- the member's -- and a {@link Host} target
 * the value.
 */
public record HostParser(HostType constraints) implements AtomTypeParser<Host> {

    /** net.tn's annotation name -- {@code !host}. */
    public static final String TYPENAME = "host";

    /** {@code host => !net.host_type {}}. */
    public static final HostParser UNCONSTRAINED = new HostParser(HostType.UNCONSTRAINED);

    /** Each refusal as this vocabulary's diagnostic, the one exception a refused text builds. */
    private static final io.ltr8.internet.HostParser<Host> PARSER = Host.parser().reading(HostValue.of(
            HostName.value(), address -> new Host.Address(InternetAddress.inet4Address(address)),
            (high, low) -> new Host.Address(InternetAddress.inet6Address(high, low))),
            (text, from, to, reason, index) -> {
                throw new AtomParseException(Quote.of(text, from, to) + " is not a host: it "
                        + HostDiagnostics.detail(text, from, to, reason, index),
                        "a host name, an IPv4 address or an IPv6 address");
            }).build();

    @Override
    public Host read(String text) {
        return PARSER.parse(text);
    }

    @Override
    public String write(Host value) {
        return value.text();
    }

    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(Host.class, target);
    }
}
