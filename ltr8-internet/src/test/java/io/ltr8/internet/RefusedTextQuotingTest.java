package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** {@link Quoting}'s rule, held through the messages of this library's refusals. */
class RefusedTextQuotingTest {

    /**
     * One character of each escaped category -- Cc (U+0007, U+0085), Cf (U+200B, U+E0001), Zl, Zp, and Cs (a lone
     * high and a lone low surrogate) -- then the Hangul fillers, which are Lo, and U+00E9.
     */
    private static final String MIXED = "\u0007\u0085\u200B\uDB40\uDC01\u2028\u2029\uD800\u115F\u3164\uFFA0"
            + "\uDC00\u00E9";

    private static final String QUOTED = "\"\\u0007\\u0085\\u200B\\u{E0001}\\u2028\\u2029\\uD800\u115F\u3164\uFFA0"
            + "\\uDC00\u00E9\"";

    private static final String LONG = "\u0007" + "a".repeat(1 << 20);

    @Test
    void aRefusedTextIsQuotedWithEachControlFormatSeparatorAndSurrogateEscaped() {
        for (String message : messages(MIXED)) {
            assertTrue(message.contains(QUOTED), message);
            assertTrue(message.codePoints().noneMatch(RefusedTextQuotingTest::escapedCategory), message);
        }
    }

    @Test
    void aLongRefusedTextIsQuotedToItsBound() {
        for (String message : messages(LONG)) {
            assertTrue(message.contains("\"\\u0007" + "a".repeat(Quoting.BOUND - 1) + "...\""), message);
            assertTrue(message.length() < 400, message);
        }
    }

    @Test
    void theBoundCountsCodePointsAndCutsNoPair() {
        assertEquals("\"" + "a".repeat(40) + "\"", Quoting.quote("a".repeat(40)));
        assertEquals("\"" + "a".repeat(39) + "\uD83D\uDE00...\"", Quoting.quote("a".repeat(39) + "\uD83D\uDE00b"));
        assertEquals("\"\\u0022\\u005C'\"", Quoting.quote("\"\\'"));
    }

    private static boolean escapedCategory(int codePoint) {
        return switch (Character.getType(codePoint)) {
            case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
                    Character.SURROGATE -> true;
            default -> false;
        };
    }

    @Test
    void aLabelADetailQuotesIsQuotedByTheSameRule() {
        String message = assertThrows(HostSyntaxException.class, () -> HostName.parse("x.a\u0007b")).getMessage();
        assertTrue(message.contains("has the label \"a\\u0007b\", which holds \"\\u0007\""), message);
        message = assertThrows(HostSyntaxException.class, () -> HostName.parse(LONG.substring(1) + ".x")).getMessage();
        assertTrue(message.contains("has the label \"" + "a".repeat(Quoting.BOUND) + "...\""), message);
        assertTrue(message.length() < 400, message);
    }

    private static List<String> messages(String text) {
        return List.of(
                assertThrows(IriSyntaxException.class, () -> Iri.parse(text, Iri.Grammar.IRI)).getMessage(),
                assertThrows(MailboxSyntaxException.class, () -> Mailbox.parse(text)).getMessage(),
                assertThrows(InternetAddressSyntaxException.class, () -> InternetAddress.parseIpv4(text)).getMessage(),
                assertThrows(MacAddressSyntaxException.class, () -> MacAddress.parseEui48(text)).getMessage());
    }
}
