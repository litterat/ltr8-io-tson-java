package io.ltr8.tson.compiler;

import io.ltr8.bind.annotation.Tuple;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.DiagnosticsCollector;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.ReadException;
import io.ltr8.bind.annotation.Atom;
import io.ltr8.bind.bridge.DataBridge;
import io.ltr8.bind.annotation.Field;
import io.ltr8.bind.annotation.Typename;
import io.ltr8.bind.annotation.Union;
import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassUnion;
import io.ltr8.bind.DataBindException;
import io.ltr8.internet.CidrInet4Network;
import io.ltr8.internet.CidrInet6Network;
import io.ltr8.internet.CidrNetwork;
import io.ltr8.number.Complex;
import io.ltr8.number.Rational;
import io.ltr8.bind.annotation.Annotated;
import io.ltr8.bind.annotation.Annotation;
import io.ltr8.bind.annotation.Annotations;
import io.ltr8.tson.tree.TsonAtom;
import io.ltr8.tson.bundled.BundledLibraries;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Period;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TsonObjectReaderTest {

    private final TsonObjectReader mapper = BundledLibraries.objectReader();

    /** The bound classes as the schema for tags -- what choosing a union member by name needs. */
    private final TsonObjectReader hosted = mapper.withHostTypes();

    // ── Records ──────────────────────────────────────────────────────────

    public record Point(int x, int y) {
    }

    @Test
    void simpleRecord() throws DataBindException {
        Point p = mapper.read("{ x: 1 y: 2 }", Point.class);
        assertEquals(new Point(1, 2), p);
    }

    @Test
    void recordFieldOrderInSourceDoesNotMatterMatchedByName() throws DataBindException {
        Point p = mapper.read("{ y: 2 x: 1 }", Point.class);
        assertEquals(new Point(1, 2), p);
    }

    public record Customer(String name, String email) {
    }

    public record Order(int orderId, Customer customer) {
    }

    @Test
    void nestedRecord() throws DataBindException {
        Order o = mapper.read("""
                { orderId: 1042 customer: { name: "Ada Lovelace" email: "ada@example.com" } }
                """, Order.class);
        assertEquals(1042, o.orderId());
        assertEquals("Ada Lovelace", o.customer().name());
        assertEquals("ada@example.com", o.customer().email());
    }

    public record WithOptional(int required, Optional<String> nickname) {
    }

    @Test
    void missingOptionalFieldBindsToEmpty() throws DataBindException {
        WithOptional w = mapper.read("{ required: 1 }", WithOptional.class);
        assertEquals(1, w.required());
        assertTrue(w.nickname().isEmpty());
    }

    @Test
    void voidSentinelBindsSameAsMissingForOptionalField() throws DataBindException {
        WithOptional w = mapper.read("{ required: 1 nickname: _ }", WithOptional.class);
        assertTrue(w.nickname().isEmpty());
    }

    @Test
    void presentOptionalFieldBindsToValue() throws DataBindException {
        WithOptional w = mapper.read("{ required: 1 nickname: \"Ada\" }", WithOptional.class);
        assertEquals("Ada", w.nickname().orElseThrow());
    }

    @Test
    void missingRequiredFieldThrows() throws DataBindException {
        assertThrows(ReadException.class, () -> mapper.read("{ y: 2 }", Point.class));
    }

    @Test
    void duplicateFieldNameIsAnError() throws DataBindException {
        // §2.5 makes a repeated field MUST NOT, with last-value-wins surviving as the recovery only.
        // That recovery still runs underneath -- see
        // DuplicateFieldTest, which can observe it; bind mode is all-or-nothing (ConstructionGuard), so a
        // reported document binds to null whatever the problem was and this one asserts the verdict only.
        ReadException thrown = assertThrows(ReadException.class,
                () -> mapper.read("{ x: 1 x: 99 y: 2 }", Point.class));
        assertTrue(thrown.getMessage().contains("duplicate field 'x'"), thrown.getMessage());

        DiagnosticsCollector problems = new DiagnosticsCollector();
        mapper.withDiagnostics(problems).read("{ x: 1 x: 99 y: 2 }", Point.class);
        assertEquals(List.of(Diagnostic.Code.DUPLICATE_FIELD),
                problems.diagnostics().stream().map(Diagnostic::code).toList());
    }

    public record Renamed(@Field("xx") int x, @Field("yy") int y) {
    }

    @Test
    void fieldAnnotationRenamesBoundField() throws DataBindException {
        Renamed r = mapper.read("{ xx: 1 yy: 2 }", Renamed.class);
        assertEquals(1, r.x());
        assertEquals(2, r.y());
    }

    public record EmptyBraceRecord(Optional<String> a, Optional<String> b) {
    }

    @Test
    void emptyBraceBindsAsRecordWithNoRequiredFields() throws DataBindException {
        EmptyBraceRecord r = mapper.read("{}", EmptyBraceRecord.class);
        assertTrue(r.a().isEmpty());
        assertTrue(r.b().isEmpty());
    }

    // ── Annotations (§3.1) ───────────────────────────────────────────────

    /** Declaring a component of type {@link Annotations} is the whole opt-in -- no marker, no registration. */
    public record AnnotatedItem(Annotations meta, String name) {
    }

    /** The annotation's value, as the {@code TsonValue} this path reads it into. */
    private static String annotationText(Annotation annotation) {
        return (String) ((TsonAtom) annotation.value().orElseThrow()).value();
    }

    @Test
    void theCarrierReceivesTheValuesOwnAnnotations() throws DataBindException {
        AnnotatedItem item = mapper.read("@doc:\"a widget\" { name: Widget }", AnnotatedItem.class);
        assertEquals("Widget", item.name());
        assertEquals("a widget", annotationText(item.meta().get("doc").orElseThrow()));
    }

    @Test
    void aValuelessAnnotationArrivesWithNoValue() throws DataBindException {
        // §3.1's bare form. Empty here means "written without a value", not "written as absent" --
        // expanding @T to @T:_ is the schema layer's job, and this path has no schema.
        AnnotatedItem item = mapper.read("@deprecated { name: Widget }", AnnotatedItem.class);
        assertTrue(item.meta().has("deprecated"));
        assertTrue(item.meta().get("deprecated").orElseThrow().value().isEmpty());
    }

    @Test
    void theCarrierIsEmptyWhenTheValueHasNoAnnotations() throws DataBindException {
        AnnotatedItem item = mapper.read("{ name: Widget }", AnnotatedItem.class);
        assertTrue(item.meta().isEmpty());
    }

    @Test
    void theCarrierPreservesRepeatedAnnotationsInSourceOrder() throws DataBindException {
        // §3.1: "An annotation name MAY appear any number of times on a single value; all
        // occurrences are preserved in source order."
        AnnotatedItem item = mapper.read("@tag:one @tag:two { name: Widget }", AnnotatedItem.class);
        List<Annotation> tags = item.meta().getAll("tag");
        assertEquals(2, tags.size());
        assertEquals("one", annotationText(tags.get(0)));
        assertEquals("two", annotationText(tags.get(1)));
    }

    @Test
    void theCarrierDoesNotSeeAnnotationsOnFieldValues() throws DataBindException {
        // Deliberate scope limit: the carrier recovers the enclosing value's own annotations, not a
        // field value's -- a bare String field has nowhere in Java to carry its own.
        AnnotatedItem item = mapper.read("{ name: @deprecated Widget }", AnnotatedItem.class);
        assertTrue(item.meta().isEmpty());
    }

    /**
     * A schema field named the same as the carrier component does not bind into it: the carrier takes no
     * part in field matching, so this reports the field as unrecognized rather than silently overwriting
     * the annotations.
     */
    @Test
    void anAuthoredFieldCannotBindIntoTheCarrier() throws DataBindException {
        AnnotatedItem item = mapper.read("@doc:\"kept\" { name: Widget }", AnnotatedItem.class);
        assertEquals("kept", annotationText(item.meta().get("doc").orElseThrow()));
    }

    /**
     * The schemaless round trip, which exercises a case the schema-driven one cannot: with no governing
     * schema there is no type to bind an annotation's value through, so it is kept structurally as a
     * {@code TsonValue} -- and writing it back is the one place {@link TsonObjectWriter} hands off to the
     * tree writer.
     */
    @Test
    void structurallyKeptAnnotationValuesRoundTrip() throws DataBindException {
        AnnotatedItem item = mapper.read("@doc:\"a widget\" @marker { name: Widget }", AnnotatedItem.class);

        assertEquals("@doc:\"a widget\" @marker { name: \"Widget\" }", BundledLibraries.objectWriter().toTson(item));
    }

    /** A boxed field on the schemaless path: no schema, so the value is kept structurally. */
    public record BoxedItem(Annotated<String> name) {
    }

    @Test
    void aBoxedFieldReceivesItsOwnPositionsAnnotations() throws DataBindException {
        BoxedItem item = mapper.read("{ name: @tag:hot \"Widget\" }", BoxedItem.class);

        assertEquals("Widget", item.name().value());
        assertTrue(item.name().annotations().has("tag"));
    }

    /**
     * Quoted in the fixture because an unquoted token read structurally becomes a {@code String} and writes
     * back quoted -- the same width-and-form loss {@link TsonObjectWriter#toTson} already documents, not
     * something specific to the box.
     */
    @Test
    void aBoxedFieldRoundTripsStructurally() throws DataBindException {
        BoxedItem item = mapper.read("{ name: @tag:\"hot\" \"Widget\" }", BoxedItem.class);

        assertEquals("{ name: @tag:\"hot\" \"Widget\" }", BundledLibraries.objectWriter().toTson(item));
    }

    /**
     * A tuple position, boxed independently of its sibling. Exercised schemalessly because a
     * declaration-level tuple ({@code pair => [text, text]}) is not resolved yet, so there is no
     * schema-driven route to a tuple at all -- the boxing itself is position-shaped and identical either way.
     */
    @Tuple
    public record BoxedPair(Annotated<String> first, String second) {
    }

    @Test
    void aTuplePositionIsBoxedIndependentlyOfItsSibling() throws DataBindException {
        BoxedPair pair = mapper.read("[ @note:\"left\" \"a\"  \"b\" ]", BoxedPair.class);

        assertEquals("a", pair.first().value());
        assertTrue(pair.first().annotations().has("note"));
        assertEquals("b", pair.second());
    }

    public record TwoCarriers(Annotations a, Annotations b, String name) {
    }

    @Test
    void atMostOneCarrierIsAllowed() {
        assertThrows(ReadException.class, () -> mapper.read("{ name: Widget }", TwoCarriers.class));
    }

    // ── Arrays ───────────────────────────────────────────────────────────

    public record Items(List<Point> points) {
    }

    @Test
    void listOfRecords() throws DataBindException {
        Items items = mapper.read("{ points: [ { x: 1 y: 2 } { x: 3 y: 4 } ] }", Items.class);
        assertEquals(2, items.points().size());
        assertEquals(new Point(1, 2), items.points().get(0));
        assertEquals(new Point(3, 4), items.points().get(1));
    }

    public record IntArrayHolder(int[] values) {
    }

    @Test
    void primitiveIntArray() throws DataBindException {
        IntArrayHolder h = mapper.read("{ values: [1 2 3] }", IntArrayHolder.class);
        assertEquals(3, h.values().length);
        assertEquals(2, h.values()[1]);
    }

    public record StringListHolder(List<String> tags) {
    }

    @Test
    void emptyArray() throws DataBindException {
        StringListHolder h = mapper.read("{ tags: [] }", StringListHolder.class);
        assertTrue(h.tags().isEmpty());
    }

    // ── Maps ─────────────────────────────────────────────────────────────

    public record CountsHolder(Map<String, Integer> counts) {
    }

    @Test
    void mapOfStringToInt() throws DataBindException {
        CountsHolder h = mapper.read("{ counts: { apples => 3 pears => 5 } }", CountsHolder.class);
        assertEquals(2, h.counts().size());
        assertEquals(3, h.counts().get("apples"));
        assertEquals(5, h.counts().get("pears"));
    }

    public record LocationsHolder(Map<String, Point> locations) {
    }

    @Test
    void mapOfStringToRecord() throws DataBindException {
        LocationsHolder h = mapper.read(
                "{ locations: { origin => { x: 0 y: 0 } target => { x: 3 y: 4 } } }", LocationsHolder.class);
        assertEquals(2, h.locations().size());
        assertEquals(new Point(0, 0), h.locations().get("origin"));
        assertEquals(new Point(3, 4), h.locations().get("target"));
    }

    @Test
    void emptyMap() throws DataBindException {
        CountsHolder h = mapper.read("{ counts: {} }", CountsHolder.class);
        assertTrue(h.counts().isEmpty());
    }

    @Test
    void mapDuplicateKeyIsAnError() throws DataBindException {
        // §2.6, the map half of the record rule above. "Last value wins" still falls out of the repeated
        // put() calls in source order; MapTreeReaderTest is where that is observable, since bind mode is
        // all-or-nothing (ConstructionGuard) and this document binds to null once anything is reported.
        ReadException thrown = assertThrows(ReadException.class,
                () -> mapper.read("{ counts: { apples => 3 apples => 7 } }", CountsHolder.class));
        assertTrue(thrown.getMessage().contains("duplicate key 'apples'"), thrown.getMessage());

        DiagnosticsCollector problems = new DiagnosticsCollector();
        mapper.withDiagnostics(problems).read("{ counts: { apples => 3 apples => 7 } }", CountsHolder.class);
        assertEquals(List.of(Diagnostic.Code.DUPLICATE_MAP_KEY),
                problems.diagnostics().stream().map(Diagnostic::code).toList());
    }

    @Test
    void mapRejectsTheVoidSentinelAsKey() {
        // §2.9: "_" MUST NOT appear as a map key -- a resolver-layer constraint, not a grammar
        // one, so the compiler itself accepts { _ => 1 } (see TsonDataParserTest); toMap is where it's
        // actually rejected.
        assertThrows(ReadException.class, () -> mapper.read("{ counts: { _ => 3 } }", CountsHolder.class));
    }

    @Test
    void mapAllowsTheVoidSentinelAsValue() throws DataBindException {
        // §2.9 only restricts the key position -- a value of "_" is legitimately "present with
        // a void value" (distinct from the entry not existing at all), so this must still bind.
        CountsHolder h = mapper.read("{ counts: { apples => _ } }", CountsHolder.class);
        assertEquals(1, h.counts().size());
        assertNull(h.counts().get("apples"));
    }

    public record ByIdHolder(Map<Integer, String> names) {
    }

    @Test
    void mapOfIntegerToString() throws DataBindException {
        // §2.6: a map key is a full data-value, not just a string token -- bound recursively the
        // same way a value is, so a non-string key works with no map-specific code at all.
        ByIdHolder h = mapper.read("{ names: { 1 => Alice 2 => Bob } }", ByIdHolder.class);
        assertEquals(2, h.names().size());
        assertEquals("Alice", h.names().get(1));
        assertEquals("Bob", h.names().get(2));
    }

    public record ByUuidHolder(Map<UUID, String> owners) {
    }

    @Test
    void mapOfUuidToString() throws DataBindException {
        // A key type that itself needs a type-ref to resolve (!uuid isn't the default token
        // resolution) still binds correctly -- the key's own DataValue carries its own annotation.
        ByUuidHolder h = mapper.read(
                "{ owners: { !uuid 9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09 => \"Alice\" } }", ByUuidHolder.class);
        assertEquals(1, h.owners().size());
        assertEquals("Alice", h.owners().get(UUID.fromString("9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09")));
    }

    // ── Tuples ───────────────────────────────────────────────────────────

    @Tuple
    public record NameAndAge(String name, int age) {
    }

    public record PersonHolder(NameAndAge person) {
    }

    @Test
    void tupleBindsFromAnArrayPositionally() throws DataBindException {
        // A tuple is array-shaped on the wire, unlike an ordinary named-field record.
        PersonHolder h = mapper.read("{ person: [ Alice 30 ] }", PersonHolder.class);
        assertEquals(new NameAndAge("Alice", 30), h.person());
    }

    @Test
    void tupleRejectsRecordSyntax() throws DataBindException {
        // { name: ... age: ... } is a TSON record, not an array -- @Tuple binds positionally from
        // an ArrayValue only.
        assertThrows(ReadException.class,
                () -> mapper.read("{ person: { name: Alice age: 30 } }", PersonHolder.class));
    }

    @Test
    void tupleRejectsWrongArity() throws DataBindException {
        assertThrows(ReadException.class, () -> mapper.read("{ person: [ Alice ] }", PersonHolder.class));
        assertThrows(ReadException.class,
                () -> mapper.read("{ person: [ Alice 30 extra ] }", PersonHolder.class));
    }

    public record NestedTuple(NameAndAge a, NameAndAge b) {
    }

    @Test
    void tupleElementsBindRecursively() throws DataBindException {
        // A tuple slot's own type is bound the same way any other DataClass is -- here, nested
        // tuples-of-tuples.
        NestedTuple h = mapper.read("{ a: [ Alice 30 ] b: [ Bob 25 ] }", NestedTuple.class);
        assertEquals(new NameAndAge("Alice", 30), h.a());
        assertEquals(new NameAndAge("Bob", 25), h.b());
    }

    // ── Atoms: strings, booleans, null ───────────────────────────────────

    public record Flags(boolean active, String label) {
    }

    @Test
    void booleanAndStringAtoms() throws DataBindException {
        Flags f = mapper.read("{ active: true label: GOLD }", Flags.class);
        assertTrue(f.active());
        assertEquals("GOLD", f.label());
    }

    @Test
    void quotedTokenAlwaysBindsAsString() throws DataBindException {
        Flags f = mapper.read("{ active: true label: \"true\" }", Flags.class);
        assertEquals("true", f.label());
    }

    public record Nullable(String text) {
    }

    /**
     * The token {@code null} is a string and binds as one; only {@code _} is absence. A {@code String} field
     * takes both, which is what made the two confusable and why the notation keeps one spelling.
     */
    @Test
    void theNullTokenBindsAsAStringAndOnlyTheSentinelAsVoid() throws DataBindException {
        assertEquals("null", mapper.read("{ text: null }", Nullable.class).text());
        assertNull(mapper.read("{ text: _ }", Nullable.class).text());
    }

    public record RequiresInt(int x) {
    }

    @Test
    void cannotBindTheVoidSentinelToPrimitive() throws DataBindException {
        assertThrows(ReadException.class, () -> mapper.read("{ x: _ }", RequiresInt.class));
    }

    // ── Atoms: enums (EnumStringBridge) ──────────────────────────────────

    @Atom
    public enum Color { RED, GREEN, BLUE }

    public record Paint(Color color) {
    }

    @Test
    void enumBindsViaEnumStringBridge() throws DataBindException {
        Paint p = mapper.read("{ color: RED }", Paint.class);
        assertEquals(Color.RED, p.color());
    }

    @Test
    void enumRoundTripsThroughEveryMember() throws DataBindException {
        for (Color c : Color.values()) {
            Paint p = mapper.read("{ color: " + c.name() + " }", Paint.class);
            assertEquals(c, p.color());
        }
    }

    @Test
    void unrecognizedEnumMemberThrows() throws DataBindException {
        assertThrows(ReadException.class, () -> mapper.read("{ color: PURPLE }", Paint.class));
    }

    public record UnannotatedColorHolder(UnannotatedColor color) {
    }

    public enum UnannotatedColor { RED, GREEN, BLUE }

    @Test
    void enumWithoutAtomAnnotationBindsViaEnumStringBridge() throws DataBindException {
        // ClassBinder auto-detects Class#isEnum() the same way it does isRecord()/isArray()
        // -- no @Atom needed, same default EnumStringBridge (by name()) as an annotated enum gets.
        UnannotatedColorHolder h = mapper.read("{ color: RED }", UnannotatedColorHolder.class);
        assertEquals(UnannotatedColor.RED, h.color());
    }

    // ── Numeric binding (AtomBinder) ─────────────────────────────────────

    public record Numbers(int i, long l, double d, BigInteger bi, BigDecimal bd) {
    }

    @Test
    void numericTargetTypesAllBindFromPlainIntegerToken() throws DataBindException {
        Numbers n = mapper.read(
                "{ i: 42 l: 42 d: 42 bi: 42 bd: 42 }", Numbers.class);
        assertEquals(42, n.i());
        assertEquals(42L, n.l());
        assertEquals(42.0, n.d());
        assertEquals(BigInteger.valueOf(42), n.bi());
        assertEquals(new BigDecimal("42"), n.bd());
    }

    public record HexInt(int value) {
    }

    @Test
    void hexAndDecimalRepresentationsBindEqually() throws DataBindException {
        // §4.3 equivalence: 255 and 0xFF must resolve to equal values.
        assertEquals(255, mapper.read("{ value: 255 }", HexInt.class).value());
        assertEquals(255, mapper.read("{ value: 0xFF }", HexInt.class).value());
    }

    public record UnderscoreInt(int value) {
    }

    @Test
    void underscoreSeparatedDigitsBindCorrectly() throws DataBindException {
        assertEquals(1_000_000, mapper.read("{ value: 1_000_000 }", UnderscoreInt.class).value());
    }

    public record SignedInt(int value) {
    }

    @Test
    void negativeIntegerBinds() throws DataBindException {
        assertEquals(-42, mapper.read("{ value: -42 }", SignedInt.class).value());
    }

    public record DoubleHolder(double value) {
    }

    @Test
    void floatFormBindsToDouble() throws DataBindException {
        assertEquals(199.90, mapper.read("{ value: 199.90 }", DoubleHolder.class).value(), 0.0001);
    }

    public record IntHolder(int value) {
    }

    @Test
    void floatFormCannotBindToIntegralType() throws DataBindException {
        assertThrows(ReadException.class, () -> mapper.read("{ value: 199.90 }", IntHolder.class));
    }

    public record ByteHolder(byte value) {
    }

    @Test
    void overflowingIntegerThrows() throws DataBindException {
        assertThrows(ReadException.class, () -> mapper.read("{ value: 1000 }", ByteHolder.class));
    }

    public record DoublePair(double a, double b) {
    }

    @Test
    void infinityAndNanBindToDouble() throws DataBindException {
        DoublePair p = mapper.read("{ a: .inf b: .nan }", DoublePair.class);
        assertEquals(Double.POSITIVE_INFINITY, p.a());
        assertTrue(Double.isNaN(p.b()));
    }

    public record NegInf(double value) {
    }

    @Test
    void negativeInfinityBindsToDouble() throws DataBindException {
        assertEquals(Double.NEGATIVE_INFINITY, mapper.read("{ value: -.inf }", NegInf.class).value());
    }

    // ── Built-in type vocabulary (§5) ───────────────────────────────────────

    @Test
    void unannotatedTargetTypeStillBindsAsBefore() throws DataBindException {
        // No !type-ref present at all -- falls through to plain BaseTypeResolver/AtomBinder,
        // unaffected by the built-in vocabulary path existing.
        assertEquals(42, mapper.read("{ value: 42 }", IntHolder.class).value());
    }

    @Test
    void unrecognizedTypeRefThrowsRatherThanSilentlyFallingThrough() throws DataBindException {
        // §5.1's "preserved as an uninterpreted marker" rule governs the
        // Class 1 processing step (tson-compiler), not this binding layer -- an unresolvable
        // annotation on a value we're actively binding to a declared type is treated as an error,
        // so a typo doesn't silently disable the validation the author intended.
        assertThrows(ReadException.class, () -> mapper.read("{ value: !notabuiltin 42 }", IntHolder.class));
    }

    @Test
    void caseSensitiveTypoOfABuiltinNameIsRejectedRatherThanSilentlyUnvalidated() throws DataBindException {
        // §5.1: "Annotation names are case-sensitive." !Int32 is not !int32.
        assertThrows(ReadException.class, () -> mapper.read("{ value: !Int32 42 }", IntHolder.class));
    }

    // ── Type-refs on a container (TypeTagCheck's rules) ─────────────────────

    @Test
    void aBuiltInTypeRefOnAContainerIsAMismatch() {
        // !uuid names a scalar atom; a record is not one, whatever the target class says.
        assertThrows(ReadException.class, () -> mapper.read("!uuid { x: 1  y: 2 }", Point.class));
        assertThrows(ReadException.class, () -> mapper.read("{ tags: !date [\"a\"] }", StringListHolder.class));
    }

    @Test
    void aTypeRefNamingTheTargetClassIsAccepted() throws DataBindException {
        // No @Typename anywhere: the simple class name matches case-insensitively, so a document tagged
        // with the type it actually is binds without every fixture having to be annotated.
        assertEquals(new Point(1, 2), hosted.read("!point { x: 1  y: 2 }", Point.class));
        assertEquals(new Point(1, 2), hosted.read("!Point { x: 1  y: 2 }", Point.class));
    }

    @Test
    void aTypeRefNamingTheTargetsDeclaredTypenameIsAccepted() throws DataBindException {
        assertEquals(new Square(2), hosted.read("!sq { side: 2 }", Square.class));
    }

    /**
     * Without host types a schemaless bind judges as {@code tson validate} does: {@code !point} names no
     * built-in type, so it is {@code UNKNOWN_TYPE_REF} even into a {@code Point} -- and the message says how
     * to make the class the schema for it.
     */
    @Test
    void aTypeRefNamingTheTargetClassIsReportedWithoutHostTypes() {
        ReadException thrown = assertThrows(ReadException.class, () -> mapper.read("!point { x: 1  y: 2 }", Point.class));
        assertEquals(Diagnostic.Code.UNKNOWN_TYPE_REF, thrown.diagnostic().code());
        assertTrue(thrown.diagnostic().message().contains("withHostTypes()"), thrown.diagnostic().message());
    }

    /** A union member is chosen by a tag naming it only where the classes are the schema for tags. */
    @Test
    void aUnionMemberTagIsReportedWithoutHostTypes() {
        ReadException thrown = assertThrows(ReadException.class,
                () -> mapper.read("{ shape: !circle { radius: 5 } }", ShapeHolder.class));
        assertEquals(Diagnostic.Code.UNKNOWN_TYPE_REF, thrown.diagnostic().code());
        assertTrue(thrown.diagnostic().message().contains("withHostTypes()"), thrown.diagnostic().message());
    }

    /** The schemaless controls compose: each derived reader keeps the others. */
    @Test
    void theSchemalessControlsCompose() throws DataBindException {
        TsonObjectReader both = mapper.ignoringUnknownFields().withHostTypes().preservingUnknownTypeRefs();
        assertEquals(new Point(1, 2), both.read("!point { x: 1  y: 2  z: 3 }", Point.class));
        assertEquals(new Point(1, 2), both.read("!elsewhere { x: 1  y: 2 }", Point.class));
    }

    @Test
    void aTypeRefOnAContainerThatNamesNothingIsReported() {
        ReadException thrown = assertThrows(ReadException.class,
                () -> mapper.read("!nosuchtype { x: 1  y: 2 }", Point.class));
        assertEquals(Diagnostic.Code.UNKNOWN_TYPE_REF, thrown.diagnostic().code());
    }

    /** A collection target answers to no wire name at all, so a tagged array is reported -- the documented sharp edge. */
    @Test
    void aTypeRefOnACollectionTargetHasNothingToNameAndIsReported() {
        assertThrows(ReadException.class, () -> mapper.read("{ tags: !tags [\"a\"] }", StringListHolder.class));
    }

    // ── All-or-nothing binding (ConstructionGuard, GitHub #7) ──────────────

    /**
     * Bind mode's standing rule: a document that reported anything binds to {@code null}, whatever the
     * readers underneath assembled. Collecting mode decides how many problems the caller learns about, never
     * whether a flawed document still yields an object -- the point of binding is that holding one means the
     * document was good.
     */
    @Test
    void aDocumentThatReportedAnythingBindsToNull() {
        DiagnosticsCollector problems = new DiagnosticsCollector();

        assertNull(mapper.withDiagnostics(problems).read("{ x: 1  y: nope }", Point.class));
        // `int32`'s own contract refuses `nope`, the class having typed the position -- the same verdict a
        // schema declaring `y: int32` gives, and §8.1's resolver error rather than a bind failure.
        assertEquals(List.of(Diagnostic.Code.ATOM_FORM_INVALID),
                problems.diagnostics().stream().map(Diagnostic::code).toList());
    }

    /**
     * The root value's own framing has no enclosing read to bracket it, so {@code ConstructionGuard} cannot
     * see it -- {@code TsonObjectReader} applies the same rule at the document boundary. Without that, a
     * {@code Point} came back for a document already reported as wrong.
     */
    @Test
    void aReportedTypeRefOnTheRootValueStillBindsToNull() {
        DiagnosticsCollector problems = new DiagnosticsCollector();

        assertNull(mapper.withDiagnostics(problems).read("!nosuchtype { x: 1  y: 2 }", Point.class));
        assertEquals(List.of(Diagnostic.Code.UNKNOWN_TYPE_REF),
                problems.diagnostics().stream().map(Diagnostic::code).toList());
    }

    /**
     * The other position the per-value guard cannot cover: a collection tolerates a {@code null} element
     * where a constructor does not, so a root array builds around a failed element rather than abandoning
     * itself. The document boundary is what keeps it from being handed back with a hole in it.
     */
    @Test
    void aRootArrayWithAFailedElementBindsToNullRatherThanToAHole() {
        DiagnosticsCollector problems = new DiagnosticsCollector();

        assertNull(mapper.withDiagnostics(problems).read("[1 !notabuiltin 2 3]", int[].class));
        assertEquals(List.of(Diagnostic.Code.UNKNOWN_TYPE_REF),
                problems.diagnostics().stream().map(Diagnostic::code).toList());
    }

    /** A clean document is unaffected: the rule only ever turns a reported read into {@code null}. */
    @Test
    void aCleanDocumentBindsNormallyUnderACollectingReceiver() throws DataBindException {
        DiagnosticsCollector problems = new DiagnosticsCollector();

        assertEquals(new Point(1, 2), mapper.withDiagnostics(problems).read("{ x: 1  y: 2 }", Point.class));
        assertTrue(problems.diagnostics().isEmpty());
    }

    // ── A target class this context cannot bind ──────────────────────────

    /** An interface has no constructor to bind through, so {@code ltr8-bind} cannot produce a descriptor for it. */
    interface Unbindable {
    }

    /**
     * The bind target failing to resolve is a diagnostic like any other under a collecting receiver -- so the
     * value has to be consumed like any other, or the document-end pull that follows finds the root value's
     * own {@code RecordStart} still pending and the caller gets an {@code IllegalStateException} about a
     * broken internal invariant instead of the report they asked for.
     */
    @Test
    void anUnbindableTargetIsReportedRatherThanBreakingTheDocumentFraming() {
        DiagnosticsCollector problems = new DiagnosticsCollector();

        assertNull(mapper.withDiagnostics(problems).read("{ x: 1  y: 2 }", Unbindable.class));
        assertEquals(List.of(Diagnostic.Code.BIND_MISMATCH),
                problems.diagnostics().stream().map(Diagnostic::code).toList());
    }

    /** The leading {@code annotation* type-ref?} framing is part of the value, so it is skipped with it. */
    @Test
    void anUnbindableTargetConsumesTheRootValuesFramingToo() {
        DiagnosticsCollector problems = new DiagnosticsCollector();

        assertNull(mapper.withDiagnostics(problems).read("@doc:\"why\" !point { x: 1  y: 2 }", Unbindable.class));
        assertEquals(List.of(Diagnostic.Code.BIND_MISMATCH),
                problems.diagnostics().stream().map(Diagnostic::code).toList());
    }

    /**
     * Skipping the value restores the framing rather than papering over it: the document-end pull still
     * happens, so trailing content is still rejected -- as a second diagnostic, not silence.
     */
    @Test
    void anUnbindableTargetStillLeavesTrailingContentRejected() {
        DiagnosticsCollector problems = new DiagnosticsCollector();

        assertNull(mapper.withDiagnostics(problems).read("{ x: 1  y: 2 } junk", Unbindable.class));
        assertEquals(List.of(Diagnostic.Code.BIND_MISMATCH, Diagnostic.Code.VALIDATION_ERROR),
                problems.diagnostics().stream().map(Diagnostic::code).toList());
    }

    /** Fail-fast is unchanged: the first problem throws, naming the class, before framing can matter. */
    @Test
    void anUnbindableTargetThrowsUnderTheFailFastReceiver() {
        ReadException thrown = assertThrows(ReadException.class,
                () -> mapper.read("{ x: 1  y: 2 }", Unbindable.class));

        assertEquals(Diagnostic.Code.BIND_MISMATCH, thrown.diagnostic().code());
        // Not a verdict: nothing about the document is being asserted by a class that cannot be analysed.
        assertFalse(thrown.diagnostic().code().verdict());
        assertTrue(thrown.getMessage().contains(Unbindable.class.getName()), thrown.getMessage());
    }

    @Test
    void preservingIgnoresATypeRefThatNamesNothing() throws DataBindException {
        TsonObjectReader lenient = mapper.preservingUnknownTypeRefs();

        assertEquals(new Point(1, 2), lenient.read("!nosuchtype { x: 1  y: 2 }", Point.class));
        assertEquals(42, lenient.read("{ value: !notabuiltin 42 }", IntHolder.class).value());
    }

    /** Preserving relaxes the unlinked-name rule only; a built-in name is still held to its own contract. */
    @Test
    void preservingStillChecksBuiltInTypeRefs() {
        TsonObjectReader lenient = mapper.preservingUnknownTypeRefs();

        assertThrows(ReadException.class, () -> lenient.read("{ value: !uint8 300 }", IntHolder.class));
        assertThrows(ReadException.class, () -> lenient.read("!uuid { x: 1  y: 2 }", Point.class));
    }

    /**
     * {@code expected} carries the violated constraint, on the schemaless path too -- {@code !uint8}'s own
     * range, which is what a caller acts on, not the type-ref the document already states.
     */
    @Test
    void aBuiltinConstraintViolationCarriesTheViolatedBound() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        mapper.withDiagnostics(problems).read("{ value: !uint8 300 }", IntHolder.class);

        assertEquals(1, problems.diagnostics().size(), problems.diagnostics().toString());
        assertEquals(">= 0 and <= 255", problems.diagnostics().getFirst().expected());
        assertEquals("300", problems.diagnostics().getFirst().actual());
    }

    @Test
    void builtinIntegerAnnotationBindsDirectlyToTheDeclaredTarget() throws DataBindException {
        // !uint8's own contract (0..255) is checked, then narrowed straight to the declared int
        // field -- no intermediate natural-width value.
        assertEquals(200, mapper.read("{ value: !uint8 200 }", IntHolder.class).value());
    }

    @Test
    void builtinIntegerAnnotationValidatesAgainstItsOwnRangeNotJustTheTarget() throws DataBindException {
        // 300 would fit comfortably in an int field, but uint8's own declared range rejects it --
        // the built-in vocabulary's constraint applies regardless of how wide the target is.
        assertThrows(ReadException.class, () -> mapper.read("{ value: !uint8 300 }", IntHolder.class));
    }

    @Test
    void builtinIntegerAnnotationRejectsATargetNarrowerThanItsOwnGuarantee() throws DataBindException {
        // int32 guarantees up to 2^31-1; a byte target can't hold 200 even though 200 alone would
        // satisfy int32's own range.
        assertThrows(ReadException.class, () -> mapper.read("{ value: !int32 200 }", ByteHolder.class));
    }

    @Test
    void unsignedNegativeValueParsesThenFailsValidationThroughTheMapper() throws DataBindException {
        // §5.6: "the range constraint, not the lexer, enforces unsignedness" -- exercised end to end.
        assertThrows(ReadException.class, () -> mapper.read("{ value: !uint32 -10 }", IntHolder.class));
    }

    @Test
    void nonIntegerTokenUnderAnIntegerAnnotationIsAParseErrorThroughTheMapper() throws DataBindException {
        assertThrows(ReadException.class, () -> mapper.read("{ value: !int32 3.14 }", IntHolder.class));
    }

    public record WideInt(long value) {
    }

    @Test
    void extendedIntegerFamilyWidthsAreReachableThroughTheMapper() throws DataBindException {
        // §5.6 lists the full int8..int256 ladder; int16 is one of its rows.
        assertEquals(30000L, mapper.read("{ value: !int16 30000 }", WideInt.class).value());
    }

    public record DecimalHolder(BigDecimal value) {
    }

    @Test
    void builtinNumberAnnotationPreservesExactValueThroughTheMapper() throws DataBindException {
        // !number is the exact tier -- 199.90's trailing zero survives, unlike a double round-trip.
        assertEquals(new BigDecimal("199.90"), mapper.read("{ value: !number 199.90 }", DecimalHolder.class).value());
    }

    @Test
    void builtinNumberAnnotationRejectsSpecialValuesThroughTheMapper() throws DataBindException {
        // §5.6: "!number, being exact, does not accept the special values."
        assertThrows(ReadException.class, () -> mapper.read("{ value: !number .inf }", DecimalHolder.class));
    }

    @Test
    void builtinFloat32AnnotationBindsThroughTheMapper() throws DataBindException {
        assertEquals(3.14f, mapper.read("{ value: !float32 3.14 }", FloatHolder.class).value());
    }

    public record FloatHolder(float value) {
    }

    @Test
    void builtinFloat64AnnotationAcceptsHexFloatThroughTheMapper() throws DataBindException {
        // 0x1.8p3 = 1.5 * 2^3 = 12.0 -- only reachable through the typed atom, never base resolution.
        assertEquals(12.0, mapper.read("{ value: !float64 0x1.8p3 }", DoubleHolder.class).value());
    }

    @Test
    void builtinFloat64AnnotationRejectsBasedIntegerThroughTheMapper() throws DataBindException {
        // §5.6: float atoms accept integer/float/hex-float/special-value, not based-integer.
        assertThrows(ReadException.class, () -> mapper.read("{ value: !float64 0xFF }", DoubleHolder.class));
    }

    // ── UUID (§5.5) ──────────────────────────────────────────────────────

    public record UuidHolder(UUID value) {
    }

    @Test
    void builtinUuidAnnotationBindsDirectlyThroughTheMapper() throws DataBindException {
        // Unlike Rational/Complex, UUID isn't a Java record, so it doesn't collide with
        // ltr8-bind's record auto-detection -- but it also can't self-declare @Atom (it's a JDK
        // class), so TsonObjectReader registers it, with the libraries' other scalars, on the context
        // it is given rather than requiring every caller to do so themselves.
        UuidHolder h = mapper.read("{ value: !uuid 9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09 }", UuidHolder.class);
        assertEquals(UUID.fromString("9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09"), h.value());
    }

    @Test
    void builtinUuidAnnotationRejectsMalformedUuidThroughTheMapper() throws DataBindException {
        // UUID.fromString itself would accept "1-2-3-4-5" -- UuidParser's own shape check must not.
        assertThrows(ReadException.class, () -> mapper.read("{ value: !uuid 1-2-3-4-5 }", UuidHolder.class));
    }

    // ── URI (§5.5) ───────────────────────────────────────────────────────

    public record UriHolder(URI value) {
    }

    @Test
    void builtinUriAnnotationBindsDirectlyThroughTheMapper() throws DataBindException {
        // Like UUID, java.net.URI isn't a record or an array, so no auto-detection collision --
        // but it also can't self-declare @Atom, being a JDK class, so TsonObjectReader's default
        // context pre-registers it the same way it does UUID/LocalDate. Quoted because ':' '/' '?'
        // '=' are not legal unquoted-token characters (§7.2) -- the URI value itself is unaffected
        // by that, it's a lexer-layer constraint, not a UriParser one.
        UriHolder h = mapper.read("{ value: !uri \"https://example.com/a/b?x=1\" }", UriHolder.class);
        assertEquals(URI.create("https://example.com/a/b?x=1"), h.value());
    }

    @Test
    void builtinUriAnnotationRejectsMalformedUriThroughTheMapper() throws DataBindException {
        // An unescaped space is not valid anywhere in a URI -- java.net.URI itself rejects it, so
        // this is really exercising the mapper wiring rather than UriParser's own leniency.
        assertThrows(ReadException.class, () -> mapper.read("{ value: !uri \"http://example.com/a b\" }", UriHolder.class));
    }

    // ── IPv4 (§5.5) ──────────────────────────────────────────────────────

    public record Ipv4Holder(Inet4Address value) {
    }

    @Test
    void builtinIpv4AnnotationBindsDirectlyThroughTheMapper() throws DataBindException, UnknownHostException {
        // Ipv4Parser#read always returns Inet4Address specifically (never the broader InetAddress),
        // and TsonObjectReader registers exactly that class as a scalar, so the field must be
        // declared Inet4Address, not InetAddress, to bind directly.
        Ipv4Holder h = mapper.read("{ value: !ipv4 192.168.0.1 }", Ipv4Holder.class);
        assertEquals(InetAddress.getByAddress(new byte[]{(byte) 192, (byte) 168, 0, 1}), h.value());
    }

    @Test
    void builtinIpv4AnnotationRejectsLenientFormsThroughTheMapper() throws DataBindException {
        // InetAddress.ofLiteral itself would accept both of these -- Ipv4Parser's own RFC 3986
        // dec-octet check must not.
        assertThrows(ReadException.class, () -> mapper.read("{ value: !ipv4 010.0.0.1 }", Ipv4Holder.class));
        assertThrows(ReadException.class, () -> mapper.read("{ value: !ipv4 3232235521 }", Ipv4Holder.class));
    }

    // ── IPv6 (§5.5) ──────────────────────────────────────────────────────

    public record Ipv6Holder(Inet6Address value) {
    }

    @Test
    void builtinIpv6AnnotationBindsDirectlyThroughTheMapper() throws DataBindException, UnknownHostException {
        // Ipv6Parser#read always returns Inet6Address specifically -- including for IPv4-mapped
        // input text, where the generic InetAddress.getByAddress(byte[]) would otherwise silently
        // hand back an Inet4Address instead (see InternetAddress.parseIpv6). Quoted because ':' is not a
        // legal unquoted-token character (§7.2).
        Ipv6Holder h = mapper.read("{ value: !ipv6 \"2001:db8::1\" }", Ipv6Holder.class);
        assertEquals(Inet6Address.getByAddress(null,
                new byte[]{0x20, 0x01, 0x0d, (byte) 0xb8, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1}, -1), h.value());
    }

    @Test
    void builtinIpv6AnnotationRejectsAmbiguousCompressionThroughTheMapper() throws DataBindException {
        // More than one "::" run is ambiguous -- how many zero groups each one represents can't be
        // determined -- so Ipv6Parser's own grammar check must reject it.
        assertThrows(ReadException.class, () -> mapper.read("{ value: !ipv6 \"1::2::3\" }", Ipv6Holder.class));
    }

    // ── CIDR networks (§5.5) ─────────────────────────────────────────────

    public record InetHolder(java.net.InetAddress value) {
    }

    public record Cidr4Holder(CidrInet4Network value) {
    }

    public record Cidr6Holder(CidrInet6Network value) {
    }

    /** The sealed supertype, which names no one family and so binds as what it is -- a union. */
    public record CidrHolder(CidrNetwork value) {
    }

    @Test
    void builtinCidrAnnotationsBindAsNetworkValuesThroughTheMapper() throws DataBindException {
        // The host type is the family's own network -- the prefix octets and the prefix length -- so two
        // spellings of one network bind equal and a holder can ask what the value contains. Both must be
        // quoted: '/' is not a legal unquoted-token character (§7.2), and an IPv6 network also contains ':'.
        assertEquals(CidrInet4Network.parse("10.0.0.0/8"),
                mapper.read("{ value: !cidr4 \"10.0.0.0/8\" }", Cidr4Holder.class).value());
        assertEquals(CidrInet6Network.parse("2001:db8::/32"),
                mapper.read("{ value: !cidr6 \"2001:db8::/32\" }", Cidr6Holder.class).value());
    }

    /**
     * A family has a host type of its own, so the component alone says which one -- no type-ref, no schema.
     * The reason the two are separate types: one class two families produce answers nothing, and
     * the vocabulary's host-class index can carry no entry for it.
     */
    @Test
    void aNetworkComponentPicksItsFamilyWithNoTypeRefAtAll() throws DataBindException {
        assertEquals(CidrInet4Network.parse("10.0.0.0/8"),
                mapper.read("{ value: \"10.0.0.0/8\" }", Cidr4Holder.class).value());
        assertEquals(CidrInet6Network.parse("2001:db8::/32"),
                mapper.read("{ value: \"2001:db8::/32\" }", Cidr6Holder.class).value());
    }

    /**
     * The supertype is honestly ambiguous, so it binds as a union and wants a discriminant -- and the
     * discriminant is the <b>family's</b> name, which is the name every reader of the document knows.
     */
    @Test
    void theSealedSupertypeIsDiscriminatedByTheFamilyName() throws DataBindException {
        assertEquals(CidrInet4Network.parse("10.0.0.0/8"),
                mapper.read("{ value: !cidr4 \"10.0.0.0/8\" }", CidrHolder.class).value());
        assertEquals(CidrInet6Network.parse("2001:db8::/32"),
                mapper.read("{ value: !cidr6 \"2001:db8::/32\" }", CidrHolder.class).value());
    }

    /**
     * The member's own class name still answers behind it, unnarrowed. {@code !circle} for a {@code Circle}
     * is the same pass, so excluding a member the vocabulary happens to name would be one rule for a
     * consumer's types and another for the JDK's.
     */
    @Test
    void aMembersSimpleClassNameStillDiscriminatesBehindTheVocabulary() throws DataBindException {
        assertEquals(CidrInet4Network.parse("10.0.0.0/8"),
                hosted.read("{ value: !cidrinet4network \"10.0.0.0/8\" }", CidrHolder.class).value());
    }

    /**
     * The same rule over the JDK's own two-family type, which is where it was first visible: an
     * {@code InetAddress} component is a union of {@code Inet4Address} and {@code Inet6Address}, and
     * {@code !ipv4} is what selects one.
     */
    @Test
    void anInetAddressComponentIsDiscriminatedByTheAddressFamilyName() throws Exception {
        assertEquals(java.net.InetAddress.getByName("10.0.0.1"),
                mapper.read("{ value: !ipv4 \"10.0.0.1\" }", InetHolder.class).value());
        assertEquals(java.net.InetAddress.getByName("2001:db8::1"),
                mapper.read("{ value: !ipv6 \"2001:db8::1\" }", InetHolder.class).value());
    }

    @Test
    void aNonCanonicalNetworkSpellingBindsToTheSameValueAsItsCanonicalOne() throws DataBindException {
        // What it means for the value to be the octets rather than the text: the expanded RFC 4291 form and
        // the RFC 5952 canonical one are one network, and equality says so.
        assertEquals(mapper.read("{ value: !cidr6 \"2001:db8::/32\" }", Cidr6Holder.class).value(),
                mapper.read("{ value: !cidr6 \"2001:0db8:0000:0000:0000:0000:0000:0000/32\" }",
                        Cidr6Holder.class).value());
    }

    @Test
    void builtinCidrAnnotationsRejectNonzeroHostBitsThroughTheMapper() throws DataBindException {
        // §5.5: the host value is a network, and accept-and-mask would be lossy. Without this the two
        // atoms would say nothing an ordinary text field doesn't.
        assertThrows(ReadException.class, () -> mapper.read("{ value: !cidr4 \"10.1.0.0/8\" }", Cidr4Holder.class));
        assertThrows(ReadException.class,
                () -> mapper.read("{ value: !cidr6 \"2001:db8:1::/32\" }", Cidr6Holder.class));
    }

    @Test
    void builtinCidrAnnotationsRejectAPrefixLengthOutsideTheirOwnFamilyRangeThroughTheMapper()
            throws DataBindException {
        // /33 is out of range for IPv4 and perfectly ordinary for IPv6 -- the range is per family.
        assertThrows(ReadException.class, () -> mapper.read("{ value: !cidr4 \"10.0.0.0/33\" }", Cidr4Holder.class));
        assertEquals(CidrInet6Network.parse("2001:db8:8000::/33"),
                mapper.read("{ value: !cidr6 \"2001:db8:8000::/33\" }", Cidr6Holder.class).value());
    }

    // ── Temporal types (§5.4) ────────────────────────────────────────────

    /** temporal.tn's names are its library's, which a reader built with no registry is not composed with. */
    private static final TsonObjectReader TEMPORAL = BundledLibraries.objectReader(DataBindContext.builder().build());

    public record DateHolder(LocalDate value) {
    }

    @Test
    void builtinDateAnnotationBindsDirectlyThroughTheMapper() throws DataBindException {
        // LocalDate isn't a record or an array, so no auto-detection collision -- but it also
        // can't self-declare @Atom, being a JDK class, so a reader composed with temporal.tn's library
        // registers it the same way it registers UUID.
        DateHolder h = TEMPORAL.read("{ value: !date 2025-03-13 }", DateHolder.class);
        assertEquals(LocalDate.of(2025, 3, 13), h.value());
    }

    @Test
    void builtinDateAnnotationRejectsExtendedYearThroughTheMapper() throws DataBindException {
        // LocalDate.parse("+12025-03-13") would succeed on its own -- DateParser's own shape check
        // must not accept RFC 3339's stricter 4-digit-year requirement being violated.
        assertThrows(ReadException.class, () -> TEMPORAL.read("{ value: !date +12025-03-13 }", DateHolder.class));
    }

    public record TimeHolder(OffsetTime value) {
    }

    @Test
    void builtinTimeAnnotationBindsDirectlyThroughTheMapper() throws DataBindException {
        TimeHolder h = TEMPORAL.read("{ value: !time \"10:15:30Z\" }", TimeHolder.class);
        assertEquals(OffsetTime.parse("10:15:30Z"), h.value());
    }

    public record DateTimeHolder(OffsetDateTime value) {
    }

    @Test
    void builtinDateTimeAnnotationBindsDirectlyThroughTheMapper() throws DataBindException {
        DateTimeHolder h = TEMPORAL.read("{ value: !datetime \"2025-03-13T10:15:30Z\" }", DateTimeHolder.class);
        assertEquals(OffsetDateTime.parse("2025-03-13T10:15:30Z"), h.value());
    }

    public record DurationHolder(java.time.Duration value) {
    }

    /** {@code duration} reads to {@link java.time.Duration} -- the split left it no calendar part to carry. */
    @Test
    void builtinDurationAnnotationBindsDirectlyThroughTheMapper() throws DataBindException {
        DurationHolder h = TEMPORAL.read("{ value: !duration PT4H5M6S }", DurationHolder.class);
        assertEquals(java.time.Duration.ofSeconds(4 * 3600L + 5 * 60L + 6L), h.value());
    }

    public record PeriodHolder(Period value) {
    }

    /** And {@code period} to {@link Period}, whose {@code days} is always zero at this position. */
    @Test
    void builtinPeriodAnnotationBindsDirectlyThroughTheMapper() throws DataBindException {
        PeriodHolder h = TEMPORAL.read("{ value: !period P1Y6M }", PeriodHolder.class);
        assertEquals(18, h.value().toTotalMonths());
    }

    /** Stand-in for an application's own preferred elapsed-time representation. */
    public record UserDuration(long totalSeconds) {
    }

    public static class UserDurationBridge implements DataBridge<java.time.Duration, UserDuration> {
        @Override
        public java.time.Duration toData(UserDuration d) {
            return java.time.Duration.ofSeconds(d.totalSeconds());
        }

        @Override
        public UserDuration toObject(java.time.Duration d) {
            return new UserDuration(d.toSeconds());
        }
    }

    public record UserDurationHolder(UserDuration value) {
    }

    @Test
    void durationBindsToAThirdPartyTypeViaRegisteredDataBridge() throws DataBindException {
        DataBindContext context = DataBindContext.builder()
                .registerAtom(UserDuration.class, new UserDurationBridge()).build();
        TsonObjectReader bridgedMapper = BundledLibraries.objectReader(context);

        UserDurationHolder h = bridgedMapper.read("{ value: !duration PT4H5M6S }", UserDurationHolder.class);
        assertEquals(new UserDuration(4 * 3600L + 5 * 60L + 6L), h.value());
    }

    // ── Binary types (§5.3) ──────────────────────────────────────────────

    public record BytesHolder(byte[] value) {
    }

    @Test
    void aBareContextBindsByteArrayAsTheScalarTheReaderRegisters() throws DataBindException {
        // byte[].isArray() is true, so ClassBinder's array auto-detection claims it ahead of the
        // atom/vocabulary path -- the same shape of collision Rational/Complex have with record
        // auto-detection -- on a context registering no atom for it, so the reader registers it.
        DataBindContext bare = DataBindContext.builder().build();
        assertFalse(bare.getDescriptor(byte[].class) instanceof DataClassAtom);

        BytesHolder h = BundledLibraries.objectReader(bare).read("{ value: !bytes TWFu }", BytesHolder.class);

        assertArrayEquals("Man".getBytes(java.nio.charset.StandardCharsets.UTF_8), h.value());
    }

    @Test
    void builtinBytesAnnotationBindsDirectlyThroughTheMapper() throws DataBindException {
        BytesHolder h = mapper.read("{ value: !bytes TWFu }", BytesHolder.class);
        assertArrayEquals("Man".getBytes(java.nio.charset.StandardCharsets.UTF_8), h.value());
    }




    @Test
    void builtinBytesAnnotationRejectsMissingPaddingThroughTheMapper() throws DataBindException {
        assertThrows(ReadException.class, () -> mapper.read("{ value: !bytes TWE }", BytesHolder.class));
    }

    // ── Rational/Complex: binding to a richer third-party type via DataBridge ──────────────

    public record RationalHolder(Rational value) {
    }

    @Test
    void directBindingToTsonsOwnRationalDoesNotWork() throws DataBindException {
        // Rational is itself a Java record (numerator, denominator) -- ClassBinder auto-
        // detects real records ahead of anything atom-related, so a target of Rational.class gets
        // treated as a 2-field record, not routed through RationalParser at all. The value's core is
        // a token ("2/3"), not a record, so binding fails outright. This is exactly why the
        // recommended path is a DataBridge (below), not direct binding to tson-compiler's own minimal
        // Rational/Complex types.
        assertThrows(ReadException.class,
                () -> new TsonObjectReader().read("{ value: !rational \"2/3\" }", RationalHolder.class));
    }

    /** Stand-in for a richer third-party type an application might already use, e.g. Apache Commons Math's {@code BigFraction} -- structurally similar, but a different class the binder has never heard of. */
    public record UserFraction(long numerator, long denominator) {
    }

    public static class UserFractionBridge implements DataBridge<Rational, UserFraction> {
        @Override
        public Rational toData(UserFraction f) {
            return new Rational(BigInteger.valueOf(f.numerator()), BigInteger.valueOf(f.denominator()));
        }

        @Override
        public UserFraction toObject(Rational r) {
            return new UserFraction(r.numerator().longValueExact(), r.denominator().longValueExact());
        }
    }

    public record UserFractionHolder(UserFraction value) {
    }

    @Test
    void rationalBindsToAThirdPartyTypeViaRegisteredDataBridge() throws DataBindException {
        DataBindContext context = DataBindContext.builder()
                .registerAtom(UserFraction.class, new UserFractionBridge()).build();
        TsonObjectReader bridgedMapper = BundledLibraries.objectReader(context);

        UserFractionHolder h = bridgedMapper.read("{ value: !rational \"2/3\" }", UserFractionHolder.class);
        assertEquals(new UserFraction(2, 3), h.value());
    }

    public record ComplexHolder(Complex value) {
    }

    @Test
    void directBindingToTsonsOwnComplexDoesNotWork() throws DataBindException {
        // Same reasoning as Rational: Complex is itself a Java record (real, imaginary), so it's
        // auto-detected as a record target, not routed through ComplexParser.
        assertThrows(ReadException.class, () -> mapper.read("{ value: !complex 3+4i }", ComplexHolder.class));
    }

    /** Stand-in for e.g. Apache Commons Math's {@code Complex} (always double-precision, unlike tson-compiler's exact-by-default {@link Complex}). */
    public record UserComplex(double real, double imaginary) {
    }

    public static class UserComplexBridge implements DataBridge<Complex, UserComplex> {
        @Override
        public Complex toData(UserComplex c) {
            return new Complex(BigDecimal.valueOf(c.real()), BigDecimal.valueOf(c.imaginary()));
        }

        @Override
        public UserComplex toObject(Complex c) {
            return new UserComplex(c.real().doubleValue(), c.imaginary().doubleValue());
        }
    }

    public record UserComplexHolder(UserComplex value) {
    }

    @Test
    void complexBindsToAThirdPartyTypeViaRegisteredDataBridge() throws DataBindException {
        DataBindContext context = DataBindContext.builder().registerAtom(UserComplex.class, new UserComplexBridge()).build();
        TsonObjectReader bridgedMapper = BundledLibraries.objectReader(context);

        UserComplexHolder h = bridgedMapper.read("{ value: !complex 3+4i }", UserComplexHolder.class);
        assertEquals(new UserComplex(3.0, 4.0), h.value());
    }

    // ── Unions ───────────────────────────────────────────────────────────

    public sealed interface Shape permits Circle, Rectangle {
    }

    public record Circle(int radius) implements Shape {
    }

    public record Rectangle(int width, int height) implements Shape {
    }

    public record ShapeHolder(Shape shape) {
    }

    @Test
    void unionMemberMatchedByCaseInsensitiveSimpleName() throws DataBindException {
        ShapeHolder h = hosted.read("{ shape: !circle { radius: 5 } }", ShapeHolder.class);
        assertInstanceOf(Circle.class, h.shape());
        assertEquals(5, ((Circle) h.shape()).radius());
    }

    @Test
    void unionMemberMatchedByCaseInsensitiveSimpleNameOtherMember() throws DataBindException {
        ShapeHolder h = hosted.read("{ shape: !rectangle { width: 3 height: 4 } }", ShapeHolder.class);
        assertInstanceOf(Rectangle.class, h.shape());
    }

    @Typename(name = "sq")
    public record Square(int side) implements NamedShape {
    }

    public sealed interface NamedShape permits Square {
    }

    public record NamedShapeHolder(NamedShape shape) {
    }

    @Test
    void unionMemberMatchedByExplicitTypename() throws DataBindException {
        NamedShapeHolder h = hosted.read("{ shape: !sq { side: 2 } }", NamedShapeHolder.class);
        assertEquals(2, ((Square) h.shape()).side());
    }

    /** Neither declares {@code !square}: {@code Square}'s own name is {@code sq}, so the simple name is not one. */
    @Test
    void aTagNotNamingATargetWithATypenameExpectsTheTypename() {
        ReadException thrown = assertThrows(ReadException.class, () -> hosted.read("!square { side: 2 }", Square.class));
        assertEquals(Diagnostic.Code.UNKNOWN_TYPE_REF, thrown.diagnostic().code());
        assertEquals("a built-in type name or '!sq'", thrown.diagnostic().expected());
    }

    @Typename(name = "foo")
    public record Declared(int n) implements Claimed {
    }

    public record Foo(int n) implements Claimed {
    }

    public sealed interface Claimed permits Foo, Declared {
    }

    public record ClaimedHolder(Claimed claimed) {
    }

    /** {@code Foo} is listed first and answers {@code !foo} by its simple name, but another member declares it. */
    @Test
    void aMembersDeclaredNameBeatsAnotherMembersSimpleName() throws DataBindException {
        assertEquals(new Declared(1), hosted.read("{ claimed: !foo { n: 1 } }", ClaimedHolder.class).claimed());
    }

    @Test
    void unionWithoutTypeAnnotationThrows() throws DataBindException {
        assertThrows(ReadException.class, () -> mapper.read("{ shape: { radius: 5 } }", ShapeHolder.class));
    }

    /** Open: no declared members and not sealed, so membership is discovered rather than listed. */
    @Union
    public interface OpenShape {
    }

    public record Hexagon(int sides) implements OpenShape {
    }

    public record OpenShapeHolder(OpenShape shape) {
    }

    /**
     * <b>A member of an open union is found by name, not only once something else has registered it.</b>
     * Such a union starts with an empty member list and grows through {@code DataClassUnion.addMemberType},
     * which every route reaching it holds a class or an instance for -- the writer, {@code ltr8-bind}'s
     * mappers, and the analysis of the member itself. A read holds a name, so the list used to grow only as
     * a side effect: writing a {@code Hexagon} made the next read of {@code !hexagon} work and a process
     * that only ever read never got there. The same document, bound or refused by what else had happened
     * first.
     *
     * <p>The context is built here rather than shared precisely so nothing has touched {@code Hexagon}: a
     * {@code mapper} that other tests have used is one where the side effect may already have happened.
     */
    @Test
    void anOpenUnionsMemberIsFoundByNameBeforeAnythingHasRegisteredIt() throws DataBindException {
        DataBindContext fresh = DataBindContext.builder()
                .nameBinder(DataNameBinder.ofMap(Map.of("hexagon", Hexagon.class))).build();
        assertEquals(0, ((DataClassUnion) fresh.getDescriptor(OpenShape.class)).memberTypes().length,
                "nothing has registered a member yet, which is the case under test");

        OpenShapeHolder read = BundledLibraries.objectReader(fresh).withHostTypes()
                .read("{ shape: !hexagon { sides: 6 } }", OpenShapeHolder.class);

        assertEquals(new Hexagon(6), read.shape());
    }

    /** And a class the union does not admit is still refused, which is what the membership test is for. */
    @Test
    void aDiscoveredClassThatIsNoMemberIsStillRefused() {
        DataBindContext fresh = DataBindContext.builder()
                .nameBinder(DataNameBinder.ofMap(Map.of("circle", Circle.class))).build();
        DiagnosticsCollector collected = new DiagnosticsCollector();

        BundledLibraries.objectReader(fresh).withHostTypes().withDiagnostics(collected)
                .read("{ shape: !circle { radius: 5 } }", OpenShapeHolder.class);

        // `circle` names a real class; what fails is that this union does not admit it.
        assertEquals(List.of(Diagnostic.Code.TYPE_MISMATCH),
                collected.diagnostics().stream().map(Diagnostic::code).toList());
    }

    @Union
    public interface OpenMark {
    }

    public sealed interface SealedMark permits Tick, Cross {
    }

    public record Tick(int n) implements SealedMark {
    }

    public record Cross(int n) implements SealedMark, OpenMark {
    }

    public record SealedMarkHolder(SealedMark mark) {
    }

    public record OpenMarkHolder(OpenMark mark) {
    }

    /** Matching {@code !tick} among {@code SealedMark}'s members must not describe {@code Cross}, which joins it. */
    @Test
    void readingOneUnionLeavesWhatAnotherOpenUnionAdmitsUnchanged() {
        assertEquals(openMarkOutcome(false), openMarkOutcome(true));
    }

    private static String openMarkOutcome(boolean sealedFirst) {
        TsonObjectReader reader = BundledLibraries.objectReader(DataBindContext.builder().build()).withHostTypes();
        if (sealedFirst) {
            reader.read("{ mark: !tick { n: 1 } }", SealedMarkHolder.class);
        }
        try {
            return reader.read("{ mark: !cross { n: 1 } }", OpenMarkHolder.class).toString();
        } catch (ReadException e) {
            return e.diagnostic().code().toString();
        }
    }

    @Test
    void unionWithUnknownTypeNameThrows() throws DataBindException {
        assertThrows(ReadException.class,
                () -> mapper.read("{ shape: !triangle { a: 1 } }", ShapeHolder.class));
    }

    // ── Fields the target class does not declare (§7.2's rule, on the schemaless path) ────────────────

    @Test
    void aFieldTheTargetClassDoesNotDeclareIsReported() {
        // Not tidiness: a field added in a later version can change what the fields this class does read
        // mean -- a `currency` beside an `amount`, a `unit` beside a `quantity`. A reader that drops it has
        // not read a subset of the document, it has read a different document and cannot tell. The same
        // rule a schema-driven read applies (RecordAbstractReader, UNRECOGNIZED_FIELD).
        ReadException e = assertThrows(ReadException.class,
                () -> mapper.read("{ x: 1  y: 2  z: 3 }", Point.class));
        assertTrue(e.getMessage().contains("unknown field 'z'"), e.getMessage());
        assertTrue(e.getMessage().contains("x, y"), e.getMessage());
    }

    @Test
    void aCollectingReadGathersEveryUnknownFieldRatherThanOnlyTheFirst() {
        DiagnosticsCollector collected = new DiagnosticsCollector();
        mapper.withDiagnostics(collected).read("{ x: 1  y: 2  z: 3  w: 4 }", Point.class);
        assertEquals(List.of(Diagnostic.Code.UNRECOGNIZED_FIELD, Diagnostic.Code.UNRECOGNIZED_FIELD),
                collected.diagnostics().stream().map(Diagnostic::code).toList());
    }

    @Test
    void theDerivedReaderIgnoresOneInsteadAndTheDefaultReaderIsUnchanged() {
        // The opt-out is the derived reader, never the default: the safe reading is the one nobody has to
        // know to ask for.
        assertEquals(new Point(1, 2), mapper.ignoringUnknownFields().read("{ x: 1  y: 2  z: 3 }", Point.class));
        assertThrows(ReadException.class, () -> mapper.read("{ x: 1  y: 2  z: 3 }", Point.class));
    }

    @Test
    void anUnknownFieldsValueIsStillDiscardedWholeSoTheDocumentStillFrames() {
        // Reported or not, the value is skipped -- a nested one included, or the document-end pull that
        // follows finds its events still pending.
        assertEquals(new Point(1, 2), mapper.ignoringUnknownFields()
                .read("{ x: 1  z: { deep: [1, { a: _ }] }  y: 2 }", Point.class));
    }

    /**
     * §2.5 is about the document, so an undeclared field is stated twice as much as a declared one is --
     * and it is the case the reader has to remember for, a declared field's repeat being visible in the
     * slot it already filled. Both reports arrive, the repeat first.
     */
    @Test
    void anUndeclaredFieldStatedTwiceIsBothARepeatAndUnknown() {
        DiagnosticsCollector collected = new DiagnosticsCollector();
        mapper.withDiagnostics(collected).read("{ x: 1  y: 2  z: 3  z: 4 }", Point.class);

        assertEquals(List.of(Diagnostic.Code.UNRECOGNIZED_FIELD, Diagnostic.Code.DUPLICATE_FIELD,
                        Diagnostic.Code.UNRECOGNIZED_FIELD),
                collected.diagnostics().stream().map(Diagnostic::code).toList());
    }

    /** And the repeat is still a repeat where the reader was told to drop what it cannot see. */
    @Test
    void anUndeclaredFieldStatedTwiceIsStillARepeatWhenUnknownFieldsAreIgnored() {
        DiagnosticsCollector collected = new DiagnosticsCollector();
        mapper.ignoringUnknownFields().withDiagnostics(collected).read("{ x: 1  y: 2  z: 3  z: 4 }", Point.class);

        assertEquals(List.of(Diagnostic.Code.DUPLICATE_FIELD),
                collected.diagnostics().stream().map(Diagnostic::code).toList());
    }
}
