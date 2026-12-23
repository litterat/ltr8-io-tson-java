package io.ltr8.tson.json;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.io.ByteSource;
import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.tson.json.stream.JsonStream;
import io.ltr8.tson.json.tree.JsonValue;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [TSON-JSON] §8.2's discrimination predicate, and §8.3's note on why it needs no class-stability condition.
 *
 * <p>One condition (§8.4 says why a choice has no discriminator). Every case here is the untagged route —
 * {@code disjoint: true}, whose classed variants are class-stable by [TSON-SCHEMA] §5.4, dispatching on the JSON
 * value kind — or the tagged form, or the refusal that follows when neither recovers the variant.
 */
class JsonChoiceReadTest {

    /**
     * TSON defines no comment syntax ([TSON-DATA] §2.10 — metadata is annotations), so what each declaration
     * is for is said here instead.
     *
     * <p>{@code scalar_or_list} is disjoint, one variant per JSON kind, so the untagged route holds.
     * {@code shape}'s two record variants share the brace class, so it is not disjoint and the tag is
     * required. {@code unit_circle} is a subtype of a variant, reachable by tag alone. {@code loose} lists a
     * {@code float64} still admitting {@code .nan} and the infinities, which [TSON-SCHEMA] §5.4 gives no class, so
     * the choice is not disjoint at link time; {@code tight} is the same choice over a variant that narrowed both
     * facets away, and is disjoint.
     */
    private static final String SCHEMA = """
            !!id:"https://example.test/choice-1.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              scalar_or_list => ( text | int32 | boolean | [text] )
              any_json       => ( text | number | boolean | [any_json?] | {text => any_json?} )

              circle      => { radius: float64 }
              square      => { side: float64 }
              shape       => ( circle | square )
              unit_circle => circle & { fixed: boolean }

              loose  => ( float64 | text )
              strict => !numeric.float_type { format: BINARY64  allow_nan: false  allow_infinity: false }
              tight  => ( strict | text )

              holder => { pick: scalar_or_list }
            }
            """;

    private static final JsonCompiledSchema COMPILED = JsonSchemaCompiler.compile(BundledTson.of().resolve(SCHEMA));

    private record Read(JsonValue value, List<Diagnostic> problems) {

        JsonValue accepted() {
            assertEquals(List.of(), problems.stream().map(Diagnostic::message).toList(), "expected a clean read");
            return value;
        }

        Diagnostic refusal() {
            assertEquals(1, problems.size(), () -> "expected exactly one problem, got " + problems);
            return problems.getFirst();
        }
    }

    private static Read read(String typeName, String json) {
        List<Diagnostic> problems = new ArrayList<>();
        DiagnosticsReceiver receiver = problems::add;
        try (ByteSource bytes = ByteSource.of(json)) {
            JsonReadContext ctx = JsonReadContext.of(new JsonStream(bytes, ProcessorPolicy.defaults(), receiver),
                    receiver);
            ctx = COMPILED.rootDeclaration(typeName).map(ctx::underDeclaration).orElse(ctx);
            return new Read((JsonValue) COMPILED.get(typeName).read(ctx), List.copyOf(problems));
        }
    }

    // ── §8.2 untagged: the kind selects ───────────────────────────────────

    @Test
    void aDisjointChoiceDispatchesOnTheJsonValueKind() {
        assertEquals("\"hi\"", read("scalar_or_list", "\"hi\"").accepted().toString());
        assertEquals("42", read("scalar_or_list", "42").accepted().toString());
        assertEquals("true", read("scalar_or_list", "true").accepted().toString());
        assertEquals("""
                ["a"]""", read("scalar_or_list", """
                ["a"]""").accepted().toString());
    }

    /** The variant is selected by kind, then validated as itself -- dispatch is not acceptance. */
    @Test
    void theSelectedVariantIsThenValidated() {
        Diagnostic refusal = read("scalar_or_list", """
                ["a", 2]""").refusal();
        assertEquals(Diagnostic.Code.TYPE_MISMATCH, refusal.code());
        assertEquals("/1", refusal.path().orElseThrow());
    }

    /** A kind no variant bears is refused, and the message names the kinds that are taken. */
    @Test
    void aKindNoVariantBearsIsRefused() {
        Diagnostic refusal = read("scalar_or_list", """
                {"a": 1}""").refusal();
        assertEquals(Diagnostic.Code.TYPE_MISMATCH, refusal.code());
        assertTrue(refusal.message().contains("BOOLEAN") || refusal.message().contains("STRING"),
                refusal.message());
    }

    /** §7: null carries no class at all -- it is the void sentinel, and this choice is not voidable. */
    @Test
    void nullAtAChoiceIsVoidAndNotAnUnknownKind() {
        assertEquals(Diagnostic.Code.FIELD_REQUIRED, read("scalar_or_list", "null").refusal().code());
    }

    @Test
    void theUntaggedRouteWorksAtANestedPosition() {
        assertEquals("""
                {"pick":42}""", read("holder", """
                {"pick": 42}""").accepted().toString());
    }

    // ── §8.2: where neither route holds, the tag is REQUIRED ─────────────

    /**
     * Two record variants share the brace class, so the choice is not disjoint and the untagged route is unavailable.
     * §8.2's last clause: the tag is REQUIRED, and the message says so rather than guessing a variant.
     */
    @Test
    void aNonDisjointChoiceRequiresATag() {
        Diagnostic refusal = read("shape", """
                {"radius": 1.0}""").refusal();
        // TYPE_MISMATCH, matching the TSON reader for the same document -- §9.4 gives both encodings one
        // vocabulary. A required tag that is missing establishes no type, which is what the code says;
        // UNKNOWN_TYPE_REF would claim a name denoted nothing, and there is no name here at all.
        assertEquals(Diagnostic.Code.TYPE_MISMATCH, refusal.code());
        assertTrue(refusal.message().contains("$type"), refusal.message());
        assertTrue(refusal.message().contains("circle"), refusal.message());
    }

