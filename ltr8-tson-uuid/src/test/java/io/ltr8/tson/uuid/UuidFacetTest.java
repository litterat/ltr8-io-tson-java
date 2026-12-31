package io.ltr8.tson.uuid;

import io.ltr8.tson.Tson;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.schema.TsonBundledSchemas;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** uuid.tn's {@code variants}, {@code versions} and {@code form} facets, end to end. */
class UuidFacetTest {

    private static final String V1 = "9f1c8e2a-4b7d-1e6f-9a3b-2c5d8e7f1a09";
    private static final String V4 = "9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09";
    private static final String V7 = "9f1c8e2a-4b7d-7e6f-9a3b-2c5d8e7f1a09";
    private static final String NCS = "9f1c8e2a-4b7d-4e6f-1a3b-2c5d8e7f1a09";

    private static Tson processor() {
        return Tson.builder().library(TsonUuid.LIBRARY).build();
    }

    private static String schema(String name, String body) {
        return """
                !!id:"https://example.test/%s.tn"
                !!import:"%s"
                !!import:"%s"
                !schema { %s }
                """.formatted(name, TsonBundledSchemas.META_ID, TsonUuid.ID, body);
    }

    private static Tson loaded(String name, String body) {
        Tson tson = processor();
        tson.resolve(schema(name, body));
        return tson;
    }

    private static List<Diagnostic> read(Tson tson, String name, String document) {
        return tson.validate("!!import:\"https://example.test/" + name + ".tn\"\n" + document);
    }

    @Test
    void versionsAdmitEachMemberAndRefuseEveryOtherVersion() {
        Tson tson = loaded("uuid-versions", "recent => !uuid ^ { versions: [4 7] }  holder => { id: recent }");
        assertEquals(List.of(), read(tson, "uuid-versions", "!holder { id: \"" + V4 + "\" }"));
        assertEquals(List.of(), read(tson, "uuid-versions", "!holder { id: \"" + V7 + "\" }"));
        List<Diagnostic> v1 = read(tson, "uuid-versions", "!holder { id: \"" + V1 + "\" }");
        assertEquals(List.of(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION), v1.stream().map(Diagnostic::code).toList());
        assertTrue(v1.getFirst().message().contains("is version 1, expected version 4 or 7"), v1.toString());
    }

    @Test
    void variantsAdmitEachMemberAndRefuseEveryOtherVariant() {
        Tson tson = loaded("uuid-variants", "legacy => !uuid ^ { variants: [NCS_COMPATIBLE] }  holder => { id: legacy }");
        assertEquals(List.of(), read(tson, "uuid-variants", "!holder { id: \"" + NCS + "\" }"));
        List<Diagnostic> ietf = read(tson, "uuid-variants", "!holder { id: \"" + V4 + "\" }");
        assertEquals(List.of(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION), ietf.stream().map(Diagnostic::code).toList());
        assertTrue(ietf.getFirst().message().contains("is of variant IETF, expected variant NCS_COMPATIBLE"),
                ietf.toString());
    }

    @Test
    void versionsAndVariantsOnlyShrinkUnderRefinement() {
        assertEquals(List.of(), processor().validateSchema(schema("uuid-shrink", """
                recent => !uuid ^ { versions: [4 7] }  v7 => !recent ^ { versions: [7] }
                  either => !uuid ^ { variants: [IETF NCS_COMPATIBLE] }  ietf => !either ^ { variants: [IETF] }""")));
        for (String body : List.of("recent => !uuid ^ { versions: [4] }  wider => !recent ^ { versions: [4 7] }",
                "ietf => !uuid ^ { variants: [IETF] }  wider => !ietf ^ { variants: [IETF NCS_COMPATIBLE] }")) {
            SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                    () -> processor().resolve(schema("uuid-widen", body)), body);
            assertTrue(thrown.getMessage().contains("which the source does not admit"), thrown.getMessage());
        }
    }

    @Test
    void aFormReadsItsOwnTextAndRefusesTheOtherTwo() {
        String compact = V4.replace("-", "");
        String braced = "{" + V4 + "}";
        Tson tson = loaded("uuid-forms", """
                hyphenated => !uuid_type { form: HYPHENATED }  compact => !uuid_type { form: COMPACT }
                braced => !uuid_type { form: BRACED }
                holder => { hyphenated?: hyphenated  compact?: compact  braced?: braced }""");
        for (String field : List.of("hyphenated", "compact", "braced")) {
            for (String text : List.of(V4, compact, braced)) {
                List<Diagnostic> reported = read(tson, "uuid-forms", "!holder { " + field + ": \"" + text + "\" }");
                boolean own = text.equals(switch (field) {
                    case "hyphenated" -> V4;
                    case "compact" -> compact;
                    default -> braced;
                });
                assertEquals(own ? List.of() : List.of(Diagnostic.Code.ATOM_FORM_INVALID),
                        reported.stream().map(Diagnostic::code).toList(), field + " " + text + " " + reported);
            }
        }
    }

    @Test
    void aFormIsNotRefinable() {
        SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                () -> processor().resolve(schema("uuid-form-refined", "compact => !uuid ^ { form: COMPACT }")));
        assertTrue(thrown.getMessage().contains("form COMPACT replaces the source's own HYPHENATED"),
                thrown.getMessage());
    }

    @Test
    void theSingleVersionFacetIsAnUnknownField() {
        List<Diagnostic> reported = processor().validateSchema(schema("uuid-old-version",
                "v4 => !uuid ^ { version: 4 }"));
        assertEquals(List.of(Diagnostic.Code.SCHEMA_ERROR), reported.stream().map(Diagnostic::code).toList(),
                reported::toString);
        assertTrue(reported.getFirst().message().contains("unknown field 'version'"), reported.toString());
    }
}
