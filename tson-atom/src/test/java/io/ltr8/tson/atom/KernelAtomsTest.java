package io.ltr8.tson.atom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.binary.schema.BytesType;
import io.ltr8.tson.numeric.schema.IntegerType;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.meta.CountType;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The kernel's atoms count, the integer family is numeric.tn's and the bytes family binary.tn's ([TSON-SCHEMA] §9). */
class KernelAtomsTest {

    private static final AtomVocabulary KERNEL = AtomVocabulary.of(List.of(StandardLibraries.META.atoms()));

    private static final AtomVocabulary WITH_BINARY = AtomVocabulary.of(
            List.of(StandardLibraries.META.atoms(), StandardLibraries.BINARY.atoms()));

    private static final AtomVocabulary WITH_NUMERIC = AtomVocabulary.of(
            List.of(StandardLibraries.META.atoms(), StandardLibraries.NUMERIC.atoms()));

    @Test
    void aKernelOnlyVocabularyReadsCountsAndNoInteger() {
        assertTrue(KERNEL.family(CountType.class).isPresent());
        assertTrue(KERNEL.family(IntegerType.class).isEmpty());
        assertTrue(KERNEL.forBody(IntegerType.UNCONSTRAINED).isEmpty());
        for (Class<?> host : List.of(BigInteger.class, long.class, Long.class, int.class)) {
            assertTrue(KERNEL.forTypedPosition(host).isEmpty(), host::getName);
        }
        for (String name : List.of("integer", "int64", "int32")) {
            assertTrue(KERNEL.forName(name).isEmpty(), name);
        }
    }

    @Test
    void numericDeclaresTheIntegerFamilyAndItsHostClasses() {
        assertTrue(WITH_NUMERIC.family(IntegerType.class).isPresent());
        AtomType<?> integer = WITH_NUMERIC.forBody(IntegerType.UNCONSTRAINED).orElseThrow();
        assertEquals(BigInteger.TEN.pow(30), integer.read("1" + "0".repeat(30)));
        assertEquals(integer, WITH_NUMERIC.forNumberContent(BigInteger.class).orElseThrow());
        assertTrue(WITH_NUMERIC.forName("int64").isPresent());
    }

    @Test
    void aKernelOnlyVocabularyReadsNoBytes() {
        assertTrue(KERNEL.family(BytesType.class).isEmpty());
        assertTrue(KERNEL.forBody(BytesType.UNCONSTRAINED).isEmpty());
        assertTrue(KERNEL.forName("bytes").isEmpty());
        assertTrue(KERNEL.forTypedPosition(byte[].class).isEmpty());
        assertTrue(KERNEL.forStringContent(byte[].class).isEmpty());
        assertTrue(!KERNEL.writes().containsKey(byte[].class));
        byte[] octets = {1, 2, 3};
        assertSame(octets, KERNEL.identity(octets));
    }

    @Test
    void binaryDeclaresTheBytesFamilyItsNameAndItsHostClass() {
        assertTrue(WITH_BINARY.family(BytesType.class).isPresent());
        byte[] read = (byte[]) WITH_BINARY.forName("bytes").orElseThrow().read("AQID");
        assertEquals(ByteBuffer.wrap(new byte[] {1, 2, 3}), WITH_BINARY.identity(read));
        assertTrue(WITH_BINARY.forTypedPosition(byte[].class).isPresent());
        assertTrue(WITH_BINARY.writes().containsKey(byte[].class));
    }
}
