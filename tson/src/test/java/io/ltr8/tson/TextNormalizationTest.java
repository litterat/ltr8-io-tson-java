package io.ltr8.tson;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.SchemaFetchException;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code text_type}'s {@code normalization} end to end ([TSON-SCHEMA] §5.5): a value is its token's text put
 * into the form, and everything downstream judges the value -- the facets, a pin, map-key identity, the output.
 * {@code NFKC_CASEFOLD} makes the names of a case-insensitive naming system one value however they are cased.
 */
class TextNormalizationTest {

    private static final String ID = "https://example.test/normalized-1.tn";
    private static final String SCHEMA = """
            !!id:"https://example.test/normalized-1.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              header_name => !unicode.identifier_type { start: NONE  continue: NONE
                start_add: "abcdefghijklmnopqrstuvwxyz"  continue_add: "abcdefghijklmnopqrstuvwxyz0123456789-"
                normalization: NFKC_CASEFOLD }
              domain => !unicode.text_type { pattern: "[a-z0-9.-]+"  normalization: NFKC_CASEFOLD }
              charset => !unicode.text_type { members: [UTF-8 us-ascii]  normalization: NFKC_CASEFOLD }
              name => !unicode.identifier_type { continue_add: "-" }
              request => { headers?: {header_name => text}  host?: domain  charset?: charset  label?: name }
              idempotent => { header: header_name = Idempotency-Key }
              safe_header => !meta.enum_type { name_type: header_name  members: [Accept content-type] }
              allowed => { h: safe_header }
              chosen => { h: safe_header = Content-Type }
              typed_by => <T> { w?: T }
              safe_typed => typed_by<safe_header> & { w?: ~ Content-Type }
              picked => { p: safe_typed }
              web => !uri ^ { schemes: [HTTP https] }
              link => { to: web }
              folded_name => !unicode.identifier_type { start: NONE  continue: NONE
                start_add: "abcdefghijklmnopqrstuvwxyz"  continue_add: "abcdefghijklmnopqrstuvwxyz0123456789-"
                normalization: ASCII_CASEFOLD }
              accent => !unicode.text_type { members: ["\u00e9"]  normalization: ASCII_CASEFOLD }
              message => { fields?: {folded_name => text}  accent?: accent }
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

    private static String document(String body) {
        return "!!import:\"" + ID + "\"\n" + body;
    }

    private static List<Diagnostic.Code> codes(String body) {
        return tson().validate(document(body)).stream().map(Diagnostic::code).toList();
    }

    @Test
    void theSchemaLoads() {
        assertEquals(List.of(), tson().validateSchema(SCHEMA));
    }

    @Test
    void aFoldedValueIsWhatTheTreeHolds() {
        TsonValue tree = tson().treeReader().read(document("!request { host: Example.COM  charset: utf-8 }"));
        assertEquals("example.com", tree.get("host").asString().orElseThrow());
        assertEquals("utf-8", tree.get("charset").asString().orElseThrow());
    }

    /** The pattern and the member set judge the value, so a spelling neither admits as written is admitted. */
    @Test
    void theFacetsJudgeTheValueNotTheSpelling() {
        assertEquals(List.of(), codes("!request { host: Example.COM  charset: Us-Ascii }"));
        assertEquals(List.of(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION), codes("!request { charset: latin1 }"));
    }

    @Test
    void twoSpellingsOfOneNameAreOneMapKey() {
        assertEquals(List.of(), codes("!request { headers: { Content-Type => a  Accept => b } }"));
        assertEquals(List.of(Diagnostic.Code.DUPLICATE_MAP_KEY),
                codes("!request { headers: { Content-Type => a  content-type => b } }"));
    }

    /** NFKC folds a full-width spelling to ASCII before the profile judges it, so it is the same name. */
    @Test
    void aFullWidthSpellingIsTheSameName() {
        assertEquals(List.of(Diagnostic.Code.DUPLICATE_MAP_KEY), codes(
                "!request { headers: { content-type => a  \"Ｃontent-Ｔype\" => b } }"));
    }

    @Test
    void aPinComparesValues() {
        assertEquals(List.of(), codes("!idempotent { header: idempotency-key }"));
        assertEquals(List.of(), codes("!idempotent { header: IDEMPOTENCY-KEY }"));
        assertEquals(List.of(Diagnostic.Code.FIELD_FIXED), codes("!idempotent { header: request-id }"));
    }

    @Test
    void theWriterEmitsTheValue() {
        Tson tson = tson();
        TsonValue tree = tson.treeReader().read(document("!request { headers: { Content-Type => a } }"));
        String written = tson.treeWriter().describing(ID).toTson(tree);
        assertTrue(written.contains("content-type"), written);
    }

    /** An identifier's form is NFC by default, and a quoted decomposed spelling reads as its composed value. */
    @Test
    void anIdentifierIsNfcNormalisedRatherThanRefused() {
        TsonValue tree = tson().treeReader().read(document("!request { label: \"café\" }"));
        assertEquals("café", tree.get("label").asString().orElseThrow());
    }

    @Test
    void aRefinementCannotSetANormalization() {
        List<Diagnostic> refused = tson().validateSchema(SCHEMA.replace(
                "name => !unicode.identifier_type { continue_add: \"-\" }",
                "name => !unicode.identifier_type { continue_add: \"-\" }\n"
                        + "  folded => !text ^ { normalization: NFKC_CASEFOLD }"));
        assertEquals(1, refused.size(), refused.toString());
        assertTrue(refused.getFirst().message().contains("fixed where it is constructed"), refused.toString());
    }

    @Test
    void aRegexIsAlwaysItsTextAsWritten() {
        List<Diagnostic> refused = tson().validateSchema(SCHEMA.replace(
                "name => !unicode.identifier_type { continue_add: \"-\" }",
                "name => !unicode.identifier_type { continue_add: \"-\" }\n"
                        + "  folded => !unicode.regex_type { normalization: NFKC }"));
        assertEquals(1, refused.size(), refused.toString());
    }

    /** A fold over a whole URI, IRI or address would fold a path or a local part that compares with case. */
    @Test
    void aUriAnIriAndAnEmailAreAlwaysTheirTextAsWritten() {
        for (String constructor : List.of("net.uri_type", "net.iri_type", "net.email_type")) {
            List<Diagnostic> refused = tson().validateSchema(SCHEMA.replace(
                    "name => !unicode.identifier_type { continue_add: \"-\" }",
                    "name => !unicode.identifier_type { continue_add: \"-\" }\n  folded => !" + constructor
                            + " { normalization: NFKC_CASEFOLD }"));
            assertEquals(1, refused.size(), constructor + ": " + refused);
            assertTrue(refused.getFirst().message().contains("'normalization' is fixed on '" + constructor + "'"),
                    refused.toString());
        }
    }

    /**
     * Two members differing only by composition are one value, NFC being the floor of every comparison (§5.5):
     * the member set's own uniqueness refuses them before the family's coherence check is reached.
     */
    @Test
    void membersDifferingOnlyByCompositionAreOneValue() {
        List<Diagnostic> refused = tson().validateSchema(SCHEMA.replace("members: [\"\u00e9\"]",
                "members: [\"\u00e9\" \"e\u0301\"]"));
        assertEquals(1, refused.size(), refused.toString());
        assertTrue(refused.getFirst().message().contains("requires unique elements"), refused.toString());
    }

    /** An enum's members match in NFC as well, whatever its name type's form. */
    @Test
    void anEnumMatchesADecomposedSpellingOfItsMember() {
        Tson tson = BundledTson.of();
        tson.resolve("""
                !!id:"https://example.test/normalized-enum.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema {
                  accented => !enum ["caf\u00e9" tea]
                  order    => { drink: accented }
                }
                """);
        assertEquals(List.of(), tson.validate("!!import:\"https://example.test/normalized-enum.tn\"\n"
                + "!order { drink: \"cafe\u0301\" }"));
    }

    @Test
    void twoMembersThatAreOneValueAreRefused() {
        List<Diagnostic> refused = tson().validateSchema(SCHEMA.replace("members: [UTF-8 us-ascii]",
                "members: [UTF-8 utf-8]"));
        assertEquals(1, refused.size(), refused.toString());
        assertTrue(refused.getFirst().message().contains("are one value under NFKC_CASEFOLD"), refused.toString());
    }

    /** An enum matches its members in its name type's form: here a case-folding identifier's. */
    @Test
    void anEnumMatchesInItsLabelTypesForm() {
        assertEquals(List.of(), codes("!allowed { h: Content-Type }"));
        assertEquals(List.of(), codes("!allowed { h: ACCEPT }"));
        assertEquals(List.of(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION), codes("!allowed { h: x-trace }"));
        TsonValue tree = tson().treeReader().read(document("!allowed { h: CONTENT-TYPE }"));
        assertEquals("content-type", tree.get("h").asString().orElseThrow());
    }

    /** A pin on an enum field is a value of the enum, so the schema loads and any casing of it matches. */
    @Test
    void anEnumPinIsAValueInTheLabelTypesForm() {
        assertEquals(List.of(), codes("!chosen { h: content-type }"));
        assertEquals(List.of(Diagnostic.Code.FIELD_FIXED), codes("!chosen { h: accept }"));
    }

    /** A scheme set's elements are scheme_names, folded as RFC 3986 §3.1 compares a scheme. */
    @Test
    void aSchemeSetHoldsFoldedSchemes() {
        assertEquals(List.of(), codes("!link { to: \"HTTPS://example.com/\" }"));
        assertEquals(List.of(), codes("!link { to: \"http://example.com/\" }"));
        assertEquals(List.of(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION), codes("!link { to: \"ftp://example.com/\" }"));
        assertEquals(1, tson().validateSchema(SCHEMA.replace("schemes: [HTTP https]", "schemes: [HTTP http]")).size());
        assertEquals(1, tson().validateSchema(SCHEMA.replace("schemes: [HTTP https]", "schemes: [\"ht tp\"]")).size());
    }

    /**
     * A default restated over an application, on a field the argument types as an enum, is a value of the enum,
     * matched in the name type's form.
     */
    @Test
    void aDefaultRestatedOverAnApplicationIsMatchedInTheLabelTypesForm() {
        assertEquals(List.of(), tson().validateSchema(SCHEMA));
        TsonValue tree = tson().treeReader().read(document("!picked { p: {} }"));
        assertEquals("content-type", tree.get("p").get("w").asString().orElseThrow());
        List<Diagnostic> refused = tson().validateSchema(SCHEMA.replace("w?: ~ Content-Type", "w?: ~ X-Trace"));
        assertEquals(1, refused.size(), refused.toString());
        assertTrue(refused.getFirst().message().contains("X-Trace"), refused.toString());
    }

    /** {@code ASCII_CASEFOLD} folds A..Z, so any casing of an ASCII name is the one value. */
    @Test
    void anAsciiFoldAdmitsANameHoweverItIsCased() {
        assertEquals(List.of(), codes("!message { fields: { Content-Type => a  ACCEPT => b } }"));
        assertEquals(List.of(Diagnostic.Code.DUPLICATE_MAP_KEY),
                codes("!message { fields: { Content-Type => a  content-type => b } }"));
        TsonValue tree = tson().treeReader().read(document("!message { fields: { Content-Type => a } }"));
        assertEquals("a", tree.get("fields").get("content-type").asString().orElseThrow());
    }

    /**
     * Nothing outside A..Z moves: a full-width spelling and one with the Kelvin sign U+212A stay what they are,
     * and an ASCII profile refuses them, as RFC 9110 refuses them as field names.
     */
    @Test
    void anAsciiFoldLeavesACompatibilityCharacterAlone() {
        assertEquals(List.of(Diagnostic.Code.ATOM_FORM_INVALID),
                codes("!message { fields: { \"\uff23ontent-\uff34ype\" => a } }"));
        assertEquals(List.of(Diagnostic.Code.ATOM_FORM_INVALID),
                codes("!message { fields: { \"\u212aeep-Alive\" => a } }"));
    }

    /**
     * The fold runs no Unicode normalization on the value, but no comparison goes below NFC ([TSON-SCHEMA] §5.5), so
     * a decomposed spelling is its composed member.
     */
    @Test
    void anAsciiFoldStillMatchesADecomposedSpellingInNfc() {
        assertEquals(List.of(), codes("!message { accent: \"\u00e9\" }"));
        assertEquals(List.of(), codes("!message { accent: \"e\u0301\" }"));
    }

    /** {@code net.scheme_name} folds ASCII only, so a full-width scheme is not a scheme at all. */
    @Test
    void aSchemeSetRefusesAFullWidthScheme() {
        List<Diagnostic> refused = tson().validateSchema(SCHEMA.replace("schemes: [HTTP https]",
                "schemes: [\"\uff28\uff34\uff34\uff30\" https]"));
        assertEquals(1, refused.size(), refused.toString());
    }

    private static String message(String body) {
        List<Diagnostic> problems = tson().validate(document(body));
        assertEquals(1, problems.size(), problems.toString());
        return problems.getFirst().message();
    }

    /**
     * A refusal quotes the token as written, then the value the facets judged: the written spelling is what a
     * reader -- or a repair of a generated document -- has to find in the document.
     */
    @Test
    void aRefusalQuotesTheWrittenSpellingThenTheValue() {
        assertTrue(message("!request { charset: LATIN1 }").contains(
                "\"LATIN1\" (read as \"latin1\" under NFKC_CASEFOLD) is not a member of this type"));
        assertTrue(message("!request { host: \"Exa_mple\" }").contains(
                "\"Exa_mple\" (read as \"exa_mple\" under NFKC_CASEFOLD) does not match the required pattern"));
        assertTrue(message("!allowed { h: X-Trace }").contains(
                "\"X-Trace\" (read as \"x-trace\" under NFKC_CASEFOLD) is not a member of this enum"));
        assertTrue(message("!link { to: \"FTP://example.com/\" }").startsWith("'web': \"FTP://example.com/\" "));
    }

    /** A token its form leaves alone is quoted once. */
    @Test
    void aTokenTheFormLeavesAloneIsQuotedOnce() {
        String refused = message("!request { charset: latin1 }");
        assertTrue(refused.contains("\"latin1\" is not a member of this type"), refused);
    }
}
