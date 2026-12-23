package io.ltr8.tson;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bind.annotation.Field;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.bundled.BundledTson;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * A record's field names have a type ([TSON-SCHEMA] §5.2). The grammar admits any single-line token in name
 * position; a record judges its names by its field name type, an identifier unless it says otherwise.
 */
class FieldNameTypeTest {

    private static Diagnostic only(List<Diagnostic> problems) {
        assertEquals(1, problems.size(), problems.toString());
        return problems.getFirst();
    }

    /**
     * A schemaless record's field names are identifiers, and with no declared fields to be unknown against, one
     * that is no identifier is a resolver error, at its own path.
     */
    @Test
    void aSchemalessFieldNameThatIsNoIdentifierIsAResolverError() {
        Diagnostic problem = only(BundledTson.of().validate("{ \"first name\": 1 }"));
        assertEquals(Diagnostic.Code.ATOM_FORM_INVALID, problem.code());
        assertEquals("/first name", problem.path().orElseThrow());
        assertTrue(problem.message().contains("belongs in a map"), problem.message());
        assertEquals(Diagnostic.Code.ATOM_FORM_INVALID, only(BundledTson.of().validate("{ \"@id\": 1 }")).code());
    }

    @Test
    void aQuotedIdentifierIsStillAFieldName() {
        assertEquals(List.of(), BundledTson.of().validate("{ \"order-id\": 1  \"true\": 2 }"));
    }

    private static final String HEADER = """
            !!id:"https://example.test/%s.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema
            """;

    private static String schema(String id, String body) {
        return HEADER.formatted(id) + "{\n" + body + "\n}\n";
    }

    /** A record states its field names' family; a JSON-LD translation's admits a leading @ or $. */
    static final String JSON_LD = schema("json-ld", """
              json_name => !unicode.identifier_type { start_add: "@$" }
              node => !meta.record {
                name_type: json_name
                fields: {
                  "@id" => { type: text }
                  "$ref" => { type: text  optional: true }
                  label => { type: text }
                }
              }
            """);

    @Test
    void aRecordMayStateARelaxedFieldNameType() {
        Tson tson = BundledTson.of();
        tson.resolve(JSON_LD);
    }

    private static List<Diagnostic> read(String schemaText, String id, String body) {
        Tson tson = BundledTson.of();
        tson.resolve(schemaText);
        return tson.validate("!!import:\"https://example.test/" + id + ".tn\"\n" + body);
    }

    /** A document's field names are judged by the record that reads them, not by the identifier default. */
    @Test
    void aDocumentsFieldNamesAreReadByTheirRecordsType() {
        assertEquals(List.of(), read(JSON_LD, "json-ld", "!node { \"@id\": \"a\"  label: \"b\" }"));
        assertEquals(List.of(), read(JSON_LD, "json-ld", "!node { \"@id\": \"a\"  \"$ref\": \"r\"  label: \"b\" }"));
    }

    /**
     * A name of the type the record does not declare is unrecognised, as any other is; one outside the type can be
     * no field either, and is unrecognised at its own path with the type's reason.
     */
    @Test
    void aNameOutsideTheRecordsTypeIsUnknownWithTheTypesReason() {
        assertEquals(Diagnostic.Code.UNRECOGNIZED_FIELD, only(read(JSON_LD, "json-ld",
                "!node { \"@id\": \"a\"  \"@type\": \"t\"  label: \"b\" }")).code());
        Diagnostic refused = only(read(JSON_LD, "json-ld", "!node { \"@id\": \"a\"  \"a b\": 1  label: \"b\" }"));
        assertEquals(Diagnostic.Code.UNRECOGNIZED_FIELD, refused.code());
        assertEquals("/a b", refused.path().orElseThrow());
        assertTrue(refused.message().contains("not a value of the record's name type 'json_name'"), refused.message());
    }

