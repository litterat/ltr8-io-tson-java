package io.ltr8.internet;

import io.ltr8.vectors.HubSuite;
import io.ltr8.vectors.HubSuite.Case;
import io.ltr8.vectors.HubSuite.Format;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SequencedMap;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The hub's conformance suite ({@code ltr8-internet/conformance/cases/}), every case judged through each entry point
 * the module gives its format: the static reads and the configured parser's, whole and, where the format has one,
 * over a range of a larger text. A constraint is the option's name upper-cased, as the module's constants name it.
 */
class HubVectorsTest {

    private static final List<String> ADDRESS =
            List.of("UNEXPECTED_CHARACTER", "UNEXPECTED_END", "LEADING_ZERO", "OCTET_ABOVE_255", "OCTET_COUNT");
    private static final List<String> HOST_NAME = List.of("EMPTY", "PERCENT_ENCODED", "TRAILING_DOT", "EMPTY_LABEL",
            "NOT_AN_A_LABEL", "LABEL_CHARACTER", "LABEL_HYPHEN", "RESERVED_HYPHENS", "NOT_NFC", "LEADING_COMBINING_MARK",
            "CHARACTER_NOT_PERMITTED", "LABEL_TOO_LONG", "LAST_LABEL_DIGIT", "BIDI_RULE", "NAME_TOO_LONG");
    private static final List<String> REFERENCE = List.of("NON_ASCII", "CHARACTER", "PERCENT_ENCODING",
            "PRIVATE_USE", "NOT_UCSCHAR", "UNCLOSED_IP_LITERAL", "AFTER_IP_LITERAL", "IPV6_ADDRESS", "IP_FUTURE",
            "PORT", "COLON_IN_FIRST_SEGMENT");
    private static final List<String> MAILBOX = List.of("MISSING_AT", "SECOND_AT", "EMPTY_LOCAL_PART",
            "EMPTY_DOMAIN", "EMPTY_ATOM", "CHARACTER", "LOCAL_PART_TOO_LONG", "DOMAIN", "DOMAIN_TOO_LONG");
    private static final Set<String> UNINDEXED =
            Set.of("NAME_TOO_LONG", "LOCAL_PART_TOO_LONG", "DOMAIN_TOO_LONG", "HOST_TOO_LONG");
    private static final Set<String> NETWORK_OPTIONS = Set.of("min_prefix", "max_prefix", "within", "excluding");
    /** The network parser's constraints: its options, and the rule of zero host bits it holds every network to. */
    private static final Set<String> NETWORK_CONSTRAINTS =
            Set.of("zero_host_bits", "min_prefix", "max_prefix", "within", "excluding");
    private static final Set<String> REFERENCE_OPTIONS = Set.of("schemes", "allow_relative", "allow_fragment");
    private static final List<String> PUNYCODE = List.of("NOT_BASIC", "DIGIT", "TRUNCATED", "OVERFLOW", "CODE_POINT");
    private static final List<String> TEMPLATE = List.of("LITERAL", "NOT_UCSCHAR", "PERCENT_ENCODING",
            "UNCLOSED_EXPRESSION", "RESERVED_OPERATOR", "VARIABLE_NAME", "MODIFIER");
    private static final List<String> HOST_PORT = List.of("UNCLOSED_IP_LITERAL", "AFTER_IP_LITERAL",
            "UNBRACKETED_IPV6", "HOST", "HOST_TOO_LONG", "PORT", "PORT_RANGE");
    private static final Set<String> HOST_PORT_OPTIONS = Set.of("allow_idn", "allow_no_port", "min_port", "max_port");
    private static final Map<String, Format> FORMATS = formats();

    // Text about a range, so that a refusal's index is seen to count from the start of the caller's text.
    private static final String BEFORE = "1.2/";
    private static final String AFTER = "@:]";

