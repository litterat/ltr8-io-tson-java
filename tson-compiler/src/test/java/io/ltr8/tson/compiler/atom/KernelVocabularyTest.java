package io.ltr8.tson.compiler.atom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.internet.Iri;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.binary.TsonBinary;
import io.ltr8.tson.binary.schema.BytesType;
import io.ltr8.tson.internet.TsonInternet;
import io.ltr8.tson.internet.schema.IriType;
import io.ltr8.tson.numeric.TsonNumeric;
import io.ltr8.tson.numeric.schema.IntegerType;
import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.parser.SchemaReferenceParser;
import io.ltr8.tson.schema.meta.CountType;
import io.ltr8.tson.schema.meta.SchemaReferenceType;
import java.math.BigInteger;
import java.net.URI;
import java.nio.ByteBuffer;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The kernel's atoms count and read schema references; the integer family is numeric.tn's, the bytes family binary.tn's
 * and the IRI family net.tn's ([TSON-SCHEMA] §9).
 */
class KernelVocabularyTest {

    private static final AtomVocabulary KERNEL = AtomVocabulary.of(List.of(TsonKernel.LIBRARY.atoms()));

    private static final AtomVocabulary WITH_BINARY = AtomVocabulary.of(
            List.of(TsonKernel.LIBRARY.atoms(), TsonBinary.LIBRARY.atoms()));

    private static final AtomVocabulary WITH_NUMERIC = AtomVocabulary.of(
            List.of(TsonKernel.LIBRARY.atoms(), TsonNumeric.LIBRARY.atoms()));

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

    @Test
    void theKernelReadsTheFamilyAndNetTnReadsTheIris() {
        AtomVocabulary kernel = AtomVocabulary.of(List.of(TsonKernel.LIBRARY.atoms()));
        assertSame(SchemaReferenceParser.INSTANCE, kernel.forBody(SchemaReferenceType.UNCONSTRAINED).orElseThrow());
        assertTrue(kernel.forStringContent(SchemaReference.class).isPresent());
        assertTrue(kernel.forName("iri").isEmpty() && kernel.forName("iri_reference").isEmpty(),
                "the kernel names no IRI");
        assertTrue(kernel.forBody(IriType.REFERENCE).isEmpty() && kernel.forStringContent(Iri.class).isEmpty()
                && kernel.forStringContent(URI.class).isEmpty(), "the IRI family is no kernel family");

        AtomVocabulary net = AtomVocabulary.of(List.of(TsonKernel.LIBRARY.atoms(), TsonInternet.LIBRARY.atoms()));
        assertEquals(net.forBody(IriType.IRI).orElseThrow(), net.forName("iri").orElseThrow());
        assertEquals(net.forName("iri_reference").orElseThrow(), net.forBody(IriType.REFERENCE).orElseThrow());
        assertTrue(net.forStringContent(Iri.class).isPresent() && net.forStringContent(URI.class).isPresent());
    }
}
