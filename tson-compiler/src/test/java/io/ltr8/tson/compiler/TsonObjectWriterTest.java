package io.ltr8.tson.compiler;

import io.ltr8.bind.bridge.DataBridge;
import io.ltr8.bind.annotation.Transparent;
import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.tson.base.SchemaReference;
import org.junit.jupiter.api.Test;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import io.ltr8.tson.compiler.TsonObjectReaderTest.BytesHolder;
import io.ltr8.tson.compiler.TsonObjectReaderTest.CountsHolder;
import io.ltr8.tson.compiler.TsonObjectReaderTest.Customer;
import io.ltr8.tson.compiler.TsonObjectReaderTest.DoubleHolder;
import io.ltr8.tson.compiler.TsonObjectReaderTest.Ipv4Holder;
import io.ltr8.tson.compiler.TsonObjectReaderTest.Ipv6Holder;
import io.ltr8.tson.compiler.TsonObjectReaderTest.Items;
import io.ltr8.tson.compiler.TsonObjectReaderTest.NameAndAge;
import io.ltr8.tson.compiler.TsonObjectReaderTest.NamedShapeHolder;
import io.ltr8.tson.compiler.TsonObjectReaderTest.Order;
import io.ltr8.tson.compiler.TsonObjectReaderTest.Paint;
import io.ltr8.tson.compiler.TsonObjectReaderTest.PersonHolder;
import io.ltr8.tson.compiler.TsonObjectReaderTest.Point;
import io.ltr8.tson.compiler.TsonObjectReaderTest.ShapeHolder;
import io.ltr8.tson.compiler.TsonObjectReaderTest.StringListHolder;
import io.ltr8.tson.compiler.TsonObjectReaderTest.UserComplex;
import io.ltr8.tson.compiler.TsonObjectReaderTest.UserComplexBridge;
import io.ltr8.tson.compiler.TsonObjectReaderTest.UserComplexHolder;
import io.ltr8.tson.compiler.TsonObjectReaderTest.UserDuration;
import io.ltr8.tson.compiler.TsonObjectReaderTest.UserDurationBridge;
import io.ltr8.tson.compiler.TsonObjectReaderTest.UserDurationHolder;
import io.ltr8.tson.compiler.TsonObjectReaderTest.UserFraction;
import io.ltr8.tson.compiler.TsonObjectReaderTest.UserFractionBridge;
import io.ltr8.tson.compiler.TsonObjectReaderTest.UserFractionHolder;
import io.ltr8.tson.compiler.TsonObjectReaderTest.UriHolder;
import io.ltr8.tson.compiler.TsonObjectReaderTest.UuidHolder;
import io.ltr8.tson.bundled.BundledLibraries;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The write-direction counterpart to {@link TsonObjectReaderTest} -- split the same way {@link
 * TsonObjectReader}/{@link TsonObjectWriter} themselves are. Fixture record/class types shared with
 * read-side tests (round-tripping needs to build a value via {@link TsonObjectReader} before writing
 * it back) are reused from {@link TsonObjectReaderTest} directly rather than redeclared here.
 */
class TsonObjectWriterTest {

    // Host types on: a union member written as `!circle` is read back by the tag naming its class.
    private final TsonObjectReader reader = BundledLibraries.objectReader().withHostTypes();
    private final TsonObjectWriter writer = BundledLibraries.objectWriter();

    @Test
    void writeSimpleRecord() throws DataBindException {
        assertEquals("{ x: 1 y: 2 }", writer.toTson(new Point(1, 2)));
    }

    @Test
    void writeNestedRecordRoundTrips() throws DataBindException {
        Order original = reader.read(
                "{ orderId: 1042 customer: { name: \"Ada Lovelace\" email: \"ada@example.com\" } }", Order.class);
        Order roundTripped = reader.read(writer.toTson(original), Order.class);
        assertEquals(original, roundTripped);
    }

    @Test
    void writeArrayOfRecordsRoundTrips() throws DataBindException {
        Items original = reader.read("{ points: [ { x: 1 y: 2 } { x: 3 y: 4 } ] }", Items.class);
        Items roundTripped = reader.read(writer.toTson(original), Items.class);
        assertEquals(original, roundTripped);
    }

    @Test
    void writeEmptyArray() throws DataBindException {
        assertEquals("{ tags: [] }", writer.toTson(reader.read("{ tags: [] }", StringListHolder.class)));
    }

    @Test
    void writeMapRoundTrips() throws DataBindException {
        CountsHolder original = reader.read("{ counts: { apples => 3 pears => 5 } }", CountsHolder.class);
        CountsHolder roundTripped = reader.read(writer.toTson(original), CountsHolder.class);
        assertEquals(original.counts(), roundTripped.counts());
    }

