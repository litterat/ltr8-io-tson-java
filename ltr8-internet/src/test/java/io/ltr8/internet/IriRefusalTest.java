package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.internet.Iri.Grammar;
import io.ltr8.internet.IriSyntaxException.Reason;
import java.util.EnumSet;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Every reason a reference is refused for, with its index. A literal's characters beyond ASCII are escapes. */
class IriRefusalTest {

    private record Refusal(Grammar grammar, String text, Reason reason, int index) {
    }

    private static final List<Refusal> REFUSALS = List.of(
            new Refusal(Grammar.URI, "a b\u00E9", Reason.NON_ASCII, 3),
            new Refusal(Grammar.URI, "a\u00E9:x", Reason.NON_ASCII, 1),
            new Refusal(Grammar.URI, "http://[::1/\u00E9", Reason.NON_ASCII, 12),
            new Refusal(Grammar.URI, "http://h^/", Reason.CHARACTER, 8),
            new Refusal(Grammar.IRI, "a:b#f#", Reason.CHARACTER, 5),
            new Refusal(Grammar.URI, "a:b/%4", Reason.PERCENT_ENCODING, 4),
            new Refusal(Grammar.IRI, "http://h/\uE000", Reason.PRIVATE_USE, 9),
            new Refusal(Grammar.IRI, "http://h/\uFDD0", Reason.NOT_UCSCHAR, 9),
            new Refusal(Grammar.IRI, "http://h/\uD800", Reason.NOT_UCSCHAR, 9),
            new Refusal(Grammar.URI, "http://[::1/", Reason.UNCLOSED_IP_LITERAL, 7),
            new Refusal(Grammar.URI, "http://[::1]x/", Reason.AFTER_IP_LITERAL, 12),
            new Refusal(Grammar.URI, "http://[1::2::3]/", Reason.IPV6_ADDRESS, 8),
            new Refusal(Grammar.IRI, "http://[v1]/", Reason.IP_FUTURE, 8),
            new Refusal(Grammar.URI, "http://a:b/", Reason.PORT, 9),
            new Refusal(Grammar.URI, "1a:b", Reason.COLON_IN_FIRST_SEGMENT, 2));

    @Test
    void eachRefusalHasItsReasonAndIndex() {
        assertAll(REFUSALS.stream().map(refusal -> () -> {
            IriSyntaxException thrown = assertThrows(IriSyntaxException.class,
                    () -> Iri.parse(refusal.text(), refusal.grammar()));
            assertEquals(List.of(refusal.reason(), refusal.index()), List.of(thrown.reason(), thrown.index()),
                    refusal.text());
            assertEquals(refusal.text(), thrown.text());
            assertEquals(Quoting.quote(refusal.text()) + " " + thrown.detail(), thrown.getMessage());
        }));
    }

    @Test
    void everyReasonIsReached() {
        assertEquals(EnumSet.allOf(Reason.class),
                EnumSet.copyOf(REFUSALS.stream().map(Refusal::reason).collect(Collectors.toSet())));
    }

    /** RFC 3986 §2: under the URI grammar the first character beyond US-ASCII is said before anything else. */
    @Test
    void aUriSaysItsFirstCharacterBeyondAsciiFirst() {
        IriSyntaxException thrown = assertThrows(IriSyntaxException.class,
                () -> Iri.parse("http://[::1]x/\u00E9\u00E8", Grammar.URI));
        assertEquals(List.of(Reason.NON_ASCII, 14), List.of(thrown.reason(), thrown.index()));
        assertEquals(Reason.AFTER_IP_LITERAL, assertThrows(IriSyntaxException.class,
                () -> Iri.parse("http://[::1]x/\u00E9\u00E8", Grammar.IRI)).reason());
    }

    @Test
    void aGrammarIsRequired() {
        assertThrows(NullPointerException.class, () -> Iri.parse("a:b", null));
        assertThrows(NullPointerException.class, () -> Iri.tryParse(null, Grammar.URI));
    }
}
