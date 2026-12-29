package io.ltr8.tson.json;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.bind.annotation.Annotated;
import io.ltr8.bind.annotation.Transparent;
import io.ltr8.tson.Tson;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Annotations are never part of a value's identity, and a type annotation is only where it selected a variant
 * ([TSON-SCHEMA] §7.5, [TSON-DATA] §2.6): {@code @a 1} and {@code @b 1} are one value, {@code !int32 1} and {@code 1}
 * at an {@code int32} are one, {@code !cm 5} and {@code !inch 5} under a choice of the two are two. A bridge or a
 * box is judged on what the atom read, and a subtype's value compares as its own atom compares it. Tree and bind,
 * and JSON where the form exists; a bound class that would hold two values of two variants as one is refused.
 */
class AnnotationsAndTagsInIdentityTest {

    private static final String ID = "https://example.test/identity-tags-1.tn";

    private static final String SCHEMA = """
            !!id:"https://example.test/identity-tags-1.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              note       => text
              cm         => !number ^ { min: 0 }
              inch       => !number ^ { min: 0 }
              centimetre => cm
              length     => (cm | inch)
              ints       => { n: set<int32> }
              decimals   => { n: set<number> }
              integers   => { n: set<integer> }
              lengths    => { n: set<length> }
              pinned     => { k: int32 = 5 }
              by_int     => { m: { int32 => text } }
              by_number  => { m: { number => text } }
              shape      => abstract { n: int32 }
              square     => shape & {}
              circle     => shape & {}
              shapes     => { s: set<shape> }
              point      => { x: int32 }
              mark       => point & {}
              points     => { s: set<point> }
              holder     => { x: length  i: int32 }
              holders    => { s: set<holder> }
              by_length  => { m: { length => text } }
              cm_r       => { v: number }
              inch_r     => { v: number }
              cm_r_alias => cm_r
              length_r   => (cm_r | inch_r)
              by_length_r => { m: { length_r => text } }
              ulengths   => !meta.array { element_type: length  unique_items: true }
              unique_lengths => { n: ulengths }
            }
            """;

    public record Ints(List<Integer> n) {
    }

    public record Integers(List<BigInteger> n) {
    }

    public record Lengths(List<BigDecimal> n) {
    }

    public record LengthKeys(Map<BigDecimal, String> m) {
    }

    public record LengthSet(Set<BigDecimal> n) {
    }

    /** A class of each record variant's own, under a key class that is their union: it keeps the variant. */
    public sealed interface RecordLength permits Centimetres, Inches {
    }

    public record Centimetres(BigDecimal v) implements RecordLength {
    }

    public record Inches(BigDecimal v) implements RecordLength {
    }

    public record RecordLengthKeys(Map<RecordLength, String> m) {
    }

    public record Pinned(int k) {
    }

    public record Keyed(Map<Integer, String> m) {
    }

    /** A caller's class over a number's text, whose own equality tells two spellings apart. */
    @Transparent
    public record Spelled(String text) {
    }

    public record SpelledInts(List<Spelled> n) {
    }

    public record SpelledKeys(Map<Spelled, String> m) {
    }

    public record AnnotatedInts(List<Annotated<String>> n) {
    }

    /** Each record variant of {@code length_r} bound to a class of its own. */
    private static final Map<String, Class<?>> RECORD_VARIANTS = Map.of("cm_r", Centimetres.class,
            "cm_r_alias", Centimetres.class, "inch_r", Inches.class);

    private static Tson tson(String entry, Class<?> bound) {
        DataNameBinder binder = name -> name.equals(entry) ? bound : RECORD_VARIANTS.containsKey(name)
                ? RECORD_VARIANTS.get(name) : BundledLibraries.MODEL_BINDER.resolve(name);
        return BundledTson.of(ProcessorConfig.defaults()
                .withSchemaAccess(SchemaAccess.of((SchemaSource) uri -> SCHEMA))
                .withDataBindContext(DataBindContext.builder().nameBinder(binder).build()));
    }

