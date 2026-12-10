package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * {@link Iri#toJavaUri} gives the {@code URI} {@link LegacyJavaUri}'s conversion for the grammar a reference was read
 * under gives, and refuses what it refuses with the same reason, so one conversion serves both grammars. Characters
 * beyond ASCII are escapes.
 */
class JavaUriConversionTest {

    private static final List<String> TABLE = List.of(
            "https://example.com/a/b?x=1#frag", "urn:isbn:0451450523", "/local/orders.tn", "", "#", "?q",
            "mailto:a@example.com", "http://[::1]:8080/", "http://u:p@h:80/p",
            "https://\u4F8B\u3048.test/\u6CE8\u6587.tn?q=\u00E9#\u00E9", "https://example.com/a?k=\uE000",
            "https://a.example/\uD83D\uDE00", "https://example.com/%E3%80%80",
            "https://", "a:", "http://[v7.abc]/", "http://[V1.x:y]/", "https://?q=1", "http://a:/", "a:?",
            "//", "///", "http://[v7.abc]/\u3000", "a:\u00A0", "https://\u3000/");

    /** Every {@code ucschar} {@code java.net.URI} reads as a space -- U+00A0, U+2000-U+200A, U+2028, U+3000... */
    private static List<Integer> spaceUcschars() {
        List<Integer> found = new ArrayList<>();
        for (int c = 0x80; c <= Character.MAX_CODE_POINT; c++) {
            if (Iri.isUcschar(c) && Character.isSpaceChar(c)) {
                found.add(c);
            }
        }
        return found;
    }

    @Test
    void theSpaceUcscharsIncludeEachSeparatorClass() {
        List<Integer> spaces = spaceUcschars();
        for (int c : new int[] {0x00A0, 0x1680, 0x2000, 0x200A, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000}) {
            assertTrue(spaces.contains(c), Integer.toHexString(c));
        }
    }

    @Test
    void theTableAgreesWithTheLegacyConversions() {
        TABLE.forEach(JavaUriConversionTest::agree);
    }

    @Test
    void eachSpaceUcscharAgreesInEveryComponentItMayStandIn() {
        for (int c : spaceUcschars()) {
            String s = Character.toString(c);
            for (String text : List.of("https://example.com/a" + s + "b", "https://example.com/?q=" + s,
                    "https://example.com/#" + s, "https://a" + s + "b.example/", "a:" + s, s + "/x",
                    "https://example.com/" + s + "\u00E9" + s, "http://[v7.abc]/" + s)) {
                agree(text);
            }
        }
    }

    @Test
    void theTextsTheReferenceTestsUse() {
        IriEquivalenceTest.KNOWN.forEach(JavaUriConversionTest::agree);
    }

    @Test
    void fuzzedTextsOfReferenceFragments() {
        Random random = new Random(1263);
        for (int n = 0; n < 50_000; n++) {
            StringBuilder text = new StringBuilder();
            int parts = random.nextInt(9);
            for (int i = 0; i < parts; i++) {
                text.append(IriEquivalenceTest.FRAGMENTS[random.nextInt(IriEquivalenceTest.FRAGMENTS.length)]);
            }
            agree(text.toString());
        }
    }

    /** A URI-grammar value is US-ASCII, so the IRI conversion's percent-encoding never touches it. */
    @Test
    void theIriConversionIsTheUriConversionOnAUriGrammarValue() {
        List<String> texts = new ArrayList<>(TABLE);
        texts.addAll(IriEquivalenceTest.KNOWN);
        for (String text : texts) {
            Optional<Iri> value = Iri.tryParse(text, Iri.Grammar.URI);
            if (value.isPresent()) {
                assertEquals(legacy(LegacyJavaUri::uriGrammar, value.get()),
                        legacy(LegacyJavaUri::iriGrammar, value.get()), text);
            }
        }
    }

    @Test
    void aRefusalCarriesTheReferenceAndWhatJavaNetUriSaid() {
        Iri value = Iri.parse("http://[v7.abc]/\u3000", Iri.Grammar.IRI);
        JavaUriConversionException refused = assertThrows(JavaUriConversionException.class, value::toJavaUri);
        assertSame(value, refused.iri());
        assertEquals("Malformed IPv6 address", refused.reason());
        assertEquals(refused.reason(), refused.getCause().getReason());
        assertEquals("http://[v7.abc]/%E3%80%80", refused.getCause().getInput());
        assertEquals(8, refused.getCause().getIndex());
        assertEquals("\"http://[v7.abc]/\\u3000\" cannot be held by java.net.URI: Malformed IPv6 address",
                refused.getMessage());
        assertTrue(value.tryToJavaUri().isEmpty());
    }

    @Test
    void aValueWithNoSpaceUcscharIsGivenToJavaNetUriAsWritten() {
        Iri value = Iri.parse("https://\u4F8B\u3048.test/\u6CE8\u6587.tn", Iri.Grammar.IRI);
        assertEquals(value.text(), value.toJavaUri().toString());
        assertEquals("https://example.com/a%C2%A0b%E2%80%A8",
                Iri.parse("https://example.com/a\u00A0b\u2028", Iri.Grammar.IRI).toJavaUri().toString());
    }

    private static void agree(String text) {
        agree(text, Iri.Grammar.URI, LegacyJavaUri::uriGrammar);
        agree(text, Iri.Grammar.IRI, LegacyJavaUri::iriGrammar);
    }

    private static void agree(String text, Iri.Grammar grammar, Function<Iri, URI> oracle) {
        Optional<Iri> read = Iri.tryParse(text, grammar);
        if (read.isEmpty()) {
            return;
        }
        Iri value = read.get();
        String context = grammar + " " + text;
        String expected = legacy(oracle, value);
        String actual;
        try {
            actual = value.toJavaUri().toString();
        } catch (JavaUriConversionException e) {
            actual = REFUSED + e.reason() + ")";
            assertSame(value, e.iri(), context);
        }
        assertEquals(expected, actual, context);
        Optional<URI> tried = value.tryToJavaUri();
        if (expected.startsWith(REFUSED)) {
            assertTrue(tried.isEmpty(), context);
        } else {
            assertEquals(expected, tried.orElseThrow().toString(), context);
        }
    }

    private static final String REFUSED = "java.net.URI cannot hold it (";

    /** The oracle's {@code URI} as its text, since {@code URI.equals} ignores some case; or its refusal's message. */
    private static String legacy(Function<Iri, URI> oracle, Iri value) {
        try {
            return oracle.apply(value).toString();
        } catch (IllegalArgumentException e) {
            if (e.getCause() == null) {
                return fail("not a refusal by java.net.URI", e);
            }
            return e.getMessage();
        }
    }
}
