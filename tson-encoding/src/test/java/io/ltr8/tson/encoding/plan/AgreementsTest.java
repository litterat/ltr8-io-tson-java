package io.ltr8.tson.encoding.plan;

import io.ltr8.annotation.Annotated;
import io.ltr8.annotation.Tuple;
import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.Tson;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.bind.AtomContext;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.Token;
import io.ltr8.tson.schema.meta.TypeExpr;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.schema.meta.ValueRef;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Agreement is judged over a linked schema's types and a bind context's descriptors, with no reader of either encoding
 * built: the verdict is the schema type's, followed past its alias hops, and the class's.
 */
class AgreementsTest {

    private static final String HOST = "https://example.test/agree.tn";

    private static final String LIB = "https://example.test/agree-lib.tn";

    private static final Map<String, String> SOURCES = Map.of(HOST, """
            !!id:"https://example.test/agree.tn"
            !!import:"https://tson.io/2026/40/m/meta.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema {
              point    => { x: int32  y: int32 }
              pt       => point
              order    => { id: text }
              ranked   => !meta.map { key_type: text  value_type: int32  ordered: true }
              api      => !meta.namespace { key_type: meta.identifier  value_type: text }
              duo      => [text, int32]
              node     => { v: int32  next?: node }
              shape    => ( point | order )
              animal   => { name: text }
              dog      => animal & { breed: text }
              far      => !meta.extern { schema: "https://example.test/agree-lib.tn"  type: x }
              holder   => { n: int32  ints: [int32?]  m: { text => int32 }  p: pt }
              loose    => { n?: int32  v: int32? }
              typed    => { kind: meta.type_ref  v?: kind!  r: meta.ref<order> }
            }
            """, LIB, """
            !!id:"https://example.test/agree-lib.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema {
              x => { n: int32 }
            }
            """);

    private static final TsonSchema SCHEMA = Tson.of(ProcessorConfig.defaults()
            .withSchemaAccess(SchemaAccess.of(SchemaSource.ofMap(SOURCES)))).resolve(SOURCES.get(HOST));

    public record Point(int x, int y) {
    }

    public record Order(String id) {
    }

    public record Holder(int n, List<Integer> ints, Map<String, Integer> m, Point p) {
    }

    public record Loose(int n, int v) {
    }

    public record Node(int v, Point next) {
    }

    public record Typed(TypeRef kind, String v, TypeRef r) {
    }

    @Tuple
    public record Trio(String a, int b, int c) {
    }

    @Tuple
    public record Duo(String a, Integer b) {
    }

    @Tuple
    public record UuidDuo(String a, UUID b) {
    }

    public record Holders(Integer n, Annotated<Integer> boxed, int[] primitives, Long wide, String text,
                          List<Integer> list, Map<String, Integer> map, Map<UUID, Integer> byUuid,
                          SequencedMap<String, Integer> sequenced,
                          Namespace<String> namespace,
                          TypeRef typeRef, ValueRef<?> valueRef, TypeExpr typeExpr, Token token, UUID uuid) {
    }

    /** The context a bind registry binds under: the consumer's, with the schema model's names and atoms composed. */
    private static DataBindContext context(Map<String, Class<?>> bound) {
        return SchemaModelNameBinder.over(DataBindContext.builder().nameBinder(DataNameBinder.ofMap(bound))
                .registerAtoms(AtomContext.hostTypes()).build());
    }

    private static final DataBindContext CONTEXT = context(Map.of("point", Point.class, "order", Order.class));

    private static final BindingTable TABLE = BindingTable.strict(SCHEMA, CONTEXT);