    private static Json json(Tson tson) {
        tson.resolve(SCHEMA);
        return Json.of(tson.schemaRegistry());
    }

    private static String doc(String entry, String body) {
        return "!!import:\"%s\"\n!%s %s".formatted(ID, entry, body);
    }

    private static List<Diagnostic.Code> codes(List<Diagnostic> problems) {
        return problems.stream().map(Diagnostic::code).toList();
    }

    private static List<Diagnostic.Code> tsonTree(String entry, String body) {
        List<Diagnostic> problems = new ArrayList<>();
        tson(entry, Object.class).treeReader().withDiagnostics(problems::add).read(doc(entry, body));
        return codes(problems);
    }

    private static List<Diagnostic.Code> tsonBound(String entry, String body, Class<?> bound) {
        List<Diagnostic> problems = new ArrayList<>();
        tson(entry, bound).objectReader().withDiagnostics(problems::add).read(doc(entry, body), bound);
        return codes(problems);
    }

    private static List<Diagnostic.Code> jsonTree(String entry, String body) {
        List<Diagnostic> problems = new ArrayList<>();
        json(tson(entry, Object.class)).treeReader().withSchema(ID).withDiagnostics(problems::add).readAs(body, entry);
        return codes(problems);
    }

    private static List<Diagnostic.Code> jsonBound(String entry, String body, Class<?> bound) {
        List<Diagnostic> problems = new ArrayList<>();
        json(tson(entry, bound)).objectReader().withSchema(ID).withDiagnostics(problems::add)
                .readAs(body, entry, bound);
        return codes(problems);
    }

    private static final List<Diagnostic.Code> NONE = List.of();
    private static final List<Diagnostic.Code> REPEATED = List.of(Diagnostic.Code.TYPE_MISMATCH);
    private static final List<Diagnostic.Code> REPEATED_KEY = List.of(Diagnostic.Code.DUPLICATE_MAP_KEY);

    // ── A: annotations, and a tag restating the declared type ────────────

    @Test
    void twoAnnotationsOnOneValueAreOneElement() {
        String body = "{ n: [@note:\"a\" 1 @note:\"b\" 1] }";
        assertEquals(REPEATED, tsonTree("ints", body));
        assertEquals(REPEATED, tsonBound("ints", body, Ints.class));
    }

    @Test
    void aTagRestatingTheElementTypeMakesNoSecondElement() {
        String body = "{ n: [!int32 1 1] }";
        assertEquals(REPEATED, tsonTree("ints", body));
        assertEquals(REPEATED, tsonBound("ints", body, Ints.class));
    }

    @Test
    void twoAnnotationsOnOneKeyAreOneKey() {
        String body = "{ m: { @note:\"a\" 1 => x  @note:\"b\" 1 => y } }";
        assertEquals(REPEATED_KEY, tsonTree("by_int", body));
        assertEquals(REPEATED_KEY, tsonBound("by_int", body, Keyed.class));
    }

    @Test
    void aPinnedValueStatedWithAnAnnotationIsThePinnedValue() {
        assertEquals(NONE, tsonTree("pinned", "{ k: @note:\"why\" 5 }"));
        assertEquals(NONE, tsonBound("pinned", "{ k: @note:\"why\" 5 }", Pinned.class));
        assertEquals(NONE, tsonTree("pinned", "{ k: !int32 5 }"));
    }

    // ── A: a tag that selected a variant ─────────────────────────────────

    /** {@code lengths} read in each mode of each encoding, TSON tree and bind then JSON tree and bind. */
    private static List<List<Diagnostic.Code>> lengths(String tson, String json) {
        return List.of(tsonTree("lengths", tson), tsonBound("lengths", tson, Lengths.class),
                jsonTree("lengths", json), jsonBound("lengths", json, Lengths.class));
    }