    /** The rule is the reading record's: a record nested in a relaxed one keeps its own identifier names. */
    @Test
    void aNestedRecordJudgesItsOwnNames() {
        String nested = schema("nested", """
                  json_name => !unicode.identifier_type { start_add: "@$" }
                  plain => { a: text }
                  holder => !meta.record { name_type: json_name  fields: {
                    "@id" => { type: text }  inner => { type: plain } } }
                """);
        assertEquals(List.of(), read(nested, "nested", "!holder { \"@id\": \"x\"  inner: { a: \"y\" } }"));
        List<Diagnostic> problems = read(nested, "nested", "!holder { \"@id\": \"x\"  inner: { \"@a\": \"y\" } }");
        assertEquals(List.of(Diagnostic.Code.UNRECOGNIZED_FIELD, Diagnostic.Code.FIELD_REQUIRED),
                problems.stream().map(Diagnostic::code).toList(), problems.toString());
        assertEquals("/inner/@a", problems.getFirst().path().orElseThrow());
        assertTrue(problems.getFirst().message().startsWith("unknown field '@a' on 'plain' -- a record is closed"),
                problems.getFirst().message());
    }

    /**
     * A family's discriminator scan looks ahead across the member's names before any member reads them; a name is
     * judged when the member that reads it does, by that member's type, and once.
     */
    @Test
    void aDiscriminatorScanLeavesTheNamesItCrossesToTheMember() {
        String family = schema("family", """
                  json_name => !unicode.identifier_type { start_add: "@$" }
                  node => !meta.record { name_type: json_name  fields: { "@id" => { type: text } } }
                  pet => abstract node & { "@type": text =?  name: text }
                  dog => pet & { "@type"?: = "dog"  breed: text }
                  cat => pet & { "@type"?: = "cat"  indoor: boolean }
                  holder => { p: pet }
                """);
        assertEquals(List.of(), read(family, "family",
                "!holder { p: { \"@id\": \"x\"  \"@type\": \"dog\"  name: \"Rex\"  breed: \"corgi\" } }"));
        List<Diagnostic> problems = read(family, "family",
                "!holder { p: { \"@id\": \"x\"  \"a b\": 1  \"@type\": \"dog\"  name: \"Rex\"  breed: \"c\" } }");
        assertEquals(Diagnostic.Code.UNRECOGNIZED_FIELD, only(problems).code());
    }

    /** A JSON-LD node bound to a Java record, whose components name the members they hold. */
    public record Node(@Field("@id") String id,
                       @Field("$ref") String ref, String label) {
    }

    /** A name that is no identifier binds by the name the component states, as any other does. */
    private static Tson boundJsonLd() {
        io.ltr8.tson.base.source.SchemaSource source = uri -> JSON_LD;
        io.ltr8.bind.DataBindContext context = io.ltr8.bind.DataBindContext.builder()
                .nameBinder(io.ltr8.bind.DataNameBinder.ofMap(java.util.Map.of("node", Node.class))
                        .orElse(BundledLibraries.MODEL_BINDER))
                .build();
        Tson tson = BundledTson.of(io.ltr8.tson.base.ProcessorConfig.defaults()
                .withSchemaAccess(io.ltr8.tson.base.source.SchemaAccess.of(source))
                .withDataBindContext(context));
        tson.resolve(JSON_LD);
        return tson;
    }

    @Test
    void aRelaxedNameBindsThroughTheComponentThatStatesIt() {
        Tson tson = boundJsonLd();
        Node read = tson.objectReader().read("""
                !!import:"https://example.test/json-ld.tn"
                !node { "@id": "urn:x"  "$ref": "#/a"  label: "x" }""", Node.class);
        assertEquals(new Node("urn:x", "#/a", "x"), read);
        assertEquals(new Node("urn:x", null, "x"), tson.objectReader().read("""
                !!import:"https://example.test/json-ld.tn"
                !node { "@id": "urn:x"  label: "x" }""", Node.class));
    }

    /** Written, a name that is no identifier is quoted, so the document reads back to the same value. */
    @Test
    void aRelaxedNameIsWrittenQuoted() {
        Tson tson = boundJsonLd();
        String written = tson.objectWriter().describing("https://example.test/json-ld.tn", "node")
                .toTson(new Node("urn:x", "#/a", "x"));
        assertTrue(written.contains("\"@id\": \"urn:x\""), written);
        assertTrue(written.contains("label: \"x\""), written);
        assertEquals(new Node("urn:x", "#/a", "x"), tson.objectReader().read(written, Node.class));
    }

