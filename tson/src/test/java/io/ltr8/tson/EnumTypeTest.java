package io.ltr8.tson;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An enum is an instance of the kernel's {@code enum_type}: its members, held as text, and the {@code name_type}
 * they are drawn from ([TSON-SCHEMA] §7.4). {@code enum} pins {@code name_type: meta.identifier}, and {@code !enum_type {
 * name_type: T  members: [...] }} names any identifier family. Each member must be a value of {@code T}, and is a
 * name that [TSON-DATA] §8.2's hygiene reaches under {@code T}'s profile.
 *
 * <p><b>An enum is a set of names, and nothing else is.</b> Names a profile beyond the kernel's identifier admits,
 * such as words separated by single spaces, are an enum over the author's own identifier type; a closed set of
 * text that is no name is the text family's own {@code members} facet, {@code !text_type { members: [...] }}.
 */
class EnumTypeTest {

    private static final String HEADER = """
            !!id:"https://example.test/%s.tn"
            !!import:"%s"
            !!import:"%s"
            !schema
            """.formatted("%s", TsonBundledSchemas.META_ID, BundledLibraries.TEST_ID);

    private static String schema(String name, String body) {
        return HEADER.formatted(name) + body;
    }

    private static String messages(List<Diagnostic> diagnostics) {
        return diagnostics.stream().map(Diagnostic::message).reduce("", (a, b) -> a + "\n" + b);
    }

    // ── The type at schema load ──────────────────────────────────────────

    /** {@code enum}'s type is {@code meta.identifier}, and a member that is not one is refused -- once. */
    @Test
    void aVocabularyRefusesAMemberThatIsNotAName() {
        List<Diagnostic> diagnostics = BundledTson.of().validateSchema(schema("vocab", """
                { activity => !enum ["sedentary" "lightly active"] }"""));

        String messages = messages(diagnostics);
        assertEquals(1, diagnostics.size(), messages);
        assertTrue(messages.contains("member 'lightly active' is not an identifier"), messages);
        // §7.4: the diagnostic names the spelling that admits the member as a value.
        assertTrue(messages.contains("'!text ^ { members: [...] }'"), messages);
    }

    /**
     * The {@code meta.identifier} {@code enum} pins is the kernel's, a member of {@code meta}: a schema may declare its
     * own {@code identifier}, which collides with nothing (§2.2.3) and never retypes an {@code enum}'s labels.
     */
    @Test
    void aSchemasOwnIdentifierLeavesTheOneAnEnumPinsAlone() {
        assertEquals(List.of(), BundledTson.of().validateSchema(schema("own-identifier", """
                { identifier => !unicode.identifier_type { pattern: "[a-z]+" }
                  shout      => !enum [LOUD QUIET] }""")));
    }

    /**
     * A parametric record's body is a record body, so a parameter list before an enum is refused at the declaration (§5.10).
     */
    @Test
    void aParametricRecordOverAnEnumIsRefused() {
        List<Diagnostic> refused = BundledTson.of().validateSchema(schema("held-enum", """
                { names => <M> !enum [a b M] }"""));
        assertTrue(messages(refused).contains("a parametric record's body is a record body"), messages(refused));
    }

    /** An author's own identifier type admits names the kernel's does not, and an enum over it has them. */
    @Test
    void anEnumOverItsOwnIdentifierTypeAdmitsItsNames() {
        assertEquals(List.of(), BundledTson.of().validateSchema(schema("words", """
                { words    => !unicode.identifier_type { continue_add: "-"  medial: " " }
                  activity => !meta.enum_type { name_type: words  members: [sedentary "lightly active"] } }""")));
    }

    /** {@code text} is a text family and no identifier family, so an enum over it is refused. */
    @Test
    void anEnumOverTextIsRefused() {
        List<Diagnostic> diagnostics = BundledTson.of().validateSchema(schema("over-text", """
                { cities => !meta.enum_type { name_type: text  members: ["new york" "los angeles"] } }"""));

        assertTrue(messages(diagnostics).contains("its name_type 'text' is not an identifier family"),
                messages(diagnostics));
    }

    /** The bracket sugar is unchanged, and so is what it means. */
    @Test
    void theVocabularySpellingIsUntouched() {
        assertEquals(List.of(), BundledTson.of().validateSchema(schema("plain", """
                { status => !enum [OPEN ACTIVE DONE] }""")));
    }

