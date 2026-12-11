package io.ltr8.tson.json.lexer;

import io.ltr8.number.NumberGrammar;
import io.ltr8.tson.base.ParseException;
import io.ltr8.tson.base.io.ByteSource;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link JsonLexer}, which reads a number out of its input, and {@code ltr8-number}'s {@link NumberGrammar#JSON} agree
 * on which texts are an RFC 8259 number, over the fragment fuzz {@code ltr8-number}'s own tests run against the RFC.
 */
class JsonNumberAgreementTest {

    /** {@code ltr8-number}'s {@code NumberFragments}, copied: a test source set is not shared across modules. */
    private static final String[] FRAGMENTS = {
            "-", "+", "0", "1", "9", "00", "12", ".", ".5", "e", "E", "e+", "e-", "_", "x", "0x", "1F", "o", "b", "p",
            ".nan", ".inf", ".infinity", "nan", "Infinity", "i", "j", "/", " ", "٠"};

    /** Whether the lexer reads the whole text as one number token and then the end. */
    private static boolean lexesAsOneNumber(String text) {
        try {
            JsonLexer lexer = new JsonLexer(ByteSource.of(text));
            if (lexer.nextToken() != JsonTokenType.NUMBER || !lexer.text().equals(text)) {
                return false;
            }
            return lexer.nextToken() == JsonTokenType.EOF;
        } catch (ParseException e) {
            return false;
        }
    }

    @Test
    void theLexerAndTheGrammarAgreeOnFuzzedFragments() {
        Random random = new Random(20261210L);
        for (int i = 0; i < 200_000; i++) {
            int count = 1 + random.nextInt(6);
            StringBuilder builder = new StringBuilder();
            for (int f = 0; f < count; f++) {
                builder.append(FRAGMENTS[random.nextInt(FRAGMENTS.length)]);
            }
            String text = builder.toString();
            assertEquals(NumberGrammar.JSON.tryParse(text).isPresent(), lexesAsOneNumber(text), () -> "\"" + text + "\"");
        }
    }
}