    @Test
    void valuesOfTwoVariantsAreTwoElements() {
        assertEquals(List.of(NONE, NONE, NONE, NONE), lengths("{ n: [!cm 5 !inch 5] }",
                "{\"n\": [{\"$type\": \"cm\", \"$value\": 5}, {\"$type\": \"inch\", \"$value\": 5}]}"));
    }

    @Test
    void twoValuesOfOneVariantAreOneElement() {
        assertEquals(List.of(REPEATED, REPEATED, REPEATED, REPEATED), lengths("{ n: [!cm 5 !cm 5.0] }",
                "{\"n\": [{\"$type\": \"cm\", \"$value\": 5}, {\"$type\": \"cm\", \"$value\": 5.0}]}"));
    }

    /** The variant is compared, not the tag's spelling: an alias of a variant selects it. */
    @Test
    void anAliasOfAVariantSelectsThatVariant() {
        assertEquals(List.of(REPEATED, REPEATED, REPEATED, REPEATED), lengths("{ n: [!cm 5 !centimetre 5] }",
                "{\"n\": [{\"$type\": \"cm\", \"$value\": 5}, {\"$type\": \"centimetre\", \"$value\": 5}]}"));
    }

    @Test
    void annotationsOnTwoValuesOfOneVariantMakeNoSecondElement() {
        String body = "{ n: [@note:\"x\" !cm 5 @note:\"y\" !cm 5] }";
        assertEquals(REPEATED, tsonTree("lengths", body));
        assertEquals(REPEATED, tsonBound("lengths", body, Lengths.class));
    }

    /** A record's tag selects a member of its family where the position is abstract, or a subtype where not. */
    @Test
    void aRecordsTagCountsWhereItSelectedAMember() {
        assertEquals(List.of(NONE, REPEATED, NONE, REPEATED), List.of(
                tsonTree("shapes", "{ s: [!square { n: 1 } !circle { n: 1 }] }"),
                tsonTree("shapes", "{ s: [!square { n: 1 } !square { n: 1 }] }"),
                tsonTree("points", "{ s: [!mark { x: 1 } { x: 1 }] }"),
                tsonTree("points", "{ s: [!point { x: 1 } { x: 1 }] }")));
    }

    /** A key typed by a choice keeps the variant its tag selected; JSON writes such a key in pairs form. */
    @Test
    void aKeysVariantIsPartOfIt() {
        String cm = "[{\"$type\": \"cm\", \"$value\": 5}, \"a\"]";
        String cmInch = "[" + cm + ", [{\"$type\": \"inch\", \"$value\": 5}, \"b\"]]";
        String cmAlias = "[" + cm + ", [{\"$type\": \"centimetre\", \"$value\": 5}, \"b\"]]";
        String recordAlias = "{ m: { !cm_r { v: 5 } => a  !cm_r_alias { v: 5 } => b } }";
        assertEquals(List.of(NONE, REPEATED_KEY, NONE, REPEATED_KEY, REPEATED_KEY), List.of(
                tsonTree("by_length", "{ m: { !cm 5 => a  !inch 5 => b } }"),
                tsonTree("by_length", "{ m: { !cm 5 => a  !centimetre 5 => b } }"),
                jsonTree("by_length", "{\"m\": " + cmInch + "}"),
                jsonTree("by_length", "{\"m\": " + cmAlias + "}"),
                tsonBound("by_length_r", recordAlias, RecordLengthKeys.class)));
    }

    // ── A: a bound class that would merge two variants ───────────────────

    private static final String MERGED_KEYS = "field 'm''s key is typed by the choice 'length', whose variants 'cm' "
            + "and 'inch' each read to java.math.BigDecimal, so Map's key holds two keys that differ in their variant "
            + "alone as one -- declare it a sealed interface or an @Union over a class of each variant's own, which a "
            + "record variant binds; an atom variant reads to its family's value whatever its binding, so where two "
            + "atom variants share a class no bound class keeps them apart, and only a tree read does";

