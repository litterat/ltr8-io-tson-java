package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.nio.CharBuffer;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Every parse entry point over a {@link CharSequence} that is not a {@code String}, and every ranged form over a
 * range of a larger buffer: the same outcome as the {@code String}, a refusal's index into the caller's buffer, and
 * no copy and no read outside the range on the paths that need neither.
 */
class CharSequenceInputTest {

    enum Kind { PARSE, TRY, TEST }

    interface Whole {
        Object apply(CharSequence text);
    }

    interface Ranged {
        Object apply(CharSequence text, int from, int to);
    }

    /** One entry point, the texts it is run over, and its ranged form where it has one. */
    record Entry(String name, Kind kind, List<String> texts, Whole whole, Ranged ranged) {
        @Override
        public String toString() {
            return name;
        }
    }

    /** What a call came to, with a refusal's index and message, so that two calls compare whole. */
    record Outcome(Object value, Class<?> refusal, Object reason, int index, String message, Outcome cause) {

        Outcome shifted(int by) {
            if (refusal == null || index < 0) {
                return this;
            }
            return new Outcome(null, refusal, reason, index + by,
                    message.replace("at index " + index, "at index " + (index + by)),
                    cause == null ? null : cause.shifted(by));
        }
    }

    private static final List<String> IPV4 = List.of("192.0.2.1", "0.0.0.0", "255.255.255.255", "10.1.2.3", "",
            "1.2.3", "01.2.3.4", "256.1.1.1", "1.2.3.4.5", "1.2.3.4/", "a.b.c.d", "1.2.3.4 ", "\u0661.2.3.4",
            "192.0.2.200", "198.51.100.1");

    private static final List<String> IPV6 = List.of("::", "::1", "2001:db8::1", "::ffff:192.0.2.1",
            "1:2:3:4:5:6:7:8", "2001:db8:1::5", "fe80::1", "", ":", ":::", "1::2::3", "12345::", "1:2:3:4:5:6:7:8:9",
            "::ffff:01.2.3.4", "::1%eth0", "1:2:3:4:5:6:7", "1:2:3:4:5:6:7:");

    private static final List<String> CIDR4 = List.of("10.0.0.0/8", "192.0.2.1/32", "0.0.0.0/0", "10.1.0.0/8",
            "10.2.0.0/16", "10.0.0.0/25", "10.0.0.0", "10.0.0.0/8/8", "10.0.0.0/", "10.0.0.0/33", "10.0.0.0/08",
            "10.0.0/8", "/8", "", "1.2.3.4.5/8", "10.0.0.0/123");

    private static final List<String> CIDR6 = List.of("2001:db8::/32", "::/0", "::1/128", "2001:db8::1/32",
            "2001:db8:1::/48", "2001:db8::/129", "2001:db8::", "2001:db8:::/32", "", "x/12", "1::2::3/64");

    private static final List<String> MAC = List.of("00:1A:2b:3C:4d:5E", "00-1a-2b-3c-4d-5e", "", "00:1A:2b:3C:4d",
            "00:1A:2b:3C:4d:5E:", "00:1A-2b:3C:4d:5E", "0g:1A:2b:3C:4d:5E", "00:1A:2b:3C:4d:5E6", "00:1A:2b:3C:4d:5",
            "02:00:5e:10:00:00:00:01");

    private static final List<String> MAC64 = List.of("02:00:5e:10:00:00:00:01", "02-00-5E-10-00-00-00-01", "",
            "00:1A:2b:3C:4d:5E", "02:00:5e:10:00:00:00:01:", "02:00-5e:10:00:00:00:01", "0g:00:5e:10:00:00:00:01",
            "02:00:5e:10:00:00:00:012", "02:00:5e:10:00:00:00:0");

    private static final List<String> HOSTS = List.of("example.com", "B\u00FCcher.example", "xn--bcher-kva.example",
            "-bad.com", "", "a..b", "example.com.", "1.2.3.4", "[::1]", "::1", "fe80::1%eth0", "300.1.1.1", "[::1",
            "B\u00dcCHER.example", "ex%41mple.com");

