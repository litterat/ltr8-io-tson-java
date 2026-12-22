package io.ltr8.tson.atom.parser;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.atom.BuiltinTypeVocabulary;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.unicode.TextType;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** A refused atom's text reaches its message quoted by the rule every {@code ltr8} library quotes by. */
class RefusedTextQuotingTest {

    /** One character of each escaped category: Cc (U+0007), Cf (U+200B), Zl, Zp, and a lone surrogate (Cs). */
    private static final String MIXED = "1\u0007​  \uD800";

    private static final String QUOTED = "\"1\\u0007\\u200B\\u2028\\u2029\\uD800\"";

    private static final AtomType<?> INT32 = BuiltinTypeVocabulary.lookup("int32").orElseThrow();

    @Test
    void aRefusedAtomIsQuotedWithEachControlFormatSeparatorAndSurrogateEscaped() {
        String message = refusal(AtomParseException.class, () -> INT32.read(MIXED));
        assertTrue(message.startsWith(QUOTED + " is not a valid integer"), message);
        assertNoEscapedCategory(message);
    }

    @Test
    void aLongRefusedAtomIsQuotedToItsBound() {
        String message = refusal(AtomParseException.class, () -> INT32.read("x".repeat(1_000)));
        assertTrue(message.startsWith("\"" + "x".repeat(40) + "...\" is not a valid integer"), message);
        assertTrue(message.length() < 400, message);
    }

    @Test
    void aRefusedTextIsQuotedAsTheSubjectOfItsFacet() {
        TextParser text = new TextParser(new TextType(Optional.empty(), Optional.of(1L), Optional.empty(),
                Optional.empty()));
        String message = refusal(AtomValidationException.class, () -> text.read("a\u0007"));
        assertTrue(message.startsWith("\"a\\u0007\" is 2 characters"), message);
    }

    @Test
    void aRefusedRegexHoldingALineFeedIsQuotedOnOneLine() {
        String message = refusal(AtomParseException.class, () -> RegexParser.UNCONSTRAINED.read("a\nb("));
        assertTrue(message.startsWith("\"a\\u000Ab(\" is not a valid I-Regexp (RFC 9485): "), message);
        assertFalse(message.contains("\n"), message);
    }

    @Test
    void aLongRefusedRegexIsQuotedToItsBound() {
        String message = refusal(AtomParseException.class,
                () -> RegexParser.UNCONSTRAINED.read("(" + "a".repeat(1_000)));
        assertTrue(message.startsWith("\"(" + "a".repeat(39) + "...\" is not a valid I-Regexp (RFC 9485): "),
                message);
        assertTrue(message.length() < 400, message);
    }

    private static String refusal(Class<? extends AtomTypeException> type,
            org.junit.jupiter.api.function.Executable read) {
        return assertThrows(type, read).getMessage();
    }

    private static void assertNoEscapedCategory(String message) {
        assertTrue(message.codePoints().noneMatch(c -> switch (Character.getType(c)) {
            case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
                    Character.SURROGATE -> true;
            default -> false;
        }), message);
    }
}
