package io.ltr8.tson;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.SchemaFetchException;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * A name past one of {@code ltr8-unicode-identifier}'s limits, or longer than its greatest {@code maxLength}, may be one
 * another processor reads, so it is refused as §9.1's limits are and never judged (SPEC-FEEDBACK.md #17, #20).
 */
class IdentifierLimitTest {

    private static final String ID = "https://example.test/identifier-limit.tn";
    private static final String SCHEMA = """
            !!id:"https://example.test/identifier-limit.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              slug => !unicode.identifier_type { continue_add: "-" }
              named => { name: slug }
            }
            """;

    private static List<Diagnostic> named(String name) {
        SchemaSource source = uri -> {
            if (uri.equals(ID)) {
                return SCHEMA;
            }
            throw new SchemaFetchException(uri, SchemaFetchException.Reason.NOT_FOUND,
                    "this fixture serves only " + ID, null);
        };
        return BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(source)))
                .validate("!!import:\"" + ID + "\"\n!named { name: \"" + name + "\" }");
    }

    private static void refusedAsALimit(String name) {
        List<Diagnostic> reported = named(name);
        assertEquals(1, reported.size(), reported.toString());
        Diagnostic refused = reported.getFirst();
        assertEquals(Diagnostic.Code.LIMIT_EXCEEDED, refused.code(), refused.toString());
        assertFalse(refused.code().verdict());
    }

    @Test
    void thirtyMarksInARowAreRead() {
        assertEquals(List.of(), named("a" + "́".repeat(30)));
    }

    /** Counted as written: under NFC the first mark composes with the letter, and the run is still 31. */
    @Test
    void thirtyOneMarksInARowAreALimit() {
        refusedAsALimit("a" + "́".repeat(31));
    }

    @Test
    void aTextLongerThanTheLibraryReadsIsALimit() {
        refusedAsALimit("a".repeat(8_193));
    }

    @Test
    void aValueLongerThanTheGreatestMaxLengthIsALimit() {
        assertEquals(List.of(), named("a".repeat(2_048)));
        refusedAsALimit("a".repeat(2_049));
    }
}