    @Test
    void writeTupleIsArrayShapedWithNoTypeInformation() throws DataBindException {
        // Schemaless output has no way to say "this array is really a tuple" -- see toTson's own
        // Javadoc, the same accepted loss as an integer's exact width.
        NameAndAge original = new NameAndAge("Alice", 30);
        String tson = writer.toTson(original);
        assertEquals("[ \"Alice\" 30 ]", tson);

        PersonHolder roundTripped = reader.read("{ person: " + tson + " }", PersonHolder.class);
        assertEquals(original, roundTripped.person());
    }

    @Test
    void writeEnumGoesThroughItsBridgeAsAQuotedStringAndRoundTrips() throws DataBindException {
        // EnumStringBridge.toData() produces a plain String ("RED"), which then writes through the
        // ordinary string path (quoted) -- no enum-specific special case in TsonObjectWriter.write().
        Paint original = reader.read("{ color: RED }", Paint.class);
        String tson = writer.toTson(original);
        assertEquals("{ color: \"RED\" }", tson);
        assertEquals(original, reader.read(tson, Paint.class));
    }

    @Test
    void writeUnionEmitsTypeRefAndRoundTrips() throws DataBindException {
        ShapeHolder original = reader.read("{ shape: !circle { radius: 5 } }", ShapeHolder.class);
        String tson = writer.toTson(original);
        assertEquals("{ shape: !circle { radius: 5 } }", tson);
        assertEquals(original, reader.read(tson, ShapeHolder.class));
    }

    public sealed interface Signal permits Level, Pulse {
    }

    /** {@code HIGH} has a body, so it is an instance of an anonymous subclass of {@code Level}. */
    public enum Level implements Signal {
        LOW,
        HIGH {
            @Override
            public String toString() {
                return "high";
            }
        }
    }

    public record Pulse(int width) implements Signal {
    }

    public record SignalHolder(Signal signal) {
    }

    @Test
    void writeUnionMemberEnumConstantWithABodyAsItsEnum() throws DataBindException {
        SignalHolder original = new SignalHolder(Level.HIGH);
        String tson = writer.toTson(original);
        assertEquals("{ signal: !level \"HIGH\" }", tson);
        assertEquals(original, reader.read(tson, SignalHolder.class));
    }

    @Test
    void writeEnumConstantWithABodyAtTheRootAsItsEnum() {
        assertEquals("\"HIGH\"", writer.toTson(Level.HIGH));
    }

    @Test
    void writeUnionMemberWithExplicitTypenameUsesItVerbatim() throws DataBindException {
        NamedShapeHolder original = reader.read("{ shape: !sq { side: 2 } }", NamedShapeHolder.class);
        assertEquals("{ shape: !sq { side: 2 } }", writer.toTson(original));
    }

    public sealed interface Labelled permits Label {
    }

    @Transparent
    public record Label(String text) implements Labelled {
    }

    public record LabelledHolder(Labelled labelled) {
    }

    @Test
    void writeTransparentUnionMemberWritesNoTag() throws DataBindException {
        assertEquals("{ labelled: \"x\" }", writer.toTson(new LabelledHolder(new Label("x"))));
    }

    public static class LabelBridge implements DataBridge<String, Label> {
        @Override
        public String toData(Label label) {
            return label.text();
        }

        @Override
        public Label toObject(String text) {
            return new Label(text);
        }
    }

    /** Registered as an atom, {@code Label}'s descriptor is no transparent one; the class is still {@code @Transparent}. */
    @Test
    void writeTransparentUnionMemberRegisteredAsAnAtomWritesNoTag() throws DataBindException {
        DataBindContext context = DataBindContext.builder().registerAtom(Label.class, new LabelBridge()).build();
        assertEquals("{ labelled: \"x\" }", BundledLibraries.objectWriter(context)
                .toTson(new LabelledHolder(new Label("x"))));
    }

    @Test
    void writeUuidEmitsTypeRefAndRoundTrips() throws DataBindException {
        UuidHolder original = reader.read("{ value: !uuid 9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09 }", UuidHolder.class);
        String tson = writer.toTson(original);
        assertEquals("{ value: !uuid \"9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09\" }", tson);
        assertEquals(original, reader.read(tson, UuidHolder.class));
    }