    private static final List<String> REFERENCES = List.of("http://a/b?c#d", "a:", "http://[::1]:80/",
            "http://\u00FC.example/", "%zz", "http://a:b/", " ", "", "//host/path", "http://[v1.x]/", "http://[::1/",
            "rel/path#frag", "mailto:x@example.com");

    private static final List<String> MAILBOXES = List.of("ada@example.com", "a.b@c", "j\u00F6rg@b\u00FCcher.example",
            "", "a", "@b", "a@", "a@b@c", "a..b@c", "a@-b.com", "a@#", "a b@c", "a".repeat(65) + "@b");

    /** Characters that would continue an address, a network or an EUI if the range were not honoured. */
    private static final List<String[]> PADDING = List.of(new String[] {"", ""}, new String[] {"1", "1"},
            new String[] {"ab:/", "/:5f"}, new String[] {"\u00E9.", "0-"}, new String[] {"[", "]"});

    private static final InternetAddressParser<Inet4Address, CidrInet4Network> V4_WITHIN = InternetAddress.ipv4Parser()
            .within(List.of(CidrInet4Network.parse("192.0.2.0/24"), CidrInet4Network.parse("10.0.0.0/8")))
            .excluding(List.of(CidrInet4Network.parse("192.0.2.128/25"))).build();

    private static final InternetAddressParser<Inet6Address, CidrInet6Network> V6_WITHIN = InternetAddress.ipv6Parser()
            .within(List.of(CidrInet6Network.parse("2001:db8::/32"))).build();

    private static final CidrNetworkParser<CidrInet4Network> NET4_BOUNDED = CidrInet4Network.parser().minPrefix(8)
            .maxPrefix(24).within(List.of(CidrInet4Network.parse("10.0.0.0/8"))).build();

    private static final CidrNetworkParser<CidrInet6Network> NET6_WITHIN = CidrInet6Network.parser()
            .within(List.of(CidrInet6Network.parse("2001:db8::/32"))).build();

    private static final IriReferenceParser WEB = Iri.uriParser().schemes(List.of("http")).allowFragment(false)
            .build();

    private static final HostNameParser ASCII_NAMES = HostName.parser().allowIdn(false).build();

    private static final MailboxParser WIDEST = Mailbox.parser().allowDotAtomDomain(true).allowInternationalized(true)
            .build();