    /**
     * An identifier type whose profile admits a single space between two characters makes words field names, judged
     * as names under that profile: a doubled or trailing space is no name of it.
     */
    @Test
    void aWordsNameTypeAdmitsSpacedNamesAndJudgesThemAsNames() {
        String words = schema("words", """
              words => !unicode.identifier_type { continue_add: "-"  medial: " " }
              row => !meta.record { name_type: words  fields: { "first name" => { type: text } } }
            """);
        assertEquals(List.of(), read(words, "words", "!row { \"first name\": \"Ada\" }"));
        assertEquals(Diagnostic.Code.UNRECOGNIZED_FIELD, read(words, "words",
                "!row { \"first name\": \"Ada\"  \"last  name\": \"L\" }").getFirst().code());
    }

    /** A record's field names are names, so a name type that is no identifier family is refused at schema load. */
    @Test
    void aTextNameTypeIsRefused() {
        var thrown = org.junit.jupiter.api.Assertions.assertThrows(io.ltr8.tson.base.SchemaValidationException.class,
                () -> BundledTson.of().resolve(schema("texts", """
                      row => !meta.record { name_type: text  fields: { "first name" => { type: text } } }
                    """)));
        assertTrue(thrown.getMessage().contains("its name_type 'text' is not an identifier family"),
                thrown.getMessage());
    }

    /**
     * A name type's form implies NFC, for a record's names and an enum's alike: under {@code NONE}, two canonically
     * equivalent spellings would be two names. {@code ASCII_CASEFOLD} implies NFC only of ASCII, so it is admitted
     * for a type whose every character is ASCII and refused for one whose profile reaches beyond.
     */
    @Test
    void aNameTypesFormMustImplyNfc() {
        for (String body : new String[] {
                "raw => !unicode.identifier_type { normalization: NONE }\n"
                        + "row => !meta.record { name_type: raw  fields: { a => { type: text } } }",
                "raw => !unicode.identifier_type { normalization: NONE }\n"
                        + "kinds => !meta.enum_type { name_type: raw  members: [a] }",
                "folded => !unicode.identifier_type { normalization: ASCII_CASEFOLD }\n"
                        + "row => !meta.record { name_type: folded  fields: { a => { type: text } } }"}) {
            var thrown = org.junit.jupiter.api.Assertions.assertThrows(
                    io.ltr8.tson.base.SchemaValidationException.class,
                    () -> BundledTson.of().resolve(schema("forms", body)), body);
            assertTrue(thrown.getMessage().contains("cannot judge names") && thrown.getMessage().contains("NFC"),
                    thrown.getMessage());
        }
        BundledTson.of().resolve(schema("ascii", """
              header => !unicode.identifier_type { start: NONE  continue: NONE  normalization: ASCII_CASEFOLD
                start_add: "abcdefghijklmnopqrstuvwxyz"  continue_add: "abcdefghijklmnopqrstuvwxyz0123456789"
                medial: "-" }
              headers => !meta.record { name_type: header  fields: { "content-type" => { type: text } } }
            """));
    }

    /**
     * The {@code ASCII} base makes a case-insensitive ASCII name type one line, an HTTP field name's: admitted under
     * {@code ASCII_CASEFOLD}, and a document's {@code Content-Type} is the field {@code content-type}.
     */
    @Test
    void anAsciiBaseMakesAnHttpFieldNameOneLine() {
        String headers = schema("headers", """
              header => !unicode.identifier_type { start: ASCII  continue: ASCII  medial: "-"
                normalization: ASCII_CASEFOLD }
              headers => !meta.record { name_type: header  fields: { "content-type" => { type: text } } }
            """);
        assertEquals(List.of(), read(headers, "headers", "!headers { \"Content-Type\": \"text/plain\" }"));
        assertEquals(Diagnostic.Code.UNRECOGNIZED_FIELD, only(read(headers, "headers",
                "!headers { \"content-type\": \"a\"  \"x-\u00e9\": 1 }")).code());
    }

