package io.ltr8.tson.policy.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.unicode.identifier.RestrictionLevel;
import java.lang.Character.UnicodeScript;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProcessorTest {

    /** Sixteen distinct values: two limits sharing a default would hide one stated under the other's field. */
    private static final LimitsPolicy LIMITS =
            new LimitsPolicy(101, 102L, 103L, 104, 105L, 106L, 107, 108, 109, 110, 111, 112, 113, 114, 115, 116);

    @Test
    void eachLimitIsStatedUnderItsOwnField() {
        assertEquals(new Limits(101, 102, 103, 104, 105, 106, 107, 108, 109, 110, 111, 112, 113, 114, 115, 116),
                Limits.from(LIMITS));
    }

    @Test
    void aProcessorsPolicyIsStatedWithItsLevelsItsSwitchesItsScriptsAndItsDataVersion() {
        ProcessorPolicy applied = new ProcessorPolicy(
                io.ltr8.tson.base.policy.IdentifierPolicy.of(RestrictionLevel.MODERATELY_RESTRICTIVE).perSegment()
                        .withSkeletonDistinctness(false)
                        .permitting(UnicodeScript.LATIN, UnicodeScript.CYRILLIC).permitting(UnicodeScript.OLD_ITALIC),
                io.ltr8.tson.base.policy.TokenPolicy.of(RestrictionLevel.SINGLE_SCRIPT)
                        .permitting(UnicodeScript.LATIN, UnicodeScript.HAN),
                LIMITS);

        assertEquals(new Processor(
                new IdentifierPolicy(RestrictionLevel.MODERATELY_RESTRICTIVE, true, false,
                        List.of(List.of("Cyrillic", "Latin"), List.of("Old_Italic"))),
                new TokenPolicy(RestrictionLevel.SINGLE_SCRIPT, List.of(List.of("Han", "Latin"))),
                applied.unicodeDataVersion(), Limits.from(LIMITS)), Processor.from(applied));
    }
}