    /** The entry points of the formats whose value is octets, each with its ranged form. */
    static List<Entry> octetEntries() {
        List<Entry> entries = new ArrayList<>();
        entries.add(new Entry("InternetAddress.parseIpv4", Kind.PARSE, IPV4, InternetAddress::parseIpv4,
                InternetAddress::parseIpv4));
        entries.add(new Entry("InternetAddress.tryParseIpv4", Kind.TRY, IPV4, InternetAddress::tryParseIpv4,
                InternetAddress::tryParseIpv4));
        entries.add(new Entry("InternetAddress.isIpv4", Kind.TEST, IPV4, InternetAddress::isIpv4,
                InternetAddress::isIpv4));
        entries.add(new Entry("InternetAddress.parseIpv6", Kind.PARSE, IPV6, InternetAddress::parseIpv6,
                InternetAddress::parseIpv6));
        entries.add(new Entry("InternetAddress.tryParseIpv6", Kind.TRY, IPV6, InternetAddress::tryParseIpv6,
                InternetAddress::tryParseIpv6));
        entries.add(new Entry("InternetAddress.isIpv6", Kind.TEST, IPV6, InternetAddress::isIpv6,
                InternetAddress::isIpv6));
        entries.add(new Entry("CidrInet4Network.parse", Kind.PARSE, CIDR4, CidrInet4Network::parse,
                CidrInet4Network::parse));
        entries.add(new Entry("CidrInet4Network.tryParse", Kind.TRY, CIDR4, CidrInet4Network::tryParse,
                CidrInet4Network::tryParse));
        entries.add(new Entry("CidrInet4Network.isWellFormed", Kind.TEST, CIDR4, CidrInet4Network::isWellFormed,
                CidrInet4Network::isWellFormed));
        entries.add(new Entry("CidrInet6Network.parse", Kind.PARSE, CIDR6, CidrInet6Network::parse,
                CidrInet6Network::parse));
        entries.add(new Entry("CidrInet6Network.tryParse", Kind.TRY, CIDR6, CidrInet6Network::tryParse,
                CidrInet6Network::tryParse));
        entries.add(new Entry("CidrInet6Network.isWellFormed", Kind.TEST, CIDR6, CidrInet6Network::isWellFormed,
                CidrInet6Network::isWellFormed));
        entries.add(new Entry("MacAddress.parseEui48", Kind.PARSE, MAC, MacAddress::parseEui48,
                MacAddress::parseEui48));
        entries.add(new Entry("MacAddress.tryParseEui48", Kind.TRY, MAC, MacAddress::tryParseEui48,
                MacAddress::tryParseEui48));
        entries.add(new Entry("MacAddress.isEui48", Kind.TEST, MAC, MacAddress::isEui48, MacAddress::isEui48));
        entries.add(new Entry("MacAddress.parseEui64", Kind.PARSE, MAC64, MacAddress::parseEui64,
                MacAddress::parseEui64));
        entries.add(new Entry("MacAddress.tryParseEui64", Kind.TRY, MAC64, MacAddress::tryParseEui64,
                MacAddress::tryParseEui64));
        entries.add(new Entry("MacAddress.isEui64", Kind.TEST, MAC64, MacAddress::isEui64, MacAddress::isEui64));
        addParser(entries, "InternetAddressParser.IPV4", IPV4, InternetAddressParser.IPV4::parse,
                InternetAddressParser.IPV4::parse, InternetAddressParser.IPV4::tryParse,
                InternetAddressParser.IPV4::tryParse, InternetAddressParser.IPV4::isValid,
                InternetAddressParser.IPV4::isValid);
        addParser(entries, "InternetAddressParser.IPV6", IPV6, InternetAddressParser.IPV6::parse,
                InternetAddressParser.IPV6::parse, InternetAddressParser.IPV6::tryParse,
                InternetAddressParser.IPV6::tryParse, InternetAddressParser.IPV6::isValid,
                InternetAddressParser.IPV6::isValid);
        addParser(entries, "InternetAddressParser(v4 within)", IPV4, V4_WITHIN::parse, V4_WITHIN::parse,
                V4_WITHIN::tryParse, V4_WITHIN::tryParse, V4_WITHIN::isValid, V4_WITHIN::isValid);
        addParser(entries, "InternetAddressParser(v6 within)", IPV6, V6_WITHIN::parse, V6_WITHIN::parse,
                V6_WITHIN::tryParse, V6_WITHIN::tryParse, V6_WITHIN::isValid, V6_WITHIN::isValid);
        addParser(entries, "CidrNetworkParser.IPV4", CIDR4, CidrNetworkParser.IPV4::parse,
                CidrNetworkParser.IPV4::parse, CidrNetworkParser.IPV4::tryParse, CidrNetworkParser.IPV4::tryParse,
                CidrNetworkParser.IPV4::isValid, CidrNetworkParser.IPV4::isValid);
        addParser(entries, "CidrNetworkParser.IPV6", CIDR6, CidrNetworkParser.IPV6::parse,
                CidrNetworkParser.IPV6::parse, CidrNetworkParser.IPV6::tryParse, CidrNetworkParser.IPV6::tryParse,
                CidrNetworkParser.IPV6::isValid, CidrNetworkParser.IPV6::isValid);
        addParser(entries, "CidrNetworkParser(v4 bounded)", CIDR4, NET4_BOUNDED::parse, NET4_BOUNDED::parse,
                NET4_BOUNDED::tryParse, NET4_BOUNDED::tryParse, NET4_BOUNDED::isValid, NET4_BOUNDED::isValid);
        addParser(entries, "CidrNetworkParser(v6 within)", CIDR6, NET6_WITHIN::parse, NET6_WITHIN::parse,
                NET6_WITHIN::tryParse, NET6_WITHIN::tryParse, NET6_WITHIN::isValid, NET6_WITHIN::isValid);
        return entries;
    }

