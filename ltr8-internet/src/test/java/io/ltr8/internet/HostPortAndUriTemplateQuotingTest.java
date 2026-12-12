package io.ltr8.internet;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** {@code RefusedTextQuotingTest}'s rule held through the messages of a host and port's and a template's refusals. */
class HostPortAndUriTemplateQuotingTest {

    /** One character of each escaped category, then the Hangul fillers, which are Lo, and U+00E9. */
    private static final String MIXED = "\u0007\u0085\u200B\uDB40\uDC01\u2028\u2029\uD800\u115F\u3164\uFFA0"
            + "\uDC00\u00E9";

    private static final String QUOTED = "\"\\u0007\\u0085\\u200B\\u{E0001}\\u2028\\u2029\\uD800\u115F\u3164\uFFA0"
            + "\\uDC00\u00E9\"";

    private static final String LONG = "\u0007" + "a".repeat(1 << 20);

    @Test
    void aRefusedTextIsQuotedWithEachControlFormatSeparatorAndSurrogateEscaped() {
        for (String message : messages(MIXED)) {
            assertTrue(message.contains(QUOTED), message);
            assertTrue(message.codePoints().noneMatch(HostPortAndUriTemplateQuotingTest::escapedCategory), message);
        }
    }

    @Test
    void aLongRefusedTextIsQuotedToItsBound() {
        for (String message : messages(LONG)) {
            assertTrue(message.contains("\"\\u0007" + "a".repeat(Quoting.BOUND - 1) + "...\""), message);
            assertTrue(message.length() < 600, message);
        }
    }

    @Test
    void aCharacterOrPortADetailQuotesIsQuotedByTheSameRule() {
        String message = assertThrows(HostPortSyntaxException.class, () -> HostPort.parse("a.example:\u2028"))
                .getMessage();
        assertTrue(message.contains("has \"\\u2028\" at index 10 in the port"), message);
        message = assertThrows(HostPortSyntaxException.class, () -> HostPort.parse("[::1]\u0007")).getMessage();
        assertTrue(message.contains("has \"\\u0007\" at index 5"), message);
        message = assertThrows(HostPortSyntaxException.class, () -> HostPort.parse("a.example:" + "9".repeat(1 << 20)))
                .getMessage();
        assertTrue(message.contains("has the port \"" + "9".repeat(Quoting.BOUND) + "...\""), message);
        assertTrue(message.length() < 400, message);
        message = assertThrows(UriTemplateExpansionException.class, () -> UriTemplate.parse("a".repeat(1 << 20)
                + "{x:1}").expand(Map.of("x", UriTemplate.Value.of(List.of("y"))))).getMessage();
        assertTrue(message.startsWith("\"" + "a".repeat(Quoting.BOUND) + "...\" cannot expand \"x\""), message);
        assertTrue(message.length() < 400, message);
    }

    private static boolean escapedCategory(int codePoint) {
        return switch (Character.getType(codePoint)) {
            case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
                    Character.SURROGATE -> true;
            default -> false;
        };
    }

    private static List<String> messages(String text) {
        return List.of(
                assertThrows(HostPortSyntaxException.class, () -> HostPort.parse(text)).getMessage(),
                assertThrows(HostPortSyntaxException.class, () -> HostPort.parse(text + ":80")).getMessage(),
                assertThrows(UriTemplateSyntaxException.class, () -> UriTemplate.parse(text)).getMessage());
    }
}
