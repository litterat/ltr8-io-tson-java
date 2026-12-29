package io.ltr8.tson.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.http.AcceptFormat;
import io.ltr8.http.MediaRange;
import io.ltr8.tson.Tson;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.schema.TsonBundledSchemas;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** http.tn's {@code media_range}, end to end: a schema loaded, a document read, its diagnostics. */
class MediaRangeSchemaTest {

    private static final String ID = "https://example.test/media-range.tn";

    private static final String SCHEMA = schema(ID, """
            ranges => !meta.array { element_type: media_range  unique_items: true }
              renamed => !media_range ^ {}
              negotiation => { accept: [media_range] }
              negotiation_text => { accept: [media_range] }
              holder => { range?: media_range  type?: media_type  set?: ranges  renamed?: renamed }""");

    /** {@code negotiation}'s class, its ranges the natural type. */
    @Typename(name = "negotiation")
    public record Negotiation(List<MediaRange> accept) {
    }

    /** {@code negotiation_text}'s class, each range the text as written. */
    @Typename(name = "negotiation_text")
    public record NegotiationText(List<String> accept) {
    }

    private static String schema(String id, String body) {
        return """
                !!id:"%s"
                !!import:"%s"
                !!import:"%s"
                !schema { %s }
                """.formatted(id, TsonBundledSchemas.META_ID, TsonHttp.ID, body);
    }

    private static Tson processor() {
        return Tson.builder().library(TsonHttp.LIBRARY).config(ProcessorConfig.defaults()
                .withDataBindContext(DataBindContext.builder()
                        .nameBinder(DataNameBinder.ofMap(Map.of("negotiation", Negotiation.class,
                                "negotiation_text", NegotiationText.class))).build()))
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

    private static void admits(String field, String value) {
        assertEquals(List.of(), read(field + ": \"" + value + "\""), field + ": " + value);
    }

    private static void refuses(String fields, Diagnostic.Code code, String fragment) {
        List<Diagnostic> reported = read(fields);
        assertEquals(List.of(code), reported.stream().map(Diagnostic::code).toList(), reported::toString);
        assertTrue(reported.getFirst().message().contains(fragment), reported.toString());
    }

    private static MediaRange range(String text) {
        return AcceptFormat.STANDARD.readMediaRange(text);
    }

    @Test
    void eachFormOfARangeIsAdmittedWithParametersAndAWeight() {
        assertEquals(List.of(), processor().validateSchema(SCHEMA));
        for (String value : List.of("*/*", "text/*", "text/html", "*/*;q=0.1", "Text/*; Q=0.5",
                "text/html;level=1;q=0", "text/plain; charset=UTF-8; q=1.000", "application/ld+json")) {
            admits("range", value);
        }
    }

    @Test
    void aMalformedRangeAndABadWeightAreRefusedAsTheirForm() {
        refuses("range: \"text\"", Diagnostic.Code.ATOM_FORM_INVALID, "has no '/'");
        refuses("range: \"*/html\"", Diagnostic.Code.ATOM_FORM_INVALID, "only */* has a wildcard type");
        refuses("range: \"text/html;q=1.5\"", Diagnostic.Code.ATOM_FORM_INVALID, "has the weight \"1.5\"");
        refuses("range: \"text/html;q=0.1234\"", Diagnostic.Code.ATOM_FORM_INVALID, "up to three decimal places");
        refuses("range: \"text/html, text/plain\"", Diagnostic.Code.ATOM_FORM_INVALID, "not the list");
    }

    @Test
    void aMediaTypeIsARangeAndARangeIsNoMediaType() {
        admits("range", "application/json");
        admits("type", "application/json");
        refuses("type: \"text/*\"", Diagnostic.Code.ATOM_FORM_INVALID, "is a media range");
        refuses("type: \"*/*\"", Diagnostic.Code.ATOM_FORM_INVALID, "is a media range");
        refuses("type: \"text/html;q=0.5\"", Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "carries parameters");
    }

    @Test
    void twoSpellingsOfOneRangeAreDuplicateElementsOfAUniqueArray() {
        assertEquals(List.of(), read("set: [\"text/html;q=0.5\" \"text/html;q=0.4\" \"text/html\" \"text/*\"]"));
        refuses("set: [\"text/html;q=0.5\" \"TEXT/HTML; Q=0.500\"]", Diagnostic.Code.TYPE_MISMATCH,
                "appears more than once");
        refuses("set: [\"text/html\" \"text/html;q=1\"]", Diagnostic.Code.TYPE_MISMATCH, "appears more than once");
    }

    @Test
    void anAcceptListBindsToItsRangesAndToItsTexts() {
        Tson tson = loaded();
        String accept = "[\"text/html\" \"Application/XHTML+XML\" \"application/xml;q=0.9\" \"*/*;q=0.8\"]";
        Negotiation natural = tson.objectReader().read(document("!negotiation { accept: " + accept + " }"),
                Negotiation.class);
        assertEquals(new Negotiation(List.of(range("text/html"), range("application/xhtml+xml"),
                range("application/xml;q=0.9"), range("*/*;q=0.8"))), natural);
        assertEquals(800, natural.accept().getLast().weight());
        assertEquals(new NegotiationText(List.of("text/html", "Application/XHTML+XML", "application/xml;q=0.9",
                "*/*;q=0.8")), tson.objectReader().read(document("!negotiation_text { accept: " + accept + " }"),
                NegotiationText.class));
    }

    @Test
    void aValueWrittenReadsBackToAnEqualValueInItsCanonicalText() {
        Tson tson = loaded();
        Negotiation value = new Negotiation(List.of(range("Text/HTML; Q=0.50; Level=1"), range("*/*;q=0")));
        String written = tson.objectWriter().toTson(value);
        assertTrue(written.contains("\"text/html;level=1;q=0.5\"") && written.contains("\"*/*;q=0\""), written);
        assertEquals(value, tson.objectReader().withSchema(ID).readAs(written, "negotiation", Negotiation.class));
        NegotiationText text = new NegotiationText(List.of("Text/HTML; Q=0.50"));
        String writtenText = tson.objectWriter().toTson(text);
        assertTrue(writtenText.contains("\"Text/HTML; Q=0.50\""), writtenText);
        assertEquals(text, tson.objectReader().withSchema(ID).readAs(writtenText, "negotiation_text",
                NegotiationText.class));
    }

    /**
     * The type has no facet, so a refinement names the same ranges under a name of its own and narrows nothing: a
     * facet another type has is no field of the body, and the pinned {@code spec} takes no other value.
     */
    @Test
    void aRefinementAdmitsEveryRangeTheTypeDoes() {
        for (String value : List.of("*/*", "text/*;q=0.5", "text/html;level=1")) {
            admits("renamed", value);
        }
        refuses("renamed: \"text/html;q=2\"", Diagnostic.Code.ATOM_FORM_INVALID, "has the weight \"2\"");
        Map<String, String> bodies = Map.of(
                "r => !media_range ^ { allow_parameters: false }", "unknown field 'allow_parameters'",
                "r => !media_range ^ { max_length: 64 }", "unknown field 'max_length'",
                "r => !http.media_range_type { spec: \"https://www.rfc-editor.org/rfc/rfc7231\" }",
                "'spec' is fixed on 'http.media_range_type'");
        bodies.forEach((body, fragment) -> {
            SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                    () -> processor().resolve(schema("https://example.test/media-range-facet.tn", body)), body);
            assertTrue(thrown.getMessage().contains(fragment), thrown.getMessage());
        });
    }
}