    private static void addParser(List<Entry> entries, String name, List<String> texts, Whole parse,
            Ranged rangedParse, Whole tryParse, Ranged rangedTryParse, Whole isValid, Ranged rangedIsValid) {
        entries.add(new Entry(name + ".parse", Kind.PARSE, texts, parse, rangedParse));
        entries.add(new Entry(name + ".tryParse", Kind.TRY, texts, tryParse, rangedTryParse));
        entries.add(new Entry(name + ".isValid", Kind.TEST, texts, isValid, rangedIsValid));
    }

    /**
     * The entry points of the formats whose value is, or is computed from, the text, each with its ranged form where
     * it has one.
     */
    static List<Entry> textEntries() {
        List<Entry> entries = new ArrayList<>();
        addParser(entries, "HostName", HOSTS, HostName::parse, HostName::parse, HostName::tryParse,
                HostName::tryParse, HostName::isValid, HostName::isValid);
        entries.add(new Entry("Host.parse", Kind.PARSE, HOSTS, Host::parse, null));
        entries.add(new Entry("Host.tryParse", Kind.TRY, HOSTS, Host::tryParse, null));
        entries.add(new Entry("Host.isValid", Kind.TEST, HOSTS, Host::isValid, null));
        for (HostNameParser parser : List.of(HostNameParser.ANY, ASCII_NAMES)) {
            addParser(entries, parser == HostNameParser.ANY ? "HostNameParser.ANY" : "HostNameParser(ascii)", HOSTS,
                    parser::parse, parser::parse, parser::tryParse, parser::tryParse, parser::isValid,
                    parser::isValid);
        }
        for (Iri.Grammar grammar : Iri.Grammar.values()) {
            entries.add(new Entry("Iri.parse " + grammar, Kind.PARSE, REFERENCES, t -> Iri.parse(t, grammar), null));
            entries.add(new Entry("Iri.tryParse " + grammar, Kind.TRY, REFERENCES, t -> Iri.tryParse(t, grammar),
                    null));
            entries.add(new Entry("Iri.isValid " + grammar, Kind.TEST, REFERENCES, t -> Iri.isValid(t, grammar),
                    null));
        }
        for (IriReferenceParser parser : List.of(IriReferenceParser.URI_REFERENCE, IriReferenceParser.IRI_REFERENCE,
                WEB)) {
            addParser(entries, "IriReferenceParser(" + parser.grammar() + ", " + parser.schemes() + ")", REFERENCES,
                    parser::parse, parser::parse, parser::tryParse, parser::tryParse, parser::isValid,
                    parser::isValid);
        }
        addParser(entries, "Mailbox", MAILBOXES, Mailbox::parse, Mailbox::parse, Mailbox::tryParse,
                Mailbox::tryParse, Mailbox::isValid, Mailbox::isValid);
        addParser(entries, "MailboxParser(widest)", MAILBOXES, WIDEST::parse, WIDEST::parse, WIDEST::tryParse,
                WIDEST::tryParse, WIDEST::isValid, WIDEST::isValid);
        return entries;
    }

    static Stream<Entry> rangedEntries() {
        return allEntries().filter(entry -> entry.ranged != null);
    }

    static Stream<Entry> rangedTests() {
        return textEntries().stream().filter(entry -> entry.ranged != null && entry.kind == Kind.TEST);
    }

    static Stream<Entry> allEntries() {
        return Stream.concat(octetEntries().stream(), textEntries().stream());
    }