    private static Map<String, Format> formats() {
        List<String> ipv6 = new ArrayList<>(ADDRESS);
        ipv6.addAll(List.of("GROUP_TOO_LONG", "GROUP_COUNT", "SECOND_COMPRESSION"));
        List<String> host = new ArrayList<>(HOST_NAME);
        host.addAll(List.of("ZONE_IDENTIFIER", "NOT_IPV6", "NOT_IPV4"));
        List<String> cidr = List.of("SLASH", "PREFIX_LENGTH", "PREFIX_ABOVE_WIDTH", "ADDRESS");
        Set<String> listed = Set.of("within", "excluding");
        Map<String, Format> formats = new HashMap<>();
        formats.put("ipv4", format(listed, ADDRESS, listed));
        formats.put("ipv6", format(listed, ipv6, listed));
        formats.put("cidr4", format(Set.of(), cidr, Set.of()));
        formats.put("cidr6", format(Set.of(), cidr, Set.of()));
        formats.put("cidr4-network", format(NETWORK_OPTIONS, cidr, NETWORK_CONSTRAINTS));
        formats.put("cidr6-network", format(NETWORK_OPTIONS, cidr, NETWORK_CONSTRAINTS));
        formats.put("eui48", format(Set.of(), List.of("DIGIT", "SEPARATOR", "LENGTH"), Set.of()));
        formats.put("eui64", format(Set.of(), List.of("DIGIT", "SEPARATOR", "LENGTH"), Set.of()));
        formats.put("host-name", format(Set.of("allow_idn"), HOST_NAME, Set.of("allow_idn")));
        formats.put("host", format(Set.of(), host, Set.of()));
        formats.put("mailbox", format(Set.of("allow_dot_atom_domain", "allow_internationalized"), MAILBOX, Set.of()));
        formats.put("uri-reference", format(REFERENCE_OPTIONS, REFERENCE, REFERENCE_OPTIONS));
        formats.put("iri-reference", format(REFERENCE_OPTIONS, REFERENCE, REFERENCE_OPTIONS));
        formats.put("punycode", format(Set.of(), PUNYCODE, Set.of()));
        formats.put("uri-template", format(Set.of("max_level"), TEMPLATE, Set.of("max_level")));
        formats.put("uri-template-expansion", new Format(Set.of(),
                Map.of("PREFIX_OF_COMPOSITE", false, "NOT_UNICODE", false), Set.of()));
        formats.put("host-port", format(HOST_PORT_OPTIONS, HOST_PORT, HOST_PORT_OPTIONS));
        return formats;
    }

    private static Format format(Set<String> options, List<String> reasons, Set<String> constraints) {
        Map<String, Boolean> indexed = new HashMap<>();
        for (String reason : reasons) {
            indexed.put(reason, !UNINDEXED.contains(reason));
        }
        return new Format(options, indexed, constraints);
    }

    @TestFactory
    List<DynamicTest> everyCaseOfTheHubsSuiteHolds() {
        return HubSuite.tests("ltr8-internet", FORMATS, HubVectorsTest::otherFamily, Set.of(), HubVectorsTest::judge);
    }

    /** The hub's capability {@code other_family_network}: an option's network of the other family than the format's. */
    private static List<String> otherFamily(Case c) {
        boolean six = c.format().startsWith("ipv6") || c.format().startsWith("cidr6");
        for (String option : List.of("within", "excluding")) {
            if (c.option(option) instanceof List<?> networks
                    && networks.stream().anyMatch(n -> ((String) n).indexOf(':') >= 0 != six)) {
                return List.of("other_family_network");
            }
        }
        return List.of();
    }

    /** The constraint a case names, as the module's constants spell it. */
    private static String constant(String constraint) {
        return constraint == null ? null : constraint.toUpperCase(Locale.ROOT);
    }

    /** The entry points of one case's format, and how its value is seen, written and judged by the options. */
    private record Reader(List<Raising> raising, List<Quiet> quiet, List<Test> tests, Function<Object, Object> value,
            Function<Object, String> writer, Function<Object, Optional<? extends Enum<?>>> violation) {
    }

    private record Raising(String name, Supplier<Object> call, int offset) {
    }

    private record Quiet(String name, Supplier<Optional<?>> call) {
    }

    private record Test(String name, Supplier<Boolean> call) {
    }

    private static List<String> judge(Case c) {
        if (c.format().equals("punycode")) {
            return punycode(c);
        }
        if (c.format().equals("uri-template-expansion")) {
            return expansion(c);
        }
        List<String> differences = new ArrayList<>();
        if (c.value() != null) {
            String text = write(c.format(), c.value());
            if (!text.equals(c.written())) {
                differences.add(HubSuite.differs("text", c.written(), text));
            }
            return differences;
        }
        // A case refusing its options has no text, and its reader is built only to be refused.
        String text = c.input() == null ? "" : c.input();
        String buffer = BEFORE + text + AFTER;
        int from = BEFORE.length();
        int to = from + text.length();
        Reader reader;
        try {
            reader = reader(c, text, buffer, from, to);
        } catch (IllegalArgumentException e) {
            return c.refused() != null && c.refused().options() ? List.of()
                    : List.of("building the parser was refused: " + e.getMessage());
        } catch (UnsupportedOperationException e) {
            return List.of(e.getMessage());
        }
        if (c.refused() != null && c.refused().options()) {
            return List.of("the parser was built, and the case refuses its options");
        }
        Object read = null;
        for (Raising raising : reader.raising()) {
            Object value = raise(raising, c, text, reader, differences);
            read = read == null ? value : read;
        }
        boolean accepts = c.accepted() != null;
        for (Quiet quiet : reader.quiet()) {
            Optional<?> answered = quiet.call().get();
            if (answered.isPresent() != accepts) {
                differences.add(quiet.name() + (accepts ? " refused" : " accepted") + ", expected " + answer(c));
            } else if (accepts && !Objects.equals(reader.value().apply(answered.get()), c.accepted())) {
                differences.add(HubSuite.differs(quiet.name() + " read", c.accepted(),
                        reader.value().apply(answered.get())));
            }
        }
        for (Test test : reader.tests()) {
            if (test.call().get() != accepts) {
                differences.add(test.name() + " answered " + !accepts);
            }
        }
        if (read != null && reader.violation() != null) {
            Optional<String> broken = reader.violation().apply(read).map(Enum::name);
            String expected = c.refused() == null ? null : constant(c.refused().constraint());
            if (!Objects.equals(broken.orElse(null), expected)) {
                differences.add(HubSuite.differs("violation", expected, broken));
            }
        }
        if (read != null && accepts && reader.writer() != null) {
            String written = reader.writer().apply(read);
            if (!written.equals(c.written())) {
                differences.add(HubSuite.differs("text", c.written(), written));
            }
        }
        return differences;
    }

