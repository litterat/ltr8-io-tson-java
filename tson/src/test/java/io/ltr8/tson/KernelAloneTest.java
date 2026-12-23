package io.ltr8.tson;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ReadException;
import io.ltr8.tson.schema.TsonKernel;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** A {@code Tson} built naming no library holds the kernel and nothing else: no list is composed on its behalf. */
class KernelAloneTest {

    private static final Tson KERNEL = Tson.builder().build();

    @Test
    void itHoldsTheKernelAlone() {
        assertEquals(List.of(TsonKernel.LIBRARY), KERNEL.schemaRegistry().libraries());
    }

    /** {@code integer} is numeric.tn's, a document this processor does not serve. */
    @Test
    void aSchemaNamingIntegerIsRefused() {
        List<Diagnostic> problems = KERNEL.validateSchema("""
                !!id:"https://example.test/kernel-alone-integer.tn"
                !!import:"https://tson.io/2027/41/m/numeric.tn"
                !schema { row => { n: integer } }
                """);

        assertEquals(1, problems.size(), problems.toString());
        assertEquals(Diagnostic.Code.SCHEMA_NOT_PERMITTED, problems.getFirst().code());
        assertEquals("https://tson.io/2027/41/m/numeric.tn", problems.getFirst().actual());
    }

    @Test
    void aSchemalessUuidIsAnUnknownType() {
        String uuid = "!uuid 9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09";
        List<Diagnostic> problems = KERNEL.validate(uuid);

        assertEquals(1, problems.size(), problems.toString());
        assertEquals(Diagnostic.Code.UNKNOWN_TYPE_REF, problems.getFirst().code());
        assertThrows(ReadException.class, () -> KERNEL.treeReader().read(uuid));
    }

    @Test
    void aSchemaOverTheKernelAloneReads() {
        Tson tson = Tson.builder().build();
        tson.resolve("""
                !!id:"https://example.test/kernel-alone.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { person => { name: text  admin?: boolean ~ false } }
                """);
        String ada = "!!import:\"https://example.test/kernel-alone.tn\"\n!person { name: \"Ada\" }";

        assertEquals(List.of(), tson.validate(ada));
        assertEquals("Ada", tson.treeReader().read(ada).get("name").asString().orElseThrow());
        assertEquals(1, tson.validate("!!import:\"https://example.test/kernel-alone.tn\"\n!person { admin: true }").size());
    }
}