    private static DataClass descriptor(Class<?> type) {
        try {
            return CONTEXT.getDescriptor(type);
        } catch (DataBindException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The descriptor of {@link Holders}' component {@code name}: a class as a record component declares it. */
    private static DataClass held(String name) {
        DataClassRecord holders = (DataClassRecord) descriptor(Holders.class);
        return holders.fields()[holders.fieldIndex().get(name)].dataClass();
    }

    /** The type the field {@code field} of the record {@code entry} is written with. */
    private static TypeExpr fieldType(String entry, String field) {
        return ((RecordBody) SCHEMA.entries().get(entry)).fields().get(field).type();
    }

    private static Agreement at(String type, String holder) {
        return TABLE.agreements().at(TypeRef.of(type), held(holder), "field 'f'", "component 'f'");
    }

    private static List<String> reasons(Agreement agreement) {
        return assertInstanceOf(Agreement.Disagrees.class, agreement).reasons();
    }

    @Test
    void anAtomAgreesWithAClassItsFamilyProducesAndNoOther() {
        assertSame(Agreement.AGREES, at("int32", "n"));
        assertSame(Agreement.AGREES, at("int32", "wide"));
        assertEquals(List.of("field 'f' cannot produce java.util.UUID, which is what component 'f' binds"),
                reasons(at("int32", "uuid")));
        assertEquals(List.of("field 'f' is an atom, and component 'f' binds java.util.List structurally -- register "
                + "it as an atom (DataBindContext.Builder.registerAtom, or @Transparent on a single-component record) "
                + "so that the value it produces has a way to reach it"), reasons(at("int32", "list")));
    }

    /** A box is judged by what it holds: an encoding with no annotation channel fills it empty. */
    @Test
    void anAnnotatedBoxIsJudgedByWhatItHolds() {
        assertSame(Agreement.AGREES, at("int32", "boxed"));
    }

    @Test
    void aContainerIsJudgedByItsShapeAndEachPositionBelowIt() {
        Agreement holder = TABLE.agreement("holder", descriptor(Holder.class));
        assertSame(Agreement.AGREES, holder);
        assertEquals(List.of("'[int32?]' admits void elements, and int[] binds int[], which has no null to hold one"),
                reasons(TABLE.agreement(fieldType("holder", "ints"), held("primitives"))));
        assertEquals(List.of("'{text => int32}''s key cannot produce java.util.UUID, which is what Map's key binds"),
                reasons(TABLE.agreement(fieldType("holder", "m"), held("byUuid"))));
        assertEquals(List.of("field 'f' is an ordered map, and component 'f' binds java.util.Map, which does not keep "
                + "insertion order -- declare a SequencedMap"), reasons(at("ranked", "map")));
        assertSame(Agreement.AGREES, at("ranked", "sequenced"));
        assertSame(Agreement.AGREES, at("api", "namespace"));
        assertEquals(List.of("field 'f' is a map that is no namespace, and component 'f' binds "
                + "io.ltr8.tson.schema.meta.Namespace, a value of a namespace type -- declare a map"),
                reasons(at("ranked", "namespace")));
    }

    @Test
    void aTupleIsJudgedByItsArityAndItsVoidablePositions() {
        assertEquals(List.of("it has 2 positions, and Trio has 3"),
                reasons(TABLE.agreement("duo", descriptor(Trio.class))));
        // A named tuple's positions read as its own entry are where the two encodings differ, and no rule says which.
        assertInstanceOf(Agreement.NotJudged.class, TABLE.agreement("duo", descriptor(UuidDuo.class)));
        assertInstanceOf(Agreement.NotJudged.class, TABLE.agreement("duo", descriptor(Duo.class)));
    }

    @Test
    void aRecordsFieldsAreMatchedToItsComponents() {
        assertEquals(List.of("field 'n' may be left out with nothing injected, and component 'n' binds int, which "
                + "has no null to hold it", "field 'v' is voidable, and component 'v' binds int, which has no null to "
                + "hold it"), reasons(TABLE.agreement("loose", descriptor(Loose.class))));
        assertEquals(List.of("no component for field 'x'", "no component for field 'y'", "component 'id' is filled "
                + "by no field, so it reaches the constructor as null on every document -- annotate it @Unbound if "
                + "the class means to own it"), reasons(TABLE.agreement("point", descriptor(Order.class))));
    }

    /** {@code pt} is an alias of {@code point}: the position is the record it names, bound to {@code Point}. */
    @Test
    void aRecordPositionIsJudgedPastItsAliasByTheClassItsEntryBinds() {
        DataClass order = descriptor(Order.class);
        assertEquals(List.of("'pt' binds " + Point.class.getName() + ", which " + Order.class.getName() + " ("
                + Order.class.getName() + ") cannot hold"), reasons(TABLE.agreement(TypeRef.of("pt"), order)));
    }

    /** A recursive field is a record position like any other, whatever a reader holds for it while it is built. */
    @Test
    void aRecursivePositionIsJudged() {
        assertEquals(List.of("field 'next' binds " + Node.class.getName() + ", which component 'next' ("
                        + Point.class.getName() + ") cannot hold"),
                reasons(BindingTable.strict(SCHEMA, context(Map.of("node", Node.class, "point", Point.class)))
                        .agreement("node", descriptor(Node.class))));
    }

    @Test
    void aNameIsHeldByTheReferenceClassItsSlotDeclares() {
        assertSame(Agreement.AGREES, at("meta.type_ref", "typeRef"));
        assertEquals(List.of("field 'f' holds a type's name, and component 'f' binds a ValueRef -- declare it "
                + "TypeRef"), reasons(at("meta.type_ref", "valueRef")));
        assertInstanceOf(Agreement.NotJudged.class, at("meta.type_ref", "typeExpr"));
        assertEquals(List.of("field 'f' is not a reference, and component 'f' holds a TypeRef -- a value stands by "
                + "name only at a position typed meta.ref<T> (and a type's name at one typed by a kind); a position "
                + "typed by a record holds the record's value inline, so declare that record's class"),
                reasons(at("point", "typeRef")));
    }

    @Test
    void aDependentFieldIsHeldOnlyByObjectAndAValueByNameByNoTypeRef() {
        assertEquals(List.of("field 'v' is a dependent field, whose type its sibling's value names per instance, and "
                + "component 'v' holds a String -- declare it Object, which receives what the named type reads to",
                "field 'r' holds a value by name (meta.ref<order>), and component 'r' holds a TypeRef -- a value is no "
                        + "type, so declare it ValueRef, which receives the value its name reaches, or String, which "
                        + "receives the name"), reasons(TABLE.agreement("typed", descriptor(Typed.class))));
    }

    @Test
    void aPositionNotJudgedSaysWhyAndIsNeverAgreement() {
        assertTrue(assertInstanceOf(Agreement.NotJudged.class, at("far", "text")).reason().contains("extern"));
        assertTrue(assertInstanceOf(Agreement.NotJudged.class, at("animal", "text")).reason().contains("family"));
        assertInstanceOf(Agreement.NotJudged.class, at("shape", "text"));
        assertTrue(assertInstanceOf(Agreement.NotJudged.class, TABLE.agreements().atField(TypeRef.of("int32"),
                held("token"), "field 'f'", "component 'f'")).reason().contains("Token"));
        assertTrue(assertInstanceOf(Agreement.NotJudged.class, TABLE.agreement(TypeRef.of("node"),
                descriptor(Node.class))).reason().contains("bound to no class"));
    }
}
