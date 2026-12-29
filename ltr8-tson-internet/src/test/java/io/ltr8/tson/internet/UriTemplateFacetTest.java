package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.internet.UriTemplate;
import io.ltr8.internet.UriTemplateFormat;
import io.ltr8.tson.Tson;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.schema.TsonBundledSchemas;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** net.tn's {@code uri_template} and its facets, end to end: a schema loaded, a document read, its diagnostics. */
class UriTemplateFacetTest {

    private static final String ID = "https://example.test/uri-template.tn";

    private static final String LEVEL_1 = "https://example.com/users/{id}";
    private static final String LEVEL_3 = "https://example.com/search{?q,lang}";
    private static final String LEVEL_4 = "https://example.com/{/segments*}{?fields:3}";

    private static final String SCHEMA = schema(ID, """
            simple => !uri_template ^ { max_level: 1 }
              short => !uri_template ^ { max_length: 32 }
              rooted => !uri_template ^ { pattern: "/.*" }
              listed => !uri_template ^ { members: ["/a/{x}" "/b/{y}"] }
              link => { href: uri_template }
              link_text => { href: uri_template }
              holder => { any?: uri_template  simple?: simple  short?: short  rooted?: rooted  listed?: listed }""");

    /** {@code link}'s class, its template the natural type. */
    @Typename(name = "link")
    public record Link(UriTemplate href) {
    }

    /** {@code link_text}'s class, its template the text as written. */
    @Typename(name = "link_text")
    public record LinkText(String href) {
    }

    private static String schema(String id, String body) {
        return """
                !!id:"%s"
                !!import:"%s"
                !!import:"%s"
                !schema { %s }
                """.formatted(id, TsonBundledSchemas.META_ID, TsonInternet.ID, body);
    }

    private static Tson processor() {
        return Tson.builder().library(TsonInternet.LIBRARY).config(ProcessorConfig.defaults()
                .withDataBindContext(DataBindContext.builder()
                        .nameBinder(DataNameBinder.ofMap(Map.of("link", Link.class, "link_text", LinkText.class)))
                        .build()))
                .build();
    }

    private static Tson loaded() {
        Tson tson = processor();
        tson.resolve(SCHEMA);
        return tson;
    }

    private static List<Diagnostic> read(String field, String value) {
        return loaded().validate("!!import:\"" + ID + "\"\n!holder { " + field + ": \"" + value + "\" }");
    }

    private static void admits(String field, String value) {
        assertEquals(List.of(), read(field, value), field + ": " + value);
    }

    private static void refuses(String field, String value, Diagnostic.Code code, String fragment) {
        List<Diagnostic> reported = read(field, value);
        assertEquals(List.of(code), reported.stream().map(Diagnostic::code).toList(), reported::toString);
        assertTrue(reported.getFirst().message().contains(fragment), reported.toString());
    }

    @Test
    void theSchemaLoadsAndTheInstanceReadsEveryLevel() {
        assertEquals(List.of(), processor().validateSchema(SCHEMA));
        for (String value : List.of(LEVEL_1, "https://example.com/{+path}", LEVEL_3, LEVEL_4, "/plain")) {
            admits("any", value);
        }
        refuses("any", "/{unclosed", Diagnostic.Code.ATOM_FORM_INVALID, "is not a URI Template (RFC 6570)");
        refuses("any", "/{=a}", Diagnostic.Code.ATOM_FORM_INVALID, "reserves for future extension");
    }

    @Test
    void maxLevelAdmitsLevelOneAndRefusesAHigherLevel() {
        admits("simple", LEVEL_1);
        refuses("simple", LEVEL_3, Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION,
                "is a level 3 template, and this type admits levels up to 1 (max_level: 1)");
    }

    @Test
    void theTextFacetsAdmitAndRefuseAsATextsDo() {
        admits("short", LEVEL_1);
        refuses("short", LEVEL_4, Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "more than the maximum 32");
        admits("rooted", "/{a}");
        refuses("rooted", LEVEL_1, Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "does not match the required pattern");
        admits("listed", "/a/{x}");
        refuses("listed", "/c/{z}", Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "is not a member of this type");
    }

    @Test
    void aRefinementThatWidensIsRefusedAtSchemaLoad() {
        for (String body : List.of("a => !uri_template ^ { max_level: 2 }  b => !a ^ { max_level: 3 }",
                "a => !uri_template ^ { max_length: 10 }  b => !a ^ { max_length: 20 }")) {
            SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                    () -> processor().resolve(schema("https://example.test/uri-template-widen.tn", body)), body);
            assertTrue(thrown.getMessage().contains("not a valid refinement"), thrown.getMessage());
        }
        assertEquals(List.of(), processor().validateSchema(schema("https://example.test/uri-template-narrow.tn",
                "a => !uri_template ^ { max_level: 3 }  b => !a ^ { max_level: 2 }")));
    }

    @Test
    void anIncoherentBodyIsRefusedAtSchemaLoad() {
        Map<String, String> bodies = Map.of(
                "t => !uri_template ^ { max_level: 0 }", "max_level 0 is outside the family range 1-4",
                "t => !uri_template ^ { max_level: 5 }", "max_level 5 is outside the family range 1-4",
                "t => !uri_template ^ { min_length: 10  max_length: 3 }", "min_length 10 is above max_length 3");
        bodies.forEach((body, fragment) -> {
            SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                    () -> processor().resolve(schema("https://example.test/uri-template-incoherent.tn", body)),
                    body);
            assertTrue(thrown.getMessage().contains(fragment), thrown.getMessage());
        });
    }

    @Test
    void aValueBindsToItsNaturalClassAndToItsText() {
        Tson tson = loaded();
        Link natural = tson.objectReader().read("!!import:\"" + ID + "\"\n!link { href: \"" + LEVEL_3 + "\" }",
                Link.class);
        assertEquals(UriTemplateFormat.STANDARD.readUriTemplate(LEVEL_3), natural.href());
        assertEquals(List.of("q", "lang"), natural.href().variables());
        assertEquals(new LinkText(LEVEL_3), tson.objectReader().read(
                "!!import:\"" + ID + "\"\n!link_text { href: \"" + LEVEL_3 + "\" }", LinkText.class));
    }

    /** A template is its text, so a write is the text read and another spelling another value. */
    @Test
    void aValueWrittenReadsBackToAnEqualValueInTheSameText() {
        Tson tson = loaded();
        Link value = new Link(UriTemplateFormat.STANDARD.readUriTemplate("/%7e/{x}"));
        String written = tson.objectWriter().toTson(value);
        assertTrue(written.contains("\"/%7e/{x}\""), written);
        Link reread = tson.objectReader().withSchema(ID).readAs(written, "link", Link.class);
        assertEquals(value, reread);
        assertNotEquals(UriTemplateFormat.STANDARD.readUriTemplate("/~/{x}"), reread.href());
    }
}
