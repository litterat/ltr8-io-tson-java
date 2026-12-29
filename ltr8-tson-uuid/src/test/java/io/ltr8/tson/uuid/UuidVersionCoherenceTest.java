package io.ltr8.tson.uuid;

import io.ltr8.tson.Tson;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.schema.TsonBundledSchemas;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [TSON-SCHEMA] §7.4: a body's facets must between them admit a value. {@code uuid}'s {@code versions} are RFC 9562's
 * four-bit field and admit only the IETF variant, so a version past 15, or {@code versions} beside a {@code variants}
 * without IETF, is refused at schema load, by refinement and by application alike.
 */
class UuidVersionCoherenceTest {

    private static Tson processor() {
        return Tson.builder().library(TsonUuid.LIBRARY).build();
    }

    private static String schema(String id, String declaration) {
        return """
                !!id:"https://example.test/%s.tn"
                !!import:"%s"
                !!import:"%s"
                !schema { %s }
                """.formatted(id, TsonBundledSchemas.META_ID, TsonUuid.ID, declaration);
    }

    @Test
    void aVersionPastTheFieldIsRefusedAtSchemaLoad() {
        for (String declaration : new String[] {"v => !uuid ^ { versions: [16] }", "v => !uuid ^ { versions: [4 99] }",
                "v => !uuid_type { versions: [16] }"}) {
            SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                    () -> processor().resolve(schema("uuid-version-past-field", declaration)), declaration);
            assertTrue(thrown.getMessage().matches("(?s).*versions holds (16|99), outside 0-15.*"),
                    thrown.getMessage());
        }
    }

    @Test
    void versionsBesideVariantsWithoutIetfAreRefusedAtSchemaLoad() {
        for (String declaration : new String[] {"v => !uuid ^ { variants: [NCS_COMPATIBLE]  versions: [4] }",
                "v => !uuid_type { variants: [MICROSOFT_COMPATIBLE RESERVED_FUTURE]  versions: [7] }",
                "n => !uuid ^ { variants: [NCS_COMPATIBLE] }  v => !n ^ { versions: [4] }"}) {
            SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                    () -> processor().resolve(schema("uuid-version-conflict", declaration)), declaration);
            assertTrue(thrown.getMessage().contains("does not hold IETF"), thrown.getMessage());
        }
    }

    @Test
    void bothEndsOfTheFieldLoadAndRead() {
        Tson tson = processor();
        tson.resolve(schema("uuid-version-ends", """
                v0 => !uuid ^ { versions: [0] }  v15 => !uuid ^ { variants: [IETF]  versions: [15] }
                  holder => { a?: v0?  b?: v15? }"""));
        String document = "!!import:\"https://example.test/uuid-version-ends.tn\"\n"
                + "!holder { a: \"00000000-0000-0000-8000-000000000000\"  b: \"00000000-0000-f000-8000-000000000000\" }";
        assertTrue(tson.validate(document).isEmpty(), () -> "both ends read: " + tson.validate(document));
    }
}
