package io.ltr8.tson.compiler;

import io.ltr8.tson.atom.StandardAtoms;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.CanonicalIdentity;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.SchemaRefusalException;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.base.policy.IdentifierPolicy;
import io.ltr8.tson.schema.*;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.bind.annotation.Annotation;
import io.ltr8.bind.annotation.AnnotatedMap;
import io.ltr8.bind.annotation.Annotations;
import io.ltr8.tson.schema.meta.ApplyBody;
import io.ltr8.tson.schema.meta.ChoiceBody;
import io.ltr8.tson.schema.meta.FieldGroup;
import io.ltr8.tson.schema.numeric.IntegerSize;
import io.ltr8.tson.schema.numeric.IntegerType;
import io.ltr8.tson.schema.meta.RecordBody;

import io.ltr8.tson.schema.meta.RecordExtensionType;

import io.ltr8.tson.schema.meta.RecordField;
import io.ltr8.tson.schema.meta.DependentBody;
import io.ltr8.tson.schema.meta.TypeInline;
import io.ltr8.tson.base.SourcePosition;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.tson.schema.meta.Param;
import io.ltr8.tson.schema.meta.ParamRef;
import io.ltr8.tson.schema.meta.Token;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.schema.meta.VoidType;
import io.ltr8.tson.schema.meta.Type;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.tson.schema.EntryFacts;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.unicode.identifier.RestrictionLevel;

import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Hand-built schemas only -- {@code tson-schema} has no dependency on {@code tson-compiler}, so it
 * can't reach {@code KernelBootstrapResolver} for a real fixture (see {@code MetaKernelSchemaRegistryTest}
 * in {@code tson-compiler} for the real end-to-end check against meta.tn itself).
 *
 */
class TsonSchemaLinkerTest {

