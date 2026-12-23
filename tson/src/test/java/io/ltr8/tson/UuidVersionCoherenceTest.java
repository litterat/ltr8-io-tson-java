package io.ltr8.tson;

import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [TSON-SCHEMA] §7.4: a body's facets must between them admit a value, and {@code uuid}'s {@code version} is RFC
 * 9562's four-bit field, so a version past 15 is refused at schema load, by refinement and by application alike.
 */
class UuidVersionCoherenceTest {

    private static String schema(String id, String declaration) {
        return """
                !!id:"https://example.test/%s.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !!import:"https://tson.io/2027/41/m/net.tn"
                !schema { %s }
                """.formatted(id, declaration);
    }

    @Test
    void aVersionPastTheFieldIsRefusedAtSchemaLoad() {
        for (String declaration : new String[] {"v => !uuid ^ { version: 16 }", "v => !uuid ^ { version: 99 }",
                "v => !uuid_type { version: 16 }"}) {
            SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                    () -> BundledTson.of().resolve(schema("uuid-version-past-field", declaration)), declaration);
            assertTrue(thrown.getMessage().matches("(?s).*version (16|99) is outside the family range 0-15.*"),
                    thrown.getMessage());
        }
    }

    @Test
    void bothEndsOfTheFieldLoadAndRead() {
        Tson tson = BundledTson.of();
        tson.resolve(schema("uuid-version-ends", """
                v0 => !uuid ^ { version: 0 }  v15 => !uuid ^ { version: 15 }
                  holder => { a?: v0?  b?: v15? }"""));
        String document = "!!import:\"https://example.test/uuid-version-ends.tn\"\n"
                + "!holder { a: \"00000000-0000-0000-8000-000000000000\"  b: \"00000000-0000-f000-8000-000000000000\" }";
        assertTrue(tson.validate(document).isEmpty(), () -> "both ends read: " + tson.validate(document));
    }
}