    /**
     * The tag is the class's, never the value's: every {@code java.net.URI} is written {@code !iri_reference}, the atom
     * a read with no tag reads the class as, whichever narrower atom its text would satisfy.
     */
    @Test
    void writeUriNamesTheAtomTheClassIsReadAs() throws DataBindException {
        UriHolder absolute = new UriHolder(URI.create("https://example.com/a?x=1"));
        UriHolder relative = new UriHolder(URI.create("foo/bar?x=1"));

        assertEquals("{ value: !iri_reference \"https://example.com/a?x=1\" }", writer.toTson(absolute));
        assertEquals("{ value: !iri_reference \"foo/bar?x=1\" }", writer.toTson(relative));
        assertEquals(absolute, reader.read(writer.toTson(absolute), UriHolder.class));
        assertEquals(relative, reader.read(writer.toTson(relative), UriHolder.class));
    }

    /** A value beyond US-ASCII is written under the same tag, and reads back. */
    @Test
    void writeIriNamesTheAtomTheClassIsReadAs() throws DataBindException {
        UriHolder absolute = new UriHolder(URI.create("https://example.com/caf\u00E9"));
        UriHolder relative = new UriHolder(URI.create("caf\u00E9/men\u00FC"));

        assertEquals("{ value: !iri_reference \"https://example.com/caf\u00E9\" }", writer.toTson(absolute));
        assertEquals("{ value: !iri_reference \"caf\u00E9/men\u00FC\" }", writer.toTson(relative));
        assertEquals(absolute, reader.read(writer.toTson(absolute), UriHolder.class));
        assertEquals(relative, reader.read(writer.toTson(relative), UriHolder.class));
    }

    public record ReferenceHolder(SchemaReference value) {
    }

    /** The kernel's schema-reference atom has no name, so the value is written untagged, as its canonical text. */
    @Test
    void aSchemaReferenceIsWrittenUntaggedAndReadsBack() throws DataBindException {
        ReferenceHolder held = new ReferenceHolder(SchemaReference.parse("http://Example.COM/order.tn"));

        assertEquals("{ value: \"https://example.com/order.tn\" }", writer.toTson(held));
        assertEquals(held, reader.read(writer.toTson(held), ReferenceHolder.class));
    }

    @Test
    void writeIpv4UsesHostAddressNotToString() throws DataBindException {
        // Inet4Address#toString() prepends "/" -- confirmed empirically before writing AtomWriter;
        // this is the regression test for that exact gotcha.
        Ipv4Holder original = reader.read("{ value: !ipv4 192.168.0.1 }", Ipv4Holder.class);
        String tson = writer.toTson(original);
        assertEquals("{ value: !ipv4 \"192.168.0.1\" }", tson);
        assertEquals(original, reader.read(tson, Ipv4Holder.class));
    }

    @Test
    void writeIpv6UsesHostAddressNotToString() throws DataBindException {
        Ipv6Holder original = reader.read("{ value: !ipv6 \"2001:db8::1\" }", Ipv6Holder.class);
        String tson = writer.toTson(original);
        assertEquals(original, reader.read(tson, Ipv6Holder.class));
        assertTrue(tson.contains("!ipv6 \""), "expected a quoted !ipv6 value, got: " + tson);
        assertFalse(tson.contains("/"), "Inet6Address#toString()'s leading '/' must not leak through: " + tson);
    }

    @Test
    void writeBytesEmitsTheOnlyBuiltinTagAndRoundTrips() throws DataBindException {
        // Nothing to choose: !bytes is the only built-in name and it is base64. An alphabet is a schema's
        // to select, on the type (bytes_type.encoding), and a schemaless document has no type to carry one.
        BytesHolder original = reader.read("{ value: !bytes \"3q2+7w==\" }", BytesHolder.class);
        String tson = writer.toTson(original);
        assertEquals("{ value: !bytes \"3q2+7w==\" }", tson);
        assertArrayEquals(original.value(), reader.read(tson, BytesHolder.class).value());
    }

    public record Uint8Holder(int value) {
    }

    @Test
    void writeIntegerFamilyLosesItsExactWidthByDesign() throws DataBindException {
        // §5.6's !uint8 constrains the *range*, not the host representation -- once bound to a
        // plain int, nothing records that it was ever narrower than "some integer". A schemaless
        // writer has no annotation to reach for, the same reason a schemaless reader can't validate
        // a bare 42 against any width at all. Documented in toTson's own Javadoc, not just here.
        Uint8Holder h = reader.read("{ value: !uint8 42 }", Uint8Holder.class);
        assertEquals("{ value: 42 }", writer.toTson(h));
    }

    public record OptionalHolder(int required, Optional<String> nickname) {
    }

    @Test
    void writeOmitsAbsentOptionalFieldEntirely() throws DataBindException {
        OptionalHolder h = reader.read("{ required: 1 }", OptionalHolder.class);
        assertEquals("{ required: 1 }", writer.toTson(h));
    }

