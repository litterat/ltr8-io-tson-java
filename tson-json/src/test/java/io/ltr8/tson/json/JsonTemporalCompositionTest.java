package io.ltr8.tson.json;

import io.ltr8.tson.Tson;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.binary.TsonBinary;
import io.ltr8.tson.docs.TsonDocs;
import io.ltr8.tson.http.TsonHttp;
import io.ltr8.tson.internet.TsonInternet;
import io.ltr8.tson.numeric.TsonNumeric;
import io.ltr8.tson.temporal.TsonTemporal;
import io.ltr8.tson.uuid.TsonUuid;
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
    void theSchemaIsRefusedInARegistryWithoutTheLibrary() {
        Tson tson = withoutTemporal();
        List<Diagnostic> refused = tson.validateSchema(SCHEMA);
        assertEquals(TsonTemporal.ID, refused.getFirst().actual(), refused.toString());

        List<Diagnostic> problems = Json.of(tson.schemaRegistry()).validate("{\"on\": \"2026-01-15\"}", ID, "launch");
        assertEquals(1, problems.size(), problems.toString());
        assertEquals(Diagnostic.Code.SCHEMA_NOT_PERMITTED, problems.getFirst().code());
    }
    /** A processor over every bundled data-format library but temporal.tn's. */
    private static Tson withoutTemporal() {
        return Tson.builder().libraries(List.of(TsonNumeric.LIBRARY, TsonBinary.LIBRARY, TsonInternet.LIBRARY,
                TsonUuid.LIBRARY, TsonHttp.LIBRARY, TsonDocs.LIBRARY)).build();
    }
}
