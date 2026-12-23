package io.ltr8.tson;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * A {@code pattern} past one of {@code ltr8-iregex}'s limits may be an I-Regexp another processor reads, so the schema
 * is refused as §9.1's limits are and never judged (SPEC-FEEDBACK.md #19); a pattern that is no I-Regexp stays the
 * author's error.
 */
class RegexPatternLimitTest {

    private static List<Diagnostic> schemaWith(String pattern) {
        return BundledTson.of().validateSchema("""
                !!id:"https://example.test/regex-limit.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema { t => !text ^ { pattern: "%s" } }
                """.formatted(pattern));
    }

    private static void refusedAsALimit(String pattern) {
        List<Diagnostic> reported = schemaWith(pattern);
        assertEquals(1, reported.size(), reported.toString());
        Diagnostic refused = reported.getFirst();
        assertEquals(Diagnostic.Code.LIMIT_EXCEEDED, refused.code(), refused.toString());
        assertFalse(refused.code().verdict());
        assertEquals("/t", refused.schemaPointer().orElseThrow());
    }

    @Test
    void aPatternExpandingPastTheLimitIsALimit() {
        refusedAsALimit("a{200000}");
    }

    @Test
    void aCountPastTheLimitIsALimit() {
        refusedAsALimit("a{2147483648}");
    }

    @Test
    void groupsNestedPastTheLimitAreALimit() {
        refusedAsALimit("(".repeat(1_001));
    }

    @Test
    void aPatternLongerThanTheLibraryReadsIsALimit() {
        refusedAsALimit("[a-z]".repeat(205));
    }

    @Test
    void aPatternThatIsNoIRegexpIsASchemaError() {
        List<Diagnostic> reported = schemaWith("a{2,1}");
        assertEquals(List.of(Diagnostic.Code.SCHEMA_ERROR), reported.stream().map(Diagnostic::code).toList());
    }
}
