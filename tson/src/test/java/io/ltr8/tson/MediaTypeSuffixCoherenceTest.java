package io.ltr8.tson;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [TSON-SCHEMA] §7.4: a body's facets must between them admit a value, and a {@code media_type_type} suffix is an
 * RFC 6838 {@code restricted-name} holding no {@code +}, so one that is not is refused at schema load, and a
 * restricted name of any length up to 127 loads.
 */
class MediaTypeSuffixCoherenceTest {

    private static String schema(String id, String declarations) {
        return """
                !!id:"https://example.test/%s.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !!import:"https://tson.io/2027/41/m/net.tn"
                !schema { %s }
                """.formatted(id, declarations);
    }

    @Test
    void aSuffixThatIsNoRestrictedNameIsRefusedAtSchemaLoad() {
        for (String suffix : List.of("json;", "json;a=b", "json ;", "", "-json", ".json", "_json")) {
            String declaration = "t => !http.media_type_type { suffixes: [\"" + suffix + "\"] }";
            SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                    () -> BundledTson.of().resolve(schema("media-suffix-not-a-name", declaration)), suffix);
            assertTrue(thrown.getMessage().contains("suffixes holds '" + suffix + "', which is not an RFC 6838 name"),
                    thrown.getMessage());
        }
    }

    @Test
    void aRefinementIsHeldToTheSameRule() {
        assertThrows(SchemaValidationException.class, () -> BundledTson.of().resolve(schema("media-suffix-refined",
                "t => !media_type ^ { suffixes: [\"-json\"] }")));
    }

    /** {@code x/x+} and the suffix would be more than 127 characters, but the subtype that is the suffix is not. */
    @Test
    void aSuffixOf126Or127CharactersLoadsAndAdmitsItsOwnSubtype() {
        for (int length : new int[] {126, 127}) {
            String suffix = "s".repeat(length);
            String id = "media-suffix-" + length;
            Tson tson = BundledTson.of();
            tson.resolve(schema(id, "t => !http.media_type_type { suffixes: [\"" + suffix + "\"] }  holder => { mt: t }"));
            String header = "!!import:\"https://example.test/" + id + ".tn\"\n";
            assertEquals(List.of(), tson.validate(header + "!holder { mt: \"application/" + suffix + "\" }"));
            List<Diagnostic> other = tson.validate(header + "!holder { mt: \"application/json\" }");
            assertEquals(List.of(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION),
                    other.stream().map(Diagnostic::code).toList(), other.toString());
        }
    }
}