    @ParameterizedTest
    @MethodSource("allEntries")
    void aSequenceOtherThanAStringIsReadAsTheString(Entry entry) {
        for (String text : entry.texts) {
            Outcome expected = outcome(() -> entry.whole.apply(text));
            for (CharSequence sequence : List.of(new StringBuilder(text), CharBuffer.wrap(text),
                    CharBuffer.wrap(text.toCharArray()), new Guarded(text, 0, text.length(), true))) {
                assertEquals(expected, outcome(() -> entry.whole.apply(sequence)),
                        entry + " over " + sequence.getClass().getSimpleName() + " of \"" + text + "\"");
            }
        }
    }

    @ParameterizedTest
    @MethodSource("rangedEntries")
    void aRangeIsReadAsTheTextItHoldsAndARefusalIndexesTheBuffer(Entry entry) {
        for (String text : entry.texts) {
            Outcome whole = outcome(() -> entry.whole.apply(text));
            for (String[] pad : PADDING) {
                String buffer = pad[0] + text + pad[1];
                int from = pad[0].length();
                int to = from + text.length();
                Outcome ranged = outcome(() -> entry.ranged.apply(new Guarded(buffer, from, to, true), from, to));
                assertEquals(whole.shifted(from), ranged, entry + " over \"" + text + "\" in \"" + buffer + "\"");
            }
        }
    }

    @ParameterizedTest
    @MethodSource("octetEntries")
    void anOctetFormatCopiesNothingItDoesNotRefuse(Entry entry) {
        for (String text : entry.texts) {
            Outcome whole = outcome(() -> entry.whole.apply(text));
            if (entry.kind == Kind.PARSE && whole.refusal != null) {
                continue;
            }
            Guarded unranged = new Guarded(text, 0, text.length(), false);
            assertEquals(whole, outcome(() -> entry.whole.apply(unranged)), entry + " over \"" + text + "\"");
            assertEquals(whole, outcome(() -> entry.ranged.apply(unranged, 0, text.length())), entry + " ranged over \""
                    + text + "\"");
            String buffer = "::" + text + "/:";
            Guarded padded = new Guarded(buffer, 2, 2 + text.length(), false);
            assertEquals(whole, outcome(() -> entry.ranged.apply(padded, 2, 2 + text.length())),
                    entry + " over \"" + text + "\" in \"" + buffer + "\"");
        }
    }

    /**
     * A test of a name, a reference or a mailbox reads its range in place, and copies nothing where the text is ASCII
     * and holds no A-label, whose Punycode is decoded to judge it.
     */
    @ParameterizedTest
    @MethodSource("rangedTests")
    void aTestOfATextFormatCopiesNothingOfAsciiText(Entry entry) {
        for (String text : entry.texts) {
            if (!text.chars().allMatch(c -> c < 0x80) || text.toLowerCase(java.util.Locale.ROOT).contains("xn--")) {
                continue;
            }
            Outcome whole = outcome(() -> entry.whole.apply(text));
            String buffer = "::" + text + "/:";
            Guarded padded = new Guarded(buffer, 2, 2 + text.length(), false);
            assertEquals(whole, outcome(() -> entry.ranged.apply(padded, 2, 2 + text.length())),
                    entry + " over \"" + text + "\" in \"" + buffer + "\"");
        }
    }

    @ParameterizedTest
    @MethodSource("rangedEntries")
    void anEmptyRangeIsRefusedAsTheEmptyText(Entry entry) {
        Outcome empty = outcome(() -> entry.whole.apply(""));
        for (int at = 0; at <= 3; at++) {
            int from = at;
            assertEquals(empty.shifted(from), outcome(() -> entry.ranged.apply("abc", from, from)),
                    entry + " at " + from);
        }
    }

