package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/**
 * The host name and reference parsers: their options, the order they are judged in, and, with the formats' own
 * entry points, the forms that do not throw. A literal's characters beyond ASCII are escapes.
 */
class NameAndReferenceParserTest {

    /** Every text the agreement test runs each entry point over: each kind of refusal and each kind of acceptance. */
    private static final List<String> TEXTS = List.of("example.com", "Example.COM", "b\u00FCcher.example",
            "xn--bcher-kva.example", "BU\u0308CHER.example", "example.com.", "a..b", "", "192.0.2.1", "127.0.0.1",
            "::1", "[::1]", "[::1", "fe80::1%eth0", "256.0.0.1", "_dmarc.example", "1abc.\u0645\u062B\u0627\u0644",
            "https://example.com/a?b#c", "HTTPS://example.com/", "ftp://example.com/", "foo/bar", "1a:b",
            "https://example.com/#", "http://a:b/", "https://example.com/caf\u00E9", "http://h/\uE000",
            "http://h/?\uE000", "urn:isbn:0451450523", "00-1B-63-84-45-E6", "00:1B:63:84:45:E6", "00-1B:63-84:45-E6",
            "AA:BB:CC:DD:EE", "02-00-5E-10-00-00-00-01", "02:00:5e:10:00:00:00:01", "02-00-5E:10-00-00-00-01");

    private static final HostNameParser ASCII_NAMES = HostName.parser().allowIdn(false).build();

    private static final IriReferenceParser WEB = Iri.uriParser().schemes(List.of("http", "HTTPS"))
            .allowRelative(false).allowFragment(false).build();

    private static final IriReferenceParser WEB_REFERENCE = Iri.iriParser().schemes(List.of("https")).build();

    private static HostNameConstraintException.Constraint nameRefused(HostNameParser parser, String text) {
        return assertThrows(HostNameConstraintException.class, () -> parser.parse(text)).constraint();
    }

    private static IriConstraintException.Constraint refRefused(IriReferenceParser parser, String text) {
        return assertThrows(IriConstraintException.class, () -> parser.parse(text)).constraint();
    }

    @Test
    void allowIdnRefusesAnInternationalizedNameInEitherForm() {
        assertEquals(HostName.parse("example.com"), ASCII_NAMES.parse("Example.COM"));
        assertEquals(HostNameConstraintException.Constraint.ALLOW_IDN, nameRefused(ASCII_NAMES, "b\u00FCcher.example"));
        assertEquals(HostNameConstraintException.Constraint.ALLOW_IDN, nameRefused(ASCII_NAMES, "xn--bcher-kva.example"));
        assertEquals(HostSyntaxException.Reason.TRAILING_DOT,
                assertThrows(HostSyntaxException.class, () -> ASCII_NAMES.parse("example.com.")).reason());
        assertFalse(ASCII_NAMES.allowIdn());
    }

    @Test
    void aHostNameConstraintCarriesTheNameRefused() {
        HostNameConstraintException thrown = assertThrows(HostNameConstraintException.class,
                () -> ASCII_NAMES.parse("xn--bcher-kva.example"));
        assertEquals(HostName.parse("b\u00FCcher.example"), thrown.hostName());
        assertEquals(Optional.of(HostNameConstraintException.Constraint.ALLOW_IDN),
                ASCII_NAMES.violation(HostName.parse("b\u00FCcher.example")));
        assertEquals(Optional.empty(), ASCII_NAMES.violation(HostName.parse("example.com")));
        assertThrows(NullPointerException.class, () -> ASCII_NAMES.violation(null));
    }

    @Test
    void theReadyMadeHostNameParserSetsNoOption() {
        assertTrue(HostNameParser.ANY.allowIdn());
        assertEquals(HostName.parse("b\u00FCcher.example"), HostNameParser.ANY.parse("xn--bcher-kva.example"));
        assertTrue(HostName.parser().allowIdn(false).allowIdn(true).build().allowIdn());
    }

    @Test
    void aReferenceIsJudgedRelativeThenSchemeThenFragment() {
        assertEquals(IriConstraintException.Constraint.ALLOW_RELATIVE, refRefused(WEB, "foo/bar#x"));
        assertEquals(IriConstraintException.Constraint.SCHEMES, refRefused(WEB, "ftp://example.com/#x"));
        assertEquals(IriConstraintException.Constraint.ALLOW_FRAGMENT, refRefused(WEB, "https://example.com/#x"));
        assertEquals(IriConstraintException.Constraint.ALLOW_FRAGMENT, refRefused(WEB, "https://example.com/#"));
        assertEquals(Iri.parse("https://example.com/a?b", Iri.Grammar.URI), WEB.parse("https://example.com/a?b"));
    }

    /** RFC 3986 §3.1: a scheme is compared without ASCII case, and a reference with no scheme is outside a list. */
    @Test
    void aSchemeIsComparedWithoutCaseAndNoSchemeIsOutsideTheList() {
        assertTrue(WEB.isValid("HTTP://example.com/"));
        assertTrue(WEB.isValid("https://example.com/"));
        assertTrue(WEB.isValid("hTtPs://example.com/"));
        assertEquals(IriConstraintException.Constraint.SCHEMES, refRefused(WEB_REFERENCE, "foo/bar"));
        assertEquals(IriConstraintException.Constraint.SCHEMES, refRefused(WEB_REFERENCE, "http://a.example/"));
        assertEquals(List.of("http", "HTTPS"), WEB.schemes());
    }