    /** The default does not change under a schema either: an identifier, refused at schema load. */
    @Test
    void aNameOutsideTheRecordsTypeIsRefusedAtSchemaLoad() {
        var thrown = org.junit.jupiter.api.Assertions.assertThrows(io.ltr8.tson.base.SchemaValidationException.class,
                () -> BundledTson.of().resolve(schema("default", """
                      node => !meta.record { fields: { "@id" => { type: text } } }
                    """)));
        assertTrue(thrown.getMessage().contains("field name '@id' is not an identifier"), thrown.getMessage());
        org.junit.jupiter.api.Assertions.assertThrows(io.ltr8.tson.base.SchemaValidationException.class,
                () -> BundledTson.of().resolve(schema("number", """
                      node => !meta.record { name_type: int32  fields: { "1" => { type: text } } }
                    """)));
    }

    /** A composition absorbs its supertypes' names, so it takes their name_type, whether it adds or restates. */
    @Test
    void aCompositionInheritsTheFieldNameType() {
        var schema = BundledTson.of().resolve(schema("inherit", """
              json_name => !unicode.identifier_type { start_add: "@$" }
              node => !meta.record { name_type: json_name  fields: {
                "@id" => { type: text }  "$ref" => { type: text  optional: true } } }
              labelled => node & { label: text }
              tightened => node & { "$ref": text }
            """));
        assertEquals("json_name", ((io.ltr8.tson.schema.meta.RecordBody) schema.entries().get("labelled"))
                .nameTypeName());
        assertEquals("json_name", ((io.ltr8.tson.schema.meta.RecordBody) schema.entries().get("tightened"))
                .nameTypeName());
    }

    /**
     * A translation states its name type once, on a fieldless abstract base, and its records take it by composition;
     * the base's family asks nothing of a position typed by a member, which reads untagged.
     */
    @Test
    void aFieldlessBaseGivesItsCompositionsTheirFieldNameType() {
        String mixin = schema("mixin", """
                  json_name => !unicode.identifier_type { start_add: "@$" }
                  json_record => !meta.record { name_type: json_name  extension: ABSTRACT  fields: {} }
                  node => json_record & { "@id": text  label: text }
                  holder => { n: node }
                """);
        assertEquals(List.of(), read(mixin, "mixin", "!holder { n: { \"@id\": \"x\"  label: \"y\" } }"));
        assertEquals(Diagnostic.Code.UNRECOGNIZED_FIELD, only(read(mixin, "mixin",
                "!node { \"@id\": \"x\"  \"a b\": 1  label: \"y\" }")).code());
    }

    /**
     * A parametric record's held body is text, and a declared name that is no identifier is written quoted in it, so a
     * parametric record composing a translation's base, a plain parametric record declaring one, and an explicit one over a
     * words type all hold and close; a plain one applied gives the identifier verdict its hand-written record would.
     */
    @Test
    void aParametricRecordHoldsAndClosesNamesThatAreNoIdentifiers() {
        String records = schema("templates", """
                  json_name => !unicode.identifier_type { start_add: "@" }
                  json_record => !meta.record { name_type: json_name  extension: ABSTRACT  fields: {} }
                  page => <T> json_record & { "@id": T  "@type"?: text }
                  p => page<text>
                  words => !unicode.identifier_type { continue_add: "-"  medial: " " }
                  row => <T> !meta.record { name_type: words  fields: { "first name" => { type: T } } }
                  r => row<text>
                """);
        assertEquals(List.of(), read(records, "templates", "!p { \"@id\": \"x\" }"));
        assertEquals(List.of(), read(records, "templates", "!r { \"first name\": \"Ada\" }"));
        var thrown = org.junit.jupiter.api.Assertions.assertThrows(io.ltr8.tson.base.SchemaValidationException.class,
                () -> BundledTson.of().resolve(schema("plain-template", """
                      box => <T> { "@id": T }
                      b => box<text>
                    """)));
        assertTrue(thrown.getMessage().contains("field name '@id' is not an identifier"), thrown.getMessage());
    }

