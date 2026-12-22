package io.ltr8.tson.internet;

import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.tson.internet.schema.EmailType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@code email} (core.tn, pinned to RFC 5322): the {@code dot-atom "@" dot-atom} core, plus the length and
 * pattern facets it composes from {@code text_type}. The deliberately-rejected-though-valid RFC 5322 forms
 * are pinned here too, so the subset is a tested decision rather than an accident -- see
 * {@link io.ltr8.internet.Mailbox}.
 */
class EmailParserTest {

    private static String token(String text) {
        return text;
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ada@example.com",
            "ada.lovelace@example.co.uk",
            "user+tag@example.com",              // '+' is atext
            "a!#$%&'*/=?^_`{|}~-@example.com",   // the rest of atext
            "x@y",                               // no dot required on either side
            "UPPER@EXAMPLE.COM"})
    void acceptsTheDotAtomForm(String text) {
        assertEquals(text, EmailParser.UNCONSTRAINED.read(token(text)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ada",                    // no '@'
            "ada@",                   // no domain
            "@example.com",           // no local part
            "ada@@example.com",
            ".ada@example.com",       // leading dot
            "ada.@example.com",       // trailing dot
            "ada..lovelace@example.com",   // doubled dot
            "ada@example..com",
            "ada@.example.com",
            "ada lovelace@example.com",    // space
            ""})
    void rejectsMalformedAddresses(String text) {
        assertThrows(AtomParseException.class, () -> EmailParser.UNCONSTRAINED.read(token(text)));
    }

    /**
     * Legal RFC 5322, refused by §5.5's restriction of the pin to the {@code dot-atom "@" dot-atom} core.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "\"ada lovelace\"@example.com",   // quoted-string local part
            "ada@[192.0.2.1]",                // domain literal
            "ada(the countess)@example.com"}) // comment
    void rejectsTheRfc5322FormsThisSubsetLeavesOut(String text) {
        assertThrows(AtomParseException.class, () -> EmailParser.UNCONSTRAINED.read(token(text)));
    }

    // ── The text_type facets email_type composes ─────────────────────────

    private static EmailParser withMaxLength(long max) {
        return new EmailParser(new EmailType(EmailType.UNCONSTRAINED.spec(), Optional.empty(),
                Optional.of(max), Optional.empty(), Optional.empty(), Optional.empty(), Normalization.NONE));
    }

    @Test
    void appliesTheLengthFacetsItComposesFromTextType() {
        assertEquals("a@b.co", withMaxLength(6).read(token("a@b.co")));
        assertThrows(AtomValidationException.class, () -> withMaxLength(6).read(token("ada@example.com")));
    }

    /** A facet violation is a validation error; a malformed address is a parse error (§5.2's own split). */
    @Test
    void aFacetViolationAndAMalformedAddressAreDifferentFailures() {
        assertThrows(AtomValidationException.class, () -> withMaxLength(6).read(token("ada@example.com")));
        assertThrows(AtomParseException.class, () -> withMaxLength(6).read(token("nope")));
    }

    @Test
    void anAddressLongerThanTheLibraryReadsIsALimitAndNoVerdict() {
        String longest = "x@" + "d".repeat(1_022);
        assertEquals(longest, EmailParser.UNCONSTRAINED.read(longest));
        LimitExceededException refused = assertThrows(LimitExceededException.class,
                () -> EmailParser.UNCONSTRAINED.read(longest + "d"));
        assertEquals(1_024, refused.limit());
    }

    @Test
    void aMalformedAddressIsRefusedInTheseWords() {
        AtomParseException thrown = assertThrows(AtomParseException.class,
                () -> EmailParser.UNCONSTRAINED.read(token("ada..lovelace@example.com")));
        assertEquals("\"ada..lovelace@example.com\" is not a valid email address -- expected RFC 5322's dot-atom form, "
                + "local@domain (quoted local parts, domain literals and comments are not accepted; see EmailParser)",
                thrown.getMessage());
        assertEquals("an RFC 5322 dot-atom address", thrown.expected());
    }

    @Test
    void aNormalizedAddressIsNamedAsWrittenAndAsRead() {
        EmailParser folded = new EmailParser(new EmailType(EmailType.UNCONSTRAINED.spec(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Normalization.NFKC));
        assertEquals("ada@example.com", folded.read(token("ada\uFF20example.com")));
        AtomParseException thrown = assertThrows(AtomParseException.class,
                () -> folded.read(token("ada\uFF20\uFF20example.com")));
        assertEquals("\"ada\uFF20\uFF20example.com\" (read as \"ada@@example.com\" under NFKC) is not a valid email "
                + "address -- expected RFC 5322's dot-atom form, local@domain (quoted local parts, domain literals "
                + "and comments are not accepted; see EmailParser)", thrown.getMessage());
    }

    @Test
    void theShapeIsJudgedBeforeTheLengthsAndTheLengthsBeforeThePattern() {
        EmailParser both = new EmailParser(new EmailType(EmailType.UNCONSTRAINED.spec(), Optional.empty(),
                Optional.of(6L), Optional.empty(), Optional.of("x.*"), Optional.empty(), Normalization.NONE));
        assertThrows(AtomParseException.class, () -> both.read(token("not an address")));
        AtomValidationException tooLong = assertThrows(AtomValidationException.class,
                () -> both.read(token("ada@example.com")));
        assertEquals("at most 6 characters", tooLong.expected());
        AtomValidationException unmatched = assertThrows(AtomValidationException.class,
                () -> both.read(token("a@b.co")));
        assertEquals("matching x.*", unmatched.expected());
    }

    @Test
    void appliesThePatternFacet() {
        EmailParser corporate = new EmailParser(new EmailType(EmailType.UNCONSTRAINED.spec(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(".*@example\\.com"),
                Optional.empty(), Normalization.NONE));

        assertEquals("ada@example.com", corporate.read(token("ada@example.com")));
        assertThrows(AtomValidationException.class, () -> corporate.read(token("ada@other.com")));
    }
}
