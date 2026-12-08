package io.ltr8.tson.atom;

import io.ltr8.unicode.IdentifierProfile;
import io.ltr8.unicode.IdentifierProfile.Base;
import io.ltr8.unicode.Normalization;
import io.ltr8.unicode.Unicode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [TSON-DATA] §7.7's identifier profile: {@code Start = XID_Start}, {@code Continue = XID_Continue ∪ { - }},
 * in NFC. It types every naming position in the series, so a name this admits is one a type, a field, a
 * parameter or an enum member may carry.
 *
 * <p>The profile <b>reports</b> a violation rather than throwing one -- what a violation becomes is the
 * caller's, a parse error from the lexer and a diagnostic from the linker -- so the assertions here are over
 * {@link IdentifierGrammar#validate}'s own answer.
 *
 * <p><b>No literal invisible character appears in this source</b>; each is built from its code point.
 */
class IdentifierGrammarTest {

    /** {@code text} itself when the profile admits it, so an assertion reads as an equality. */
    private static String read(String text) {
        assertTrue(IdentifierGrammar.validate(text).isEmpty(),
                () -> "should accept: " + text + " -- " + IdentifierGrammar.validate(text).orElse(""));
        return text;
    }

    private static String rejects(String text) {
        return IdentifierGrammar.validate(text)
                .orElseGet(() -> fail("should reject: " + text));
    }

    /** The kernel's {@code meta.identifier} declares §7.7's sets, and the grammar is built from it, not restated. */
    @Test
    void theProfileIsTheKernelIdentifiers() {
        assertEquals(
                Unicode.identifierProfile().base(Base.XID).continueAdd("-").normalization(Normalization.NFC).build(),
                IdentifierGrammar.PROFILE);
    }

    @Test
    void ordinaryIdentifiersInManyScriptsAreAccepted() {
        for (String name : new String[] {"a", "order", "my_type", "my-field", "order2", "OPEN",
                                         "καλή", "日本語", "пользователь", "id_пользователя"}) {
            assertEquals(name, read(name), name);
        }
    }

    /** Mixed script is deliberately permitted: `id_пользователя` above is the case, and it is the common one. */
    @Test
    void mixedScriptIsPermitted() {
        assertEquals("url_адрес", read("url_адрес"));
    }

    /**
     * Start drops the four characters §7.1 puts in token-Start for the number grammar's sake, which is what
     * makes a numeric name impossible and subsumes [TSON-SCHEMA] §12.1's own rule.
     */
    @Test
    void anIdentifierNeverStartsWithADigitOrASign() {
        for (String text : new String[] {"42", "1abc", "-foo", "+foo", ".inf", "0x1F"}) {
            assertTrue(rejects(text).contains("never begins with a digit or a sign"), text);
        }
    }

    /** `_` is not in XID_Start, and is deliberately not added back -- keeping every identifier spellable unquoted. */
    @Test
    void anIdentifierDoesNotStartWithAnUnderscore() {
        assertTrue(rejects("_id").contains("cannot start an identifier"));
        assertEquals("a_id", read("a_id"), "but it continues one");
    }

    /** `.` is reserved as a future identifier separator rather than spent as an identifier character. */
    @Test
    void aDotIsReservedAndDoesNotContinueAnIdentifier() {
        assertTrue(rejects("a.b").contains("cannot appear in an identifier"));
        assertEquals("a-b", read("a-b"), "but '-' does");
    }

    /**
     * Obsolete and technical characters, which XID admits and the General Security Profile does not -- and
     * which are <b>refused, not rejected</b>. [TSON-DATA] §8.2 makes {@code Identifier_Status} a policy
     * rule whose failure MUST NOT be reported in any of §8.1's four categories, so the grammar accepts
     * such a name (it is a well-formed identifier) and {@link IdentifierGrammar#hygiene} is what declines it.
     *
     * <p>Nothing here applies the policy. Every position that reads a name applies the grammar and only the
     * grammar; §8.2's name-hygiene rules run once per layer over the scopes §8.2 and [TSON-SCHEMA] §11.4 define --
     * {@code TsonSchemaLinker.checkNames} for a schema, {@code DefaultTsonReadContext} for a document.
     */
    @Test
    void restrictedCharactersAreRefusedByPolicyAndNotByTheGrammar() {
        for (int cp : new int[] {0x07E8, 0xA610, 0x1B6B}) {
            String text = "ab" + new String(Character.toChars(cp)) + "c";
            String label = "U+%04X".formatted(cp);
            assertTrue(IdentifierGrammar.validate(text).isEmpty(),
                    () -> label + " is a well-formed identifier");
            assertTrue(IdentifierGrammar.hygiene(text, Unicode.runtime()).orElseThrow(() -> new AssertionError(label))
                    .contains("Identifier_Status=Restricted"), () -> label);
            // And read() -- the atom-parser path -- is the grammar too, so a restricted name reaches the
            // scope walk that refuses it rather than dying here as a malformed one.
            assertEquals(text, read(text), () -> label + " through read()");
        }
    }

    /** And the joiners stay the grammar's: §7.7 rule 2 makes their admission a question of form, not policy. */
    @Test
    void aJoinerOutsideItsContextIsAGrammarFailureNotARefusal() {
        String text = "ab" + new String(Character.toChars(0x200C)) + "cd";
        assertTrue(rejects(text).contains("join control outside the contexts"));
        assertTrue(IdentifierGrammar.hygiene(text, Unicode.runtime()).isEmpty(),
                "the restricted-character rule does not judge a joiner");
    }

    /** Everything invisible falls out of XID membership rather than needing a clause of its own. */
    @Test
    void whitespaceControlsAndFormatCharactersAreRejected() {
        for (int cp : new int[] {' ', '\t', 0x00A0, 0x0001, 0x007F, 0xFEFF, 0x00AD, 0x2060, 0x202E, 0x2066}) {
            String text = "ab" + new String(Character.toChars(cp)) + "c";
            assertTrue(rejects(text).contains("U+%04X".formatted(cp)),
                    () -> "U+%04X".formatted(cp));
        }
    }

    @Test
    void anEmptyNameIsRejected() {
        assertTrue(rejects("").contains("may not be empty"));
    }

    @Test
    void aNameThatIsNotNfcIsRejected() {
        String nfd = "cafe" + new String(Character.toChars(0x0301));
        assertTrue(rejects(nfd).contains("not in NFC form"));
        assertEquals("café", read("café"), "the NFC spelling is fine");
    }

    /**
     * ZWNJ and ZWJ are {@code XID_Continue} and {@code Identifier_Status=Restricted}, and the second is the
     * base rule: UTS #39 makes them Restricted, and §3.1.1.1 is the carve-out that re-admits them where they
     * have a shaping effect. In Latin they never do -- {@code ab<ZWNJ>c} renders as {@code abc} -- so the
     * carve-out cannot apply and the name is refused. {@code JoiningControlsTest} covers the contexts where
     * it does apply.
     */
    @Test
    void aJoinerInLatinIsRefusedBecauseNoContextAdmitsItThere() {
        String zwnj = "ab" + new String(Character.toChars(0x200C)) + "c";
        assertTrue(rejects(zwnj).contains("§3.1.1.1"), rejects(zwnj));
    }
}