    /** The value one raising entry point reads, or null where it refused, each answer held to the case. */
    private static Object raise(Raising raising, Case c, String text, Reader reader, List<String> differences) {
        String name = raising.name();
        Object value;
        try {
            value = raising.call().get();
        } catch (IllegalArgumentException e) {
            String constraint = constraint(e);
            if (constraint != null) {
                if (c.refused() == null || !constraint.equals(constant(c.refused().constraint()))) {
                    differences.add(name + " refused the constraint " + constraint + ", expected " + answer(c));
                }
                // The value a constraint refused is still read, for violation() to judge.
                return constrained(e);
            }
            Syntax syntax = syntax(e);
            if (syntax == null) {
                differences.add(name + " raised " + e + ", expected " + answer(c));
                return null;
            }
            Integer index = syntax.index() < 0 ? null : Case.codePoints(text, syntax.index() - raising.offset());
            if (c.refused() == null || !syntax.reason().equals(c.refused().reason())
                    || !Objects.equals(index, c.refused().index())) {
                differences.add(name + " refused " + syntax.reason() + (index == null ? "" : " at " + index)
                        + ", expected " + answer(c));
            }
            return null;
        } catch (RuntimeException e) {
            differences.add(name + " raised " + e + ", expected " + answer(c));
            return null;
        }
        if (c.accepted() == null) {
            differences.add(name + " accepted " + reader.value().apply(value) + ", expected " + answer(c));
        } else if (!Objects.equals(reader.value().apply(value), c.accepted())) {
            differences.add(HubSuite.differs(name + " read", c.accepted(), reader.value().apply(value)));
        }
        return value;
    }

    private record Syntax(String reason, int index) {
    }

    private static Syntax syntax(RuntimeException e) {
        return switch (e) {
            case InternetAddressSyntaxException x -> new Syntax(x.reason().name(), x.index());
            case CidrSyntaxException x -> new Syntax(x.reason().name(), x.index());
            case MacAddressSyntaxException x -> new Syntax(x.reason().name(), x.index());
            case HostSyntaxException x -> new Syntax(x.reason().name(), x.index());
            case MailboxSyntaxException x -> new Syntax(x.reason().name(), x.index());
            case IriSyntaxException x -> new Syntax(x.reason().name(), x.index());
            case UriTemplateSyntaxException x -> new Syntax(x.reason().name(), x.index());
            case HostPortSyntaxException x -> new Syntax(x.reason().name(), x.index());
            default -> null;
        };
    }

    private static String constraint(RuntimeException e) {
        Enum<?> broken = switch (e) {
            case InternetAddressConstraintException x -> x.constraint();
            case CidrConstraintException x -> x.constraint();
            case HostNameConstraintException x -> x.constraint();
            case IriConstraintException x -> x.constraint();
            case UriTemplateConstraintException x -> x.constraint();
            case HostPortConstraintException x -> x.constraint();
            default -> null;
        };
        return broken == null ? null : broken.name();
    }

    private static Object constrained(RuntimeException e) {
        return switch (e) {
            case InternetAddressConstraintException x -> x.address();
            case CidrConstraintException x -> x.network();
            case HostNameConstraintException x -> x.hostName();
            case IriConstraintException x -> x.iri();
            case UriTemplateConstraintException x -> x.template();
            case HostPortConstraintException x -> x.hostPort();
            default -> throw new IllegalStateException(e);
        };
    }

    private static String answer(Case c) {
        return c.accepted() != null ? "the value " + c.accepted() : HubSuite.expected(c.refused());
    }

    private static Reader reader(Case c, String text, String buffer, int from, int to) {
        return switch (c.format()) {
            case "ipv4", "ipv6" -> address(c, text, buffer, from, to);
            case "cidr4", "cidr6", "cidr4-network", "cidr6-network" -> network(c, text, buffer, from, to);
            case "eui48", "eui64" -> eui(c, text, buffer, from, to);
            case "host-name" -> hostName(c, text);
            case "host" -> new Reader(List.of(new Raising("Host.parse", () -> Host.parse(text), 0)),
                    List.of(new Quiet("Host.tryParse", () -> Host.tryParse(text))),
                    List.of(new Test("Host.isValid", () -> Host.isValid(text))),
                    HubVectorsTest::hostValue, v -> ((Host) v).text(), null);
            case "mailbox" -> mailbox(c, text, buffer, from, to);
            case "uri-template" -> template(c, text, buffer, from, to);
            case "host-port" -> hostPort(c, text, buffer, from, to);
            default -> reference(c, text);
        };
    }