    @Test
    void writePresentOptionalFieldWritesTheUnwrappedValue() throws DataBindException {
        OptionalHolder h = reader.read("{ required: 1 nickname: \"Ada\" }", OptionalHolder.class);
        assertEquals("{ required: 1 nickname: \"Ada\" }", writer.toTson(h));
    }

    public record StringHolder(String value) {
    }

    @Test
    void writeStringEscapesQuotesAndBackslashes() throws DataBindException {
        StringHolder h = new StringHolder("a\"b\\c");
        String tson = writer.toTson(h);
        assertEquals("{ value: \"a\\\"b\\\\c\" }", tson);
        assertEquals(h, reader.read(tson, StringHolder.class));
    }

    @Test
    void writeNaNAndInfinityUseSpecialValueTokensNotJavaSpelling() throws DataBindException {
        // NumberGrammar's special-value form is spelled .nan/.inf/-.inf -- nothing like Java's own
        // Double.toString() (NaN/Infinity/-Infinity); confirmed empirically before writing this.
        assertEquals("{ value: .nan }", writer.toTson(new DoubleHolder(Double.NaN)));
        assertEquals("{ value: .inf }", writer.toTson(new DoubleHolder(Double.POSITIVE_INFINITY)));
        assertEquals("{ value: -.inf }", writer.toTson(new DoubleHolder(Double.NEGATIVE_INFINITY)));

        DoubleHolder h = reader.read(writer.toTson(new DoubleHolder(Double.NaN)), DoubleHolder.class);
        assertTrue(Double.isNaN(h.value()));
    }

    @Test
    void writeRationalComplexDurationRoundTripThroughDataBridges() throws DataBindException {
        DataBindContext fractionContext = DataBindContext.builder()
                .registerAtom(UserFraction.class, new UserFractionBridge()).build();
        TsonObjectReader fractionReader = BundledLibraries.objectReader(fractionContext);
        TsonObjectWriter fractionWriter = BundledLibraries.objectWriter(fractionContext);
        UserFractionHolder fraction = fractionReader.read("{ value: !rational \"2/3\" }", UserFractionHolder.class);
        String fractionTson = fractionWriter.toTson(fraction);
        assertEquals("{ value: !rational \"2/3\" }", fractionTson);
        assertEquals(fraction, fractionReader.read(fractionTson, UserFractionHolder.class));

        DataBindContext complexContext = DataBindContext.builder()
                .registerAtom(UserComplex.class, new UserComplexBridge()).build();
        TsonObjectReader complexReader = BundledLibraries.objectReader(complexContext);
        TsonObjectWriter complexWriter = BundledLibraries.objectWriter(complexContext);
        UserComplexHolder complex = complexReader.read("{ value: !complex 3+4i }", UserComplexHolder.class);
        // UserComplexBridge.toData() goes through BigDecimal.valueOf(double), which reflects
        // Double.toString()'s own canonical form -- "3.0", not "3" -- for a whole-number double.
        assertEquals("{ value: !complex \"3.0+4.0i\" }", complexWriter.toTson(complex));

        DataBindContext durationContext = DataBindContext.builder()
                .registerAtom(UserDuration.class, new UserDurationBridge()).build();
        TsonObjectReader durationReader = BundledLibraries.objectReader(durationContext);
        TsonObjectWriter durationWriter = BundledLibraries.objectWriter(durationContext);
        UserDurationHolder duration =
                durationReader.read("{ value: !duration PT4H5M6S }", UserDurationHolder.class);
        assertEquals("{ value: !duration \"PT4H5M6S\" }", durationWriter.toTson(duration));
    }

    // ── Full example, adapted from spec §2.1 ─────────────────────────────

    public record Address(String street, String city) {
    }

    public record FullOrder(int orderId, Customer customer, List<Point> items, Optional<Address> shipping) {
    }

    @Test
    void reasonablyFullDocument() throws DataBindException {
        FullOrder order = reader.read("""
                {
                  orderId: 1042
                  customer: { name: "Ada Lovelace" email: "ada@example.com" }
                  items: [ { x: 1 y: 2 } { x: 3 y: 4 } ]
                  shipping: { street: "12 Byron Rd" city: London }
                }
                """, FullOrder.class);

        assertEquals(1042, order.orderId());
        assertEquals("Ada Lovelace", order.customer().name());
        assertEquals(2, order.items().size());
        assertEquals("12 Byron Rd", order.shipping().orElseThrow().street());
        assertEquals("London", order.shipping().orElseThrow().city());
    }
}