    @ParameterizedTest
    @MethodSource("rangedEntries")
    void aRangeOutsideTheTextIsRefusedAtEntry(Entry entry) {
        assertThrows(IndexOutOfBoundsException.class, () -> entry.ranged.apply("1.2.3.4", 3, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> entry.ranged.apply("1.2.3.4", 0, 8));
        assertThrows(IndexOutOfBoundsException.class, () -> entry.ranged.apply("1.2.3.4", -1, 4));
        assertThrows(NullPointerException.class, () -> entry.ranged.apply(null, 0, 0));
        assertThrows(NullPointerException.class, () -> entry.whole.apply(null));
    }

    @ParameterizedTest
    @MethodSource("textEntries")
    void aNullTextIsRefusedAtEntry(Entry entry) {
        assertThrows(NullPointerException.class, () -> entry.whole.apply(null));
    }

    @ParameterizedTest
    @MethodSource("allEntries")
    void everyTableHoldsBothAnAcceptedAndARefusedText(Entry entry) {
        List<Outcome> outcomes = entry.texts.stream().map(text -> outcome(() -> entry.whole.apply(text))).toList();
        assertTrue(outcomes.stream().anyMatch(o -> o.refusal == null && !Boolean.FALSE.equals(o.value)
                && !Optional.empty().equals(o.value)), entry.name);
        assertTrue(outcomes.stream().anyMatch(o -> o.refusal != null || Boolean.FALSE.equals(o.value)
                || Optional.empty().equals(o.value)), entry.name);
    }

    private static Outcome outcome(Supplier<Object> call) {
        try {
            return new Outcome(value(call.get()), null, null, -1, null, null);
        } catch (IllegalArgumentException e) {
            return refused(e);
        }
    }

    private static Object value(Object value) {
        if (value instanceof byte[] octets) {
            return HexFormat.of().formatHex(octets);
        }
        if (value instanceof Optional<?> optional && optional.isPresent() && optional.get() instanceof byte[]) {
            return optional.map(CharSequenceInputTest::value);
        }
        return value;
    }

    private static Outcome refused(Throwable e) {
        Object reason;
        int index = -1;
        switch (e) {
            case InternetAddressSyntaxException x -> {
                reason = x.reason();
                index = x.index();
            }
            case CidrSyntaxException x -> {
                reason = x.reason();
                index = x.index();
            }
            case MacAddressSyntaxException x -> {
                reason = x.reason();
                index = x.index();
            }
            case HostSyntaxException x -> {
                reason = x.reason();
                index = x.index();
            }
            case IriSyntaxException x -> {
                reason = x.reason();
                index = x.index();
            }
            case MailboxSyntaxException x -> {
                reason = x.reason();
                index = x.index();
            }
            case InternetAddressConstraintException x -> reason = x.constraint();
            case CidrConstraintException x -> reason = x.constraint();
            case HostNameConstraintException x -> reason = x.constraint();
            case IriConstraintException x -> reason = x.constraint();
            default -> throw new AssertionError("unexpected " + e, e);
        }
        return new Outcome(null, e.getClass(), reason, index, e.getMessage(),
                e.getCause() == null ? null : refused(e.getCause()));
    }

    /**
     * A sequence that fails the test where it is read outside {@code [from, to)}, or, unless {@code copyable},
     * copied by {@code toString()} or {@code subSequence()}.
     */
    private record Guarded(String backing, int from, int to, boolean copyable) implements CharSequence {

        @Override
        public int length() {
            return backing.length();
        }

        @Override
        public char charAt(int index) {
            if (index < from || index >= to) {
                throw new AssertionError("read index " + index + " outside [" + from + ", " + to + ")");
            }
            return backing.charAt(index);
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            if (!copyable) {
                throw new AssertionError("subSequence(" + start + ", " + end + ")");
            }
            return new Guarded(backing.substring(start, end), Math.max(from - start, 0),
                    Math.min(to, end) - start, true);
        }

        @Override
        public String toString() {
            if (!copyable) {
                throw new AssertionError("toString()");
            }
            return backing;
        }
    }
}
