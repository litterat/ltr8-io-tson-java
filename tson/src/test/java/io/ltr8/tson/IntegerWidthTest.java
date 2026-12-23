package io.ltr8.tson;

import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.compiler.TsonCompiledSchema;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A width's range is judged by bit length, so any {@code bits} a schema states loads and reads: a range is never
 * materialised, at load ({@code IntegerType}'s coherence and narrowing) or at read ({@code IntegerParser}).
 */
class IntegerWidthTest {

    private static final String WIDE = """
            !!id:"https://example.test/wide.tn"
            !!import:"https://tson.io/2027/41/m/numeric.tn"
            !schema {
              wide       => !integer ^ { size: { bits: 3000000000  signed: true } }
              wide_plain => !integer ^ { size: { bits: 3000000000  signed: false } }
              byte_ish   => !integer ^ { size: { bits: 8  signed: true } }
            }
            """;

    /** A three-billion-bit width loads, and a value reads against it in either signedness. */
    @Test
    void aSchemaWithAHugeWidthLoadsAndReads() {
        assertEquals(List.of(), BundledTson.of(ProcessorConfig.defaults()).validateSchema(WIDE));
        Tson tson = BundledTson.of(ProcessorConfig.defaults());
        TsonCompiledSchema compiled = tson.treeRegistry().compile(tson.resolve(WIDE));

        TsonValue wide = (TsonValue) compiled.get("wide").read(TestDocuments.document("-123456789012345678901234567890"));
        assertEquals(new BigInteger("-123456789012345678901234567890"), wide.asBigInteger().orElseThrow());
        assertTrue(compiled.get("wide_plain").read(TestDocuments.document("42")) instanceof TsonValue);
        assertThrows(RuntimeException.class, () -> compiled.get("wide_plain").read(TestDocuments.document("-1")));
        assertThrows(RuntimeException.class, () -> compiled.get("byte_ish").read(TestDocuments.document("128")));
        assertTrue(compiled.get("byte_ish").read(TestDocuments.document("-128")) instanceof TsonValue);
    }

    /**
     * Widening one wide width to a wider one is refused exactly as widening {@code int8} to {@code int16} is: two
     * widths are compared by their bits, however many.
     */
    @Test
    void wideningAWideWidthIsRefused() {
        List<?> problems = BundledTson.of(ProcessorConfig.defaults()).validateSchema("""
                !!id:"https://example.test/wider.tn"
                !!import:"https://tson.io/2027/41/m/numeric.tn"
                !schema {
                  w5000 => !integer ^ { size: { bits: 5000  signed: false } }
                  w6000 => !w5000 ^ { size: { bits: 6000  signed: false } }
                }
                """);
        assertFalse(problems.isEmpty(), "a 6000-bit width widens a 5000-bit one");
        assertTrue(problems.toString().contains("wider than the source's own"), problems::toString);
    }

    /** A stated bound outside a wide width is incoherent, judged without building the width's ceiling. */
    @Test
    void aBoundOutsideAWideWidthIsIncoherent() {
        List<?> problems = BundledTson.of(ProcessorConfig.defaults()).validateSchema("""
                !!id:"https://example.test/outside.tn"
                !!import:"https://tson.io/2027/41/m/numeric.tn"
                !schema {
                  w => !numeric.integer_type { size: { bits: 5000  signed: false }  max: -1 }
                }
                """);
        assertFalse(problems.isEmpty(), "max -1 leaves nothing of an unsigned width");
    }

    /**
     * {@code bits} is numeric.tn's own {@code integer}, not the kernel's {@code meta.count}: it takes an integer's
     * spellings and any magnitude, and a width below one bit is the coherence check's to refuse.
     */
    @Test
    void aWidthIsAnIntegerAboveZero() {
        String schema = """
                !!id:"https://example.test/spelled.tn"
                !!import:"https://tson.io/2027/41/m/numeric.tn"
                !schema {
                  based => !integer ^ { size: { bits: 0x40  signed: true } }
                  vast  => !integer ^ { size: { bits: 9223372036854775808  signed: false } }
                }
                """;
        assertEquals(List.of(), BundledTson.of(ProcessorConfig.defaults()).validateSchema(schema));
        Tson tson = BundledTson.of(ProcessorConfig.defaults());
        TsonCompiledSchema compiled = tson.treeRegistry().compile(tson.resolve(schema));
        assertTrue(compiled.get("based").read(TestDocuments.document("9223372036854775807")) instanceof TsonValue);
        assertThrows(RuntimeException.class,
                () -> compiled.get("based").read(TestDocuments.document("9223372036854775808")));

        for (String bits : List.of("0", "-8")) {
            List<?> problems = BundledTson.of(ProcessorConfig.defaults()).validateSchema("""
                    !!id:"https://example.test/none.tn"
                    !!import:"https://tson.io/2027/41/m/numeric.tn"
                    !schema { none => !integer ^ { size: { bits: %s  signed: true } } }
                    """.formatted(bits));
            assertTrue(problems.toString().contains("is not a width above zero"), problems::toString);
        }
    }
}
