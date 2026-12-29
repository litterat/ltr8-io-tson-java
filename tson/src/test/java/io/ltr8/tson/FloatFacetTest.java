package io.ltr8.tson;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** numeric.tn's {@code float_type} {@code refuse_} facets, end to end. */
class FloatFacetTest {

    private static final String ID = "https://example.test/float-facets.tn";

    private static String schema(String id, String body) {
        return """
                !!id:"%s"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema { %s }
                """.formatted(id, body);
    }

    private static Tson tson() {
        Tson tson = BundledTson.of();
        tson.resolve(schema(ID, """
                no_nan => !float64 ^ { refuse_nan: true }
                  bounded => !float64 ^ { refuse_overflow: true }
                  holder => { plain?: float64  no_nan?: no_nan  bounded?: bounded }"""));
        return tson;
    }

    private static List<Diagnostic> read(String fields) {
        return tson().validate("!!import:\"" + ID + "\"\n!holder { " + fields + " }");
    }

    @Test
    void refuseNanRefusesNanAndNothingElse() {
        assertEquals(List.of(), read("plain: .nan  no_nan: 1.5"));
        List<Diagnostic> nan = read("no_nan: .nan");
        assertEquals(List.of(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION), nan.stream().map(Diagnostic::code).toList());
        assertTrue(nan.getFirst().message().contains("(refuse_nan: true)"), nan.toString());
    }

    @Test
    void aRefuseFacetIsSetButNeverCleared() {
        SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                () -> BundledTson.of().resolve(schema("https://example.test/float-cleared.tn",
                        "no_nan => !float64 ^ { refuse_nan: true }  again => !no_nan ^ { refuse_nan: false }")));
        assertTrue(thrown.getMessage().contains("refuse_nan re-enables what the source forbids"), thrown.getMessage());
        assertEquals(List.of(), BundledTson.of().validateSchema(schema("https://example.test/float-restated.tn",
                "no_nan => !float64 ^ { refuse_nan: true }  same => !no_nan ^ { refuse_nan: true }")));
    }

    @Test
    void refuseOverflowRefusesAFiniteTextThatRoundsToAnInfinity() {
        assertEquals(List.of(), read("plain: 1e400  bounded: 1e300"));
        assertEquals(Double.POSITIVE_INFINITY, tson().treeReader().withSchema(ID)
                .readAs("!holder { plain: 1e400 }", "holder").get("plain").asNumber().orElseThrow().doubleValue());
        List<Diagnostic> overflow = read("bounded: 1e400");
        assertEquals(List.of(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION),
                overflow.stream().map(Diagnostic::code).toList());
        assertTrue(overflow.getFirst().message().contains("rounds to an infinity, not permitted (refuse_overflow: true)"),
                overflow.toString());
        assertEquals(List.of(), read("bounded: .inf"));
    }

    @Test
    void theWithdrawnPermissionNamesAreUnknownFields() {
        for (String facet : List.of("allow_nan", "allow_infinity", "allow_subnormal", "allow_negative_zero")) {
            List<Diagnostic> reported = BundledTson.of().validateSchema(schema(
                    "https://example.test/float-old.tn", "f => !float64 ^ { " + facet + ": false }"));
            assertEquals(List.of(Diagnostic.Code.SCHEMA_ERROR), reported.stream().map(Diagnostic::code).toList(),
                    reported::toString);
            assertTrue(reported.getFirst().message().contains("unknown field '" + facet + "'"), reported.toString());
        }
    }
}