    /** And the predicate is not extended: no member-shape matching among record variants. */
    @Test
    void nothingMatchesARecordVariantByItsMembers() {
        // `{"side": 1.0}` is unambiguous to a human -- only `square` declares `side` -- and §8.2 forbids
        // recovering the variant that way, because that is the cleverness the closed predicate excludes.
        assertEquals(Diagnostic.Code.TYPE_MISMATCH, read("shape", """
                {"side": 1.0}""").refusal().code());
    }

    // ── §8.1: the tagged form, admitted at every choice position ─────────

    @Test
    void aTagSelectsTheVariantWhereNoRouteCould() {
        assertEquals("""
                {"radius":1.0}""", read("shape", """
                {"$type": "circle", "radius": 1.0}""").accepted().toString());
    }

    /** "A tag is never wrong": it is accepted where the untagged route would have selected the same variant anyway. */
    @Test
    void aTagIsAdmittedWhereItCouldHaveBeenOmitted() {
        assertEquals("""
                {"radius":1.0}""", read("shape", """
                {"$type": "circle", "radius": 1.0}""").accepted().toString());
        assertEquals("42", read("scalar_or_list", """
                {"$type": "int32", "$value": 42}""").accepted().toString());
    }

    /**
     * §8.3.1: the tagged form is recognised from the first member alone, so one of the three among a map
     * variant's later keys is a key -- §5.7's arbitrary-JSON declaration reads it untagged.
     */
    @Test
    void anAnnotationMemberAfterTheFirstMemberIsAMapKey() {
        assertEquals("""
                {"a":1,"$type":"x"}""", read("any_json", """
                {"a": 1, "$type": "x"}""").accepted().toString());
    }

    /** The same name leading the object is the tag, and names no type of the schema ([TSON-SCHEMA] §7.9). */
    @Test
    void aLeadingAnnotationMemberIsTheTagEvenWhereAMapCouldTakeIt() {
        Diagnostic refusal = read("any_json", """
                {"$type": "x", "a": 1}""").refusal();
        assertEquals(Diagnostic.Code.UNKNOWN_TYPE_REF, refusal.code());
        assertTrue(refusal.message().contains("names no type of the scope"), refusal.message());
    }

    /** §8.4's note: a `$type` naming a proper subtype of a variant validates as that subtype. */
    @Test
    void aTagMayNameASubtypeOfAVariant() {
        assertEquals("""
                {"radius":1.0,"fixed":true}""", read("shape", """
                {"$type": "unit_circle", "radius": 1.0, "fixed": true}""").accepted().toString());
    }

    /**
     * The wrapper form carries the same note: the tag names {@code $value}'s type, so a subtype's own field is
     * admitted there -- read as the variant instead, {@code fixed} would be refused as unrecognised.
     */
    @Test
    void aWrapperTagNamingASubtypeOfAVariantReadsItsValueAsThatSubtype() {
        assertEquals("""
                {"radius":1.0,"fixed":true}""", read("shape", """
                {"$type": "unit_circle", "$value": {"radius": 1.0, "fixed": true}}""").accepted().toString());
    }

    @Test
    void aTagNamingSomethingThatIsNoVariantIsRefused() {
        Diagnostic refusal = read("shape", """
                {"$type": "holder", "pick": 1}""").refusal();
        assertEquals(Diagnostic.Code.TYPE_MISMATCH, refusal.code());
        assertTrue(refusal.expected().contains("circle"), refusal.expected());
    }

    /** §3.3: `$import` stands at the top of the document alone, so a choice position refuses it like every other. */
    @Test
    void anImportMemberIsRefusedAtAChoicePosition() {
        assertEquals(Diagnostic.Code.SCOPE_NOT_ADMITTED, read("shape", """
                {"$import": ["https://example.test/other.tn"], "$type": "circle", "radius": 1.0}""")
                .refusal().code());
    }

    // ── §8.3: the straddling float has no class ──────────────────────────

    /**
     * A {@code float64} admitting {@code .nan} and the infinities has values that encode as JSON strings, so
     * [TSON-SCHEMA] §5.4 gives it no class: the choice links {@code disjoint: false} and the tag is required.
     */
    @Test
    void anApproximateVariantAdmittingSpecialsMakesTheChoiceNotDisjoint() {
        Diagnostic refusal = read("loose", "1.5").refusal();
        assertEquals(Diagnostic.Code.TYPE_MISMATCH, refusal.code());
        assertTrue(refusal.message().contains("$type"), "the untagged route must be unavailable: " + refusal.message());
    }

    /** Narrowing both facets to false confines the family to JSON numbers, restoring its class and the route. */
    @Test
    void narrowingTheFacetsRestoresTheUntaggedRoute() {
        assertEquals("1.5", read("tight", "1.5").accepted().toString());
        assertEquals("\"hi\"", read("tight", "\"hi\"").accepted().toString());
    }

    /** A tag still reads at the non-disjoint choice: {@code disjoint} gates the untagged route, never the tag. */
    @Test
    void aNonDisjointChoiceStillTakesATaggedValue() {
        assertEquals("1.5", read("loose", """
                {"$type": "float64", "$value": 1.5}""").accepted().toString());
    }
}