    /** A refinement narrows the member set; the type is fixed where the enum was constructed. */
    @Test
    void aRefinementNarrowsTheMembersAndNeverTheType() {
        assertEquals(List.of(), BundledTson.of().validateSchema(schema("narrow", """
                { status => !enum [OPEN ACTIVE DONE]
                  live   => !status ^ { members: [OPEN ACTIVE] } }""")));

        // A completion of `enum` is the construction written out, so the enum's own narrowing rule refuses both.
        List<Diagnostic> completed = BundledTson.of().validateSchema(schema("retype-completed", """
                { upper  => !unicode.identifier_type { pattern: "[A-Z]+" }
                  names  => !enum [OPEN DONE]
                  strict => !names ^ { name_type: upper } }"""));
        assertTrue(messages(completed).contains("an enum's name_type is fixed where it is constructed"),
                messages(completed));

        List<Diagnostic> free = BundledTson.of().validateSchema(schema("retype-free", """
                { upper  => !unicode.identifier_type { pattern: "[A-Z]+" }
                  names  => !meta.enum_type { name_type: meta.identifier  members: [OPEN DONE] }
                  strict => !names ^ { name_type: upper } }"""));
        assertTrue(messages(free).contains("an enum's name_type is fixed where it is constructed"), messages(free));
    }

    /** A name type is one by the entry it reaches, not by spelling (§5.2), and the refinement states the source's. */
    @Test
    void aRefinementRestatesTheNameTypeThroughAnAlias() {
        TsonSchema linked = BundledTson.of().resolve(schema("restated", """
                { live   => !status ^ { name_type: label  members: [OPEN ACTIVE] }
                  status => !enum [OPEN ACTIVE DONE]
                  label  => meta.type_name }"""));

        EnumBody live = assertInstanceOf(EnumBody.class, linked.entries().get("live"));
        assertEquals(EnumBody.IDENTIFIER, live.nameType());
        assertEquals(List.of("OPEN", "ACTIVE"), live.members());
    }

    /**
     * An ordinary schema enumerates labels of a naming vocabulary it declares itself: an author-written
     * {@code name_type} resolves in the author's own namespace, and every member is held to it.
     */
    @Test
    void anOrdinarySchemaEnumeratesItsOwnNamingVocabulary() {
        Tson tson = BundledTson.of();
        String kebab = """
                { kebab => !unicode.identifier_type { continue_add: "-"  pattern: "[a-z]+(-[a-z]+)*" }
                  steps => !meta.enum_type { name_type: kebab  members: [make-tea drink-tea] }
                  rec   => { s: steps } }""";
        tson.resolve(schema("steps", kebab));
        String head = "!!import:\"https://example.test/steps.tn\"\n!rec ";
        assertEquals(List.of(), tson.validate(head + "{ s: make-tea }"));

        List<Diagnostic> refused = BundledTson.of().validateSchema(schema("steps-bad", """
                { kebab => !unicode.identifier_type { continue_add: "-"  pattern: "[a-z]+(-[a-z]+)*" }
                  steps => !meta.enum_type { name_type: kebab  members: [make-tea Drink] } }"""));
        assertTrue(messages(refused).contains("member 'Drink' is not a value of its name_type 'kebab'"),
                messages(refused));
    }

    /**
     * An enum's members are drawn from an identifier family, so a type on another family is refused at schema
     * load -- a numeric value set is {@code integer}'s own {@code members} facet.
     */
    @Test
    void aTypeThatIsNoIdentifierFamilyIsRefused() {
        List<Diagnostic> diagnostics = BundledTson.of().validateSchema(schema("numbers", """
                { ports => !meta.enum_type { name_type: integer  members: ["80" "443"] } }"""));

        assertTrue(messages(diagnostics).contains("its name_type 'integer' is not an identifier family"),
                messages(diagnostics));
    }

    @Test
    void aTypeNamingNothingIsRefused() {
        List<Diagnostic> diagnostics = BundledTson.of().validateSchema(schema("nothing", """
                { e => !meta.enum_type { name_type: no_such_type  members: [a] } }"""));

        assertTrue(messages(diagnostics).contains("its name_type 'no_such_type' names nothing in scope"),
                messages(diagnostics));
    }