    /**
     * A parametric record composing a base closes to the record its hand-written spelling is, the base's name type
     * included; and the chain is the resolver's, so the explicit {@code !record} cannot state one
     * ([TSON-SCHEMA] §4.1) -- a record takes a name type from supertypes only through {@code &}.
     */
    @Test
    void aParametricRecordClosesToItsBasesNameTypeAndADeclarationWritesNoChain() {
        String explicit = schema("explicit", """
                  folded => !unicode.identifier_type { normalization: NFKC_CASEFOLD }
                  fbase => !meta.record { name_type: folded  extension: ABSTRACT  fields: {} }
                  box => <T> fbase & { name: T }
                  b => box<text>
                """);
        assertEquals(List.of(), read(explicit, "explicit", "!b { NAME: \"x\" }"));
        var thrown = org.junit.jupiter.api.Assertions.assertThrows(io.ltr8.tson.base.SchemaValidationException.class,
                () -> BundledTson.of().resolve(schema("written", """
                      json_name => !unicode.identifier_type { start_add: "@" }
                      json_record => !meta.record { name_type: json_name  extension: ABSTRACT  fields: {} }
                      n => !meta.record { chain: { supertypes: [json_record] }  fields: { "@id" => { type: text } } }
                    """)));
        assertTrue(thrown.getMessage().contains("states 'chain', which a declaration never writes"),
                thrown.getMessage());
    }

    /**
     * A profile's additions are its own, so the restricted-character rule does not judge them; a character that
     * renders as nothing, or as a character it is not, is the floor no addition lifts, refused at load.
     */
    @Test
    void aProfileMayNotAddAnInvisibleCharacter() {
        for (String added : new String[] {"continue_add: \"\\u{AD}\"", "medial: \"\\u{200B}\"",
                "medial: \"\\u{202E}\"", "continue_add: \"\\u{7}\"", "medial: \"\\u{A0}\""}) {
            var thrown = org.junit.jupiter.api.Assertions.assertThrows(
                    io.ltr8.tson.base.SchemaValidationException.class,
                    () -> BundledTson.of().resolve(schema("invisible", "zw => !unicode.identifier_type { " + added + " }")),
                    added);
            assertTrue(thrown.getMessage().contains("which a profile may not add"), thrown.getMessage());
        }
        BundledTson.of().resolve(schema("spaced", "words => !unicode.identifier_type { medial: \" \" }"));
    }

    /**
     * Two name types are one when their alias chains end at one entry, not when they are spelled alike: an
     * alias of {@code json_name} composes with it, and a record stating the kernel's {@code meta.identifier} with one
     * stating none, that being the type a record has where none is stated.
     */
    @Test
    void nameTypesAreOneByTheEntryTheyResolveTo() {
        BundledTson.of().resolve(schema("aliases", """
              json_name => !unicode.identifier_type { start_add: "@" }
              jn => json_name
              a => !meta.record { name_type: json_name  extension: ABSTRACT  fields: {} }
              b => !meta.record { name_type: jn  extension: ABSTRACT  fields: {} }
              ab => a & b & { "@id": text }
              i => !meta.record { name_type: meta.identifier  extension: ABSTRACT  fields: {} }
              plain => { x: text }
              ip => i & plain
            """));
    }

    /**
     * A record's default name type is the kernel's {@code meta.identifier} itself, and the kernel declares no other
     * name for it ([TSON-SCHEMA] §5.2): {@code meta.field_name}, as a name type or as a field's type, names nothing.
     */
    @Test
    void theKernelDeclaresNoFieldNameRole() {
        assertEquals(List.of("'r': its name_type 'meta.field_name' names nothing in scope"),
                messages("r => !meta.record { name_type: meta.field_name  fields: { x => { type: text } } }"));
        assertEquals(List.of("'r' field 'label' has an unresolved reference 'meta.field_name'"),
                messages("r => { label: meta.field_name }"));
    }

    private static List<String> messages(String body) {
        return BundledTson.of().validateSchema(schema("no-field-name", body)).stream().map(Diagnostic::message)
                .toList();
    }

