package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * {@link Iri#fromJavaUri} gives the reference whose {@link Iri#toJavaUri} is equal to the {@code URI} it was given,
 * and refuses, with the grammar's reason, a {@code URI} that no text under the grammar reads back to.
 */
class IriFromJavaUriTest {

    private static URI uri(String scheme, String userInfo, String host, String path, String query, String fragment) {
        try {
            return new URI(scheme, userInfo, host, -1, path, query, fragment);
        } catch (URISyntaxException e) {
            throw new AssertionError(e);
        }
    }

    /** A {@code URI}, then each grammar's text for it, or the reason it refuses it. */
    static Stream<Arguments> table() {
        IriSyntaxException.Reason nonAscii = IriSyntaxException.Reason.NON_ASCII;
        return Stream.of(
                Arguments.of(URI.create("https://example.com/a?b=c#d"), "https://example.com/a?b=c#d",
                        "https://example.com/a?b=c#d"),
                Arguments.of(uri("http", null, "example.com", "/\u00E9", null, null), nonAscii,
                        "http://example.com/\u00E9"),
                Arguments.of(URI.create("http://b\u00FCcher.example/"), nonAscii, "http://b\u00FCcher.example/"),
                Arguments.of(uri("http", "\u00E9", "example.com", "/", "q=\u00E9", "\u00FC"), nonAscii,
                        "http://\u00E9@example.com/?q=\u00E9#\u00FC"),
                Arguments.of(URI.create("http://example.com/\u65E5\u672C"), nonAscii,
                        "http://example.com/\u65E5\u672C"),
                Arguments.of(uri("http", null, "example.com", "/a b[c]", null, null),
                        "http://example.com/a%20b%5Bc%5D", "http://example.com/a%20b%5Bc%5D"),
                Arguments.of(URI.create("http://example.com/a%C3%A9%c3%a9"), "http://example.com/a%C3%A9%c3%a9",
                        "http://example.com/a%C3%A9%c3%a9"),
                Arguments.of(uri("http", null, "example.com", "/a%C3%A9", null, null),
                        "http://example.com/a%25C3%25A9", "http://example.com/a%25C3%25A9"),
                Arguments.of(uri("http", null, "example.com", "/a\u3000b\u00A0", null, null),
                        "http://example.com/a%E3%80%80b%C2%A0", "http://example.com/a%E3%80%80b%C2%A0"),
                Arguments.of(URI.create("mailto:a@b"), "mailto:a@b", "mailto:a@b"),
                Arguments.of(URI.create("urn:\u00E9"), nonAscii, "urn:\u00E9"),
                Arguments.of(URI.create("a/b?c"), "a/b?c", "a/b?c"),
                Arguments.of(URI.create(""), "", ""),
                Arguments.of(URI.create("#f"), "#f", "#f"),
                Arguments.of(URI.create("http://example.com"), "http://example.com", "http://example.com"),
                Arguments.of(URI.create("http://[::1]:8080/"), "http://[::1]:8080/", "http://[::1]:8080/"),
                Arguments.of(URI.create("http://a_b/"), "http://a_b/", "http://a_b/"),
                Arguments.of(URI.create("http://e/?\uE000"), nonAscii, "http://e/?\uE000"),
                Arguments.of(URI.create("http://[fe80::1%eth0]/"), IriSyntaxException.Reason.IPV6_ADDRESS,
                        IriSyntaxException.Reason.IPV6_ADDRESS),
                Arguments.of(URI.create("http://[fe80::1%25eth0]/"), IriSyntaxException.Reason.IPV6_ADDRESS,
                        IriSyntaxException.Reason.IPV6_ADDRESS),
                Arguments.of(URI.create("http://e/\uE000"), nonAscii, IriSyntaxException.Reason.PRIVATE_USE),
                Arguments.of(URI.create("http://e/\uFFFE"), nonAscii, IriSyntaxException.Reason.NOT_UCSCHAR),
                Arguments.of(URI.create("http://a:b/"), IriSyntaxException.Reason.PORT,
                        IriSyntaxException.Reason.PORT),
                Arguments.of(URI.create("http://e/?a[b]"), IriSyntaxException.Reason.CHARACTER,
                        IriSyntaxException.Reason.CHARACTER));
    }

    @ParameterizedTest
    @MethodSource("table")
    void eachGrammarGivesTheTextOrItsRefusal(URI uri, Object underUri, Object underIri) {
        converts(uri, Iri.Grammar.URI, underUri);
        converts(uri, Iri.Grammar.IRI, underIri);
    }

    private static void converts(URI uri, Iri.Grammar grammar, Object expected) {
        String context = grammar + " " + uri;
        if (expected instanceof String text) {
            Iri value = Iri.fromJavaUri(uri, grammar);
            assertEquals(text, value.text(), context);
            assertEquals(uri, value.toJavaUri(), context);
            assertEquals(Optional.of(value), Iri.tryFromJavaUri(uri, grammar), context);
        } else {
            IriConversionException refused = assertThrows(IriConversionException.class,
                    () -> Iri.fromJavaUri(uri, grammar), context);
            assertEquals(expected, refused.getCause().reason(), context);
            assertSame(uri, refused.javaUri(), context);
            assertEquals(grammar, refused.grammar(), context);
            assertTrue(Iri.tryFromJavaUri(uri, grammar).isEmpty(), context);
        }
    }

    /**
     * The evidence for refusing rather than percent-encoding: {@code URI.equals} holds a character and its escaped
     * octets apart, so the US-ASCII spelling {@link URI#toASCIIString()} gives reads back to another {@code URI}.
     */
    @Test
    void thePercentEncodingOfACharacterIsAnotherJavaUri() {
        for (URI uri : List.of(uri("http", null, "example.com", "/\u00E9", null, null),
                URI.create("http://b\u00FCcher.example/"), URI.create("urn:\u00E9"))) {
            URI encoded = URI.create(uri.toASCIIString());
            assertNotEquals(uri, encoded, uri.toString());
            assertTrue(Iri.isValid(encoded.toString(), Iri.Grammar.URI), encoded.toString());
        }
        assertEquals("http://b%C3%BCcher.example/", URI.create("http://b\u00FCcher.example/").toASCIIString());
    }

    @Test
    void theRefusalNamesTheUriAndTheGrammar() {
        IriConversionException refused = assertThrows(IriConversionException.class,
                () -> Iri.fromJavaUri(URI.create("http://example.com/\u00E9"), Iri.Grammar.URI));
        assertEquals("\"http://example.com/\u00E9\" is not a URI (RFC 3986): it has U+00E9 at index 19, beyond the "
                + "US-ASCII of a URI (RFC 3986 \u00A72)", refused.getMessage());
        assertEquals(19, refused.getCause().index());
    }

    @Test
    void nullIsRefusedAtEntry() {
        assertThrows(NullPointerException.class, () -> Iri.fromJavaUri(null, Iri.Grammar.URI));
        assertThrows(NullPointerException.class, () -> Iri.tryFromJavaUri(null, Iri.Grammar.IRI));
        assertThrows(NullPointerException.class, () -> Iri.fromJavaUri(URI.create("a:b"), null));
        assertThrows(NullPointerException.class, () -> Iri.tryFromJavaUri(URI.create("a:b"), null));
    }

    private static final String[] SCHEMES = {null, "http", "urn", "Mailto"};
    private static final String[] HOSTS = {null, "example.com", "EXAMPLE.com", "a_b", "[::1]", "[fe80::1%eth0]",
        "192.0.2.1", "b\u00FCcher.example", "", "[v1.x]"};
    private static final String[] PIECES = {"a", "/", "\u00E9", "e\u0301", "\u3000", "\u00A0", " ", "%41", "%c3%a9",
        "%", "[", "]", ":", "@", "?", "#", "\uE000", "\uFFFE", "\u65E5", "\uD83D\uDE00", "\u200B", "\u00AD", "!",
        "~", "\u0085", "\u2028", "{", "|", "^", "`", "\"", "<", "\\"};

    private static String pieces(Random random, int most) {
        StringBuilder out = new StringBuilder();
        for (int i = random.nextInt(most + 1); i > 0; i--) {
            out.append(PIECES[random.nextInt(PIECES.length)]);
        }
        return out.toString();
    }

    /** A {@code URI} from components through each of its constructors, or null where {@code URI} refuses them. */
    private static URI fuzzed(Random random) {
        String scheme = SCHEMES[random.nextInt(SCHEMES.length)];
        String host = HOSTS[random.nextInt(HOSTS.length)];
        String path = pieces(random, 4);
        String query = random.nextBoolean() ? null : pieces(random, 3);
        String fragment = random.nextBoolean() ? null : pieces(random, 3);
        try {
            return switch (random.nextInt(4)) {
                case 0 -> new URI(scheme, random.nextBoolean() ? null : pieces(random, 2), host, -1,
                        host == null || path.startsWith("/") ? path : "/" + path, query, fragment);
                case 1 -> new URI(scheme, host == null ? null : host + (random.nextBoolean() ? "" : ":8"),
                        host == null || path.startsWith("/") ? path : "/" + path, query, fragment);
                case 2 -> new URI(scheme == null ? "s" : scheme, pieces(random, 4), fragment);
                default -> new URI((scheme == null ? "" : scheme + ":") + (host == null ? "" : "//" + host) + path
                        + (query == null ? "" : "?" + query) + (fragment == null ? "" : "#" + fragment));
            };
        } catch (URISyntaxException e) {
            return null;
        }
    }

    /**
     * Over {@code URI}s built from components, each grammar either gives the reference whose {@code toJavaUri} is equal
     * to the {@code URI}, or refuses it, both forms agreeing; the URI grammar admits only what the IRI grammar admits
     * as the same text; and what the URI grammar refuses for a character beyond US-ASCII, its percent-encoding does
     * not read back to.
     */
    @Test
    void theRoundTripIsEqualWhereverTheConversionSucceeds() {
        Random random = new Random(1280);
        int converted = 0;
        int refused = 0;
        for (int n = 0; n < 50_000; n++) {
            URI uri = fuzzed(random);
            if (uri == null) {
                continue;
            }
            Optional<Iri> asUri = Optional.empty();
            for (Iri.Grammar grammar : Iri.Grammar.values()) {
                String context = grammar + " " + uri;
                Optional<Iri> tried = Iri.tryFromJavaUri(uri, grammar);
                if (tried.isPresent()) {
                    converted++;
                    Iri value = Iri.fromJavaUri(uri, grammar);
                    assertEquals(tried.get(), value, context);
                    assertEquals(uri, value.toJavaUri(), context);
                    assertEquals(uri.toString(), value.text(), context);
                    assertEquals(Iri.parse(value.text(), grammar), value, context);
                } else {
                    refused++;
                    IriConversionException thrown = assertThrows(IriConversionException.class,
                            () -> Iri.fromJavaUri(uri, grammar), context);
                    assertFalse(Iri.isValid(uri.toString(), grammar), context);
                    if (grammar == Iri.Grammar.URI
                            && thrown.getCause().reason() == IriSyntaxException.Reason.NON_ASCII) {
                        assertNotEquals(uri, URI.create(uri.toASCIIString()), context);
                    }
                }
                if (grammar == Iri.Grammar.URI) {
                    asUri = tried;
                } else if (asUri.isPresent()) {
                    assertEquals(asUri, tried, context);
                }
            }
        }
        assertTrue(converted > 10_000 && refused > 10_000, converted + " converted, " + refused + " refused");
    }
}
