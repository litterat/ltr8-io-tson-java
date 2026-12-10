package io.ltr8.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The reference recogniser, a refusal a value, accepts exactly what {@link LegacyIriGrammar} -- the same
 * productions, throwing at each -- accepts under each grammar, splits it into the same components, and refuses with
 * the same message and index. One difference is deliberate: under the URI grammar the recogniser refuses the first
 * character beyond US-ASCII before anything else, where the oracle reaches one only in its component. Characters
 * beyond ASCII are escapes.
 */
class IriEquivalenceTest {

    private static final String[] FRAGMENTS = {"http", "a", "B", "1", "+", "-", ".", ":", "//", "/", "?", "#", "@",
        "[", "]", "::1", "1::2::3", "v1.x", "V7.a:b", "v1", "vz.x", "%", "%2", "%41", "%zz", " ", "^", "\"", "!", "~",
        "_", "127.0.0.1", "256.1.1.1", ":80", ":8a", "x:y", "\u00E9", "\u4F8B", "\uE000", "\uFDD0", "\uFFFE", "\uD800",
        "\uD83D\uDE00", "\u00A0", "\u3000", "%25eth0", "example.com", "u:p"};

    private static final List<String> KNOWN = List.of("http://a:b/", "1a:b", "http://[::1/", "http://[::1]x/",
            "http://[1::2::3]/", "http://[v1]/", "a:b/%4", "http://example.com/a b", "http://u^@h/", "a:b?q^",
            "a:b#f#", "http://h^/", "https://example.com/caf\u00E9", "a b\u00E9", "a\u00E9:x", "//[::1]\u00E9",
            "//[\u00E9]", "//a:\u00E9", "https://\u4F8B\u3048.test/\u6CE8\u6587.tn?q=\u00E9#\u00E9", "http://h/\uE000",
            "http://h/#\uE000", "http://h/\uFFFE", "http://[v1.\u00E9]/", "https://", "a:", "a:?", "", "#", "?",
            "//", "///", "http://[V1.x:y]/", "http://a:/", "urn:isbn:0451450523", "/local/orders.tn",
            "https://example.com/a?k=\uE000", "http://[::1]/\uD800");

    @Test
    void theTextsTheReferenceTestsUse() {
        KNOWN.forEach(IriEquivalenceTest::agree);
    }

    @Test
    void fuzzedTextsOfReferenceFragments() {
        Random random = new Random(1260);
        for (int n = 0; n < 200_000; n++) {
            StringBuilder text = new StringBuilder();
            int parts = random.nextInt(9);
            for (int i = 0; i < parts; i++) {
                text.append(FRAGMENTS[random.nextInt(FRAGMENTS.length)]);
            }
            agree(text.toString());
        }
    }

    private static void agree(String text) {
        agree(text, Iri.Grammar.URI);
        agree(text, Iri.Grammar.IRI);
    }

    private static void agree(String text, Iri.Grammar grammar) {
        String context = grammar + " " + text;
        Iri expected;
        try {
            expected = new LegacyIriGrammar(text, grammar == Iri.Grammar.IRI).reference();
        } catch (LegacyIriGrammar.Refused refused) {
            IriSyntaxException thrown = refusal(text, grammar);
            int beyondAscii = firstBeyondAscii(text);
            if (grammar == Iri.Grammar.URI && beyondAscii >= 0) {
                assertEquals(IriSyntaxException.Reason.NON_ASCII, thrown.reason(), context);
                assertEquals(beyondAscii, thrown.index(), context);
            } else {
                assertEquals(refused.getMessage(), thrown.getMessage(), context);
                assertEquals(refused.index, thrown.index(), context);
            }
            assertFalse(Iri.isValid(text, grammar), context);
            assertTrue(Iri.tryParse(text, grammar).isEmpty(), context);
            return;
        }
        Iri value = Iri.parse(text, grammar);
        assertEquals(List.of(expected.text(), expected.scheme(), expected.authority(), expected.path(),
                expected.query(), expected.fragment()), List.of(value.text(), value.scheme(), value.authority(),
                value.path(), value.query(), value.fragment()), context);
        assertTrue(Iri.isValid(text, grammar), context);
        assertEquals(value, Iri.tryParse(text, grammar).orElseThrow(), context);
    }

    private static IriSyntaxException refusal(String text, Iri.Grammar grammar) {
        try {
            Iri.parse(text, grammar);
        } catch (IriSyntaxException thrown) {
            return thrown;
        }
        return fail("accepted, and the oracle refuses: " + grammar + " " + text);
    }

    private static int firstBeyondAscii(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) > 0x7F) {
                return i;
            }
        }
        return -1;
    }
}