    /**
     * A schema's own references to its fields -- a group's members, a composition's restated field -- match the
     * declared names exactly, under a folding name type too: the schema is one author's text, and only a
     * document's spelling is matched in the type's form.
     */
    @Test
    void aSchemasOwnReferencesMatchItsFieldNamesExactly() {
        for (String body : new String[] {
                "row => !meta.record { name_type: folded  fields: { name => { type: text  optional: true }\n"
                        + "  email => { type: text  optional: true } }\n"
                        + "  groups: [ { members: [ [NAME] [email] ] } ] }",
                "row => !meta.record { name_type: folded  fields: { name => { type: text } } }\n"
                        + "tight => row & { NAME: text }"}) {
            org.junit.jupiter.api.Assertions.assertThrows(io.ltr8.tson.base.SchemaValidationException.class,
                    () -> BundledTson.of().resolve(schema("exact",
                            "folded => !unicode.identifier_type { normalization: NFKC_CASEFOLD }\n" + body)), body);
        }
    }

    /**
     * An undeclared field's value is skipped unjudged, as the JSON reader skips the member: no type governs it,
     * so the one problem is the field itself, and names inside it meet no rule.
     */
    @Test
    void anUndeclaredFieldsValueIsSkippedUnjudged() {
        List<Diagnostic> problems = read(JSON_LD, "json-ld",
                "!node { \"@id\": \"a\"  label: \"b\"  extra: { \"@z\": 1  \"a b\": 2 } }");
        assertEquals(List.of(Diagnostic.Code.UNRECOGNIZED_FIELD), problems.stream().map(Diagnostic::code).toList(),
                problems.toString());
        assertEquals("/extra", problems.getFirst().path().orElseThrow());
    }

    /**
     * A name type a record states is the one it gets, a schema's own family ({@code at_name}) as readily as the
     * kernel's; a record stating none has the kernel's {@code meta.identifier}.
     */
    @Test
    void aStatedNameTypeIsTheOneTheRecordGets() {
        String local = schema("local-field-name", """
              at_name => !unicode.identifier_type { start_add: "@" }
              stated => !meta.record { name_type: at_name  fields: { "@id" => { type: text } } }
            """);
        assertEquals(List.of(), read(local, "local-field-name", "!stated { \"@id\": \"x\" }"));
        org.junit.jupiter.api.Assertions.assertThrows(io.ltr8.tson.base.SchemaValidationException.class,
                () -> BundledTson.of().resolve(schema("absent", """
                      at_name => !unicode.identifier_type { start_add: "@" }
                      absent => !meta.record { fields: { "@id" => { type: text } } }
                    """)));
    }

    /** Two supertypes with different name types compose names of two types, which no one type judges. */
    @Test
    void supertypesOfTwoNameTypesDoNotCompose() {
        var thrown = org.junit.jupiter.api.Assertions.assertThrows(io.ltr8.tson.base.SchemaValidationException.class,
                () -> BundledTson.of().resolve(schema("disagree", """
                      json_name => !unicode.identifier_type { start_add: "@$" }
                      words => !unicode.identifier_type { medial: " " }
                      node => !meta.record { name_type: json_name  fields: { "@id" => { type: text } } }
                      row => !meta.record { name_type: words  fields: { "first name" => { type: text } } }
                      both => node & row & {}
                    """)));
        assertTrue(thrown.getMessage().contains("have different name types"), thrown.getMessage());
    }

    /**
     * The default is a name type like any other: a plain record's names are {@code meta.identifier}'s, set where it
     * is declared, so a translation's record cannot compose it -- its names were never declared as the other type's.
     * The record to compose is one declared over the translation's type.
     */
    @Test
    void aPlainSupertypeDoesNotComposeWithATranslationsRecord() {
        var thrown = org.junit.jupiter.api.Assertions.assertThrows(io.ltr8.tson.base.SchemaValidationException.class,
                () -> BundledTson.of().resolve(schema("mixed", """
                      json_name => !unicode.identifier_type { start_add: "@$" }
                      json_record => !meta.record { name_type: json_name  extension: ABSTRACT  fields: {} }
                      address => { city: text }
                      node => json_record & address & { "@id": text }
                    """)));
        assertTrue(thrown.getMessage().contains("'json_name' and 'meta.identifier'"), thrown.getMessage());

        String declared = schema("declared", """
                  json_name => !unicode.identifier_type { start_add: "@$" }
                  json_record => !meta.record { name_type: json_name  extension: ABSTRACT  fields: {} }
                  address => json_record & { city: text }
                  node => json_record & address & { "@id": text }
                """);
        assertEquals(List.of(), read(declared, "declared", "!node { \"@id\": \"x\"  city: \"y\" }"));
    }