    @SuppressWarnings({"unchecked", "rawtypes"}) // a network of the other family is passed, for build() to refuse
    private static Reader address(Case c, String text, String buffer, int from, int to) {
        boolean four = c.format().equals("ipv4");
        InternetAddressParser.Builder builder = four ? InternetAddress.ipv4Parser() : InternetAddress.ipv6Parser();
        if (c.option("within") != null) {
            builder.within(networks(c.option("within")));
        }
        if (c.option("excluding") != null) {
            builder.excluding(networks(c.option("excluding")));
        }
        InternetAddressParser<InetAddress, ?> parser = builder.build();
        List<Raising> raising = new ArrayList<>(List.of(new Raising("parser.parse", () -> parser.parse(text), 0),
                new Raising("parser.parse(from, to)", () -> parser.parse(buffer, from, to), from)));
        List<Quiet> quiet = new ArrayList<>(List.of(new Quiet("parser.tryParse", () -> parser.tryParse(text)),
                new Quiet("parser.tryParse(from, to)", () -> parser.tryParse(buffer, from, to))));
        List<Test> tests = new ArrayList<>(List.of(new Test("parser.isValid", () -> parser.isValid(text)),
                new Test("parser.isValid(from, to)", () -> parser.isValid(buffer, from, to))));
        if (c.options() == null) {
            InternetAddressParser<?, ?> plain = four ? InternetAddressParser.IPV4 : InternetAddressParser.IPV6;
            raising.add(new Raising("IPV" + (four ? 4 : 6) + ".parse", () -> plain.parse(text), 0));
            if (four) {
                raising.add(new Raising("parseIpv4", () -> InternetAddress.parseIpv4(text), 0));
                raising.add(new Raising("parseIpv4(from, to)", () -> InternetAddress.parseIpv4(buffer, from, to), from));
                quiet.add(new Quiet("tryParseIpv4", () -> InternetAddress.tryParseIpv4(text)));
                quiet.add(new Quiet("tryParseIpv4(from, to)", () -> InternetAddress.tryParseIpv4(buffer, from, to)));
                tests.add(new Test("isIpv4", () -> InternetAddress.isIpv4(text)));
                tests.add(new Test("isIpv4(from, to)", () -> InternetAddress.isIpv4(buffer, from, to)));
            } else {
                raising.add(new Raising("parseIpv6", () -> InternetAddress.parseIpv6(text), 0));
                raising.add(new Raising("parseIpv6(from, to)", () -> InternetAddress.parseIpv6(buffer, from, to), from));
                quiet.add(new Quiet("tryParseIpv6", () -> InternetAddress.tryParseIpv6(text)));
                quiet.add(new Quiet("tryParseIpv6(from, to)", () -> InternetAddress.tryParseIpv6(buffer, from, to)));
                tests.add(new Test("isIpv6", () -> InternetAddress.isIpv6(text)));
                tests.add(new Test("isIpv6(from, to)", () -> InternetAddress.isIpv6(buffer, from, to)));
            }
        }
        return new Reader(raising, quiet, tests, v -> hex(((InetAddress) v).getAddress()), HubVectorsTest::addressText,
                v -> parser.violation((InetAddress) v));
    }

