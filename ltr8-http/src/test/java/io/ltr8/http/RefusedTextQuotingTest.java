package io.ltr8.http;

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

    @Test
    void aCallersMisuseIsQuotedByTheSameRule() {
        assertEquals("types holds \"\\u0007" + "a".repeat(Quoting.BOUND - 1) + "...\", which is not an RFC 6838 name",
                assertThrows(IllegalArgumentException.class, () -> MediaType.parser().types(LONG).build())
                        .getMessage());
    }

    private static boolean escapedCategory(int codePoint) {
        return switch (Character.getType(codePoint)) {
            case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
                    Character.SURROGATE -> true;
            default -> false;
        };
    }

    private static List<String> messages(String text) {
        return List.of(assertThrows(MediaTypeSyntaxException.class, () -> MediaType.parse(text)).getMessage(),
                assertThrows(IllegalArgumentException.class, () -> MediaType.parser().types(text).build())
                        .getMessage(),
                assertThrows(IllegalArgumentException.class, () -> MediaType.parser().suffixes(text).build())
                        .getMessage(),
                assertThrows(IllegalArgumentException.class, () -> MediaType.of(text, 0, text.length(), 0, 1))
                        .getMessage());
    }
}