    /**
     * A vocabulary schema's own tightening of {@code enum_type} needs no class of its own: it adds no field, so it
     * binds as the constructor it tightens. The pinned {@code name_type} resolves where the vocabulary wrote it, so
     * a schema importing it that never declares {@code kebab} still has its members checked against it.
     */
    @Test
    void aVocabularyTighteningBindsWithNoMappingOfItsOwn() {
        String vocabularyId = "https://example.test/kebab-meta.tn";
        String userId = "https://example.test/kebab-user.tn";
        String vocabulary = """
                !!id:"%s"
                !!import:"%s"
                !schema { kebab      => !unicode.identifier_type { continue_add: "-"  pattern: "[a-z]+(-[a-z]+)*" }
                  kebab_enum => !meta.enum_type ^ { name_type: kebab } }
                """.formatted(vocabularyId, TsonBundledSchemas.META_ID);
        String user = """
                !!id:"%s"
                !!import:"%s"
                !schema { steps => !kebab_enum [make-tea drink-tea]
                  rec   => { s: steps } }
                """.formatted(userId, vocabularyId);
        String bad = """
                !!id:"https://example.test/kebab-bad.tn"
                !!import:"%s"
                !schema { steps => !kebab_enum [make-tea Drink] }
                """.formatted(vocabularyId);
        Tson tson = BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(SchemaSource.ofMap(
                Map.of(vocabularyId, vocabulary, userId, user, "https://example.test/kebab-bad.tn", bad)))));

        assertEquals(List.of(), tson.validateSchema(user));
        assertEquals(List.of(), tson.validate("!!import:\"" + userId + "\"\n!rec { s: drink-tea }"));
        assertTrue(messages(tson.validateSchema(bad)).contains("member 'Drink' is not a value of its name_type 'kebab'"),
                messages(tson.validateSchema(bad)));
    }

    // ── The read ─────────────────────────────────────────────────────────

    /**
     * A member is matched on the token's decoded text -- the type governs which members may be <em>declared</em>.
     * So the diagnostic an author came for is the enum's own, naming the members, rather than a pattern
     * alternation.
     */
    @Test
    void anEnumReadsItsMembersAndNamesThemOnAMiss() {
        Tson tson = BundledTson.of();
        tson.resolve(schema("read", """
                { words    => !unicode.identifier_type { continue_add: "-"  medial: " " }
                  activity => !meta.enum_type { name_type: words  members: [sedentary "lightly active"] }
                  rec => { a: activity } }"""));
        String head = "!!import:\"https://example.test/read.tn\"\n!rec ";

        assertEquals(List.of(), tson.validate(head + "{ a: \"lightly active\" }"));

        List<Diagnostic> miss = tson.validate(head + "{ a: \"very active\" }");
        assertEquals(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, miss.getFirst().code());
        assertTrue(miss.getFirst().message()
                .contains("is not a member of this enum -- expected one of [sedentary, lightly active]"),
                    miss.getFirst().message());
    }

    /**
     * A closed set of text values is the text family's own {@code members} facet, string-class whatever its members
     * spell ([TSON-SCHEMA] §5.4), so beside an enum of names that are booleans the choice is disjoint and a value
     * goes to the variant of its own class.
     */
    @Test
    void aTextValueSetIsStringClassBesideAnEnumOfTheSameSpellings() {
        Tson tson = BundledTson.of();
        tson.resolve("""
                !!id:"https://example.test/answers.tn"
                !!import:"%s"
                !schema { reply  => !unicode.text_type { members: ["true" "false"] }
                  bit    => !enum [true false]
                  either => ( reply | bit )
                  rec    => { e: either } }""".formatted(TsonBundledSchemas.META_ID));
        String head = "!!import:\"https://example.test/answers.tn\"\n!rec ";

        assertEquals(List.of(), tson.validate(head + "{ e: \"true\" }"));
        assertEquals(List.of(), tson.validate(head + "{ e: true }"));
    }

    /** {@code boolean} is an enum like any other and stays one. */
    @Test
    void booleanIsStillAnOrdinaryEnum() {
        Tson tson = BundledTson.of();
        tson.resolve(schema("bool", "{ rec => { b: boolean } }"));
        String head = "!!import:\"https://example.test/bool.tn\"\n!rec ";

        assertEquals(List.of(), tson.validate(head + "{ b: true }"));
        assertEquals(List.of(), tson.validate(head + "{ b: \"true\" }"),
                "a typed position is read by its declared type, never by base type resolution ([TSON-DATA] §4.2)");
    }
}