    @SuppressWarnings({"unchecked", "rawtypes"}) // as address(): a network of the other family is build()'s to refuse
    private static Reader network(Case c, String text, String buffer, int from, int to) {
        boolean four = c.format().startsWith("cidr4");
        Function<Object, Object> value = v -> {
            CidrNetwork n = (CidrNetwork) v;
            return Map.of("address", hex(n.prefix()), "prefix_length", BigInteger.valueOf(n.prefixLength()));
        };
        Function<Object, String> writer = v -> ((CidrNetwork) v).text();
        if (!c.format().endsWith("-network")) {
            if (four) {
                return new Reader(List.of(new Raising("CidrInet4Network.parse", () -> CidrInet4Network.parse(text), 0),
                        new Raising("CidrInet4Network.parse(from, to)", () -> CidrInet4Network.parse(buffer, from, to),
                                from)),
                        List.of(new Quiet("tryParse", () -> CidrInet4Network.tryParse(text)),
                                new Quiet("tryParse(from, to)", () -> CidrInet4Network.tryParse(buffer, from, to))),
                        List.of(new Test("isWellFormed", () -> CidrInet4Network.isWellFormed(text)),
                                new Test("isWellFormed(from, to)",
                                        () -> CidrInet4Network.isWellFormed(buffer, from, to))),
                        value, writer, null);
            }
            return new Reader(List.of(new Raising("CidrInet6Network.parse", () -> CidrInet6Network.parse(text), 0),
                    new Raising("CidrInet6Network.parse(from, to)", () -> CidrInet6Network.parse(buffer, from, to),
                            from)),
                    List.of(new Quiet("tryParse", () -> CidrInet6Network.tryParse(text)),
                            new Quiet("tryParse(from, to)", () -> CidrInet6Network.tryParse(buffer, from, to))),
                    List.of(new Test("isWellFormed", () -> CidrInet6Network.isWellFormed(text)),
                            new Test("isWellFormed(from, to)", () -> CidrInet6Network.isWellFormed(buffer, from, to))),
                    value, writer, null);
        }
        CidrNetworkParser.Builder builder = four ? CidrInet4Network.parser() : CidrInet6Network.parser();
        if (c.option("min_prefix") != null) {
            builder.minPrefix(bound(c.option("min_prefix")));
        }
        if (c.option("max_prefix") != null) {
            builder.maxPrefix(bound(c.option("max_prefix")));
        }
        if (c.option("within") != null) {
            builder.within(networks(c.option("within")));
        }
        if (c.option("excluding") != null) {
            builder.excluding(networks(c.option("excluding")));
        }
        CidrNetworkParser<CidrNetwork> parser = builder.build();
        boolean plain = c.options() == null;
        CidrNetworkParser<?> standard = four ? CidrNetworkParser.IPV4 : CidrNetworkParser.IPV6;
        List<Raising> raising = new ArrayList<>(List.of(new Raising("parser.parse", () -> parser.parse(text), 0),
                new Raising("parser.parse(from, to)", () -> parser.parse(buffer, from, to), from)));
        if (plain) {
            raising.add(new Raising("IPV" + (four ? 4 : 6) + ".parse", () -> standard.parse(text), 0));
        }
        return new Reader(raising,
                List.of(new Quiet("parser.tryParse", () -> parser.tryParse(text)),
                        new Quiet("parser.tryParse(from, to)", () -> parser.tryParse(buffer, from, to))),
                List.of(new Test("parser.isValid", () -> parser.isValid(text)),
                        new Test("parser.isValid(from, to)", () -> parser.isValid(buffer, from, to))),
                value, writer, v -> parser.violation((CidrNetwork) v));
    }

