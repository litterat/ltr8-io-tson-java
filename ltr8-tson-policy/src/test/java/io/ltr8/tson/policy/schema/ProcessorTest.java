package io.ltr8.tson.policy.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.unicode.identifier.RestrictionLevel;
import io.ltr8.unicode.identifier.Unicode;
import io.ltr8.unicode.identifier.UnicodeVersion;
import java.lang.Character.UnicodeScript;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ProcessorTest {

    /** Sixteen distinct values: two limits sharing a default would hide one stated under the other's field. */
    private static final LimitsPolicy LIMITS =
            new LimitsPolicy(101, 102L, 103L, 104, 105L, 106L, 107, 108, 109, 110, 111, 112, 113, 114, 115, 116);

    private static final ProcessorPolicy APPLIED = new ProcessorPolicy(
            io.ltr8.tson.base.policy.IdentifierPolicy.of(RestrictionLevel.MODERATELY_RESTRICTIVE).perSegment()
                    .withSkeletonDistinctness(false)
                    .permitting(UnicodeScript.LATIN, UnicodeScript.CYRILLIC).permitting(UnicodeScript.OLD_ITALIC),
            io.ltr8.tson.base.policy.TokenPolicy.of(RestrictionLevel.SINGLE_SCRIPT)
                    .permitting(UnicodeScript.LATIN, UnicodeScript.HAN),
            LIMITS);

    private static final Limits STATED_DEFAULTS = new Limits(64, 1_048_576, 1_048_576, 4_096, 16_777_216, 16_777_216,
            1_048_576, 1_048_576, 65_536, 64, 16_777_216, 64, 65_536, 64, 64, 64);

    @Test
    void eachLimitIsStatedUnderItsOwnField() {
        assertEquals(new Limits(101, 102, 103, 104, 105, 106, 107, 108, 109, 110, 111, 112, 113, 114, 115, 116),
                Limits.from(LIMITS));
    }

    @Test
    void aProcessorsPolicyIsStatedWithItsLevelsItsSwitchesItsScriptsAndItsDataVersion() {
        assertEquals(new Processor(
                new IdentifierPolicy(RestrictionLevel.MODERATELY_RESTRICTIVE, true, false,
                        List.of(List.of("Cyrillic", "Latin"), List.of("Old_Italic"))),
                new TokenPolicy(RestrictionLevel.SINGLE_SCRIPT, List.of(List.of("Han", "Latin"))),
                APPLIED.unicodeDataVersion(), Limits.from(LIMITS)), Processor.from(APPLIED));
    }

    @Test
    void aStatedPolicyConvertsBackToThePolicyItWasStatedFrom() {
        assertEquals(LIMITS, Limits.from(LIMITS).toPolicy());
        assertEquals(APPLIED, Processor.from(APPLIED).toPolicy());
        assertEquals(ProcessorPolicy.defaults(), Processor.from(ProcessorPolicy.defaults()).toPolicy());
    }

    @Test
    void aPolicyAtAnotherUnicodeVersionAndEachSwitchTheOtherWayConvertsBack() {
        ProcessorPolicy forced = new ProcessorPolicy(
                io.ltr8.tson.base.policy.IdentifierPolicy.of(RestrictionLevel.SINGLE_SCRIPT)
                        .permitting(UnicodeScript.LATIN, UnicodeScript.GREEK, UnicodeScript.HAN)
                        .permitting(UnicodeScript.SIGNWRITING),
                io.ltr8.tson.base.policy.TokenPolicy.of(RestrictionLevel.ASCII_ONLY),
                LIMITS).withUnicode(Unicode.ofVersion(UnicodeVersion.V17_0));

        ProcessorPolicy converted = Processor.from(forced).toPolicy();

        assertEquals(forced, converted);
        assertEquals("17.0", converted.unicodeDataVersion());
    }

    @Test
    void aDocumentStatingNoDataVersionIsJudgedByTheRuntimes() {
        Processor stated = Processor.from(APPLIED);
        Processor unstated = new Processor(stated.identifierPolicy(), stated.tokenPolicy(), null, stated.limits());

        assertSame(Unicode.runtime(), unstated.toPolicy().identifierPolicy().unicode());
        assertSame(Unicode.runtime(), unstated.toPolicy().tokenPolicy().unicode());
    }

    @Test
    void aDataVersionThisProcessorCarriesNoTablesForIsRefusedNamingThoseItCarries() {
        Processor stated = Processor.from(APPLIED);
        Processor unknown = new Processor(stated.identifierPolicy(), stated.tokenPolicy(), "9.0", stated.limits());

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class, unknown::toPolicy);

        assertTrue(refused.getMessage().contains("unicode_data_version is '9.0'"), refused.getMessage());
        assertTrue(refused.getMessage().contains("[15.0, 15.1, 16.0, 17.0, 18.0]"), refused.getMessage());
    }

    /** policy.tn's own default, 4,096, is past what this processor reads, and a document leaving it out states it. */
    @Test
    void aNumericLiteralLengthPastTheCeilingIsCappedAtIt() {
        assertEquals(LimitsPolicy.defaults().withMaxNumericLiteralLength(LimitsPolicy.MOST_NUMERIC_LITERAL_LENGTH),
                STATED_DEFAULTS.toPolicy());
    }

    @Test
    void aBinarySizePastTheCeilingIsCappedAtIt() {
        LimitsPolicy held = withBinarySize(Long.MAX_VALUE).toPolicy();

        assertEquals(LimitsPolicy.MOST_BINARY_SIZE, held.maxBinarySize());
        assertEquals(LimitsPolicy.MOST_BINARY_SIZE, withBinarySize(LimitsPolicy.MOST_BINARY_SIZE + 1).toPolicy()
                .maxBinarySize());
    }

    @Test
    void aCountPastAnIntIsHeldAsTheLargestIntAndASizeAsStated() {
        long past = Integer.MAX_VALUE + 1L;
        Limits stated = new Limits(past, Long.MAX_VALUE, Long.MAX_VALUE, 4_096, 16_777_216, Long.MAX_VALUE, past, past,
                past, past, past, past, past, past, past, Long.MAX_VALUE);

        int most = Integer.MAX_VALUE;
        assertEquals(new LimitsPolicy(most, Long.MAX_VALUE, Long.MAX_VALUE, LimitsPolicy.MOST_NUMERIC_LITERAL_LENGTH,
                16_777_216, Long.MAX_VALUE, most, most, most, most, most, most, most, most, most, most),
                stated.toPolicy());
    }

    @Test
    void aLimitBelowOneIsRefusedAsTheProcessorsLimitsRefuseIt() {
        Limits zero = new Limits(0, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1);
        Limits farBelow = new Limits(1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, -(1L << 32) + 1);

        assertEquals("maxDepth must be at least 1, not 0",
                assertThrows(IllegalArgumentException.class, zero::toPolicy).getMessage());
        assertThrows(IllegalArgumentException.class, farBelow::toPolicy);
    }

    @Test
    void aScriptNamedTwiceInOneCombinationIsOneScript() {
        TokenPolicy stated = new TokenPolicy(RestrictionLevel.SINGLE_SCRIPT,
                List.of(List.of("Latin", "Latn", "latin", "Cyrillic")));

        assertEquals(List.of(Set.of(UnicodeScript.LATIN, UnicodeScript.CYRILLIC)),
                stated.toPolicy().permittedScripts());
    }

    @Test
    void aScriptNoUnicodeScriptIsNamedIsRefusedNamingItAndItsField() {
        IdentifierPolicy identifier = new IdentifierPolicy(RestrictionLevel.HIGHLY_RESTRICTIVE, false, true,
                List.of(List.of("Latin"), List.of("Old Italic")));
        TokenPolicy token = new TokenPolicy(RestrictionLevel.UNRESTRICTED, List.of(List.of("Klingon")));

        String identifierRefusal = assertThrows(IllegalArgumentException.class, identifier::toPolicy).getMessage();
        String tokenRefusal = assertThrows(IllegalArgumentException.class, token::toPolicy).getMessage();

        assertTrue(identifierRefusal.startsWith("identifier_policy.permitting names the script 'Old Italic'"),
                identifierRefusal);
        assertTrue(tokenRefusal.startsWith("token_policy.permitting names the script 'Klingon'"), tokenRefusal);
    }

    private static Limits withBinarySize(long size) {
        return new Limits(64, 1, 1, 1, size, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1);
    }
}
