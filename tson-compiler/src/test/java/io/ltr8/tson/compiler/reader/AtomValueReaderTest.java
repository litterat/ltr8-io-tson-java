package io.ltr8.tson.compiler.reader;

import io.ltr8.tson.compiler.TestDocuments;
import io.ltr8.tson.compiler.TsonCompiledSchema;
import io.ltr8.tson.compiler.TsonSchemaCompiler;
import io.ltr8.tson.compiler.resolver.KernelBootstrapResolver;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.bundled.WithTemporal;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.number.Rational;
import io.ltr8.tson.schema.binary.BytesType;
import io.ltr8.tson.temporal.schema.DateTimeType;
import io.ltr8.tson.temporal.schema.DateType;
import io.ltr8.tson.schema.numeric.DecimalType;
import io.ltr8.tson.temporal.schema.DurationType;
import io.ltr8.tson.schema.numeric.FloatType;
import io.ltr8.tson.schema.numeric.RationalType;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.RecordField;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.tson.temporal.schema.TimeType;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.net.UuidType;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.compiler.AsLinked;
import org.junit.jupiter.api.Test;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Real data text, for each atom-family body of the schema model -- one small {@code holder}
 * record per family, reusing the exact literal each family's own {@code atom} test already proved
 * valid, read through the real compiled reader (not by
 * constructing a {@code TokenValue} directly). Dispatch to the right {@link AtomTypeReader}
 * constant happens automatically, keyed by each body's own {@code @Typename} (see {@link
 * ValueReaderFactoryRegistry}'s own registration table) -- so a real wiring mistake (e.g.
 * registering under the wrong constructor name, as {@link BytesType}'s own {@code "binary"}-not-
 * {@code "binary_type"} naming invites) would only show up here, not in the underlying {@code atom}
 * reader's own tests.
 */
class AtomValueReaderTest {

    private static final TsonSchemaRegistry TEMPORAL =
            new TsonSchemaRegistry(ProcessorConfig.defaults(), WithTemporal.LIBRARIES);

    private static Object readValue(Top atomBody, String source) {
        Top atomEntry = atomBody;
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("field", atomEntry);
        entries.put("holder", RecordBody.of(RecordBody.fieldMap(Map.entry("value",
                RecordField.required(TypeRef.of("field"))))));
        TsonResolvedSchema schema = new TsonResolvedSchema("https://example.test/s.tn",
                List.of(), entries);
        // In a registry over temporal.tn too, since its families are among those read here.
        TsonSchema linkedSchema = AsLinked.of(schema, TEMPORAL);
        TsonCompiledSchema compiled = TsonSchemaCompiler.compile(linkedSchema, ValueReaderFactoryRegistry.tree());

        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) Dom.of((TsonValue) compiled.get("holder")
                .read(TestDocuments.document(source)));
        return result.get("value");
    }

    @Test
    void text() {
        assertEquals("hello", readValue(TextType.UNCONSTRAINED, "{ value: hello }"));
    }

    @Test
    void decimal() {
        assertEquals(new java.math.BigDecimal("199.90"), readValue(DecimalType.UNCONSTRAINED, "{ value: 199.90 }"));
    }

    @Test
    void floatType() {
        assertEquals(199.90, (double) readValue(FloatType.FLOAT64, "{ value: 199.90 }"), 0.0001);
    }

    @Test
    void rational() {
        // "/" isn't a valid bare-token character in TSON's own grammar -- real data quotes it.
        Rational expected = new Rational(
                java.math.BigInteger.valueOf(2), java.math.BigInteger.valueOf(3));
        assertEquals(expected, readValue(RationalType.UNCONSTRAINED, "{ value: \"2/3\" }"));
    }

    @Test
    void uuid() {
        assertEquals(java.util.UUID.fromString("9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09"),
                readValue(UuidType.UNCONSTRAINED, "{ value: 9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09 }"));
    }

    @Test
    void binary() {
        byte[] expected = "Man".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(java.util.Arrays.toString(expected),
                java.util.Arrays.toString((byte[]) readValue(BytesType.UNCONSTRAINED, "{ value: TWFu }")));
    }

    @Test
    void date() {
        assertEquals(java.time.LocalDate.of(2025, 3, 13), readValue(DateType.UNCONSTRAINED, "{ value: 2025-03-13 }"));
    }

    @Test
    void time() {
        // ":" is a structural character (field syntax) -- not valid inside a bare token either.
        assertEquals(java.time.OffsetTime.parse("10:15:30Z"), readValue(TimeType.UNCONSTRAINED, "{ value: \"10:15:30Z\" }"));
    }

    @Test
    void dateTime() {
        assertEquals(java.time.OffsetDateTime.parse("2025-03-13T10:15:30Z"),
                readValue(DateTimeType.UNCONSTRAINED, "{ value: \"2025-03-13T10:15:30Z\" }"));
    }

    @Test
    void duration() {
        assertEquals(java.time.Duration.ofMinutes(90), readValue(DurationType.UNCONSTRAINED, "{ value: PT1H30M }"));
    }

    @Test
    void identifier() {
        assertEquals("order_id", readValue(IdentifierType.IDENTIFIER, "{ value: order_id }"));
    }

    /**
     * {@code iri_type}/{@code regex_type} are the one known exception discussed in {@link
     * AtomTypeReader}'s own Javadoc -- their RFC citation is a *schema-composed* default that
     * generic binding can't fill in during schema *resolution*, so {@code KernelBootstrapResolver} hand-
     * picks their binding instead. That gap is upstream of this layer entirely: by the time the
     * real {@code iri}/{@code regex} entries reach here, their constraints are already correctly
     * filled in, so reading real *data* against them works exactly like every other family --
     * confirmed here against the real resolved entries, not a hand-built stand-in.
     */
    @Test
    void iriUsesTheRealMetaKernelResolvedEntryIncludingItsSchemaComposedRfcCitation() {
        TsonResolvedSchema metaKernel = KernelBootstrapResolver.kernelSchema();
        Map<String, Object> result = readAgainstRealEntry("iri", metaKernel.entries().get("iri"),
                "{ value: \"https://example.com/a/b?x=1#frag\" }");

        assertEquals(io.ltr8.internet.Iri.parse("https://example.com/a/b?x=1#frag", io.ltr8.internet.Iri.Grammar.IRI),
                result.get("value"));
    }

    @Test
    void regexUsesTheRealMetaKernelResolvedEntryIncludingItsSchemaComposedRfcCitation() {
        TsonResolvedSchema metaKernel = KernelBootstrapResolver.kernelSchema();
        Map<String, Object> result = readAgainstRealEntry("regex", metaKernel.entries().get("regex"),
                "{ value: \"[a-z]+\" }");

        assertEquals("[a-z]+", result.get("value"));
    }

    private static Map<String, Object> readAgainstRealEntry(String typeName, Top realEntry, String source) {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put(typeName, realEntry);
        entries.put("holder", RecordBody.of(RecordBody.fieldMap(Map.entry("value",
                RecordField.required(TypeRef.of(typeName))))));
        TsonResolvedSchema schema = new TsonResolvedSchema("https://example.test/s.tn",
                List.of(), entries);
        TsonSchema linkedSchema = AsLinked.of(schema);
        TsonCompiledSchema compiled = TsonSchemaCompiler.compile(linkedSchema, ValueReaderFactoryRegistry.tree());

        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) Dom.of((TsonValue) compiled.get("holder")
                .read(TestDocuments.document(source)));
        return result;
    }
}
