package io.ltr8.tson.base.policy;

import io.ltr8.unicode.identifier.RestrictionLevel;
import io.ltr8.unicode.identifier.Unicode;
import io.ltr8.unicode.identifier.UnicodeVersion;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The one value a deployment states, and the one invariant it holds for every route that assembles it.
 */
class ProcessorPolicyTest {

    /** The unit is the identifier policy's, where it means something; a token policy has none to state. */
    @Test
    void the_identifier_policy_may_be_per_segment() {
        IdentifierPolicy perSegment = IdentifierPolicy.of(RestrictionLevel.HIGHLY_RESTRICTIVE).perSegment();
        ProcessorPolicy policy = ProcessorPolicy.defaults().withIdentifierPolicy(perSegment);
        assertEquals(perSegment, policy.identifierPolicy());
    }

    @Nested
    @DisplayName("the components stay independent")
    class Components {

        @Test
        void changing_one_leaves_the_other_two_alone() {
            ProcessorPolicy raised = ProcessorPolicy.defaults()
                    .withLimits(LimitsPolicy.defaults().withMaxDepth(16));
            assertEquals(16, raised.limits().maxDepth());
            assertEquals(ProcessorPolicy.defaults().identifierPolicy(), raised.identifierPolicy());
            assertEquals(ProcessorPolicy.defaults().tokenPolicy(), raised.tokenPolicy());
        }

        /** One source: the version both policies judge by. */
        @Test
        void forcing_a_version_sets_it_for_both_policies() {
            assertEquals(Unicode.runtime().version().toString(), ProcessorPolicy.defaults().unicodeDataVersion());
            Unicode seventeen = Unicode.ofVersion(UnicodeVersion.V17_0);
            ProcessorPolicy forced = ProcessorPolicy.defaults().withUnicode(seventeen);
            assertEquals("17.0", forced.unicodeDataVersion());
            assertSame(seventeen, forced.identifierPolicy().unicode());
            assertSame(seventeen, forced.tokenPolicy().unicode());
            assertEquals(ProcessorPolicy.defaults().limits(), forced.limits());
            assertEquals(ProcessorPolicy.defaults().identifierPolicy().level(), forced.identifierPolicy().level());
        }

        @Test
        void two_policies_at_different_versions_are_refused() {
            Unicode seventeen = Unicode.ofVersion(UnicodeVersion.V17_0);
            IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                    () -> ProcessorPolicy.defaults().withIdentifierPolicy(
                            IdentifierPolicy.defaults().withUnicode(seventeen)));
            assertTrue(refused.getMessage().contains("ProcessorPolicy.withUnicode"), refused.getMessage());
            assertThrows(IllegalArgumentException.class, () -> ProcessorPolicy.defaults().withUnicode(seventeen)
                    .withTokenPolicy(TokenPolicy.asciiOnly()));
            assertEquals("17.0", ProcessorPolicy.defaults().withUnicode(seventeen)
                    .withTokenPolicy(TokenPolicy.asciiOnly().withUnicode(seventeen)).unicodeDataVersion());
        }

        @Test
        void a_default_policy_names_the_two_surfaces_defaults() {
            ProcessorPolicy defaults = ProcessorPolicy.defaults();
            assertEquals(IdentifierPolicy.defaults(), defaults.identifierPolicy());
            assertEquals(RestrictionLevel.UNRESTRICTED, defaults.tokenPolicy().level());
            assertEquals(LimitsPolicy.defaults(), defaults.limits());
        }
    }
}
