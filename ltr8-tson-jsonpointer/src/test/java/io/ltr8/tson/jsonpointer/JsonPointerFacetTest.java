package io.ltr8.tson.jsonpointer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.jsonpointer.JsonPointer;
import io.ltr8.tson.Tson;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.schema.TsonBundledSchemas;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** jsonpointer.tn's {@code json_pointer} and its constructor, end to end: a schema loaded, a document read. */
class JsonPointerFacetTest {

    private static final String ID = "https://example.test/pointers.tn";

    private static final String SCHEMA = schema(ID, """
            fragment => !jsonpointer.json_pointer_type { form: FRAGMENT }
              anchors => !meta.array { element_type: fragment  unique_items: true }
              paths => !meta.array { element_type: json_pointer  unique_items: true }
              short => !json_pointer ^ { max_length: 8 }
              ranged => !short ^ { min_length: 2 }
              patch => { path: json_pointer  anchor: fragment }
              route => { path: json_pointer  paths: [json_pointer] }
              ledger => { texts: [json_pointer]  anchors: [fragment] }
              holder => { any?: json_pointer  frag?: fragment  anchors?: anchors  paths?: paths  short?: short
                ranged?: ranged }""");

    /** {@code patch}'s class, each pointer its tokens. */
    @Typename(name = "patch")
    public record Patch(JsonPointer path, JsonPointer anchor) {
    }

    /** {@code route}'s class, each pointer its tokens. */
    @Typename(name = "route")
    public record Route(JsonPointer path, List<JsonPointer> paths) {
    }

    /** {@code ledger}'s class, each element the text as written. */
    @Typename(name = "ledger")
    public record Ledger(List<String> texts, List<String> anchors) {
    }

    private static String schema(String id, String body) {
        return """
                !!id:"%s"
                !!import:"%s"
                !!import:"%s"
                !schema { %s }
                """.formatted(id, TsonBundledSchemas.META_ID, TsonJsonPointer.ID, body);
    }

    private static Tson processor() {
        return Tson.builder().library(TsonJsonPointer.LIBRARY).config(ProcessorConfig.defaults()
                .withDataBindContext(DataBindContext.builder()
                        .nameBinder(DataNameBinder.ofMap(Map.of("patch", Patch.class, "route", Route.class,
                                "ledger", Ledger.class)))
                        .build()))
                .build();
    }

    private static Tson loaded() {
        Tson tson = processor();
        tson.resolve(SCHEMA);
        return tson;
    }

    private static String document(String root) {
        return "!!import:\"" + ID + "\"\n" + root;
    }

    private static List<Diagnostic> read(String fields) {
        return loaded().validate(document("!holder { " + fields + " }"));
    }

    private static void refuses(String fields, Diagnostic.Code code, String fragment) {
        List<Diagnostic> reported = read(fields);
        assertEquals(List.of(code), reported.stream().map(Diagnostic::code).toList(), reported::toString);
        assertTrue(reported.getFirst().message().contains(fragment), reported.toString());
    }