    /** A bound the suite gives may be beyond an {@code int}; any such is outside the range every option admits. */
    private static int bound(Object bound) {
        long value = HubSuite.longValue(bound);
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, value));
    }

    @SuppressWarnings("rawtypes")
    private static List networks(Object texts) {
        List<CidrNetwork> networks = new ArrayList<>();
        for (Object text : (List<?>) texts) {
            String network = (String) text;
            networks.add(network.indexOf(':') >= 0 ? CidrInet6Network.parse(network) : CidrInet4Network.parse(network));
        }
        return networks;
    }

    private static Reader eui(Case c, String text, String buffer, int from, int to) {
        Function<Object, Object> value = v -> hex((byte[]) v);
        if (c.format().equals("eui48")) {
            return new Reader(List.of(new Raising("parseEui48", () -> MacAddress.parseEui48(text), 0),
                    new Raising("parseEui48(from, to)", () -> MacAddress.parseEui48(buffer, from, to), from)),
                    List.of(new Quiet("tryParseEui48", () -> MacAddress.tryParseEui48(text)),
                            new Quiet("tryParseEui48(from, to)", () -> MacAddress.tryParseEui48(buffer, from, to))),
                    List.of(new Test("isEui48", () -> MacAddress.isEui48(text)),
                            new Test("isEui48(from, to)", () -> MacAddress.isEui48(buffer, from, to))),
                    value, v -> eui((byte[]) v), null);
        }
        return new Reader(List.of(new Raising("parseEui64", () -> MacAddress.parseEui64(text), 0),
                new Raising("parseEui64(from, to)", () -> MacAddress.parseEui64(buffer, from, to), from)),
                List.of(new Quiet("tryParseEui64", () -> MacAddress.tryParseEui64(text)),
                        new Quiet("tryParseEui64(from, to)", () -> MacAddress.tryParseEui64(buffer, from, to))),
                List.of(new Test("isEui64", () -> MacAddress.isEui64(text)),
                        new Test("isEui64(from, to)", () -> MacAddress.isEui64(buffer, from, to))),
                value, v -> eui((byte[]) v), null);
    }

    /** An EUI as {@code writeEui48} or {@code writeEui64} writes it, by its length; the octets are the address's. */
    private static String eui(byte[] octets) {
        long address = new BigInteger(1, octets).longValue();
        byte[] text = new byte[octets.length * 3 - 1];
        int end = octets.length == 6 ? MacAddress.writeEui48(address, text, 0) : MacAddress.writeEui64(address, text, 0);
        return new String(text, 0, end, StandardCharsets.US_ASCII);
    }

    /**
     * A {@code punycode} case, asked of the two entry points the module gives Punycode, which answer nothing where they
     * refuse: so a refusal is held to its verdict alone, and a writer's refusal is the empty answer.
     */
    private static List<String> punycode(Case c) {
        List<String> differences = new ArrayList<>();
        if (c.value() != null) {
            Optional<String> written = Idna.encodePunycode((String) c.value());
            if (c.refused() != null ? written.isPresent() : !written.equals(Optional.of(c.written()))) {
                differences.add(HubSuite.differs("Idna.encodePunycode", c.refused() != null ? "nothing"
                        : c.written(), written.orElse(null)));
            }
            return differences;
        }
        Optional<String> read = Idna.decodePunycode(c.input());
        if (c.accepted() == null) {
            if (read.isPresent()) {
                differences.add("Idna.decodePunycode read " + HubSuite.describe(read.get()) + ", expected "
                        + answer(c));
            }
            return differences;
        }
        if (!read.equals(Optional.of(c.accepted()))) {
            differences.add(HubSuite.differs("Idna.decodePunycode read", c.accepted(), read.orElse(null)));
        } else if (!Idna.encodePunycode(read.get()).equals(Optional.of(c.written()))) {
            differences.add(HubSuite.differs("Idna.encodePunycode", c.written(),
                    Idna.encodePunycode(read.get()).orElse(null)));
        }
        return differences;
    }

    private static Reader hostName(Case c, String text) {
        HostNameParser parser = c.option("allow_idn") == null ? HostNameParser.ANY
                : HostName.parser().allowIdn((Boolean) c.option("allow_idn")).build();
        List<Raising> raising = new ArrayList<>(List.of(new Raising("parser.parse", () -> parser.parse(text), 0)));
        List<Quiet> quiet = new ArrayList<>(List.of(new Quiet("parser.tryParse", () -> parser.tryParse(text))));
        List<Test> tests = new ArrayList<>(List.of(new Test("parser.isValid", () -> parser.isValid(text))));
        if (c.options() == null) {
            raising.add(new Raising("HostName.parse", () -> HostName.parse(text), 0));
            quiet.add(new Quiet("HostName.tryParse", () -> HostName.tryParse(text)));
            tests.add(new Test("HostName.isValid", () -> HostName.isValid(text)));
        }
        return new Reader(raising, quiet, tests, v -> nameValue((HostName) v, false), v -> ((HostName) v).text(),
                v -> parser.violation((HostName) v));
    }

    private static Reader mailbox(Case c, String text, String buffer, int from, int to) {
        MailboxParser parser = c.options() == null ? MailboxParser.SMTP : Mailbox.parser()
                .allowDotAtomDomain(Boolean.TRUE.equals(c.option("allow_dot_atom_domain")))
                .allowInternationalized(Boolean.TRUE.equals(c.option("allow_internationalized"))).build();
        List<Raising> raising = new ArrayList<>(List.of(new Raising("parser.parse", () -> parser.parse(text), 0),
                new Raising("parser.parse(from, to)", () -> parser.parse(buffer, from, to), from)));
        List<Quiet> quiet = new ArrayList<>(List.of(new Quiet("parser.tryParse", () -> parser.tryParse(text)),
                new Quiet("parser.tryParse(from, to)", () -> parser.tryParse(buffer, from, to))));
        List<Test> tests = new ArrayList<>(List.of(new Test("parser.isValid", () -> parser.isValid(text)),
                new Test("parser.isValid(from, to)", () -> parser.isValid(buffer, from, to))));
        if (c.options() == null) {
            raising.add(new Raising("Mailbox.parse", () -> Mailbox.parse(text), 0));
            quiet.add(new Quiet("Mailbox.tryParse", () -> Mailbox.tryParse(text)));
            tests.add(new Test("Mailbox.isValid", () -> Mailbox.isValid(text)));
        }
        return new Reader(raising, quiet, tests,
                v -> Map.of("domain", ((Mailbox) v).domain(), "local_part", ((Mailbox) v).localPart()), null, null);
    }

    private static Reader template(Case c, String text, String buffer, int from, int to) {
        UriTemplateParser parser = c.option("max_level") == null ? UriTemplateParser.ANY
                : UriTemplate.parser().maxLevel(bound(c.option("max_level"))).build();
        List<Raising> raising = new ArrayList<>(List.of(new Raising("parser.parse", () -> parser.parse(text), 0),
                new Raising("parser.parse(from, to)", () -> parser.parse(buffer, from, to), from)));
        List<Quiet> quiet = new ArrayList<>(List.of(new Quiet("parser.tryParse", () -> parser.tryParse(text)),
                new Quiet("parser.tryParse(from, to)", () -> parser.tryParse(buffer, from, to))));
        List<Test> tests = new ArrayList<>(List.of(new Test("parser.isValid", () -> parser.isValid(text)),
                new Test("parser.isValid(from, to)", () -> parser.isValid(buffer, from, to))));
        if (c.options() == null) {
            raising.add(new Raising("UriTemplate.parse", () -> UriTemplate.parse(text), 0));
            raising.add(new Raising("UriTemplate.parse(from, to)", () -> UriTemplate.parse(buffer, from, to), from));
            quiet.add(new Quiet("UriTemplate.tryParse", () -> UriTemplate.tryParse(text)));
            quiet.add(new Quiet("UriTemplate.tryParse(from, to)", () -> UriTemplate.tryParse(buffer, from, to)));
            tests.add(new Test("UriTemplate.isValid", () -> UriTemplate.isValid(text)));
            tests.add(new Test("UriTemplate.isValid(from, to)", () -> UriTemplate.isValid(buffer, from, to)));
        }
        return new Reader(raising, quiet, tests, v -> Map.of("level", BigInteger.valueOf(((UriTemplate) v).level()),
                "variables", ((UriTemplate) v).variables()), null, v -> parser.violation((UriTemplate) v));
    }

    /**
     * An expansion case: its template read with no option and expanded through each of the module's three expansions
     * to text. The module's refusal carries its reason, which is held to the case's; its index, into the template, no
     * case states.
     */
    @SuppressWarnings("unchecked") // a case's value is the object the README gives the format, which the checker holds
    private static List<String> expansion(Case c) {
        Map<String, Object> value = (Map<String, Object>) c.value();
        UriTemplate template = UriTemplate.parse((String) value.get("template"));
        Map<String, UriTemplate.Value> variables = new HashMap<>();
        ((Map<String, Object>) value.get("variables")).forEach((name, v) -> variables.put(name, variable(v)));
        List<String> differences = new ArrayList<>();
        String before = "prefix:";
        Map<String, Supplier<String>> expansions = new LinkedHashMap<>();
        expansions.put("expand(Map)", () -> template.expand(variables));
        expansions.put("expand(Function)", () -> template.expand(variables::get));
        expansions.put("expand(Function, StringBuilder)", () -> {
            StringBuilder destination = new StringBuilder(before);
            try {
                template.expand(variables::get, destination);
            } catch (UriTemplateExpansionException e) {
                if (!destination.toString().equals(before)) {
                    differences.add("expand(Function, StringBuilder) refused and left " + destination);
                }
                throw e;
            }
            return destination.substring(before.length());
        });
        expansions.forEach((name, expand) -> {
            String written;
            try {
                written = expand.get();
            } catch (UriTemplateExpansionException e) {
                if (c.refused() == null || !e.reason().name().equals(c.refused().reason())) {
                    differences.add(name + " refused " + e.reason() + ", expected " + answer(c));
                }
                return;
            } catch (RuntimeException e) {
                differences.add(name + " raised " + e + ", expected " + answer(c));
                return;
            }
            if (c.refused() != null) {
                differences.add(name + " wrote " + HubSuite.describe(written) + ", expected " + answer(c));
            } else if (!written.equals(c.written())) {
                differences.add(HubSuite.differs(name, c.written(), written));
            }
        });
        return differences;
    }

    /** A variable as the README gives it: a text, an array of texts for a list, or of pairs for a map. */
    private static UriTemplate.Value variable(Object value) {
        if (value instanceof String text) {
            return UriTemplate.Value.of(text);
        }
        List<?> members = (List<?>) value;
        if (members.isEmpty() || members.getFirst() instanceof String) {
            return UriTemplate.Value.of(members.stream().map(String.class::cast).toList());
        }
        SequencedMap<String, String> pairs = new LinkedHashMap<>();
        for (Object pair : members) {
            List<?> nameAndValue = (List<?>) pair;
            pairs.put((String) nameAndValue.get(0), (String) nameAndValue.get(1));
        }
        return UriTemplate.Value.of(pairs);
    }

    private static Reader hostPort(Case c, String text, String buffer, int from, int to) {
        HostPortParser.Builder builder = HostPort.parser();
        if (c.option("allow_idn") != null) {
            builder.allowIdn((Boolean) c.option("allow_idn"));
        }
        if (c.option("allow_no_port") != null) {
            builder.allowNoPort((Boolean) c.option("allow_no_port"));
        }
        if (c.option("min_port") != null) {
            builder.minPort(bound(c.option("min_port")));
        }
        if (c.option("max_port") != null) {
            builder.maxPort(bound(c.option("max_port")));
        }
        HostPortParser parser = c.options() == null ? HostPortParser.ANY : builder.build();
        List<Raising> raising = new ArrayList<>(List.of(new Raising("parser.parse", () -> parser.parse(text), 0),
                new Raising("parser.parse(from, to)", () -> parser.parse(buffer, from, to), from)));
        List<Quiet> quiet = new ArrayList<>(List.of(new Quiet("parser.tryParse", () -> parser.tryParse(text)),
                new Quiet("parser.tryParse(from, to)", () -> parser.tryParse(buffer, from, to))));
        List<Test> tests = new ArrayList<>(List.of(new Test("parser.isValid", () -> parser.isValid(text)),
                new Test("parser.isValid(from, to)", () -> parser.isValid(buffer, from, to))));
        if (c.options() == null) {
            raising.add(new Raising("HostPort.parse", () -> HostPort.parse(text), 0));
            raising.add(new Raising("HostPort.parse(from, to)", () -> HostPort.parse(buffer, from, to), from));
            quiet.add(new Quiet("HostPort.tryParse", () -> HostPort.tryParse(text)));
            quiet.add(new Quiet("HostPort.tryParse(from, to)", () -> HostPort.tryParse(buffer, from, to)));
            tests.add(new Test("HostPort.isValid", () -> HostPort.isValid(text)));
            tests.add(new Test("HostPort.isValid(from, to)", () -> HostPort.isValid(buffer, from, to)));
        }
        return new Reader(raising, quiet, tests, v -> {
            HostPort hostPort = (HostPort) v;
            Map<String, Object> value = new HashMap<>(Map.of("host", hostValue(hostPort.host())));
            hostPort.port().ifPresent(port -> value.put("port", BigInteger.valueOf(port)));
            return value;
        }, v -> ((HostPort) v).text(), v -> parser.violation((HostPort) v));
    }

    @SuppressWarnings("unchecked") // the suite's schemes are an array of strings, which the checker holds it to
    private static Reader reference(Case c, String text) {
        boolean uri = c.format().equals("uri-reference");
        Iri.Grammar grammar = uri ? Iri.Grammar.URI : Iri.Grammar.IRI;
        IriReferenceParser.Builder builder = uri ? Iri.uriParser() : Iri.iriParser();
        if (c.option("schemes") != null) {
            builder.schemes((List<String>) c.option("schemes"));
        }
        if (c.option("allow_relative") != null) {
            builder.allowRelative((Boolean) c.option("allow_relative"));
        }
        if (c.option("allow_fragment") != null) {
            builder.allowFragment((Boolean) c.option("allow_fragment"));
        }
        IriReferenceParser parser = builder.build();
        List<Raising> raising = new ArrayList<>(List.of(new Raising("parser.parse", () -> parser.parse(text), 0)));
        List<Quiet> quiet = new ArrayList<>(List.of(new Quiet("parser.tryParse", () -> parser.tryParse(text))));
        List<Test> tests = new ArrayList<>(List.of(new Test("parser.isValid", () -> parser.isValid(text))));
        if (c.options() == null) {
            IriReferenceParser standard = uri ? IriReferenceParser.URI_REFERENCE : IriReferenceParser.IRI_REFERENCE;
            raising.add(new Raising("Iri.parse", () -> Iri.parse(text, grammar), 0));
            raising.add(new Raising("standard.parse", () -> standard.parse(text), 0));
            quiet.add(new Quiet("Iri.tryParse", () -> Iri.tryParse(text, grammar)));
            tests.add(new Test("Iri.isValid", () -> Iri.isValid(text, grammar)));
        }
        return new Reader(raising, quiet, tests, v -> referenceValue((Iri) v), null, v -> parser.violation((Iri) v));
    }

    private static Object referenceValue(Iri iri) {
        Map<String, Object> value = new LinkedHashMap<>();
        iri.scheme().ifPresent(s -> value.put("scheme", s));
        iri.authority().ifPresent(a -> {
            a.userinfo().ifPresent(u -> value.put("userinfo", u));
            value.put("host", a.host().text());
            value.put("host_kind", a.host().kind().name().toLowerCase(java.util.Locale.ROOT).replace('_', '-'));
            a.port().ifPresent(p -> value.put("port", p));
        });
        value.put("path", iri.path());
        iri.query().ifPresent(q -> value.put("query", q));
        iri.fragment().ifPresent(f -> value.put("fragment", f));
        value.put("relative", iri.isRelative());
        return value;
    }

    private static Object hostValue(Object host) {
        if (host instanceof HostName name) {
            return nameValue(name, true);
        }
        InetAddress address = ((Host.Address) host).address();
        return Map.of("kind", address instanceof Inet4Address ? "ipv4" : "ipv6", "octets", hex(address.getAddress()));
    }

    private static Object nameValue(HostName name, boolean kind) {
        Map<String, Object> value = new HashMap<>(Map.of("ascii", name.ascii(), "unicode", name.unicode()));
        if (kind) {
            value.put("kind", "name");
        }
        return value;
    }

    private static String addressText(Object address) {
        return address instanceof Inet4Address v4 ? InternetAddress.text(v4) : InternetAddress.text((Inet6Address) address);
    }

    /** The text the format writes for a case's {@code value}. */
    @SuppressWarnings("unchecked") // a network's value is an object, which the checker holds the suite to
    private static String write(String format, Object value) {
        try {
            return switch (format) {
                case "ipv4" -> InternetAddress.text((Inet4Address) InetAddress.getByAddress(octets(value)));
                case "ipv6" -> InternetAddress.text(Inet6Address.getByAddress(null, octets(value), -1));
                case "cidr4", "cidr6" -> {
                    Map<String, Object> network = (Map<String, Object>) value;
                    byte[] prefix = octets(network.get("address"));
                    int length = HubSuite.integer(network.get("prefix_length"));
                    yield format.equals("cidr4") ? new CidrInet4Network(prefix, length).text()
                            : new CidrInet6Network(prefix, length).text();
                }
                case "eui48", "eui64" -> eui(octets(value));
                default -> throw new IllegalStateException("the format " + format + " writes no value");
            };
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] octets(Object hex) {
        return HexFormat.of().parseHex((String) hex);
    }

    private static String hex(byte[] octets) {
        return HexFormat.of().formatHex(octets);
    }
}