    @Test
    void aReferenceConstraintCarriesTheReferenceRefused() {
        IriConstraintException thrown = assertThrows(IriConstraintException.class,
                () -> WEB.parse("ftp://example.com/"));
        assertEquals(Iri.parse("ftp://example.com/", Iri.Grammar.URI), thrown.iri());
        assertEquals(Optional.of(IriConstraintException.Constraint.ALLOW_RELATIVE),
                WEB.violation(Iri.parse("foo", Iri.Grammar.URI)));
        assertEquals(Optional.empty(), WEB.violation(Iri.parse("http://h/", Iri.Grammar.URI)));
        assertThrows(NullPointerException.class, () -> WEB.violation(null));
    }

    @Test
    void theGrammarIsTheEntryPointsAndNotAnOption() {
        assertEquals(Iri.Grammar.URI, WEB.grammar());
        assertEquals(Iri.Grammar.IRI, WEB_REFERENCE.grammar());
        assertEquals(IriSyntaxException.Reason.NON_ASCII, assertThrows(IriSyntaxException.class,
                () -> IriReferenceParser.URI_REFERENCE.parse("https://example.com/caf\u00E9")).reason());
        assertEquals("https://example.com/caf\u00E9",
                IriReferenceParser.IRI_REFERENCE.parse("https://example.com/caf\u00E9").text());
    }

    @Test
    void theReadyMadeReferenceParsersSetNoOption() {
        for (IriReferenceParser parser : List.of(IriReferenceParser.URI_REFERENCE, IriReferenceParser.IRI_REFERENCE)) {
            assertEquals(List.of(), parser.schemes());
            assertTrue(parser.allowRelative() && parser.allowFragment());
            assertTrue(parser.isValid("foo/bar#x"));
            assertTrue(parser.isValid("ftp://example.com/#"));
        }
        assertSame(Iri.Grammar.URI, IriReferenceParser.URI_REFERENCE.grammar());
        assertSame(Iri.Grammar.IRI, IriReferenceParser.IRI_REFERENCE.grammar());
    }

    @Test
    void anOptionGivenTwiceIsTheSecondAndAnEmptyListAdmitsNoSchemeAndBuildsNoParser() {
        IriReferenceParser parser = Iri.uriParser().schemes(List.of("ftp")).schemes(List.of("gopher"))
                .allowRelative(false).allowRelative(true).build();
        assertEquals(List.of("gopher"), parser.schemes());
        assertTrue(parser.isValid("gopher://h/") && !parser.isValid("ftp://h/"));
        assertEquals(List.of(), Iri.uriParser().build().schemes());
        assertEquals("schemes is empty, so the parser would admit nothing", assertThrows(
                IllegalArgumentException.class, () -> Iri.uriParser().schemes(List.of()).build()).getMessage());
        assertThrows(NullPointerException.class, () -> Iri.uriParser().schemes(Arrays.asList("http", null)));
    }

    /** Each throwing entry point beside its two forms that do not throw, over every text. */
    private record EntryPoint(String name, Function<String, ?> parse, Function<String, Optional<?>> tryParse,
            Predicate<String> isValid) {
    }

    private static List<EntryPoint> entryPoints() {
        List<EntryPoint> points = new ArrayList<>(List.of(
                new EntryPoint("HostName", HostName::parse, HostName::tryParse, HostName::isValid),
                new EntryPoint("Host", Host::parse, Host::tryParse, Host::isValid),
                new EntryPoint("MacAddress", text -> List.of(MacAddress.parseEui48(text)),
                        text -> MacAddress.tryParseEui48(text).map(List::of), MacAddress::isEui48),
                new EntryPoint("MacAddress EUI-64", text -> List.of(MacAddress.parseEui64(text)),
                        text -> MacAddress.tryParseEui64(text).map(List::of), MacAddress::isEui64),
                new EntryPoint("HostNameParser.ANY", HostNameParser.ANY::parse, HostNameParser.ANY::tryParse,
                        HostNameParser.ANY::isValid),
                new EntryPoint("ASCII_NAMES", ASCII_NAMES::parse, ASCII_NAMES::tryParse, ASCII_NAMES::isValid)));
        for (Iri.Grammar grammar : Iri.Grammar.values()) {
            points.add(new EntryPoint("Iri " + grammar, text -> Iri.parse(text, grammar),
                    text -> Iri.tryParse(text, grammar), text -> Iri.isValid(text, grammar)));
        }
        for (IriReferenceParser parser : List.of(IriReferenceParser.URI_REFERENCE, IriReferenceParser.IRI_REFERENCE,
                WEB, WEB_REFERENCE)) {
            points.add(new EntryPoint("IriReferenceParser " + parser.grammar() + " " + parser.schemes(),
                    parser::parse, parser::tryParse, parser::isValid));
        }
        return points;
    }

    @Test
    void theFormsThatDoNotThrowAgreeWithParse() {
        for (EntryPoint point : entryPoints()) {
            for (String text : TEXTS) {
                String context = point.name() + " " + text;
                Object parsed;
                try {
                    parsed = point.parse().apply(text);
                } catch (IllegalArgumentException refused) {
                    assertEquals(Optional.empty(), point.tryParse().apply(text), context);
                    assertFalse(point.isValid().test(text), context);
                    continue;
                }
                Object tried = point.tryParse().apply(text).orElseThrow();
                if (parsed instanceof List<?> octets) {
                    assertTrue(Arrays.equals((byte[]) octets.getFirst(), (byte[]) ((List<?>) tried).getFirst()),
                            context);
                } else {
                    assertEquals(parsed, tried, context);
                }
                assertTrue(point.isValid().test(text), context);
            }
        }
    }
}
