package io.ltr8.tson.json;

import io.ltr8.tson.Tson;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.temporal.TsonTemporal;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A JSON document has no type annotations, so temporal.tn's names reach it only through a schema importing temporal.tn,
 * and that schema loads only in a registry composed with the library.
 */
class JsonTemporalCompositionTest {

    private static final String ID = "https://example.test/json-launch.tn";

    private static final String SCHEMA = """
            !!id:"https://example.test/json-launch.tn"
            !!import:"https://tson.io/2027/41/m/core.tn"
            !!import:"https://tson.io/2027/41/m/temporal.tn"
            !schema { launch => { on: date } }
            """;

    @Test
    void aDateIsReadThroughASchemaInARegistryComposedWithTheLibrary() {
        Tson tson = BundledTson.of(ProcessorConfig.defaults());
        tson.resolve(SCHEMA);
        Json json = Json.of(tson.schemaRegistry());

        assertEquals(List.of(), json.validate("{\"on\": \"2026-01-15\"}", ID, "launch"));
        assertEquals(1, json.validate("{\"on\": \"2026-02-30\"}", ID, "launch").size());
    }

    @Test
    void theSchemaIsRefusedInARegistryOfTheStandardLibraries() {
        Tson tson = standardOnly();
        List<Diagnostic> refused = tson.validateSchema(SCHEMA);
        assertEquals(TsonTemporal.ID, refused.getFirst().actual(), refused.toString());

        List<Diagnostic> problems = Json.of(tson.schemaRegistry()).validate("{\"on\": \"2026-01-15\"}", ID, "launch");
        assertEquals(1, problems.size(), problems.toString());
        assertEquals(Diagnostic.Code.SCHEMA_NOT_PERMITTED, problems.getFirst().code());
    }
    /** A processor over the standard libraries alone, which do not hold temporal.tn. */
    private static Tson standardOnly() {
        return Tson.builder().libraries(BundledLibraries.STANDARD.subList(1, BundledLibraries.STANDARD.size())).build();
    }
}
