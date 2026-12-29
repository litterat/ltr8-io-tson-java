package io.ltr8.tson.json;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.Tson;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Which two values are one is the schema type's to say, never the bound class's ([TSON-SCHEMA] §7.5, [TSON-DATA]
 * §2.6): under {@code int32}, {@code 1} and {@code 0x1} are one value even where a field binds them as text, and
 * under {@code text} they are two. Tree and bind mode, and both encodings, give one verdict.
 */
class IdentityByTheSchemasTypeTest {

    private static final String ID = "https://example.test/identity-1.tn";

    private static final String SCHEMA = """
            !!id:"https://example.test/identity-1.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              ints     => { n: set<int32> }
              decimals => { n: set<number> }
              texts    => { n: set<text> }
              by_int   => { m: { int32 => text } }
              by_text  => { m: { text => text } }
            }
            """;

    public record Texts(List<String> n) {
    }

    public record Keyed(Map<String, String> m) {
    }

    private static Tson tson(String entry, Class<?> bound) {
        return BundledTson.of(ProcessorConfig.defaults()
                .withSchemaAccess(SchemaAccess.of((SchemaSource) uri -> SCHEMA))
                .withDataBindContext(DataBindContext.builder()
                        .nameBinder(DataNameBinder.ofMap(Map.of(entry, bound))).build()));
    }

    private static Json json(Tson tson) {
        tson.resolve(SCHEMA);
        return Json.of(tson.schemaRegistry());
    }

    private static String doc(String entry, String body) {
        return "!!import:\"%s\"\n!%s %s".formatted(ID, entry, body);
    }

    private static List<Diagnostic.Code> tsonTree(String entry, String body) {
        List<Diagnostic> problems = new ArrayList<>();
        tson(entry, Object.class).treeReader().withDiagnostics(problems::add).read(doc(entry, body));
        return problems.stream().map(Diagnostic::code).toList();
    }

    private static List<Diagnostic.Code> tsonBound(String entry, String body, Class<?> bound) {
        List<Diagnostic> problems = new ArrayList<>();
        tson(entry, bound).objectReader().withDiagnostics(problems::add).read(doc(entry, body), bound);
        return problems.stream().map(Diagnostic::code).toList();
    }

    private static List<Diagnostic.Code> jsonTree(String entry, String body) {
        List<Diagnostic> problems = new ArrayList<>();
        json(tson(entry, Object.class)).treeReader().withSchema(ID).withDiagnostics(problems::add).readAs(body, entry);
        return problems.stream().map(Diagnostic::code).toList();
    }

    private static List<Diagnostic.Code> jsonBound(String entry, String body, Class<?> bound) {
        List<Diagnostic> problems = new ArrayList<>();
        json(tson(entry, bound)).objectReader().withSchema(ID).withDiagnostics(problems::add)
                .readAs(body, entry, bound);
        return problems.stream().map(Diagnostic::code).toList();
    }

    private static final List<Diagnostic.Code> REPEATED = List.of(Diagnostic.Code.TYPE_MISMATCH);
    private static final List<Diagnostic.Code> REPEATED_KEY = List.of(Diagnostic.Code.DUPLICATE_MAP_KEY);

    @Test
    void twoSpellingsOfOneIntegerAreOneElementBoundAsTextAsInTheTree() {
        for (String other : List.of("0x1", "+1", "0b1")) {
            String body = "{ n: [1 %s] }".formatted(other);
            assertEquals(REPEATED, tsonTree("ints", body), other);
            assertEquals(REPEATED, tsonBound("ints", body, Texts.class), other);
        }
    }

    @Test
    void twoTextsSpellingOneIntegerAreTwoElements() {
        assertEquals(List.of(), tsonTree("texts", "{ n: [\"1\" \"0x1\"] }"));
        assertEquals(List.of(), tsonBound("texts", "{ n: [\"1\" \"0x1\"] }", Texts.class));
        assertEquals(List.of(), jsonTree("texts", "{\"n\": [\"1\", \"0x1\"]}"));
        assertEquals(List.of(), jsonBound("texts", "{\"n\": [\"1\", \"0x1\"]}", Texts.class));
    }

    @Test
    void twoSpellingsOfOneIntegerAreOneKeyBoundAsTextAsInTheTree() {
        String body = "{ m: { 1 => a  0x1 => b } }";
        assertEquals(REPEATED_KEY, tsonTree("by_int", body));
        assertEquals(REPEATED_KEY, tsonBound("by_int", body, Keyed.class));
        String member = "{\"m\": {\"1\": \"a\", \"0x1\": \"b\"}}";
        assertEquals(REPEATED_KEY, jsonTree("by_int", member));
        assertEquals(REPEATED_KEY, jsonBound("by_int", member, Keyed.class));
    }

    @Test
    void twoTextKeysSpellingOneIntegerAreTwoKeys() {
        assertEquals(List.of(), tsonBound("by_text", "{ m: { \"1\" => a  \"0x1\" => b } }", Keyed.class));
        assertEquals(List.of(), jsonBound("by_text", "{\"m\": {\"1\": \"a\", \"0x1\": \"b\"}}", Keyed.class));
    }

    @Test
    void jsonJudgesAnIntegerSetBoundAsTextOnItsIntegers() {
        String body = "{\"n\": [80, 80]}";
        assertEquals(REPEATED, jsonTree("ints", body));
        assertEquals(REPEATED, jsonBound("ints", body, Texts.class));
        assertEquals(List.of(), jsonBound("ints", "{\"n\": [80, 81]}", Texts.class));
    }

    /** An integer's grammar has no exponent or fraction, so JSON's other spellings of 80 are no {@code int32}. */
    @Test
    void jsonsOtherSpellingsOfAnIntegerAreNoInt32() {
        for (String other : List.of("8e1", "80.0")) {
            String body = "{\"n\": [80, %s]}".formatted(other);
            List<Diagnostic.Code> tree = jsonTree("ints", body);
            assertEquals(List.of(Diagnostic.Code.ATOM_FORM_INVALID), tree, other);
            assertEquals(tree, jsonBound("ints", body, Texts.class), other);
        }
    }

    /** {@code 1.5} and {@code 1.50} are one decimal ([TSON-SCHEMA] §7.5), whatever class binds them. */
    @Test
    void twoScalesOfOneDecimalAreOneElementBoundAsTextAsInTheTree() {
        String body = "{\"n\": [1.5, 1.50]}";
        assertEquals(REPEATED, jsonTree("decimals", body));
        assertEquals(REPEATED, jsonBound("decimals", body, Texts.class));
        assertEquals(REPEATED, tsonTree("decimals", "{ n: [1.5 1.50] }"));
        assertEquals(REPEATED, tsonBound("decimals", "{ n: [1.5 1.50] }", Texts.class));
    }
}
