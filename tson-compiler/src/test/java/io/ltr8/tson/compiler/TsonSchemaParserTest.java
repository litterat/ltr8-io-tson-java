package io.ltr8.tson.compiler;

import java.util.Optional;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.DiagnosticsCollector;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.ParseException;
import io.ltr8.tson.compiler.ast.RecordValue;
import io.ltr8.tson.compiler.ast.schema.ApplicationRef;
import io.ltr8.tson.compiler.ast.schema.ArrayExpr;
import io.ltr8.tson.compiler.ast.schema.AtomRefinement;
import io.ltr8.tson.compiler.ast.schema.ChoiceExpr;
import io.ltr8.tson.compiler.ast.schema.ConstructionDef;
import io.ltr8.tson.compiler.ast.schema.DependentType;
import io.ltr8.tson.compiler.ast.schema.FieldDef;
import io.ltr8.tson.compiler.ast.schema.FieldTypeExpr;
import io.ltr8.tson.compiler.ast.schema.GroupDef;
import io.ltr8.tson.compiler.ast.schema.Instance;
import io.ltr8.tson.compiler.ast.schema.MapExpr;
import io.ltr8.tson.compiler.ast.schema.NameRef;
import io.ltr8.tson.compiler.ast.schema.RecordDef;
import io.ltr8.tson.compiler.ast.schema.RecordExpr;
import io.ltr8.tson.compiler.ast.schema.TypeExprDef;
import io.ltr8.tson.compiler.ast.schema.SchemaDocument;
import io.ltr8.tson.compiler.ast.schema.SchemaMap;
import io.ltr8.tson.compiler.ast.schema.SchemaMapDef;
import io.ltr8.tson.compiler.ast.schema.SizeSpec;
import io.ltr8.tson.compiler.ast.schema.StructuralTypeDef;
import io.ltr8.tson.compiler.ast.schema.TupleExpr;
import io.ltr8.tson.compiler.ast.schema.TypeDef;
import io.ltr8.tson.schema.meta.FieldGroup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TsonSchemaParserTest {

    private static SchemaDocument parse(String source) {
        return new TsonSchemaParser(source).parseSchemaDocument();
    }

    /** One field of a declaration, for the fixtures that assert what a field's type parsed to. */
    private static FieldDef fieldOf(String declaration, String field) {
        RecordDef record = (RecordDef) ((StructuralTypeDef) declOf(declaration).typeDef()).body();
        return record.entries().stream().map(FieldDef.class::cast)
                .filter(f -> f.name().equals(field)).findFirst().orElseThrow();
    }

    private static FieldTypeExpr fieldTypeOf(String declaration, String field) {
        return fieldOf(declaration, field).type().orElseThrow().typeRef();
    }

    /** The {@link MapExpr} one declaration's body is, for the map-grammar fixtures. */
    private static MapExpr mapOf(String declaration) {
        TypeExprDef ref = assertInstanceOf(TypeExprDef.class, declOf(declaration).typeDef());
        return assertInstanceOf(MapExpr.class, ref.ref());
    }

    // ── Header (§2.1, §2.2) ──────────────────────────────────────────────

    @Test
    void parsesIdAndImports() {
        SchemaDocument doc = parse("""
                !!id:"https://example.com/x.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/m/core.tn"
                !schema { a => text }""");
        assertEquals("https://example.com/x.tn", doc.id().orElseThrow());
        assertEquals(List.of("https://tson.io/2027/41/m/meta.tn", "https://tson.io/2027/41/m/core.tn"), doc.imports());
    }

    @Test
    void idIsOptional() {
        SchemaDocument doc = parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { a => text }""");
        assertTrue(doc.id().isEmpty());
    }

    @Test
    void multipleImportsPreserveOrder() {
        SchemaDocument doc = parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://example.com/one.tn"
                !!import:"https://example.com/two.tn"
                !schema { a => text }""");
        assertEquals(List.of("https://tson.io/2027/41/m/meta.tn", "https://example.com/one.tn",
                "https://example.com/two.tn"), doc.imports());
    }

    /** A schema needs no import: the root's tag is what makes it one ([TSON-DATA] §2.2). */
    @Test
    void anImportFreeSchemaParses() {
        SchemaDocument doc = parse("!schema { a => { b: b }  b => {} }");
        assertEquals(List.of(), doc.imports());
        assertEquals(List.of("a", "b"), List.copyOf(doc.body().declarations().keySet()));
    }

    /** A root not tagged {@code !schema} is data, and a schema parser says so rather than reading it. */
    @Test
    void anUntaggedRootIsAParseError() {
        ParseException e = assertThrows(ParseException.class, () -> parse("{ a => text }"));
        assertTrue(e.getMessage().contains("a schema document's root is tagged '!schema'"), e.getMessage());
    }

    @Test
    void anotherRootTagIsAParseError() {
        assertThrows(ParseException.class, () -> parse("!record { a => text }"));
    }

    // ── A schema map nested as an entry ──────────────────────────────────

    /**
     * A member of a nested {@code !schema} map is a declaration of the document, keyed by its path from the root; the
     * entry itself records its members' own names in source order, and a deeper map nests the same way.
     */
    @Test
    void aNestedSchemaMapsMembersAreDeclarationsUnderTheirPaths() {
        TsonSchemaParser parser = new TsonSchemaParser("""
                !schema {
                  geo => !schema {
                    address => { street: text }
                    inner   => !schema { deep => { x: geo.address } }
                  }
                  place => { at: geo.inner.deep }
                }""");
        SchemaDocument doc = parser.parseSchemaDocument();
        Map<String, SchemaMap.Declaration> declarations = doc.body().declarations();
        assertEquals(List.of("geo.address", "geo.inner.deep", "geo.inner", "geo", "place"),
                List.copyOf(declarations.keySet()));
        assertEquals(new SchemaMapDef(List.of("address", "inner")), declarations.get("geo").typeDef());
        assertEquals(new SchemaMapDef(List.of("deep")), declarations.get("geo.inner").typeDef());
        assertEquals("geo.inner.deep", declarations.get("geo.inner.deep").name());
        assertNotNull(parser.declarationPositions().get(declarations.get("geo.address")));
        RecordDef place = (RecordDef) ((StructuralTypeDef) declarations.get("place").typeDef()).body();
        assertEquals(new NameRef("geo.inner.deep"),
                ((FieldDef) place.entries().getFirst()).type().orElseThrow().typeRef());
    }

    /** A schema map nested as an entry is a value, and takes no parameters. */
    @Test
    void aNestedSchemaMapIsAMapOfDeclarations() {
        ParseException parametric = assertThrows(ParseException.class,
                () -> parse("!schema { geo => <T> !schema { a => T } }"));
        assertTrue(parametric.getMessage().contains("takes no type parameters"), parametric.getMessage());
    }

    /** A {@code !} head is a qualified name, at an instance and an atom refinement alike. */
    @Test
    void aBangHeadIsAQualifiedName() {
        SchemaDocument doc = parse("""
                !schema {
                  geo  => !schema { small => !int32 ^ { min: 0 }  route => { verb: text } }
                  home => !geo.route { verb: GET }
                  tiny => !geo.small ^ { max: 9 }
                }""");
        assertEquals("geo.route", assertInstanceOf(Instance.class, doc.body().declarations().get("home").typeDef())
                .target());
        assertEquals("geo.small", assertInstanceOf(AtomRefinement.class,
                doc.body().declarations().get("tiny").typeDef()).target());
        assertThrows(ParseException.class, () -> parse("!schema { home => !geo..route { verb: GET } }"));
    }

    /** A recovered parse resynchronises inside a nested map, at its own depth, and reports the member by its path. */
    @Test
    void aRecoveredParseReportsANestedMemberByItsPath() {
        List<Diagnostic> problems = new ArrayList<>();
        Optional<SchemaDocument> doc = new TsonSchemaParser("""
                !schema {
                  geo => !schema {
                    broken => { a text }
                    fine   => { b: text }
                  }
                }""").parseSchemaDocument((DiagnosticsReceiver) problems::add);
        assertTrue(doc.isEmpty());
        assertEquals(1, problems.size(), problems.toString());
        assertEquals(Optional.of("/geo.broken"), problems.getFirst().schemaPointer());
    }

    @Test
    void aRetiredDirectiveInTheHeaderIsAParseError() {
        for (String retired : List.of("meta", "schema")) {
            ParseException e = assertThrows(ParseException.class, () -> parse("""
                    !!%s:"https://example.com/x.tn"
                    !schema { a => text }""".formatted(retired)));
            assertTrue(e.getMessage().contains("'!!" + retired + "' directive is retired"), e.getMessage());
        }
    }

    // ── Schema map (§2.1) ─────────────────────────────────────────────────

    @ParameterizedTest
    @ValueSource(strings = {"!schema {}", "!!import:\"https://tson.io/2027/41/m/meta.tn\"\n!schema {}",
            "!!import:\"https://tson.io/2027/41/m/meta.tn\"\n@doc:\"its imports alone\"\n!schema {\n}"})
    void anEmptyRootSchemaMapDeclaresNothing(String source) {
        assertEquals(Map.of(), parse(source).body().declarations());
        DiagnosticsCollector diagnostics = new DiagnosticsCollector();
        assertTrue(new TsonSchemaParser(source).parseSchemaDocument(diagnostics).isPresent(), diagnostics.toString());
    }

    @Test
    void aNestedEmptySchemaMapIsStillAParseError() {
        ParseException e = assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { geo => !schema {} }"""));
        assertTrue(e.getMessage().contains("a schema map requires at least one declaration; '{}' is not permitted here"),
                e.getMessage());
    }

    @Test
    void schemaLevelAnnotationBindsToTheMap() {
        SchemaDocument doc = parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                @doc:"a schema"
                !schema { a => text }""");
        assertEquals(1, doc.body().annotations().size());
        assertEquals("doc", doc.body().annotations().get(0).name());
    }

    @Test
    void declarationNameAndTypeDefAnnotationsBindSeparately() {
        SchemaDocument doc = parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { @since:2025 a => @doc:"a field" text }""");
        SchemaMap.Declaration decl = doc.body().declarations().get("a");
        assertEquals("since", decl.nameAnnotations().get(0).name());
        assertEquals("doc", decl.typeDefAnnotations().get(0).name());
    }

    @Test
    void declarationsIsKeyedByNameInSourceOrderWithLastDuplicateWinning() {
        // Genuine duplicate-name detection is deferred to schema resolution's Pass 1 (§3.4.1),
        // the same "grammar layer doesn't dedupe" treatment as ordinary data maps/records.
        SchemaDocument doc = parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { a => text  b => integer  a => uuid }""");
        assertEquals(List.of("a", "b"), List.copyOf(doc.body().declarations().keySet()));
        assertEquals(new NameRef("uuid"),
                ((TypeExprDef) doc.body().declarations().get("a").typeDef()).ref());
    }

    // ── §5.1's own worked examples ────────────────────────────────────────

    @Test
    void recordConstruction() {
        TypeDef def = declOf("person => { name: text  age: integer }").typeDef();
        StructuralTypeDef structural = assertInstanceOf(StructuralTypeDef.class, def);
        RecordDef record = assertInstanceOf(RecordDef.class, structural.body());
        assertEquals(2, record.entries().size());
        FieldDef name = assertInstanceOf(FieldDef.class, record.entries().get(0));
        assertEquals("name", name.name());
        assertEquals(new NameRef("text"), name.type().orElseThrow().typeRef());
    }

    @Test
    void supertypeComposition() {
        TypeDef def = declOf("employee => person & contact & { department: text }").typeDef();
        StructuralTypeDef structural = assertInstanceOf(StructuralTypeDef.class, def);
        ConstructionDef construction = assertInstanceOf(ConstructionDef.class, structural.body());
        assertEquals(List.of(new NameRef("person"), new NameRef("contact")), construction.supertypes());
        assertTrue(construction.body().isPresent());
        assertEquals(1, construction.body().get().entries().size());
        assertTrue(construction.removal().isEmpty());
    }

    @Test
    void subtraction() {
        TypeDef def = declOf("account_public => account - { password }").typeDef();
        StructuralTypeDef structural = assertInstanceOf(StructuralTypeDef.class, def);
        ConstructionDef construction = assertInstanceOf(ConstructionDef.class, structural.body());
        assertEquals(List.of(new NameRef("account")), construction.supertypes());
        assertTrue(construction.body().isEmpty());
        assertEquals(List.of("password"), construction.removal().orElseThrow().fieldNames());
    }

    @Test
    void compositionWithTrailingBodyAndRemoval() {
        // staff_public => account & user & { badge: text } - { password  ssn }
        TypeDef def = declOf("staff_public => account & user & { badge: text } - { password  ssn }").typeDef();
        StructuralTypeDef structural = assertInstanceOf(StructuralTypeDef.class, def);
        ConstructionDef construction = assertInstanceOf(ConstructionDef.class, structural.body());
        assertEquals(List.of(new NameRef("account"), new NameRef("user")), construction.supertypes());
        assertEquals(1, construction.body().orElseThrow().entries().size());
        assertEquals(List.of("password", "ssn"), construction.removal().orElseThrow().fieldNames());
    }

    /**
     * {@code ^} follows {@code !name} and takes values (§5.5, §5.7): after a bare name, an application or a parameter
     * list it is a parse error, whatever the name turns out to be, naming the composition that restates fields.
     */
    @ParameterizedTest
    @ValueSource(strings = {"production => config ^ { host: = \"prod.example.com\" }",
            "minlist => meta.array ^ { min_items?: = 1 }", "fixed => box<text> ^ { v?: = a }",
            "set => <T> array<T> ^ { ordered: = false }", "vip => person ^ {}"})
    void aCaretAfterABareNameIsAParseError(String declaration) {
        ParseException thrown = assertThrows(ParseException.class, () -> declOf(declaration));
        assertTrue(thrown.getMessage().contains("'^' follows '!name' and takes values (§5.5, §5.7)"),
                thrown.getMessage());
        assertTrue(thrown.getMessage().contains("a record's fields are restated in a composition"),
                thrown.getMessage());
    }

    @Test
    void theCompositionANameBeforeACaretNames() {
        assertTrue(assertThrows(ParseException.class, () -> declOf("vip => person ^ {}")).getMessage()
                .contains("'person & { ... }' (§5.8)"));
        assertTrue(assertThrows(ParseException.class, () -> declOf("fixed => box<text> ^ { v?: = a }"))
                .getMessage().contains("'box<...> & { ... }' (§5.8)"));
    }

    @Test
    void constructorApplication() {
        TypeDef def = declOf("status => !enum [ACTIVE INACTIVE SUSPENDED]").typeDef();
        Instance instance = assertInstanceOf(Instance.class, def);
        assertEquals("enum", instance.target());
    }

    @Test
    void atomRefinement() {
        TypeDef def = declOf("age => !integer ^ { min: 0  max: 150 }").typeDef();
        AtomRefinement refinement = assertInstanceOf(AtomRefinement.class, def);
        assertEquals("integer", refinement.target());
    }

    @Test
    void plainTypeReference() {
        TypeDef def = declOf("id => uuid").typeDef();
        TypeExprDef ref = assertInstanceOf(TypeExprDef.class, def);
        assertEquals(new NameRef("uuid"), ref.ref());
    }

    @Test
    void declarationLevelArrayWithSize() {
        TypeDef def = declOf("scores => [integer; 1..]").typeDef();
        TypeExprDef ref = assertInstanceOf(TypeExprDef.class, def);
        ArrayExpr array = assertInstanceOf(ArrayExpr.class, ref.ref());
        assertEquals(new NameRef("integer"),
                array.elementType().typeRef());
        assertEquals(new SizeSpec.Min("1"), array.size().orElseThrow());
    }

    @Test
    void declarationLevelTuple() {
        TypeDef def = declOf("point => [number, number]").typeDef();
        TypeExprDef ref = assertInstanceOf(TypeExprDef.class, def);
        TupleExpr tuple = assertInstanceOf(TupleExpr.class, ref.ref());
        assertEquals(2, tuple.elementTypes().size());
    }

    @Test
    void choiceType() {
        TypeDef def = declOf("contact_method => (email | phone | address)").typeDef();
        TypeExprDef ref = assertInstanceOf(TypeExprDef.class, def);
        ChoiceExpr choice = assertInstanceOf(ChoiceExpr.class, ref.ref());
        assertEquals(List.of(new NameRef("email"), new NameRef("phone"), new NameRef("address")), choice.variants());
    }

    // ── The map sugar and §12.2's brace dispatch (§5.3, D1/D2) ───────────
    //    A '{' at a type position opens either a record body or a map type, decided by consuming it and
    //    inspecting one more token. Every row of §12.2's dispatch matrix is here.

    @Test
    void declarationLevelMap() {
        MapExpr map = mapOf("translations => {text => text}");
        assertEquals(new NameRef("text"), map.keyType());
        assertEquals(new NameRef("text"), map.valueType().typeRef());
        assertTrue(map.size().isEmpty());
    }

    @Test
    void declarationLevelMapWithSize() {
        MapExpr map = mapOf("index => {text => order; 1..5}");
        assertEquals(new SizeSpec.Ranged("1", "5"), map.size().orElseThrow());
    }

    /** The open-ended {@code N..} form runs up against the map's own closing brace, not a bracket. */
    @Test
    void anOpenEndedMapSizeBoundClosesOnTheBrace() {
        assertEquals(new SizeSpec.Min("1"), mapOf("index => {text => order; 1..}").size().orElseThrow());
    }

    /** A generic key consumes its own argument list before the {@code =>} the dispatch committed on. */
    @Test
    void aGenericKeyIsStillAMap() {
        MapExpr map = mapOf("index => { pair<text> => integer }");
        assertEquals(new ApplicationRef("pair", List.of(new NameRef("text"))), map.keyType());
    }

    /** {@code map-value = container-def / type-ref}, so the declaration-level tier nests inside a map value. */
    @Test
    void aMapValueMayNestADeclarationLevelForm() {
        MapExpr map = mapOf("index => {text => [order; 1..]}");
        ArrayExpr nested = assertInstanceOf(ArrayExpr.class,
                map.valueType().typeRef());
        assertEquals(new SizeSpec.Min("1"), nested.size().orElseThrow());
    }

    @Test
    void aMapValueMayNestAnotherMap() {
        MapExpr map = mapOf("index => {text => {text => integer}}");
        assertInstanceOf(MapExpr.class, map.valueType().typeRef());
    }

    @Test
    void anInlineMapAtAFieldPosition() {
        FieldDef field = (FieldDef) ((RecordDef) ((StructuralTypeDef)
                declOf("holder => { entries: {text => integer} }").typeDef()).body()).entries().get(0);
        MapExpr map = assertInstanceOf(MapExpr.class, field.type().orElseThrow().typeRef());
        assertEquals(new NameRef("text"), map.keyType());
        assertEquals(new NameRef("integer"), map.valueType().typeRef());
    }

    /** Every brace that is not {@code name "=>"} or {@code name "<"} commits to a record, {@code {}} included. */
    @Test
    void everyOtherBraceShapeCommitsToARecord() {
        assertInstanceOf(StructuralTypeDef.class, declOf("empty => {}").typeDef());
        assertInstanceOf(StructuralTypeDef.class, declOf("plain => { a: text }").typeDef());
        assertInstanceOf(StructuralTypeDef.class, declOf("grouped => { ( a: text | b: integer ) }").typeDef());
        assertInstanceOf(StructuralTypeDef.class, declOf("annotated => { @doc:\"x\" a: text }").typeDef());
    }

    /**
     * A record body stays a record body wherever the grammar already fixed one -- a composition tail, a
     * constructor vocabulary -- so {@code =>} there is an error rather than a map, and
     * the diagnostic says which of the two constructs {@code =>} belongs to.
     */
    @Test
    void aMapArrowInARecordBodyNamesTheConstructRatherThanTheToken() {
        ParseException thrown = assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { config => base & {text => text} }"""));
        assertTrue(thrown.getMessage().contains("'=>' begins a map type only where a type is expected"),
                thrown.getMessage());
    }

    /** A map <em>type</em> has one key type and one value type; the data grammar's multi-entry habit is named. */
    @Test
    void aSecondMapEntryIsNamedAsTheSingleEntryRuleRatherThanAnUnexpectedToken() {
        ParseException thrown = assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { m => {text => integer  integer => text} }"""));
        assertTrue(thrown.getMessage().contains("a map type is a single 'key => value' entry"),
                thrown.getMessage());
    }

    /**
     * A record body parses wherever a type expression stands and a container may: a field's type, a group member's,
     * an array's element, a map's value, a tuple's element and a choice's variant, by the declaration's own dispatch.
     */
    @Test
    void aRecordBodyParsesAtEveryTypeSlot() {
        RecordDef xy = new RecordDef(List.of(fieldOf("p => { x: int32  y: int32 }", "x"),
                fieldOf("p => { x: int32  y: int32 }", "y")));
        assertEquals(new RecordExpr(xy), fieldTypeOf("r => { at: { x: int32  y: int32 } }", "at"));
        GroupDef group = (GroupDef) ((RecordDef) ((StructuralTypeDef) declOf(
                "r => { ( a: { x: int32  y: int32 } | b: text ) }").typeDef()).body()).entries().getFirst();
        assertEquals(new RecordExpr(xy), group.options().getFirst().getFirst().typeRef());
        assertEquals(new RecordExpr(xy), assertInstanceOf(ArrayExpr.class,
                fieldTypeOf("r => { at: [{ x: int32  y: int32 }] }", "at")).elementType().typeRef());
        assertEquals(new RecordExpr(xy), mapOf("r => {text => { x: int32  y: int32 }}").valueType().typeRef());
        assertEquals(new RecordExpr(xy), assertInstanceOf(TupleExpr.class,
                fieldTypeOf("r => { at: [{ x: int32  y: int32 }, text] }", "at")).elementTypes().getFirst().typeRef());
        assertEquals(List.of(new RecordExpr(xy), new NameRef("text")), assertInstanceOf(ChoiceExpr.class,
                fieldTypeOf("r => { at: ( { x: int32  y: int32 } | text ) }", "at")).variants());
    }

    /** {@code {}} at a slot is the empty record, as at a declaration, and records nest. */
    @Test
    void anEmptyBraceAtASlotIsAnEmptyRecordAndRecordsNest() {
        assertEquals(new RecordExpr(new RecordDef(List.of())), fieldTypeOf("r => { at: {} }", "at"));
        RecordExpr outer = assertInstanceOf(RecordExpr.class, fieldTypeOf("r => { at: { a: { b: int32 } } }", "at"));
        FieldDef a = (FieldDef) outer.body().entries().getFirst();
        assertInstanceOf(RecordExpr.class, a.type().orElseThrow().typeRef());
    }

    /** What a declared record's body holds, one written in place holds: marks, modifiers, groups, annotations. */
    @Test
    void aRecordInPlaceHoldsWhatADeclaredBodyHolds() {
        String declared = "{ @doc:\"d\" a?: text? ~ x  b: int32 = 3  k: meta.type_ref  v?: k!  ( p: int32 | q: text )? }";
        RecordDef body = (RecordDef) ((StructuralTypeDef) declOf("d => " + declared).typeDef()).body();
        assertEquals(new RecordExpr(body), fieldTypeOf("r => { at: " + declared + " }", "at"));
    }

    /** A brace dispatches by the same rule at a slot as at a declaration: a name and {@code =>} open the map. */
    @Test
    void theBraceDispatchIsOneRuleAtBothPositions() {
        assertInstanceOf(MapExpr.class, fieldTypeOf("r => { m: {text => int32} }", "m"));
        assertInstanceOf(RecordExpr.class, fieldTypeOf("r => { m: { text: int32 } }", "m"));
    }

    /** A map's key is a name, so a brace or a bracket after a map's opening brace is refused saying so. */
    @ParameterizedTest
    @ValueSource(strings = {"r => { m: { { x: int32 } => text } }", "r => { m: { [text] => text } }",
            "m => { { x: int32 } => text }"})
    void aTypeInPlaceAtAMapKeyIsRefused(String declaration) {
        ParseException thrown = assertThrows(ParseException.class, () -> declOf(declaration));
        assertTrue(thrown.getMessage().contains("a map type's key is a type name"), thrown.getMessage());
    }

    /** Composition and subtraction are declared, never written in place: each refusal says so. */
    @ParameterizedTest
    @ValueSource(strings = {"r => { at: point & { z: int32 } }", "r => { at: point - { x } }",
            "r => { at: { x: int32 } & point }", "r => { at: [point & { z: int32 }] }",
            "r => { at: box<point & { z: int32 }> }"})
    void compositionAndSubtractionInPlaceAreRefused(String declaration) {
        ParseException thrown = assertThrows(ParseException.class, () -> declOf(declaration));
        assertTrue(thrown.getMessage().contains("is declared, never written in place"), thrown.getMessage());
        assertTrue(thrown.getMessage().contains("declare it under a name"), thrown.getMessage());
    }

    /** A {@code ^} after a name at a slot is refused as at a declaration, naming the composition to declare. */
    @ParameterizedTest
    @ValueSource(strings = {"r => { at: point ^ { x?: = 0 } }", "r => { at: ( text | point ^ { x?: = 0 } ) }"})
    void aCaretAfterANameAtASlotIsRefused(String declaration) {
        ParseException thrown = assertThrows(ParseException.class, () -> declOf(declaration));
        assertTrue(thrown.getMessage().contains("'^' follows '!name' and takes values"), thrown.getMessage());
        assertTrue(thrown.getMessage().contains("'my_type => base & { ... }'"), thrown.getMessage());
    }

    // ── Where a definition mark stands (§5.2, §12.1) ─────────────────────

    @ParameterizedTest
    @ValueSource(strings = {"abstract { }", "abstract <T> { v: T }", "abstract a & { }", "final a & b",
            "abstract a - { f }", "abstract <T> box<T> & { }", "abstract box<text> & { }",
            "@doc:\"d\" abstract { }"})
    void aMarkStandsBeforeARecordDefinition(String definition) {
        StructuralTypeDef marked = assertInstanceOf(StructuralTypeDef.class, declOf("x => " + definition).typeDef());
        assertTrue(marked.mark().isPresent());
    }

    /**
     * Before any other definition the mark is a parse error at the mark: the grammar has no mark there, so the
     * kernel's record form, whose {@code extension} is a field it writes, never carries one.
     */
    @ParameterizedTest
    @ValueSource(strings = {"abstract !meta.record { fields: {} }", "abstract <T> !meta.record { fields: {} }",
            "final !enum [A B]", "abstract !meta.array ^ { min_items: 1 }", "abstract !schema { a => {} }",
            "abstract text", "abstract meta.top", "abstract [text]", "abstract [text, int32]", "abstract {text => int32}",
            "abstract (text | int32)", "abstract <T> box<T>", "abstract box<text>", "final box<text>"})
    void aMarkBeforeAnyOtherDefinitionIsAParseErrorAtTheMark(String definition) {
        ParseException thrown = assertThrows(ParseException.class, () -> declOf("x => " + definition));
        Position at = (Position) thrown.position();
        assertEquals(2, at.line(), thrown.getMessage());
        assertEquals("!schema { x => ".length() + 1, at.column(), thrown.getMessage());
    }

    /** A name followed by a brace at a slot, a definition mark included, is refused naming the bare body. */
    @Test
    void aNameBeforeABraceAtASlotIsRefused() {
        ParseException mark = assertThrows(ParseException.class, () -> declOf("r => { at: abstract { x: int32 } }"));
        assertTrue(mark.getMessage().contains("'abstract' marks how a declared record may be realised"),
                mark.getMessage());
        ParseException name = assertThrows(ParseException.class, () -> declOf("r => { at: point { z: int32 } }"));
        assertTrue(name.getMessage().contains("a record written in place is its bare body"), name.getMessage());
    }

    /**
     * A map's <b>key</b> never admits {@code ?}: [TSON-DATA] §2.9 forbids an absent key outright, so there is
     * no state to mark. Only a <em>generic</em> key reaches that rule; a plain-name key marked {@code ?} never
     * does, because §12.2's dispatch has already committed the brace to a record by the time the {@code ?} is
     * read -- see {@link #aQuestionMarkOnAPlainMapKeyIsAnsweredByTheBraceDispatch}.
     */
    @Test
    void aQuestionMarkOnAMapKeyIsAParseError() {
        ParseException thrown = assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { m => {pair<text>? => integer} }"""));
        assertTrue(thrown.getMessage().contains("not permitted on a map type's key"), thrown.getMessage());
    }

    /**
     * The <b>value</b> side does admit it, marking the value OPTIONAL exactly as {@code [T?]} marks an
     * element -- the {@code state} field the kernel gives {@code map} (§5.3, issue #227). §12.3's adjacency
     * rule comes with it, since the value parses through the same {@code
     * element-type} production every bracket position does.
     */
    @Test
    void aQuestionMarkOnAMapValueMarksItOptional() {
        MapExpr map = mapOf("m => {text => integer?}");

        assertTrue(map.valueType().voidable());
        assertEquals(new NameRef("integer"), map.valueType().typeRef());
    }

    /** And §12.3's adjacency rule applies there like anywhere else. */
    @Test
    void aDetachedQuestionMarkOnAMapValueIsAParseError() {
        ParseException thrown = assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { m => {text => integer ?} }"""));
        assertTrue(thrown.getMessage().contains("immediately adjacent"), thrown.getMessage());
    }

    /**
     * {@code {text? => integer}} is rejected, but as a <b>record</b>: {@code text} followed by anything that
     * is not {@code =>} or {@code <} commits the brace to a record body, the {@code ?} is then the field
     * name's own mark, and the {@code =>} after it is refused by the record body's rule that {@code =>}
     * begins a map only where a type is expected. Pinned because it is the one place the dispatch's answer
     * and the author's intent visibly diverge, and closing it would cost a third token of lookahead -- more
     * than §12.2's stated budget of one consumed token plus one of lookahead.
     */
    @Test
    void aQuestionMarkOnAPlainMapKeyIsAnsweredByTheBraceDispatch() {
        ParseException thrown = assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { m => {text? => integer} }"""));
        assertTrue(thrown.getMessage().contains("'=>' begins a map type only where a type is expected"),
                thrown.getMessage());
    }

    @Test
    void genericApplication() {
        TypeDef def = declOf("translations => map<text, text>").typeDef();
        TypeExprDef ref = assertInstanceOf(TypeExprDef.class, def);
        assertEquals(new ApplicationRef("map", List.of(
                new NameRef("text"), new NameRef("text"))), ref.ref());
    }

    // ── Field marks (§5.2) ────────────────────────────────────────────────

    /** One slot per question: the name's {@code ?}, the type's {@code ?}, and the modifier, each read alone. */
    @Test
    void eachFieldSlotIsReadOnItsOwn() {
        RecordDef record = (RecordDef) ((StructuralTypeDef) declOf("""
                config => {
                  host:     text
                  port?:    integer ~ 8080
                  version:  text = "2.0"
                  label?:   text?
                  nullable: text?
                  hidden?:  void?
                }""").typeDef()).body();

        FieldDef host = (FieldDef) record.entries().get(0);
        assertFalse(host.omittable());
        assertFalse(host.type().orElseThrow().voidable());
        assertTrue(host.modifier().isEmpty());

        FieldDef port = (FieldDef) record.entries().get(1);
        assertTrue(port.omittable());
        assertEquals(FieldDef.Modifier.Kind.DEFAULT, port.modifier().orElseThrow().kind());
        assertEquals("8080", ((FieldDef.Modifier.Value.Literal) port.modifier().get().value()).token().text());

        FieldDef version = (FieldDef) record.entries().get(2);
        assertFalse(version.omittable());
        assertEquals(FieldDef.Modifier.Kind.FIXED, version.modifier().orElseThrow().kind());

        FieldDef label = (FieldDef) record.entries().get(3);
        assertTrue(label.omittable());
        assertTrue(label.type().orElseThrow().voidable());
        assertTrue(label.modifier().isEmpty());

        FieldDef nullable = (FieldDef) record.entries().get(4);
        assertFalse(nullable.omittable());
        assertTrue(nullable.type().orElseThrow().voidable());

        FieldDef hidden = (FieldDef) record.entries().get(5);
        assertTrue(hidden.omittable());
        assertTrue(hidden.type().orElseThrow().voidable());
    }

    /** The name's {@code ?} is adjacent to the name, as every {@code ?} is to what it marks (§12.3). */
    @Test
    void aNameMarkSeparatedFromItsNameIsAParseError() {
        assertThrows(ParseException.class, () -> declOf("config => { port ?: integer }"));
    }

    /** A group member's type takes {@code ?}, admitting {@code _}, as any field's does (§5.11). */
    @Test
    void aGroupMemberTakesATypeMark() {
        GroupDef group = groupOf("range => { ( min: integer? | exclusive_min: integer ) }");
        assertTrue(group.members().get(0).voidable());
        assertFalse(group.members().get(1).voidable());
    }

    /**
     * {@code |} separates options and the members of one option are separated as record entries are; a
     * member's name {@code ?} makes it optional within its option ([TSON-SCHEMA] §5.11).
     */
    @Test
    void aGroupOptionHoldsSeveralMembers() {
        GroupDef group = groupOf("fragment => { ( include: text | name?: text  type?: text ) }");
        assertEquals(GroupDef.Quantifier.EXACTLY_ONE, group.quantifier());
        assertEquals(List.of(1, 2), group.options().stream().map(List::size).toList());
        assertEquals(List.of(false, true, true), group.members().stream().map(GroupDef.Member::omittable).toList());

        GroupDef commas = groupOf("endpoint => { ( host: text, port: integer | socket: text )? }");
        assertEquals(GroupDef.Quantifier.AT_MOST_ONE, commas.quantifier());
        assertEquals(List.of(2, 1), commas.options().stream().map(List::size).toList());
    }

    /** {@code +} is at least one of its members, and lowers to the one REQUIRED option they are all optional in. */
    @Test
    void aPlusGroupIsAtLeastOneOfItsMembers() {
        GroupDef group = groupOf("contact => { ( email: text | phone: text )+ }");
        assertEquals(GroupDef.Quantifier.AT_LEAST_ONE, group.quantifier());
        assertEquals(new FieldGroup(List.of(List.of("email", "phone")), List.of("email", "phone"),
                false), group.fieldGroup());
    }

    /** A group with one option and an unmarked member, under {@code ?}, is the one-option shape a schema writes. */
    @Test
    void anOptionalGroupOfOneOptionWithAnUnmarkedMemberParses() {
        GroupDef group = groupOf("pair => { ( b: text  a?: text )? }");
        assertEquals(new FieldGroup(List.of(List.of("b", "a")), List.of("a"), true),
                group.fieldGroup());
    }

    /** Every group that restates plain fields or another group is refused, naming the spelling it restates. */
    @Test
    void aGroupThatRestatesAnotherSpellingIsAParseError() {
        assertGroupRefused("( a?: text | b: text )", "changes nothing");
        assertGroupRefused("( a: text  b: text | c: text )+", "single fields");
        assertGroupRefused("( a: text )+", "at least two members");
        assertGroupRefused("( a: text )", "states plain fields");
        assertGroupRefused("( a: text  b?: text )", "states plain fields");
        assertGroupRefused("( a?: text  b?: text )", "(a | b)+");
        assertGroupRefused("( a: text )?", "as optional fields");
        assertGroupRefused("( a?: text  b?: text )?", "as optional fields");
    }

    /** {@code +}, like {@code ?}, binds to the token before it (§12.3). */
    @Test
    void aPlusSeparatedFromItsGroupIsAParseError() {
        assertGroupRefused("( a: text | b: text ) +", "immediately adjacent");
    }

    /** A group has one state, so it takes one mark, and the refusal says so rather than asking for a separator. */
    @Test
    void aGroupWithTwoMarksIsAParseError() {
        assertGroupRefused("( a: text | b: text )+?", "takes one mark");
        assertGroupRefused("( a: text | b: text )?+", "takes one mark");
    }

    private GroupDef groupOf(String source) {
        RecordDef record = (RecordDef) ((StructuralTypeDef) declOf(source).typeDef()).body();
        return (GroupDef) record.entries().get(0);
    }

    private void assertGroupRefused(String group, String fragment) {
        ParseException thrown = assertThrows(ParseException.class, () -> declOf("r => { " + group + " }"));
        assertTrue(thrown.getMessage().contains(fragment), group + ": " + thrown.getMessage());
    }

    @Test
    void anElementQuestionMarkIsLegalAtAFieldPosition() {
        ArrayExpr array = (ArrayExpr) fieldTypeOf("a => { x: [text?] }", "x");
        assertTrue(array.elementType().voidable());
    }

    /** The one place the two {@code ?} positions meet: the inner is the element's, the outer the field's. */
    @Test
    void anElementQuestionMarkAndAFieldQuestionMarkDoNotCollide() {
        FieldDef field = fieldOf("a => { x: [text?]? }", "x");
        assertTrue(field.type().orElseThrow().voidable(), "the field's own '?'");
        assertTrue(((ArrayExpr) field.type().orElseThrow().typeRef()).elementType().voidable(), "the element's");
    }

    /** Nesting is the recursion in {@code element-type}, so a sized form nests at a field like anywhere else. */
    @Test
    void aNestedSizedFormIsLegalAtAFieldPosition() {
        ArrayExpr outer = (ArrayExpr) fieldTypeOf("a => { x: [[text; 2]; 3] }", "x");
        assertEquals(new SizeSpec.Exact("3"), outer.size().orElseThrow());
        assertEquals(new SizeSpec.Exact("2"),
                ((ArrayExpr) outer.elementType().typeRef()).size().orElseThrow());
    }

    /**
     * §2.4's rule "applies throughout the series", and §12.1 imports it -- so a tuple's elements and a type
     * argument list take a trailing comma on the same terms a record's fields do. The alternative is a comma
     * meaning something different by position, which is what makes the one rule worth having.
     */
    @Test
    void aTrailingCommaInATupleIsOrdinaryAndAStrayOneIsNot() {
        assertNotNull(parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { a => [text, integer,] }"""));

        assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { a => [text, , integer] }"""));
    }

    // ── Parametric instances (§12.1) ────────────────────────────────────────
    //    `[type-params] "!" type-name ws core-value` -- the same production as a closed instance, with a
    //    parameter list in front. There is no narrower payload grammar, because a parametric record's body is held
    //    rather than read against the constructor's vocabulary until materialisation substitutes.

    @Test
    void aParametricInstanceCarriesItsParametersAndItsPayloadWhole() {
        Instance instance = assertInstanceOf(Instance.class,
                declOf("vector => <T, N> !array { element_type: T  min_items: N  max_items: N }").typeDef());

        assertEquals(List.of("T", "N"), instance.typeParams());
        assertEquals("array", instance.target());
        RecordValue payload = assertInstanceOf(RecordValue.class, instance.value().coreValue());
        assertEquals(List.of("element_type", "min_items", "max_items"),
                payload.fields().stream().map(RecordValue.Field::name).toList());
    }

    /** No parameter list means a closed {@link Instance}: the list is the only thing that distinguishes them. */
    @Test
    void theParameterListIsWhatDistinguishesAParametricRecordFromAnInstance() {
        assertEquals(List.of(), assertInstanceOf(Instance.class,
                declOf("x => !array { element_type: text }").typeDef()).typeParams());
        assertEquals(List.of("T"), assertInstanceOf(Instance.class,
                declOf("x => <T> !array { element_type: T }").typeDef()).typeParams());
    }

    /**
     * A collection payload parses, which is the whole point of the production being {@code core-value}: a
     * parameter inside {@code variants} or {@code elements} is a token in an array, and the phase that would
     * have had to classify it does not run until the parameters are gone (§5.10).
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "t => <T> !choice { variants: [T error] }",
            "t => <T> !tuple { elements: [{ element_type: T } { element_type: text }] }",
            "t => <T> !array { element_type: T  min_items: 2 }"})
    void aCollectionPayloadIsOrdinaryInAParametricRecord(String declaration) {
        assertInstanceOf(Instance.class, declOf(declaration).typeDef());
    }

    /** An empty payload is a legal instance and stays one behind a parameter list -- the same production. */
    @Test
    void anEmptyPayloadIsTheConstructorsOwnDefaults() {
        assertInstanceOf(Instance.class, declOf("t => <T> !array { }").typeDef());
    }

    /**
     * {@code atom-refinement = "!" type-name ws "^" ws record-def} (§12.1) -- a braced record of constraint
     * bindings and nothing else. The grammar does not backtrack, so {@code !integer ^} has already committed
     * to this production and anything but a brace is a parse error here; {@code instance} cannot rescue it
     * either, {@code ^} being no {@code core-value}. Revision 32 spelled the payload {@code data-value},
     * which is how a bare token, a second type-ref and a leading annotation all used to parse.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "t => !integer ^ 5",                      // a bare token where a record-def is required
            "t => !integer ^ \"5\"",                   // ... quoted, in case form were mistaken for shape
            "t => !integer ^ _",                      // ... the void sentinel
            "t => !integer ^ [1 2]",                  // ... an array: a core-value, still not a record-def
            "t => !integer ^ !integer_type { min: 1 }",   // a second, competing type-ref on the payload
            "t => !integer ^ @doc:\"d\" { min: 1 }"})     // an annotation layer on the payload
    void anAtomRefinementBodyMustBeABracedRecord(String declaration) {
        ParseException thrown = assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { %s }""".formatted(declaration)));
        assertTrue(thrown.getMessage().contains("'{'"), thrown.getMessage());
    }

    /** The two spellings that are record-defs: bindings, and the empty body a fresh instance takes. */
    @ParameterizedTest
    @ValueSource(strings = {"age => !integer ^ { min: 0 }", "age => !integer ^ {}"})
    void anAtomRefinementBodyMayBeEmptyOrBound(String declaration) {
        assertInstanceOf(AtomRefinement.class, declOf(declaration).typeDef());
    }

    /**
     * And it resyncs like any other declaration-level syntax error, rather than taking the whole document
     * with it -- the recovering parse is what {@code Tson.validateSchema} runs.
     */
    @Test
    void aRefinementBodyErrorIsReportedPerDeclarationAndTheParseContinues() {
        List<Diagnostic> problems = new ArrayList<>();
        new TsonSchemaParser("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema {
                  bad  => !integer ^ 5
                  good => { n: int32 }
                }""").parseSchemaDocument(problems::add);

        assertEquals(1, problems.size(), problems::toString);
        assertEquals(Diagnostic.Code.VALIDATION_ERROR, problems.getFirst().code(), problems::toString);
        assertTrue(problems.getFirst().schemaPointer().orElseThrow().contains("bad"), problems::toString);
    }

    /** {@code atom-refinement} keeps its unparameterised form -- refining an atom instance binds nothing. */
    @Test
    void aParameterizedAtomRefinementIsAParseError() {
        ParseException thrown = assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { t => <N> !integer ^ { min: N } }"""));
        assertTrue(thrown.getMessage().contains("'^' takes no type parameters"), thrown.getMessage());
    }

    // ── Declaration names ────────────────────────────────────────────────

    @Test
    void numericDeclarationNameIsAParseError() {
        assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { 42 => text }"""));
    }

    /**
     * {@code type-name = identifier} (§12.1 under the kernel's {@code meta.type_name} role): every name the schema
     * grammar reads is matched against the profile in full, not merely required to be an unquoted token.
     * §12.1's own "numbers are not declarable names" is one consequence of identifier-Start dropping {@code Nd},
     * {@code -}, {@code +} and {@code .}, and no longer a separate rule -- so a name that begins with a digit but
     * is not itself a number is refused by the same clause that refuses {@code 42}.
     */
    @ValueSource(strings = {"42x", "-foo", ".foo", "+foo"})
    @ParameterizedTest
    void aDeclarationNameOutsideTheIdentifierProfileIsAParseError(String name) {
        ParseException thrown = assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { %s => text }""".formatted(name)));
        assertTrue(thrown.getMessage().contains("cannot start an identifier"), thrown.getMessage());
    }

    /**
     * The dot is <em>reserved</em> rather than spent (see {@code IdentifierProfile}): it is the near-universal
     * identifier separator, so admitting it into a name now would foreclose using it as one later. It fails as a
     * continue character, where the cases above fail at Start.
     */
    @Test
    void aDeclarationNameContainingADotIsAParseError() {
        ParseException thrown = assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { x.y => text }"""));
        assertTrue(thrown.getMessage().contains("cannot appear in an identifier"), thrown.getMessage());
    }

    /**
     * Identifier-Start is {@code XID_Start} and deliberately does not add {@code _}: the bare token {@code _} is
     * §2.9's void sentinel, and admitting the character would buy only {@code !_id} and {@code @_note} while
     * costing the invariant that every identifier is a well-formed unquoted token. A leading underscore is a
     * <em>field</em> name, spelled quoted, and never a declared type name.
     */
    @Test
    void aLeadingUnderscoreDeclarationNameIsAParseError() {
        assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { _id => text }"""));
        ParseException field = assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { r => { _id: text } }"""));
        assertTrue(field.getMessage().contains("quote it, \"_id\""), field.getMessage());
    }

    /** A type parameter is a name through the same {@code meta.param_name} role, and reaches the same check. */
    @Test
    void aTypeParameterOutsideTheIdentifierProfileIsAParseError() {
        assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { box => <9t> { v: 9t } }"""));
    }

    /**
     * {@code type-param = param-name [ws ":" ws type-ref]} (§12.1): the names stay the type-def's list, and a
     * written type is the declaration's, keyed by the parameter it follows.
     */
    @Test
    void aTypeParameterMayWriteATypeAfterItsName() {
        SchemaMap.Declaration declaration = declOf("vec => <T: text, N> !array { element_type: T  min_items: N }");

        assertEquals(List.of("T", "N"), ((Instance) declaration.typeDef()).typeParams());
        assertEquals(Map.of("T", new NameRef("text")), declaration.parameterTypes());
    }

    /** A colon promises a type, so a list that stops after one is a parse error rather than an unbounded name. */
    @Test
    void aColonWithNoTypeAfterItIsAParseError() {
        assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { box => <T:> { v: T } }"""));
    }

    /** And so is the constructor head of an atom refinement or instance, which names a type. */
    @Test
    void aConstructorHeadOutsideTheIdentifierProfileIsAParseError() {
        assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { t => !9integer { min: 1 } }"""));
    }

    /**
     * The profile is the name's, not the spelling's, so an ordinary name is untouched -- including the {@code -}
     * identifier-Continue keeps and the non-Latin names {@code XID_Start} admits.
     */
    @ValueSource(strings = {"my-field", "\u00e9quipe", "\u0438\u043c\u044f"})
    @ParameterizedTest
    void anIdentifierDeclarationNameParses(String name) {
        assertTrue(parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { %s => text }""".formatted(name)).body().declarations().containsKey(name));
    }

    // ── §1.6's full worked example ────────────────────────────────────────

    @Test
    void section1Point6WorkedExample() {
        SchemaDocument doc = parse("""
                !!id:"https://example.com/task.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/m/core.tn"
                @doc:"Task-tracking example schema."
                !schema {
                  priority => !integer ^ { min: 1  max: 5 }
                  status   => !enum [OPEN ACTIVE DONE]
                  flagged  => <T> { entry: T  priority?: priority }
                  task => {
                    id:       uuid
                    title:    non_empty_text
                    priority?: priority ~ 3
                    status?:  status ~ OPEN
                    due?:     date?
                    tags?:    [text]?
                    history?: [flagged<status>]?
                  }
                }""");
        Map<String, SchemaMap.Declaration> decls = doc.body().declarations();
        assertEquals(4, decls.size());
        assertInstanceOf(AtomRefinement.class, decls.get("priority").typeDef());
        assertInstanceOf(Instance.class, decls.get("status").typeDef());

        StructuralTypeDef flagged = assertInstanceOf(StructuralTypeDef.class, decls.get("flagged").typeDef());
        assertEquals(List.of("T"), flagged.typeParams());

        StructuralTypeDef task = assertInstanceOf(StructuralTypeDef.class, decls.get("task").typeDef());
        RecordDef taskBody = assertInstanceOf(RecordDef.class, task.body());
        assertEquals(7, taskBody.entries().size());

        FieldDef history = (FieldDef) taskBody.entries().get(6);
        assertTrue(history.type().orElseThrow().voidable());
        ArrayExpr historyArray = assertInstanceOf(ArrayExpr.class, history.type().get().typeRef());
        ApplicationRef flaggedApplication = assertInstanceOf(ApplicationRef.class, historyArray.elementType().typeRef());
        assertEquals("flagged", flaggedApplication.name());
        assertEquals(1, flaggedApplication.args().size());
    }

    /** An argument is a type, written as a reference: a quoted or numeric token is no argument (§5.10, §12.1). */
    @Test
    void aLiteralTokenIsNoTypeArgument() {
        for (String argument : List.of("2", "0xFF", "\"dog\"")) {
            ParseException refused = assertThrows(ParseException.class, () -> parse("""
                    !!import:"https://tson.io/2027/41/m/meta.tn"
                    !schema { x => box<%s> }""".formatted(argument)));
            assertTrue(refused.getMessage().contains("is no type argument"), refused.getMessage());
        }
    }

    // ── Real spec fixtures parse end-to-end (grammar layer only) ─────────

    /** The kernel's root declares its three maps, whose members the parser keys by their paths, and its own. */
    @Test
    void theKernelParses() throws IOException {
        SchemaDocument doc = parse(readFixture("meta.tn"));
        // The three maps, their 59 members, and the 8 entries at the root.
        assertEquals(70, doc.body().declarations().size());
        assertTrue(doc.body().declarations().containsKey("meta.record"));
        assertTrue(doc.body().declarations().containsKey("text"));
    }

    @Test
    void theLibrariesParse() throws IOException {
        SchemaDocument numeric = parse(readFixture("numeric.tn"));
        // The map `numeric` and its 10 members, and the 18 instances at the root.
        assertEquals(29, numeric.body().declarations().size());
        assertTrue(numeric.body().declarations().containsKey("numeric.decimal_type"));
        assertTrue(numeric.body().declarations().containsKey("int32"));
        assertTrue(numeric.body().declarations().containsKey("numeric.integer_type"));
        assertTrue(numeric.body().declarations().containsKey("integer"));
        SchemaDocument temporal = parse(readFixture("temporal.tn"));
        // The map `temporal` and its 5 members, and the 5 instances at the root.
        assertEquals(11, temporal.body().declarations().size());
        assertTrue(temporal.body().declarations().containsKey("temporal.date_type"));
        SchemaDocument net = parse(readFixture("net.tn"));
        // The map `net` and its 12 members, and the 12 instances at the root.
        assertEquals(25, net.body().declarations().size());
        assertTrue(net.body().declarations().containsKey("net.uri_type"));
        SchemaDocument uuid = parse(readFixture("uuid.tn"));
        // The constructor and its instance, both at the root.
        assertEquals(2, uuid.body().declarations().size());
        SchemaDocument http = parse(readFixture("http.tn"));
        // The map `http` and its one member, and the instance at the root.
        assertEquals(3, http.body().declarations().size());
        assertTrue(http.body().declarations().containsKey("http.media_type_type"));
    }

    @Test
    void coreTypeLibraryParses() throws IOException {
        SchemaDocument doc = parse(readFixture("core.tn"));
        assertFalse(doc.body().declarations().isEmpty());
    }

    private static String readFixture(String name) throws IOException {
        return Files.readString(Path.of("").toAbsolutePath().resolve("../spec/m/" + name).normalize());
    }

    private static SchemaMap.Declaration declOf(String declaration) {
        SchemaDocument doc = parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { %s }""".formatted(declaration));
        return doc.body().declarations().values().iterator().next();
    }

    // ── Message level: the construct, not the token class (#29) ──────────

    @Test
    void aMismatchNamesTheConstructThePositionAdmitsAndNotTheTokenClass() {
        ParseException e = assertThrows(ParseException.class, () -> declOf("a => { x: }"));
        assertEquals("expected a type reference, found '}'", e.getMessage());
        assertEquals("a type reference", e.expected());
        assertEquals("'}'", e.actual());
    }

    @Test
    void aQuotedTokenIsDescribedAsOneSinceItsTextAloneDoesNotSaySo() {
        ParseException e = assertThrows(ParseException.class, () -> declOf("a => \"text\""));
        assertEquals("expected a type reference, found the quoted token 'text'", e.getMessage());
    }

    @Test
    void anInlineAtomRefinementNamesTheFixRatherThanTheTokenItTrippedOn() {
        ParseException e = assertThrows(ParseException.class,
                () -> declOf("order => { quantity: !integer ^ { min: 1 } }"));
        assertTrue(e.getMessage().startsWith("an atom refinement or constructor application is not permitted "
                + "at a type-ref position (§5.3)"), e::getMessage);
        assertTrue(e.getMessage().contains("declare a named type instead"), e::getMessage);
    }

    @Test
    void aRuleViolationCarriesNoExpectedActualPairToInvent() {
        ParseException e = assertThrows(ParseException.class, () -> declOf("a => { x: text ? }"));
        assertEquals("", e.expected());
        assertEquals("", e.actual());
    }

    // ── Declaration-level recovery (#29) ─────────────────────────────────

    private static List<Diagnostic> parseCollecting(String source) {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        new TsonSchemaParser(source).parseSchemaDocument(problems);
        return problems.diagnostics();
    }

    @Test
    void everyBrokenDeclarationIsReportedInOnePass() {
        List<Diagnostic> problems = parseCollecting("""
                !!id:"https://example.com/x.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema {
                  first => { x: }
                  second => { y: text }
                  third => { z: !integer ^ { min: 1 } }
                }
                """);
        assertEquals(2, problems.size(), problems::toString);
        assertEquals(List.of("/first", "/third"),
                problems.stream().map(d -> d.schemaPointer().orElseThrow()).toList());
    }

    @Test
    void aParseThatReportedAnythingHandsBackNoDocumentEvenThoughSomeDeclarationsParsed() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        TsonSchemaParser parser = new TsonSchemaParser("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema {
                  broken => { x: }
                  sound => { y: text }
                }
                """);
        assertTrue(parser.parseSchemaDocument(problems).isEmpty());
        assertEquals(1, parser.reported());
    }

    @Test
    void aCleanParseThroughTheRecoveringEntryPointHandsBackTheDocument() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        TsonSchemaParser parser = new TsonSchemaParser("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { sound => { y: text } }
                """);
        SchemaDocument doc = parser.parseSchemaDocument(problems).orElseThrow();
        assertEquals(0, parser.reported());
        assertEquals(List.of("sound"), List.copyOf(doc.body().declarations().keySet()));
    }

    @Test
    void everyDeclarationFailingLeavesNoSchemaMapToBuildRatherThanAnEmptyOne() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        TsonSchemaParser parser = new TsonSchemaParser("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema {
                  first => { x: }
                  second => { y: }
                }
                """);
        assertTrue(parser.parseSchemaDocument(problems).isEmpty());
        assertEquals(2, parser.reported());
    }

    @Test
    void recoveryResynchronisesPastNestedBracketsRatherThanStoppingAtTheirClosers() {
        List<Diagnostic> problems = parseCollecting("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema {
                  broken => { a: [ text, (b | c) ] x: }
                  next => { y: }
                }
                """);
        assertEquals(List.of("/broken", "/next"),
                problems.stream().map(d -> d.schemaPointer().orElseThrow()).toList());
    }

    @Test
    void aDeclarationFailingBeforeItsOwnNameIsPointedAtTheDocumentRoot() {
        List<Diagnostic> problems = parseCollecting("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema {
                  "quoted" => text
                  next => text
                }
                """);
        assertEquals("", problems.get(0).schemaPointer().orElseThrow());
    }

    @Test
    void aSchemaSyntaxDiagnosticLocatesItselfAtTheSchemaEndAndNotTheDataEnd() {
        Diagnostic d = parseCollecting("""
                !!id:"https://example.com/x.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema {
                  broken => { x: }
                  next => text
                }
                """).get(0);
        // Canonicalized (§2.2.1, scheme stripped), so it matches the id every later phase reports under.
        assertEquals("example.com/x.tn", d.schemaId());
        assertEquals(Diagnostic.Code.VALIDATION_ERROR, d.code());
        assertTrue(d.path().isEmpty());
        assertTrue(d.dataPosition().isEmpty());
        assertEquals(4, d.schemaPosition().orElseThrow().line());
        assertEquals("a type reference", d.expected());
    }

    @Test
    void aMissingReceiverIsStillFailFast() {
        assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema {
                  broken => { x: }
                  next => text
                }
                """));
    }

    @Test
    void aMalformedHeaderStillThrowsBecauseThereIsNothingToResynchroniseOn() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        assertThrows(ParseException.class,
                () -> new TsonSchemaParser("{ a => text }").parseSchemaDocument(problems));
    }

    // ── Declaration position side-table ──────────────────────────────────

    @Test
    void declarationPositionsRecordsEachDeclarationsOwnNameTokenPosition() {
        String source = """
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema {
                  first => {}

                  second => {}
                }
                """;
        TsonSchemaParser parser = new TsonSchemaParser(source);
        SchemaDocument doc = parser.parseSchemaDocument();

        SchemaMap.Declaration first = doc.body().declarations().get("first");
        SchemaMap.Declaration second = doc.body().declarations().get("second");

        Map<SchemaMap.Declaration, Position> declarationPositions = parser.declarationPositions();
        assertEquals(new Position(3, 3, source.indexOf("first")), declarationPositions.get(first));
        assertEquals(5, declarationPositions.get(second).line());
        assertTrue(declarationPositions.get(second).line() > declarationPositions.get(first).line());
    }

    /**
     * <b>The header comes off {@code DocumentStart}, and the verdict on the root is this parser's.</b> §2.2's
     * grammar has one implementation -- the stream's; what stays here is that a schema document's root is tagged
     * {@code !schema}. These pin the messages, because the risk of reading the header off a shared event was always
     * that a schema document would be told about a data document's rules.
     */
    @Test
    void aSchemaDocumentMissingItsRootTagSaysSo() {
        for (String source : new String[]{
                "!!import:\"https://example.com/core.tn\"\n{ a => text }",
                "{ a => text }"}) {
            ParseException e = assertThrows(ParseException.class, () -> parse(source));
            assertTrue(e.getMessage().startsWith("a schema document's root is tagged '!schema'"), e.getMessage());
        }
    }

    /** A directive the header grammar does not know is refused there, naming what a header holds. */
    @Test
    void anUnknownDirectiveIsRefusedByTheHeader() {
        ParseException e = assertThrows(ParseException.class, () -> parse("""
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!bogus:"https://example.com/x"
                !schema { a => text }"""));

        assertTrue(e.getMessage().contains("unknown directive '!!bogus'"), e.getMessage());
    }

    /** The whole header, read through the shared event: id, meta and the imports that follow it. */
    @Test
    void theWholeHeaderSurvivesTheSharedRead() {
        SchemaDocument doc = parse("""
                !!id:"https://example.com/s.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/m/core.tn"
                !schema { a => text }""");

        assertEquals(Optional.of("https://example.com/s.tn"), doc.id());
        assertEquals(List.of("https://tson.io/2027/41/m/meta.tn", "https://tson.io/2027/41/m/core.tn"), doc.imports());
    }

    // ── A dependent field's type (§5.2, §12.1, §12.3) ─────────────────────

    /** {@code kind!} parses as a record field's type, and as a field group member's, a member being a field. */
    @Test
    void aDependentTypeParsesAtAFieldsTypeAndAGroupMembersType() {
        assertEquals(new DependentType("kind"), fieldTypeOf("cell => { kind: meta.type_ref  v?: kind!  w: text }", "v"));
        GroupDef group = groupOf("cell => { ( v: kind! | w: text )? }");
        assertEquals(new DependentType("kind"), group.members().getFirst().typeRef());
    }

    /**
     * Anywhere else a reference stands, {@code kind!} is a parse error saying where the mark may stand: inside a field's
     * type, as a declaration's body, a composition operand, a map's key, a parameter's type, and
     * as a field's value.
     */
    @Test
    void aDependentTypeOffAFieldsTypeDoesNotParse() {
        for (String declaration : List.of("cell => { v: [ kind! ] }", "cell => { v: [ kind!, text ] }",
                "cell => { v: { text => kind! } }", "cell => { v: ( kind! | text ) }", "cell => { v: box< kind! > }",
                "cell => { ( v: [ kind! ] | w: text )? }", "x => kind!",
                "x => base & kind! & { a: text }", "x => kind! & { a: text }", "x => { kind! => text }",
                "x => <T: kind! > { a: T }", "cell => { kind: meta.type_ref ~ kind!  v: text }")) {
            ParseException e = assertThrows(ParseException.class, () -> declOf(declaration), declaration);
            assertEquals("'kind!' is a dependent field's type, and stands only as a record field's type, a field "
                    + "group member's included -- never inside a type, nor at any other position (§5.2, §12.1)",
                    e.getMessage(), declaration);
        }
    }

    /**
     * The {@code !} is followed by whitespace, the token before it is one unquoted identifier, and a tag names a
     * type: <code>kind!}</code>, {@code a!b}, {@code kind!?}, {@code a.b!}, {@code "kind"!} and {@code !int32!} do not
     * parse.
     */
    @Test
    void aMalformedDependentTypeDoesNotParse() {
        for (String declaration : List.of("cell => { k: meta.type_ref  v?: k!}",
                "cell => { a: meta.type_ref  v?: a!b }", "cell => { k: meta.type_ref  v?: k!? }",
                "cell => { a: meta.type_ref  v?: a.b! }", "cell => { k: meta.type_ref  v?: \"k\"! }",
                "small => !int32! ^ { max: 10 }")) {
            assertThrows(ParseException.class, () -> declOf(declaration), declaration);
        }
    }
}
