package io.ltr8.tson;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ReadException;
import io.ltr8.tson.binary.TsonBinary;
import io.ltr8.tson.compiler.TsonSchemaParser;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.numeric.TsonNumeric;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A processor built over the kernel alone has no integer type, which is numeric.tn's ([TSON-SCHEMA] §9): a number
 * with no type annotation still resolves by base type resolution ([TSON-DATA] §4), and a count is the kernel's own.
 * Nor has it {@code bytes}, which is binary.tn's: a quoted token is text, and no host class reads octets from one.
 */
class KernelOnlyProcessorTest {

    private static final Tson KERNEL = Tson.builder().build();

    public record Longs(long n) {
    }

    public record Ints(int n) {
    }

    public record Bigs(BigInteger n) {
    }

    public record Tally(long n) {
    }

    public record Payload(byte[] payload) {
    }

    public record Doubles(double n) {
    }

    public record Decimals(BigDecimal n) {
    }

    @Test
    void aNumberWithNoAnnotationResolvesByItsToken() {
        assertEquals(List.of(), KERNEL.validate("42"));
        assertEquals(BigInteger.valueOf(42), KERNEL.treeReader().read("42").asBigInteger().orElseThrow());
    }

    @Test
    void aFractionOrAnExponentWithNoAnnotationResolvesByItsToken() {
        assertEquals(List.of(), KERNEL.validate("1.5"));
        assertEquals(List.of(), KERNEL.validate("1e3"));
        assertEquals(new BigDecimal("1.5"), KERNEL.treeReader().read("1.5").asBigDecimal().orElseThrow());
        assertEquals(new BigDecimal("1e3"), KERNEL.treeReader().read("1e3").asBigDecimal().orElseThrow());
    }

    @Test
    void theIntegerNamesAreOutsideItsVocabulary() {
        for (String data : List.of("!integer 42", "!int64 42", "!int32 42")) {
            List<Diagnostic> problems = KERNEL.validate(data);
            assertEquals(List.of(Diagnostic.Code.UNKNOWN_TYPE_REF), problems.stream().map(Diagnostic::code).toList(),
                    data);
        }
        assertTrue(Tson.builder().library(TsonNumeric.LIBRARY).build()
                .validate("!int64 42").isEmpty());
    }

    @Test
    void theBytesNameIsOutsideItsVocabulary() {
        assertEquals(List.of(Diagnostic.Code.UNKNOWN_TYPE_REF),
                KERNEL.validate("!bytes \"AQID\"").stream().map(Diagnostic::code).toList());
        assertEquals("AQID", KERNEL.treeReader().read("\"AQID\"").asString().orElseThrow());
        assertArrayEquals(new byte[] {1, 2, 3}, Tson.builder().library(TsonBinary.LIBRARY).build().treeReader()
                .read("!bytes \"AQID\"").as(byte[].class).orElseThrow());
    }

    @Test
    void aSchemalessBindReadsNoOctetsFromText() {
        assertThrows(ReadException.class,
                () -> KERNEL.objectReader().readWithoutSchema("{ payload: \"AQID\" }", Payload.class));
        assertArrayEquals(new byte[] {1, 2, 3}, Tson.builder().library(TsonBinary.LIBRARY).build().objectReader()
                .readWithoutSchema("{ payload: \"AQID\" }", Payload.class).payload());
    }

    @Test
    void aSchemalessBindReadsANumberIntoAnIntegerHostClass() {
        assertEquals(new Longs(42), KERNEL.objectReader().readWithoutSchema("{ n: 42 }", Longs.class));
        assertEquals(new Ints(42), KERNEL.objectReader().readWithoutSchema("{ n: 42 }", Ints.class));
        assertEquals(new Bigs(new BigInteger("123456789012345678901234567890")),
                KERNEL.objectReader().readWithoutSchema("{ n: 123456789012345678901234567890 }", Bigs.class));
    }

    @Test
    void aSchemalessBindReadsANumberIntoAnApproximateOrADecimalHostClass() {
        assertEquals(new Doubles(42), KERNEL.objectReader().readWithoutSchema("{ n: 42 }", Doubles.class));
        assertEquals(new Doubles(1.5), KERNEL.objectReader().readWithoutSchema("{ n: 1.5 }", Doubles.class));
        assertEquals(new Decimals(new BigDecimal("42")),
                KERNEL.objectReader().readWithoutSchema("{ n: 42 }", Decimals.class));
        assertEquals(new Decimals(new BigDecimal("1.5")),
                KERNEL.objectReader().readWithoutSchema("{ n: 1.5 }", Decimals.class));
    }

    @Test
    void aCountFieldBindsToALong() {
        String schema = """
                !!id:"https://example.test/tally.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { tally => { n: meta.count } }
                """;
        Tson tson = Tson.builder().library(TsonLibrary.of("https://example.test/tally.tn",
                new TsonSchemaParser(schema).contentHash().orElseThrow(), () -> schema)
                .binds("tally", Tally.class).build()).build();
        String header = "!!import:\"https://example.test/tally.tn\"\n";

        assertEquals(new Tally(Long.MAX_VALUE),
                tson.objectReader().read(header + "!tally { n: 9223372036854775807 }", Tally.class));
        assertThrows(ReadException.class,
                () -> tson.objectReader().read(header + "!tally { n: 9223372036854775808 }", Tally.class));
        assertThrows(ReadException.class, () -> tson.objectReader().read(header + "!tally { n: -1 }", Tally.class));
    }
}