    /** The diagnostics of reading {@code body} as {@code entry} bound to {@code bound}, TSON then JSON. */
    private static List<List<Diagnostic>> bothBound(String entry, String tsonBody, String jsonBody, Class<?> bound,
                                                    List<Object> values) {
        List<Diagnostic> tsonProblems = new ArrayList<>();
        values.add(tson(entry, bound).objectReader().withDiagnostics(tsonProblems::add)
                .read(doc(entry, tsonBody), bound));
        List<Diagnostic> jsonProblems = new ArrayList<>();
        values.add(json(tson(entry, bound)).objectReader().withSchema(ID).withDiagnostics(jsonProblems::add)
                .readAs(jsonBody, entry, bound));
        return List.of(tsonProblems, jsonProblems);
    }

    /** One key is enough: the class is refused when the reader is built, before any document is weighed. */
    @Test
    void aKeyClassHoldingTwoVariantsAsOneIsRefused() {
        List<Object> values = new ArrayList<>();
        for (List<Diagnostic> problems : bothBound("by_length", "{ m: { !cm 5 => a } }",
                "{\"m\": [[{\"$type\": \"cm\", \"$value\": 5}, \"a\"]]}", LengthKeys.class, values)) {
            assertEquals(List.of(Diagnostic.Code.BIND_MISMATCH), codes(problems));
            assertTrue(problems.getFirst().message().contains(MERGED_KEYS), problems.getFirst().message());
        }
        assertEquals(Arrays.asList(null, null), values);
    }

    @Test
    void aSetHoldingTwoVariantsAsOneIsRefused() {
        String tson = "{ n: [!cm 5 !inch 5] }";
        String json = "{\"n\": [{\"$type\": \"cm\", \"$value\": 5}, {\"$type\": \"inch\", \"$value\": 5}]}";
        List<Object> values = new ArrayList<>();
        List<List<Diagnostic>> verdicts = new ArrayList<>(bothBound("lengths", tson, json, LengthSet.class, values));
        verdicts.addAll(bothBound("unique_lengths", tson, json, LengthSet.class, values));
        for (List<Diagnostic> problems : verdicts) {
            assertEquals(List.of(Diagnostic.Code.BIND_MISMATCH), codes(problems));
            assertTrue(problems.getFirst().message().contains("field 'n''s element is typed by the choice 'length', "
                    + "whose variants 'cm' and 'inch' each read to java.math.BigDecimal, so Set's element holds two "
                    + "elements that differ in their variant alone as one"), problems.getFirst().message());
        }
    }

    /** A list keeps every element, so the variant it does not hold loses nothing. */
    @Test
    void aListOfTwoVariantsHoldsBoth() {
        List<Object> values = new ArrayList<>();
        String json = "{\"n\": [{\"$type\": \"cm\", \"$value\": 5}, {\"$type\": \"inch\", \"$value\": 5}]}";
        assertEquals(List.of(NONE, NONE), bothBound("unique_lengths", "{ n: [!cm 5 !inch 5] }", json,
                Lengths.class, values).stream().map(AnnotationsAndTagsInIdentityTest::codes).toList());
        Lengths both = new Lengths(List.of(new BigDecimal(5), new BigDecimal(5)));
        assertEquals(List.of(both, both), values);
    }

    @Test
    void aKeyClassOverEachVariantsOwnClassHoldsBoth() {
        List<Object> values = new ArrayList<>();
        String json = "{\"m\": [[{\"$type\": \"cm_r\", \"v\": 5}, \"a\"], [{\"$type\": \"inch_r\", \"v\": 5}, \"b\"]]}";
        String tson = "{ m: { !cm_r { v: 5 } => a  !inch_r { v: 5 } => b } }";
        assertEquals(List.of(NONE, NONE), bothBound("by_length_r", tson, json, RecordLengthKeys.class, values)
                .stream().map(AnnotationsAndTagsInIdentityTest::codes).toList());
        RecordLengthKeys both = new RecordLengthKeys(Map.of(new Centimetres(new BigDecimal(5)), "a",
                new Inches(new BigDecimal(5)), "b"));
        assertEquals(List.of(both, both), values);
    }