    /** What a schema importing nothing is linked in. */
    private static final TsonSchemaRegistry NO_IMPORTS =
            new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardAtoms.VOCABULARY);

    private static Top textEntry() {
        return TextType.UNCONSTRAINED;
    }

    private static Top voidEntry() {
        return new VoidType();
    }

    private static Top emptyRecord() {
        return RecordBody.of(RecordBody.fieldMap());
    }

    /** A declared choice -- what {@code (A | B)} resolves to. {@code disjoint} is the linker's to derive. */
    private static Top choiceEntry(ChoiceBody body) {
        return body;
    }

    /** A schema of {@code entries} alone, importing nothing. */
    private static TsonResolvedSchema schemaOf(Map<String, Top> entries) {
        return new TsonResolvedSchema("https://example.test/s.tn", List.of(), entries);
    }

    /** The same, each entry's facts -- its position, its value's annotations -- given. */
    private static TsonResolvedSchema schemaOf(Map<String, Top> entries, Map<String, EntryFacts> facts) {
        return new TsonResolvedSchema("https://example.test/s.tn", List.of(), AnnotatedMap.of(entries), false, Map.of(), facts);
    }

    /** {@code @meta.disjoint} written after {@code =>}, on {@code name}'s value -- the entry's facts. */
    private static Map<String, EntryFacts> disjointOn(String name) {
        return Map.of(name, EntryFacts.NONE.withAnnotations(disjointMarker()));
    }

    /** A schema with its own identity and imports, for the origin-tracking chain below. */
    private static TsonResolvedSchema schemaOf(String id, List<String> imports, Map<String, Top> entries) {
        return new TsonResolvedSchema(id, imports, entries);
    }

    /**
     * <b>An imported entry keeps the identity of the schema that declared it, however many hops away.</b>
     * Merging flattens three documents' entries into one namespace, which is what makes every reference
     * resolvable -- and would erase which document each entry was written in, leaving a read diagnostic's
     * {@code schemaPosition} pointing at a line in a file the consumer was never given. The intermediary is
     * deliberately not the answer for {@code c_type}: {@code b.tn} passed it along, {@code c.tn} wrote it.
     */
    @Test
    void aMergedEntryKeepsTheIdentityOfTheSchemaThatDeclaredIt() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardAtoms.VOCABULARY);
        registry.register(TsonSchemaLinker.link(
                schemaOf("https://example.test/c.tn", List.of(), Map.of("c_type", emptyRecord())), registry));
        registry.register(TsonSchemaLinker.link(
                schemaOf("https://example.test/b.tn", List.of("https://example.test/c.tn"),
                        Map.of("b_type", emptyRecord())), registry));

        TsonSchema a = TsonSchemaLinker.link(
                schemaOf("https://example.test/a.tn", List.of("https://example.test/b.tn"),
                        Map.of("a_type", emptyRecord())), registry);

        assertEquals(Set.of("c_type", "b_type", "a_type"), a.entries().keySet());
        assertEquals("example.test/c.tn", a.originOf("c_type"), "declared two imports away");
        assertEquals("example.test/b.tn", a.originOf("b_type"));
        assertEquals("example.test/a.tn", a.originOf("a_type"));
    }

    /**
     * A hand-assembled {@link TsonSchema} -- one that never went through the linker, so nothing ever
     * recorded an origin -- answers with its own identity rather than nothing at all, since an entry with no
     * recorded origin was never merged in from anywhere.
     */
    @Test
    void anUnmergedEntryOriginatesInTheSchemaHoldingIt() {
        TsonSchema linked = AsLinked.of(schemaOf(Map.of("local", emptyRecord())));

        assertEquals("https://example.test/s.tn", linked.originOf("local"));
    }

    /**
     * §5.10's arity rule at a field type. {@code set} declares no parameters, so applying it to one is the
     * author's error -- and it is caught here rather than carried, because a resolved field holds a closed
     * application in place ({@code TypeInline}), so {@code arguments} non-empty there means an open form.
     */
    @Test
    void anArgumentBearingFieldTypeAgainstAnEntryWithNoParametersIsRejected() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("token", textEntry());
        entries.put("set", emptyRecord());
        entries.put("container", RecordBody.of(RecordBody.fieldMap(Map.entry("members",
                RecordField.required(new ApplyBody(TypeRef.of("set"), List.of(TypeRef.of("token"))).inPlace())))));

        SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                () -> TsonSchemaLinker.link(schemaOf(entries), NO_IMPORTS));
        assertTrue(thrown.getMessage().contains("'set' declares no type parameters"), thrown.getMessage());
    }

    /**
     * A closed body holds no parameter ([TSON-SCHEMA] §8.1): one built by hand into a closed record, at a field or
     * inside a record written in place, is an unresolved reference, though an entry of the same name exists.
     */
    @Test
    void aParameterInAClosedRecordIsAnUnresolvedReference() {
        for (Top closed : List.<Top>of(
                RecordBody.of(RecordBody.fieldMap(Map.entry("v", RecordField.required(ParamRef.of("T"))))),
                RecordBody.of(RecordBody.fieldMap(Map.entry("m", RecordField.required(new TypeInline(
                        RecordBody.of(RecordBody.fieldMap(Map.entry("v",
                                RecordField.required(ParamRef.of("T"))))))))))))  {
            Map<String, Top> entries = new LinkedHashMap<>();
            entries.put("T", textEntry());
            entries.put("r", closed);

            SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                    () -> TsonSchemaLinker.link(schemaOf(entries), NO_IMPORTS));
            assertTrue(thrown.getMessage().contains("unresolved reference 'T'"), thrown.getMessage());
        }
    }

    /**
     * A dependent field ({@code payload: kind!}) is judged by [TSON-SCHEMA] §5.2's rules at link, an author's error
     * where one breaks: here the sibling names no types, being typed by no reference.
     */
    @Test
    void aDependentFieldsSiblingIsTypedByAReferenceToTypes() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("token", textEntry());
        entries.put("message", RecordBody.of(RecordBody.fieldMap(
                Map.entry("kind", RecordField.required(TypeRef.of("token"))),
                Map.entry("payload", RecordField.required(new TypeInline(DependentBody.on("kind")))))));

        SchemaValidationException refused = assertThrows(SchemaValidationException.class,
                () -> TsonSchemaLinker.link(schemaOf(entries), NO_IMPORTS));
        assertTrue(refused.getMessage().contains("'payload' takes its type from 'kind', which is typed 'token'"),
                refused.getMessage());
    }

    /** A one-parameter parametric record whose one field {@code field} is typed by the parameter ([TSON-SCHEMA] §5.10). */
    private static Top parametricRecord(String parameter, String field) {
        return new RecordBody(null, List.of(new Param(parameter)),
                RecordBody.fieldMap(Map.entry(field, RecordField.required(TypeRef.of(parameter)))), null,
                RecordExtensionType.OPEN, null, Optional.empty());
    }

    /**
     * The linker closes nothing: an application an entry's key records ({@code @meta.application}) is carried
     * through as stated, and link adds no entry for it. Closing an application is the resolver's (§5.10).
     *
     * <p><b>The argument is a real entry, and it has to be.</b> An instantiation's key records the
     * application it closes, closed, so no parameter stands here.
     */
    @Test
    void anArgumentBearingApplicationIsCarriedThroughWithoutMaterialising() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("token", textEntry());
        entries.put("other",
                parametricRecord("U", "v"));
        ApplyBody otherOfToken = new ApplyBody(TypeRef.of("other"), List.of(TypeRef.of("token")));
        entries.put("generic", RecordBody.of(RecordBody.fieldMap()));

        AnnotatedMap<String, Top> annotated = AnnotatedMap.of(entries)
                .withAnnotations("generic", TsonResolvedSchema.withApplication(Annotations.empty(),
                        otherOfToken));
        TsonSchema result = TsonSchemaLinker.link(new TsonResolvedSchema("https://example.test/s.tn",
                List.of(), annotated, false, Map.of(), Map.of()), NO_IMPORTS);

        assertEquals(otherOfToken, result.applicationOf("generic").orElseThrow());
        assertEquals(3, result.entries().size(),
                "link adds no entry for an application an entry's key records");
    }

    /** The same body under a declared parameter is a parametric record, which is exactly what may route one. */
    @Test
    void rejectsAFieldReferencingAnUndeclaredType() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("container", RecordBody.of(RecordBody.fieldMap(
                Map.entry("field", RecordField.required(TypeRef.of("no_such_type"))))));

        SchemaValidationException ex = assertThrows(SchemaValidationException.class,
                () -> TsonSchemaLinker.link(schemaOf(entries), NO_IMPORTS));
        assertTrue(ex.getMessage().contains("no_such_type"));
    }

    /** §5.4's distinct-variant rule at its plainest: the same name written twice. */
    @Test
    void rejectsAChoiceListingOneVariantTwice() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("token", textEntry());
        entries.put("contact", choiceEntry(new ChoiceBody(List.of(TypeRef.of("token"), TypeRef.of("token")))));

        SchemaValidationException ex = assertThrows(SchemaValidationException.class,
                () -> TsonSchemaLinker.link(schemaOf(entries), NO_IMPORTS));
        assertTrue(ex.getMessage().contains("lists the variant 'token' twice"), ex.getMessage());
    }

    /**
     * The case the rule exists for: §8.3 makes an alias and its target one type, so two spellings of it are
     * a duplicate an author cannot see. The diagnostic names both spellings and what they landed on.
     */
    @Test
    void rejectsTwoVariantsThatFlattenToOneType() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("token", textEntry());
        entries.put("nickname", new io.ltr8.tson.schema.meta.Alias(io.ltr8.tson.schema.meta.TypeRef.of("token")));
        entries.put("contact", choiceEntry(
                new ChoiceBody(List.of(TypeRef.of("token"), TypeRef.of("nickname")))));

        SchemaValidationException ex = assertThrows(SchemaValidationException.class,
                () -> TsonSchemaLinker.link(schemaOf(entries), NO_IMPORTS));
        assertTrue(ex.getMessage().contains("'token' and 'nickname' both resolve to 'token'"), ex.getMessage());
    }

    /** Two aliases of *different* types stay distinct -- flattening must not collapse what it merely renames. */
    @Test
    void acceptsAliasedVariantsThatFlattenToDifferentTypes() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("token", textEntry());
        entries.put("other", emptyRecord());
        entries.put("nickname", new io.ltr8.tson.schema.meta.Alias(io.ltr8.tson.schema.meta.TypeRef.of("token")));
        entries.put("contact", choiceEntry(
                new ChoiceBody(List.of(TypeRef.of("nickname"), TypeRef.of("other")))));

        TsonSchemaLinker.link(schemaOf(entries), NO_IMPORTS); // no exception
    }

    /**
     * A pure alias cycle -- an {@code a} is a {@code b} is an {@code a} -- has no base case, so nothing can
     * ever be one (§5.10.1). Termination is what the variant-flattening walk needs, and it is proved here by a
     * verdict arriving at all.
     */
    @Test
    void anAliasCycleAmongVariantsIsUninhabited() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("a", new io.ltr8.tson.schema.meta.Alias(io.ltr8.tson.schema.meta.TypeRef.of("b")));
        entries.put("b", new io.ltr8.tson.schema.meta.Alias(io.ltr8.tson.schema.meta.TypeRef.of("a")));
        entries.put("contact", choiceEntry(new ChoiceBody(List.of(TypeRef.of("a"), TypeRef.of("b")))));

        SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                () -> TsonSchemaLinker.link(schemaOf(entries), NO_IMPORTS));

        assertTrue(thrown.getMessage().contains("can never be satisfied"), thrown.getMessage());
        assertTrue(thrown.getMessage().contains("a needs b"), thrown.getMessage());
    }

    /** An IS-A pair: `positive` is an `integer`, so no value of one excludes the other (§5.4's own example). */
    private static Map<String, Top> nonDisjointChoice() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("integer", new IntegerType(new IntegerSize(32, true)));
        entries.put("positive", ((Type) (new IntegerType(new IntegerSize(32,
                true)))).withSupertypes(List.of("integer")));
        entries.put("contact", choiceEntry(
                new ChoiceBody(List.of(TypeRef.of("positive"), TypeRef.of("integer")))));
        return entries;
    }

    private static Annotations disjointMarker() {
        return Annotations.of(List.of(Annotation.of("meta.disjoint")));
    }

    /**
     * §5.4's `@meta.disjoint` assertion refuted: the author asserts disjointness the resolver can disprove.
     * Written after {@code =>}, so the marker rides on the value, among the entry's facts.
     */
    @Test
    void rejectsADisjointAssertionTheDerivedFactRefutes() {
        Map<String, Top> entries = nonDisjointChoice();

        SchemaValidationException ex = assertThrows(SchemaValidationException.class,
                () -> TsonSchemaLinker.link(schemaOf(entries, disjointOn("contact")), NO_IMPORTS));
        assertTrue(ex.getMessage().contains("are not disjoint"), ex.getMessage());
    }

    /** §6 lets the same marker precede the name, where it lands on the map key -- equally an assertion. */
    @Test
    void rejectsADisjointAssertionWrittenBeforeTheName() {
        AnnotatedMap<String, Top> entries = AnnotatedMap.of(nonDisjointChoice());
        entries = entries.withAnnotations("contact", disjointMarker());

        TsonResolvedSchema schema = new TsonResolvedSchema("https://example.test/s.tn", List.of(), entries, false);
        assertThrows(SchemaValidationException.class, () -> TsonSchemaLinker.link(schema, NO_IMPORTS));
    }

    /** The same choice without the assertion is legal: §5.4 permits a non-disjoint choice, it only needs the tag. */
    @Test
    void acceptsANonDisjointChoiceThatAssertsNothing() {
        TsonSchema linked = TsonSchemaLinker.link(schemaOf(nonDisjointChoice()), NO_IMPORTS);

        assertEquals(Optional.of(false), ((ChoiceBody) linked.entries().get("contact")).disjoint());
    }

    /** A verified assertion is silent -- distinct discrimination classes, so the derivation returns true. */
    @Test
    void acceptsADisjointAssertionTheDerivedFactProves() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("label", TextType.UNCONSTRAINED);
        entries.put("count", new IntegerType(new IntegerSize(32, true)));
        entries.put("contact", choiceEntry(new ChoiceBody(List.of(TypeRef.of("label"), TypeRef.of("count")))));

        TsonSchema linked = TsonSchemaLinker.link(schemaOf(entries, disjointOn("contact")), NO_IMPORTS);
        assertEquals(Optional.of(true), ((ChoiceBody) linked.entries().get("contact")).disjoint());
    }

    /**
     * §5.4's derivation is two-valued and class-based, and MUST NOT prove more, so an assertion a value-set
     * reading might have called merely unprovable is simply refuted here: {@code even} and {@code small}
     * are both number-class, and no encoding's single form-resolution pass separates a same-class pair,
     * however their value sets relate.
     */
    @Test
    void rejectsADisjointAssertionOnSameClassVariants() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("integer", IntegerType.UNCONSTRAINED);
        entries.put("even", integerEntry(new IntegerType(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of(BigInteger.TWO))));
        entries.put("small", integerEntry(new IntegerType(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(BigInteger.TEN), Optional.empty(), Optional.empty())));
        entries.put("contact", choiceEntry(new ChoiceBody(List.of(TypeRef.of("even"), TypeRef.of("small")))));

        SchemaValidationException ex = assertThrows(SchemaValidationException.class,
                () -> TsonSchemaLinker.link(schemaOf(entries, disjointOn("contact")), NO_IMPORTS));
        assertTrue(ex.getMessage().contains("are not disjoint"), ex.getMessage());
    }

    @Test
    void aFieldsValueIsReadWithTheAtomsOfTheRegistryItLinksIn() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("integer", IntegerType.UNCONSTRAINED);
        entries.put("counter", RecordBody.of(RecordBody.fieldMap(Map.entry("n",
                RecordField.defaulted(TypeRef.of("integer"), new Token("7", Token.Form.UNQUOTED))))));
        TsonSchemaLinker.link(schemaOf(entries), NO_IMPORTS); // no exception

        TsonSchemaRegistry noAtoms = new TsonSchemaRegistry(ProcessorConfig.defaults(), AtomVocabulary.of(List.of()));
        SchemaValidationException refused = assertThrows(SchemaValidationException.class,
                () -> TsonSchemaLinker.link(schemaOf(entries), noAtoms));
        assertTrue(refused.getMessage().contains("field 'n' is declared 'integer'"), refused.getMessage());
    }

    /** The same choice without the assertion is legal -- §5.4 only ever reports the assertion. */
    @Test
    void acceptsASameClassChoiceThatAssertsNothing() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("integer", IntegerType.UNCONSTRAINED);
        entries.put("even", integerEntry(new IntegerType(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of(BigInteger.TWO))));
        entries.put("small", integerEntry(new IntegerType(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(BigInteger.TEN), Optional.empty(), Optional.empty())));
        entries.put("contact", choiceEntry(new ChoiceBody(List.of(TypeRef.of("even"), TypeRef.of("small")))));

        TsonSchema linked = TsonSchemaLinker.link(schemaOf(entries), NO_IMPORTS); // no exception
        assertEquals(Optional.of(false), ((ChoiceBody) linked.entries().get("contact")).disjoint());
    }

    /** §5.4: a variant MUST NOT resolve to {@code void} -- {@code (T | void)} spells optionality as a choice. */
    @Test
    void rejectsAVoidChoiceVariant() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("void", voidEntry());
        entries.put("label", TextType.UNCONSTRAINED);
        entries.put("maybe_label", choiceEntry(
                new ChoiceBody(List.of(TypeRef.of("label"), TypeRef.of("void")))));

        SchemaValidationException ex = assertThrows(SchemaValidationException.class,
                () -> TsonSchemaLinker.link(schemaOf(entries), NO_IMPORTS));
        assertTrue(ex.getMessage().contains("optionality is not choice"), ex.getMessage());
    }

    /** Judged after §8.3 flattening, so an alias of {@code void} is caught under the author's own name. */
    @Test
    void rejectsAVoidVariantReachedThroughAnAlias() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("void", voidEntry());
        entries.put("nothing", new io.ltr8.tson.schema.meta.Alias(io.ltr8.tson.schema.meta.TypeRef.of("void")));
        entries.put("label", TextType.UNCONSTRAINED);
        entries.put("maybe_label", choiceEntry(
                new ChoiceBody(List.of(TypeRef.of("label"), TypeRef.of("nothing")))));

        SchemaValidationException ex = assertThrows(SchemaValidationException.class,
                () -> TsonSchemaLinker.link(schemaOf(entries), NO_IMPORTS));
        assertTrue(ex.getMessage().contains("'nothing'"), ex.getMessage());
    }

    private static Top integerEntry(IntegerType body) {
        return ((Type) (body)).withSupertypes(List.of("integer"));
    }

    /**
     * The subtypes pass rebuilds every entry that gains one, and a linked schema that dropped an entry's facts
     * would blank them for the whole schema. {@code position} locates every diagnostic reported against the
     * entry and {@code annotations} carries §6 metadata written after {@code =>} -- neither is recoverable
     * afterwards, and nothing else would notice them missing.
     */
    @Test
    void anEntryGainingSubtypesKeepsItsPositionAndAnnotations() {
        Annotations doc = Annotations.of(List.of(Annotation.of("doc", "the parent")));
        Optional<SourcePosition> position = Optional.of(new Position(7, 3, 42));
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("parent", emptyRecord());
        entries.put("child",
                ((Type) (RecordBody.of(RecordBody.fieldMap()))).withSupertypes(List.of("parent")));

        TsonSchema linked = TsonSchemaLinker.link(schemaOf(entries,
                Map.of("parent", EntryFacts.at(position).withAnnotations(doc))), NO_IMPORTS);

        assertEquals(List.of("child"), TypeChain.subtypesOf(linked.entries().get("parent")));
        assertEquals(position, linked.positionOf("parent"));
        assertEquals(doc, linked.factsOf("parent").annotations());
    }

    @Test
    void rejectsAnUnresolvedSupertype() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("child",
                ((Type) (RecordBody.of(RecordBody.fieldMap()))).withSupertypes(List.of("no_such_supertype")));

        assertThrows(SchemaValidationException.class, () -> TsonSchemaLinker.link(schemaOf(entries), NO_IMPORTS));
    }

    @Test
    void rejectsAFieldGroupReferencingAnUnknownField() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("thing", new RecordBody(
                RecordBody.fieldMap(Map.entry("a", RecordField.required(TypeRef.of("thing")))),
                List.of(FieldGroup.ofSingles(List.of("not_a_real_field"), true)),
                io.ltr8.tson.schema.meta.RecordExtensionType.OPEN));

        assertThrows(SchemaValidationException.class, () -> TsonSchemaLinker.link(schemaOf(entries), NO_IMPORTS));
    }

    @Test
    void mergesImportedEntriesBeforeLocalOnesAndValidatesTheWhole() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardAtoms.VOCABULARY);
        registry.register(AsLinked.of(schemaOf("https://example.test/import.tn", List.of(),
                Map.of("imported_a", emptyRecord())), registry));

        Map<String, Top> localEntries = new LinkedHashMap<>();
        localEntries.put("local_a", RecordBody.of(RecordBody.fieldMap(Map.entry("field",
                RecordField.required(TypeRef.of("imported_a"))))));
        TsonResolvedSchema local = new TsonResolvedSchema("https://example.test/importer.tn",
                List.of("https://example.test/import.tn"), localEntries);

        TsonSchema result = TsonSchemaLinker.link(local, registry);

        assertEquals(Set.of("imported_a", "local_a"), result.entries().keySet());
    }

    @Test
    void rejectsAnImportThatIsNotRegistered() {
        TsonResolvedSchema local = new TsonResolvedSchema("https://example.test/importer.tn",
                List.of("https://example.test/missing.tn"), Map.of());

        assertThrows(SchemaValidationException.class, () -> TsonSchemaLinker.link(local, NO_IMPORTS));
    }

    /**
     * A local entry of a name an import declares collides ([TSON-SCHEMA] §2.2.3), whatever its body: two schemas
     * declaring one name declare two entries, as the resolver refuses the same declaration from text.
     */
    @Test
    void rejectsACollisionBetweenALocalEntryAndAnImportedEntry() {
        assertThrows(SchemaValidationException.class, () -> link("shared_name", emptyRecord(), textEntry()));
        assertThrows(SchemaValidationException.class, () -> link("shared_name", emptyRecord(), emptyRecord()));
    }

    /** Links a schema declaring {@code name} locally against an import declaring the same name. */
    private static TsonSchema link(String name, Top importedEntry, Top localEntry) {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardAtoms.VOCABULARY);
        registry.register(AsLinked.of(schemaOf("https://example.test/import.tn", List.of(),
                Map.of(name, importedEntry)), registry));

        TsonResolvedSchema local = new TsonResolvedSchema("https://example.test/importer.tn",
                List.of("https://example.test/import.tn"),
                Map.of(name, localEntry));
        return TsonSchemaLinker.link(local, registry);
    }

    /** A local declaration of a name an import declares collides (§2.2.3): no hiding and no redefinition. */
    @Test
    void aLocalDeclarationCollidesWithAnImportedName() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardAtoms.VOCABULARY);
        registry.register(new TsonSchema("https://example.test/lib.tn",
                List.of(), Map.of("record", emptyRecord()), registry));

        TsonResolvedSchema importer = new TsonResolvedSchema("https://example.test/app.tn",
                List.of("https://example.test/lib.tn"), Map.of("record", textEntry()));

        SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                () -> TsonSchemaLinker.link(importer, registry));
        assertTrue(thrown.getMessage().contains("'record' collides"), thrown.getMessage());
    }

    @Test
    void populatesSubtypesAsTheReverseOfSupertypes() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("response", RecordBody.of(RecordBody.fieldMap(
                Map.entry("status", RecordField.required(TypeRef.of("token"))))));
        entries.put("token", textEntry());
        entries.put("success_response", ((Type) (RecordBody.of(RecordBody.fieldMap(Map.entry("data",
                RecordField.required(TypeRef.of("token"))))))).withSupertypes(List.of("response")));
        entries.put("failure_response", ((Type) (RecordBody.of(RecordBody.fieldMap(Map.entry("error",
                RecordField.required(TypeRef.of("token"))))))).withSupertypes(List.of("response")));

        TsonSchema result = TsonSchemaLinker.link(schemaOf(entries), NO_IMPORTS);

        assertEquals(Set.of("success_response", "failure_response"),
                Set.copyOf(TypeChain.subtypesOf(result.entries().get("response"))));
        assertTrue(TypeChain.subtypesOf(result.entries().get("success_response")).isEmpty());
        assertTrue(TypeChain.subtypesOf(result.entries().get("token")).isEmpty());
    }

    @Test
    void subtypesPropagateTransitivelyThroughAnAlreadyTransitiveSupertypeChain() {
        // supertypes is already the full transitive chain by the time this runs (DefinitionResolver's
        // own induction), so the reverse index falls out the same way with no extra closure step.
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("top", emptyRecord());
        entries.put("mid",
                ((Type) (RecordBody.of(RecordBody.fieldMap()))).withSupertypes(List.of("top")));
        entries.put("leaf", ((Type) (RecordBody.of(RecordBody.fieldMap()))).withSupertypes(List.of("mid",
                "top")).withSubtypes(List.of()));

        TsonSchema result = TsonSchemaLinker.link(schemaOf(entries), NO_IMPORTS);

        assertEquals(Set.of("mid", "leaf"), Set.copyOf(TypeChain.subtypesOf(result.entries().get("top"))));
        assertEquals(Set.of("leaf"), Set.copyOf(TypeChain.subtypesOf(result.entries().get("mid"))));
    }

    @Test
    void importedSupertypesGainLocalSubtypesInThisSchemasOwnViewButTheOriginalRegistrationIsUntouched() {
        // imported_base already has "imported_child" as a subtype from its own home schema's
        // registration -- computeSubtypes must union with that, not replace it.
        Map<String, Top> importedEntries = new LinkedHashMap<>();
        importedEntries.put("imported_base",
                ((Type) (RecordBody.of(RecordBody.fieldMap()))).withSubtypes(List.of("imported_child")));
        importedEntries.put("imported_child",
                ((Type) (RecordBody.of(RecordBody.fieldMap()))).withSupertypes(List.of("imported_base")));
        TsonResolvedSchema imported = schemaOf("https://example.test/import.tn", List.of(), importedEntries);
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardAtoms.VOCABULARY);
        registry.register(AsLinked.of(imported, registry));

        Map<String, Top> localEntries = new LinkedHashMap<>();
        localEntries.put("local_child",
                ((Type) (RecordBody.of(RecordBody.fieldMap()))).withSupertypes(List.of("imported_base")));
        TsonResolvedSchema local = new TsonResolvedSchema("https://example.test/importer.tn",
                List.of("https://example.test/import.tn"), localEntries);

        TsonSchema result = TsonSchemaLinker.link(local, registry);

        // This importer's own merged view: the pre-existing subtype plus the newly-local one.
        assertEquals(Set.of("imported_child", "local_child"),
                Set.copyOf(TypeChain.subtypesOf(result.entries().get("imported_base"))));

        // The originally-registered "imported" schema itself is untouched -- it never learns of local_child.
        assertEquals(Set.of("imported_child"), Set.copyOf(TypeChain.subtypesOf(imported.entries().get("imported_base"))));
    }

    @Test
    void rejectsACollisionBetweenTwoImports() {
        // Two genuinely *different* schemas -- distinct !!ids -- each declaring the name. That is the real
        // collision: one name cannot denote two types in a flat namespace, so it is still rejected under the
        // identity-based rule (§2.2.3). The ids have to differ for this to be the case under
        // test at all; two copies claiming one id are one schema reached twice, which unifies (below).
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardAtoms.VOCABULARY);
        registry.register(AsLinked.of(
                schemaOf("https://example.test/import-one.tn", List.of(), Map.of("shared_name", emptyRecord())),
                Map.of("shared_name", CanonicalIdentity.canonicalize("https://example.test/import-one.tn")), registry));
        registry.register(AsLinked.of(
                schemaOf("https://example.test/import-two.tn", List.of(), Map.of("shared_name", emptyRecord())),
                Map.of("shared_name", CanonicalIdentity.canonicalize("https://example.test/import-two.tn")), registry));

        TsonResolvedSchema local = new TsonResolvedSchema("https://example.test/importer.tn",
                List.of("https://example.test/import-one.tn", "https://example.test/import-two.tn"), Map.of());

        SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                () -> TsonSchemaLinker.link(local, registry));
        assertTrue(thrown.getMessage().contains("shared_name"), thrown::getMessage);
        assertTrue(thrown.getMessage().contains("import-one.tn")
                && thrown.getMessage().contains("import-two.tn"), thrown::getMessage);
    }

    /**
     * The other side of the identity rule: <b>one</b> schema reached by two routes unifies. {@code b.tn}
     * imports {@code shared.tn} and the importer names both, so every one of {@code shared.tn}'s entries
     * arrives twice -- the diamond every schema importing core.tn forms. A name-occurrence rule rejects it;
     * an identity rule sees one set of entries (§2.2.3).
     */
    @Test
    void unifiesOneSchemaReachedThroughTwoImportRoutes() {
        TsonResolvedSchema shared = schemaOf("https://example.test/shared.tn", List.of(),
                Map.of("shared_name", emptyRecord()));
        // The origins map link() really produces: every entry recorded under the canonical identity of the
        // schema that declared it, its own locals included. The one-arg constructor would leave it empty and
        // fall back to the raw !!id, which is not what a registered schema ever looks like.
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardAtoms.VOCABULARY);
        registry.register(AsLinked.of(shared,
                Map.of("shared_name", CanonicalIdentity.canonicalize("https://example.test/shared.tn")), registry));
        registry.register(AsLinked.of(
                schemaOf("https://example.test/b.tn", List.of("https://example.test/shared.tn"),
                        Map.of("shared_name", emptyRecord(), "b_type", emptyRecord())),
                Map.of("shared_name", CanonicalIdentity.canonicalize("https://example.test/shared.tn")), registry));

        TsonResolvedSchema local = new TsonResolvedSchema("https://example.test/importer.tn",
                List.of("https://example.test/shared.tn", "https://example.test/b.tn"), Map.of());

        TsonSchema linked = TsonSchemaLinker.link(local, registry);

        assertTrue(linked.entries().containsKey("shared_name"));
        assertTrue(linked.entries().containsKey("b_type"));
        // The declaring schema, not the intermediary that passed it along.
        assertEquals(CanonicalIdentity.canonicalize("https://example.test/shared.tn"),
                linked.originOf("shared_name"));
    }

    /** An import's entries join the importer's one namespace beside its own ([TSON-SCHEMA] §2.2.3). */
    @Test
    void anImportLinksIntoTheImportersNamespace() {
        TsonSchema linked = linkImporting();

        assertEquals(Set.of("imported_a", "local_a"), linked.entries().keySet());
    }

    /** A schema's declared names are judged under the identifier policy of the registry it links in (§8.2). */
    @Test
    void aDeclaredNameIsJudgedUnderTheRegistrysIdentifierPolicy() {
        TsonResolvedSchema compound = schemaOf(Map.of("id_пользователя", textEntry()));
        List<Diagnostic> wholeName = new ArrayList<>();
        TsonSchemaLinker.link(compound, NO_IMPORTS, wholeName::add);
        assertEquals(List.of(Diagnostic.Code.RESTRICTED_SCRIPT), wholeName.stream().map(Diagnostic::code).toList());

        TsonSchemaRegistry perSegment = new TsonSchemaRegistry(ProcessorConfig.defaults()
                .withIdentifierPolicy(IdentifierPolicy.defaults().perSegment()), StandardAtoms.VOCABULARY);
        TsonSchemaLinker.link(compound, perSegment); // no exception
    }

    @Test
    void aStricterRegistryPolicyRefusesADeclaredNameTheDefaultAdmits() {
        TsonResolvedSchema accented = schemaOf(Map.of("café", textEntry()));
        TsonSchemaLinker.link(accented, NO_IMPORTS); // no exception

        TsonSchemaRegistry asciiOnly = new TsonSchemaRegistry(ProcessorConfig.defaults()
                .withIdentifierPolicy(IdentifierPolicy.of(RestrictionLevel.ASCII_ONLY)), StandardAtoms.VOCABULARY);
        SchemaRefusalException refused = assertThrows(SchemaRefusalException.class,
                () -> TsonSchemaLinker.link(accented, asciiOnly));
        assertEquals(Diagnostic.Code.RESTRICTED_SCRIPT, refused.code(), refused.getMessage());
    }

    /** {@code importer.tn}, importing {@code import.tn}. */
    private static TsonSchema linkImporting() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardAtoms.VOCABULARY);
        registry.register(new TsonSchema("https://example.test/import.tn",
                List.of(), Map.of("imported_a", emptyRecord()), registry));

        TsonResolvedSchema importer = new TsonResolvedSchema("https://example.test/importer.tn",
                List.of("https://example.test/import.tn"), Map.of("local_a", emptyRecord()));
        return TsonSchemaLinker.link(importer, registry);
    }
}