    /**
     * A document's field name is matched in its name type's form (§5.5): under a case-folding type {@code NAME} is
     * the field {@code name}, as an enum over the same type matches {@code OPEN} to {@code open}, and the two
     * spellings in one record are one field written twice.
     */
    @Test
    void aFieldNameIsMatchedInItsNameTypesForm() {
        String folded = schema("folded", """
                  folded => !unicode.identifier_type { normalization: NFKC_CASEFOLD }
                  row => !meta.record { name_type: folded  fields: { name => { type: text } } }
                """);
        assertEquals(List.of(), read(folded, "folded", "!row { NAME: \"x\" }"));
        assertEquals(Diagnostic.Code.DUPLICATE_FIELD, only(read(folded, "folded",
                "!row { name: \"x\"  NAME: \"y\" }")).code());
    }

    /**
     * Under a folding name type a document's name and its field are spelled two ways, and each pointer takes its
     * own: the data path the name as written, the schema pointer the declaration; a repeat names the field and
     * where it was first given, as whatever spelling it was given in.
     */
    @Test
    void aFoldedNamesPathIsTheNameAsWritten() {
        String folded = schema("folded-path", """
                  folded => !unicode.identifier_type { normalization: NFKC_CASEFOLD }
                  row => !meta.record { name_type: folded  fields: { count => { type: int32 } } }
                """);
        Diagnostic wrong = only(read(folded, "folded-path", "!row { COUNT: x }"));
        assertEquals("/COUNT", wrong.path().orElseThrow());
        assertEquals("/row/count", wrong.schemaPointer().orElseThrow());
        Diagnostic repeated = only(read(folded, "folded-path", "!row { COUNT: 1  Count: 2 }"));
        assertEquals("/Count", repeated.path().orElseThrow());
        assertTrue(repeated.message().contains("the field 'count' is already given, as 'COUNT' at 2:8:"),
                repeated.message());
    }

    /** A family's selector is found in its base's name form too, so a member is chosen however its name is cased. */
    @Test
    void aSelectorIsMatchedInItsBasesNameForm() {
        String family = schema("folded-family", """
                  folded => !unicode.identifier_type { normalization: NFKC_CASEFOLD }
                  base => !meta.record { name_type: folded  extension: ABSTRACT  fields: {} }
                  pet => abstract base & { kind: text =?  name: text }
                  dog => pet & { kind?: = "dog"  breed: text }
                  holder => { p: pet }
                """);
        assertEquals(List.of(), read(family, "folded-family",
                "!holder { p: { KIND: \"dog\"  name: \"Rex\"  Breed: \"corgi\" } }"));
    }

    /**
     * A selector is found in its name form at a base that is a parametric record's application too, which takes the
     * parametric record's name type, as its members do.
     */
    @Test
    void aSelectorIsMatchedInTheNameFormOfAParametricRecordsApplication() {
        String family = schema("folded-template-family", """
                  folded => !unicode.identifier_type { normalization: NFKC_CASEFOLD }
                  base => !meta.record { name_type: folded  extension: ABSTRACT  fields: {} }
                  pet => <B> base & { kind: text =?  name: text  extra?: B }
                  pet_text => pet<text>
                  dog => pet<text> & { kind?: = "dog" }
                  holder => { p: pet_text }
                """);
        assertEquals(List.of(), read(family, "folded-template-family", "!holder { p: { KIND: \"dog\"  name: \"Rex\" } }"));
    }

    @Test
    void annotationNamesStayIdentifiersByTheGrammar() {
        assertEquals(1, BundledTson.of().validate("{ a: @\"x y\" 1 }").size());
    }
}