    private static void refusedAtLoad(String body, String fragment) {
        SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                () -> processor().resolve(schema("https://example.test/pointer-refused.tn", body)), body);
        assertTrue(thrown.getMessage().contains(fragment), thrown.getMessage());
    }

    @Test
    void bothFormsReadTheirOwnText() {
        assertEquals(List.of(), processor().validateSchema(SCHEMA));
        assertEquals(List.of(), read("any: \"/a~1b/~0\"  frag: \"/a~1b/%7e%30\""));
        assertEquals(List.of(), read("any: \"/a b/\\u00E9\"  frag: \"/a%20b/%C3%A9\""));
        assertEquals(List.of(), read("any: \"\"  frag: \"\""));
        assertEquals(List.of(), read("any: \"/\"  frag: \"%2Fa\""));
    }

    @Test
    void eachFormRefusesATextTheOtherReads() {
        refuses("frag: \"/a b\"", Diagnostic.Code.ATOM_FORM_INVALID, "is not a JSON Pointer's URI fragment");
        refuses("frag: \"#/a\"", Diagnostic.Code.ATOM_FORM_INVALID, "written without the '#'");
        refuses("any: \"%2Fa\"", Diagnostic.Code.ATOM_FORM_INVALID, "where '/' is due");
        refuses("any: \"/a~2\"", Diagnostic.Code.ATOM_FORM_INVALID, "not followed by '0' or '1'");
    }

    @Test
    void aFragmentThatIsNoUtf8IsRefused() {
        refuses("frag: \"/%FF\"", Diagnostic.Code.ATOM_FORM_INVALID,
                "has a percent-encoded octet at index 1 that is not part of well-formed UTF-8");
        refuses("frag: \"/%C3%28\"", Diagnostic.Code.ATOM_FORM_INVALID, "not part of well-formed UTF-8");
        assertEquals(List.of(), read("any: \"/%FF\""));
    }

    @Test
    void twoSpellingsOfOnePointerAreDuplicateElementsOfAUniqueArray() {
        assertEquals(List.of(), read("anchors: [\"/a\" \"/b\"]"));
        refuses("anchors: [\"/a\" \"/%61\"]", Diagnostic.Code.TYPE_MISMATCH, "'/a' appears more than once");
        refuses("anchors: [\"/~0\" \"/%7e%30\"]", Diagnostic.Code.TYPE_MISMATCH, "appears more than once");
        assertEquals(List.of(), read("paths: [\"/a\" \"/%61\"]"));
        refuses("paths: [\"/a\" \"/a\"]", Diagnostic.Code.TYPE_MISMATCH, "appears more than once");
    }

    @Test
    void theFormIsRefusedAsARefinement() {
        refusedAtLoad("f => !json_pointer ^ { form: FRAGMENT }",
                "a form picks the type and is not a narrowing, so it is not refinable -- declare a new type instead "
                        + "(!jsonpointer.json_pointer_type { form: FRAGMENT })");
        refusedAtLoad("f => !jsonpointer.json_pointer_type { form: FRAGMENT }  t => !f ^ { form: TEXT }",
                "form TEXT replaces the source's own FRAGMENT");
        assertEquals(List.of(), processor().validateSchema(
                schema("https://example.test/pointer-same.tn", "t => !json_pointer ^ { form: TEXT }")));
    }

    @Test
    void anUnknownFormIsRefused() {
        refusedAtLoad("f => !jsonpointer.json_pointer_type { form: URI }", "URI");
    }

    @Test
    void theLengthFacetsAdmitAndRefuse() {
        assertEquals(List.of(), read("short: \"/abcdefg\"  ranged: \"/a\""));
        refuses("short: \"/abcdefgh\"", Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION,
                "is 9 code points long, more than the maximum 8");
        refuses("ranged: \"/\"", Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION,
                "is 1 code points long, less than the minimum 2");
        refuses("any: \"/" + "a".repeat(1_024) + "\"", Diagnostic.Code.LIMIT_EXCEEDED,
                "a json_pointer longer than this processor reads (1024 code points)");
    }

    @Test
    void theLengthFacetsOnlyNarrow() {
        assertEquals(List.of(), processor().validateSchema(schema("https://example.test/pointer-narrow.tn",
                "s => !json_pointer ^ { min_length: 2  max_length: 8 }  t => !s ^ { min_length: 3  max_length: 7 }")));
        refusedAtLoad("s => !json_pointer ^ { max_length: 8 }  t => !s ^ { max_length: 9 }",
                "max_length 9 is above the source's own 8");
        refusedAtLoad("s => !json_pointer ^ { min_length: 2 }  t => !s ^ { min_length: 1 }",
                "min_length 1 is below the source's own 2");
    }

    @Test
    void theLengthFacetsCohere() {
        refusedAtLoad("s => !json_pointer ^ { min_length: 5  max_length: 4 }", "min_length 5 is above max_length 4");
        refusedAtLoad("s => !json_pointer ^ { max_length: 8193 }",
                "max_length 8193 is above 8192, the most code points a TEXT pointer is read in");
        refusedAtLoad("s => !json_pointer ^ { min_length: 1025 }", "min_length 1025 is above 1024");
        assertEquals(List.of(), processor().validateSchema(schema("https://example.test/pointer-wide.tn",
                "s => !json_pointer ^ { min_length: 1025  max_length: 8192 }  "
                        + "f => !jsonpointer.json_pointer_type { form: FRAGMENT  max_length: 65536 }")));
    }

    @Test
    void aPointerBindsToItsTokens() {
        Patch patch = loaded().objectReader().read(document("!patch { path: \"/a~1b/~0\"  anchor: \"/%61/%7e1\" }"),
                Patch.class);
        assertEquals(new Patch(JsonPointer.of("a/b", "~"), JsonPointer.of("a", "/")), patch);
    }

    @Test
    void aStringHoldsEachTextAsWritten() {
        Ledger ledger = loaded().objectReader().read(document(
                "!ledger { texts: [\"/a~1b\" \"\"]  anchors: [\"/%61\" \"/%7e%30\"] }"), Ledger.class);
        assertEquals(new Ledger(List.of("/a~1b", ""), List.of("/%61", "/%7e%30")), ledger);
    }

    @Test
    void aPointerIsWrittenInItsOneTextAndReadBack() {
        Tson tson = loaded();
        Route route = new Route(JsonPointer.of("a/b", "~"), List.of(JsonPointer.EMPTY, JsonPointer.of("a b", "")));
        String written = tson.objectWriter().toTson(route);
        assertTrue(written.contains("\"/a~1b/~0\"") && written.contains("\"\"") && written.contains("\"/a b/\""),
                written);
        assertEquals(route, tson.objectReader().withSchema(ID).readAs(written, "route", Route.class));
    }

    @Test
    void aTextRoundTripsAsWritten() {
        Tson tson = loaded();
        Ledger ledger = new Ledger(List.of("/a~1b"), List.of("/%61", "/%7e%30"));
        String written = tson.objectWriter().toTson(ledger);
        assertTrue(written.contains("\"/%61\"") && written.contains("\"/%7e%30\""), written);
        assertEquals(ledger, tson.objectReader().withSchema(ID).readAs(written, "ledger", Ledger.class));
    }
}
