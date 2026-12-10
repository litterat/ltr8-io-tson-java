package io.ltr8.number;

import static io.ltr8.number.TestGrammars.ALL_ON;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.number.NumberSyntaxException.Reason;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** What each entry point of {@link NumberGrammar} refuses with, by hand: the reason, the index, and the message. */
class NumberSyntaxExceptionTest {

    private static NumberSyntaxException refusal(Executable call) {
        return assertThrows(NumberSyntaxException.class, call);
    }

    private static void assertRefused(Reason reason, int index, Executable call) {
        NumberSyntaxException e = refusal(call);
        assertEquals(reason, e.reason());
        assertEquals(index, e.index());
    }

    @Test
    void aNumberIsRefusedAtItsFirstCharacterOutOfPlace() {
        assertRefused(Reason.CHARACTER, 1, () -> ALL_ON.parse("007"));
        assertRefused(Reason.CHARACTER, 2, () -> ALL_ON.parse("1__0"));
        assertRefused(Reason.CHARACTER, 2, () -> ALL_ON.parse("0xg1f"));
        assertRefused(Reason.CHARACTER, 1, () -> ALL_ON.parse("0X1F"));
        assertRefused(Reason.CHARACTER, 2, () -> ALL_ON.parse("+.nan"));
        assertRefused(Reason.CHARACTER, 1, () -> ALL_ON.parse(".NaN"));
        assertRefused(Reason.CHARACTER, 3, () -> ALL_ON.parse("1.5.5"));
        assertRefused(Reason.CHARACTER, 0, () -> NumberGrammar.JSON.parse(".5"));
        assertRefused(Reason.CHARACTER, 0, () -> NumberGrammar.JSON.parse(" 1"));
        assertRefused(Reason.CHARACTER, 1, () -> NumberGrammar.JSON.parse("1 "));
    }

    @Test
    void aTextThatStopsShortIsRefusedAtItsEnd() {
        assertRefused(Reason.END, 0, () -> ALL_ON.parse(""));
        assertRefused(Reason.END, 1, () -> ALL_ON.parse("-"));
        assertRefused(Reason.END, 2, () -> ALL_ON.parse("5."));
        assertRefused(Reason.END, 2, () -> ALL_ON.parse("1_"));
        assertRefused(Reason.END, 2, () -> ALL_ON.parse("3e"));
        assertRefused(Reason.END, 3, () -> ALL_ON.parse(".in"));
    }

    @Test
    void theExtendedFormsAreRefusedOnTheSameTerms() {
        assertRefused(Reason.CHARACTER, 2, () -> ALL_ON.parseRational("1/0"));
        assertRefused(Reason.CHARACTER, 2, () -> ALL_ON.parseRational("1/-3"));
        assertRefused(Reason.END, 2, () -> ALL_ON.parseRational("1/"));
        assertRefused(Reason.CHARACTER, 1, () -> ALL_ON.parseRational("1.5/2"));
        assertRefused(Reason.CHARACTER, 1, () -> ALL_ON.parseComplex("3 4i"));
        assertRefused(Reason.END, 3, () -> ALL_ON.parseComplex("3+4"));
        assertRefused(Reason.CHARACTER, 4, () -> ALL_ON.parseComplex("3+4ii"));
    }

    @Test
    void anIndexIsIntoTheCallersSequence() {
        StringBuilder buffer = new StringBuilder("x = 1e+;");
        assertRefused(Reason.END, 7, () -> ALL_ON.parse(buffer, 4, 7));
        assertRefused(Reason.CHARACTER, 8, () -> ALL_ON.parseRational("a, b, 3/x", 6, 9));
        assertEquals(new NumberForm.IntegerForm(Optional.empty(), "12"), ALL_ON.parse("[12]", 1, 3));
        assertThrows(IndexOutOfBoundsException.class, () -> ALL_ON.parse("12", 1, 3));
        assertThrows(NullPointerException.class, () -> ALL_ON.parse(null));
    }

    @Test
    void theMessageQuotesTheTextEscapedAndCut() {
        assertEquals("\"1ex\" has a character out of place at index 2", refusal(() -> ALL_ON.parse("1ex")).getMessage());
        assertEquals("\"1e\" ends at index 2 before its form is complete",
                refusal(() -> ALL_ON.parse("1e")).getMessage());
        assertEquals("\"1\\u000A\" has a character out of place at index 1",
                refusal(() -> ALL_ON.parse("1\n")).getMessage());
        String run = "1".repeat(50) + "x";
        assertEquals("\"" + "1".repeat(40) + "...\" has a character out of place at index 50",
                refusal(() -> ALL_ON.parse(run)).getMessage());
        assertEquals("\".inf\" is a special value, which the target does not hold",
                refusal(() -> NumberParser.builder(ALL_ON).build().parseLong(".inf")).getMessage());
        assertEquals("\"1e400\" is outside the range the target holds",
                refusal(() -> NumberParser.builder(ALL_ON).build().parseDouble("1e400")).getMessage());
    }
}