    /** A tree's node below an element is tagged by the type that read it, so a variant counts there too. */
    @Test
    void aVariantBelowAnElementCountsInATree() {
        assertEquals(List.of(NONE, REPEATED, REPEATED), List.of(
                tsonTree("holders", "{ s: [{ x: !cm 5  i: 1 } { x: !inch 5  i: 1 }] }"),
                tsonTree("holders", "{ s: [{ x: !cm 5  i: !int32 1 } { x: !centimetre 5  i: 1 }] }"),
                tsonTree("holders", "{ s: [{ x: @note:\"a\" !cm 5  i: 1 } { x: !cm 5  i: @note:\"b\" 1 }] }")));
    }

    /** With no schema a key's tag and annotations are stripped ([TSON-DATA] §2.6), and a width is no second key. */
    @Test
    void aSchemalessKeysTagIsNotPartOfIt() {
        List<List<Diagnostic.Code>> verdicts = new ArrayList<>();
        for (String doc : List.of("{ !int32 1 => a  1 => b }", "{ !int8 1 => a  !int64 1 => b }",
                "{ @note:\"a\" 1 => a  @note:\"b\" 1 => b }")) {
            List<Diagnostic> problems = new ArrayList<>();
            BundledLibraries.treeReader().withDiagnostics(problems::add).read(doc);
            verdicts.add(codes(problems));
        }
        assertEquals(List.of(REPEATED_KEY, REPEATED_KEY, REPEATED_KEY), verdicts);
    }

    // ── B: a bridge and a box are judged on what the atom read ───────────

    @Test
    void aBridgedElementIsJudgedOnItsAtom() {
        assertEquals(List.of(REPEATED, REPEATED, REPEATED, NONE), List.of(
                tsonBound("ints", "{ n: [1 0x1] }", SpelledInts.class),
                tsonBound("decimals", "{ n: [1.5 1.50] }", SpelledInts.class),
                jsonBound("decimals", "{\"n\": [1.5, 1.50]}", SpelledInts.class),
                tsonBound("ints", "{ n: [1 2] }", SpelledInts.class)));
    }

    @Test
    void aBridgedKeyIsJudgedOnItsAtom() {
        assertEquals(List.of(REPEATED_KEY, REPEATED_KEY, REPEATED_KEY), List.of(
                tsonBound("by_int", "{ m: { 1 => a  0x1 => b } }", SpelledKeys.class),
                tsonBound("by_number", "{ m: { 1.5 => a  1.50 => b } }", SpelledKeys.class),
                jsonBound("by_number", "{\"m\": {\"1.5\": \"a\", \"1.50\": \"b\"}}", SpelledKeys.class)));
    }

    @Test
    void anAnnotatedElementIsJudgedOnItsAtom() {
        assertEquals(List.of(REPEATED, NONE), List.of(
                tsonBound("ints", "{ n: [@note:\"a\" 1 @note:\"b\" 0x1] }", AnnotatedInts.class),
                tsonBound("ints", "{ n: [@note:\"a\" 1 @note:\"a\" 2] }", AnnotatedInts.class)));
    }

    // ── C: a subtype's value compares as its own atom compares it ────────

    @Test
    void aSubtypeTaggedIntegerIsTheSupertypesValue() {
        List<List<Diagnostic.Code>> verdicts = new ArrayList<>();
        for (String body : List.of("{ n: [!int8 1 1] }", "{ n: [!int8 1 !int16 1] }", "{ n: [!int16 300 300] }")) {
            verdicts.add(tsonTree("integers", body));
            verdicts.add(tsonBound("integers", body, Integers.class));
        }
        assertEquals(List.of(REPEATED, REPEATED, REPEATED, REPEATED, REPEATED, REPEATED), verdicts);
        assertEquals(NONE, tsonTree("integers", "{ n: [!int8 1 2] }"));
    }
}
