package io.ltr8.tson;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.SchemaFetchException;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code identifier_type} end to end: a UAX #31 profile whose text facets apply inside it, so a naming convention is a
 * {@code pattern} and a closed vocabulary of names is {@code members} -- each refused as a facet, where a name outside
 * the profile is refused as the profile. Reached both by refining a family the schema declares ({@code slug}, under a
 * name of its own: the kernel's {@code meta.identifier} is in every closure reaching core) and by constructing the family
 * directly, with the kernel's profile or another. A refinement narrows the text facets and restates the profile, never
 * moves it.
 */
class IdentifierFamilyTest {

    private static final String ID = "https://example.test/names-1.tn";
    private static final String SCHEMA = """
            !!id:"https://example.test/names-1.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              slug => !unicode.identifier_type { continue_add: "-" }
              snake_name => !slug ^ { pattern: "[a-z][a-z0-9_]*" }
              direction => !unicode.identifier_type { members: [north south] }
              route => { name: snake_name  heading: direction }
              handlers => { slug => text }
              kebab_name => !unicode.identifier_type { medial: "-" }
              js_name => !unicode.identifier_type { start: ID  continue: ID  start_add: "$_"  continue_add: "$" }
              short_kebab => !kebab_name ^ { max_length: 12  medial: "-" }
              header => { name: kebab_name  binding: js_name }
            }
            """;

    private static Tson tson() {
        SchemaSource source = uri -> {
            String base = uri.contains("?") ? uri.substring(0, uri.indexOf('?')) : uri;
            if (base.equals(ID)) {
                return SCHEMA;
            }
            throw new SchemaFetchException(uri, SchemaFetchException.Reason.NOT_FOUND,
                    "this fixture serves only " + ID, null);
        };
        return BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(source)));
    }

    private static List<Diagnostic> validate(String body) {
        return tson().validate("!!import:\"" + ID + "\"\n" + body);
    }

    @Test
    void theSchemaItselfLoads() {
        assertEquals(List.of(), tson().validateSchema(SCHEMA));
    }

    @Test
    void aNameInsideTheGrammarAndTheFacetsIsAdmitted() {
        assertEquals(List.of(), validate("!route { name: order_id  heading: north }"));
    }

    @Test
    void aFacetRefusesAWellFormedName() {
        List<Diagnostic> refused = validate("!route { name: orderId  heading: east }");
        assertEquals(2, refused.size(), refused.toString());
        refused.forEach(d -> assertEquals(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, d.code(), d.toString()));
    }

    /** A name outside §7.7 is refused as the grammar, before any facet is asked. */
    @Test
    void theGrammarRefusesBeforeAFacet() {
        List<Diagnostic> refused = validate("!route { name: \"2fast\"  heading: north }");
        assertEquals(1, refused.size(), refused.toString());
        assertEquals("an identifier", refused.getFirst().expected());
        assertEquals(Diagnostic.Code.ATOM_FORM_INVALID, refused.getFirst().code());
    }

    /** A {@code meta.identifier} types a map key as a name, so a key outside the grammar is refused. */
    @Test
    void anIdentifierKeyedMapRefusesAKeyOutsideTheGrammar() {
        assertEquals(List.of(), validate("!handlers { create => a  delete-all => b }"));

        List<Diagnostic> refused = validate("!handlers { create => a  \"2fast\" => b }");
        assertEquals(1, refused.size(), refused.toString());
        assertEquals(Diagnostic.Code.ATOM_FORM_INVALID, refused.getFirst().code());
    }
    /** Kebab case: `-` is medial, so it joins two words and never trails or doubles. */
    @Test
    void anotherProfileIsHeldToItsOwnGrammar() {
        assertEquals(List.of(), validate("!header { name: content-type  binding: \"$scope\" }"));

        List<Diagnostic> refused = validate("!header { name: content--type  binding: \"2d\" }");
        assertEquals(2, refused.size(), refused.toString());
        refused.forEach(d -> assertEquals(Diagnostic.Code.ATOM_FORM_INVALID, d.code(), d.toString()));
    }

    /** The profile facets are fixed where the profile is constructed: a refinement restates them or leaves them. */
    @Test
    void aRefinementThatMovesTheProfileIsRefused() {
        for (String refinement : List.of("!slug ^ { start_add: \"_\" }", "!slug ^ { exclude: \"_\" }",
                "!slug ^ { start: ID }", "!slug ^ { normalization: NONE }",
                "!slug ^ { continue_add: \"-_\" }")) {
            List<Diagnostic> refused = tson().validateSchema(schemaWith("moved => " + refinement));
            assertEquals(1, refused.size(), refinement + ": " + refused);
            assertTrue(refused.getFirst().message().contains("a refinement only restates it"),
                    refused.getFirst().toString());
        }
    }

    @Test
    void anIncoherentProfileIsRefused() {
        List<Diagnostic> refused = tson().validateSchema(
                schemaWith("both => !unicode.identifier_type { continue_add: \"-\"  medial: \"-\" }"));
        assertEquals(1, refused.size(), refused.toString());
        assertTrue(refused.getFirst().message().contains("medial and also Start or Continue"),
                refused.getFirst().toString());
    }

    /**
     * An incoherent profile is refused where it is constructed, whatever names it: no later phase builds it. Its
     * members are not judged, an incoherent profile being none to judge them by.
     */
    @Test
    void anIncoherentProfileIsRefusedWhereverItIsUsed() {
        for (String use : List.of("", "r => { name: both }", "m => { both => text }",
                "e => !meta.enum_type { name_type: both  members: [x y] }",
                "row => !meta.record { name_type: both  fields: { a => { type: text } } }")) {
            for (String profile : List.of("continue_add: \"-\"  medial: \"-\"", "start: NONE  members: [a b]")) {
                List<Diagnostic> refused = tson().validateSchema(
                        schemaWith("both => !unicode.identifier_type { " + profile + " }\n  " + use));
                assertEquals(1, refused.size(), use + ": " + refused);
                assertEquals(Diagnostic.Code.SCHEMA_ERROR, refused.getFirst().code(), refused.getFirst().toString());
                String message = refused.getFirst().message();
                assertTrue(message.endsWith("medial and also Start or Continue")
                        || message.endsWith("the Start set is empty, so no text is an identifier"), message);
            }
        }
    }

    private static String schemaWith(String declaration) {
        return """
                !!id:"https://example.test/profiles-1.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema {
                  slug => !unicode.identifier_type { continue_add: "-" }
                  %s
                }
                """.formatted(declaration);
    }
}
