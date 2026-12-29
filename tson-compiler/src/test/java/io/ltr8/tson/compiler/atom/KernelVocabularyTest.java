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
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.meta.CountType;
import io.ltr8.tson.schema.meta.SchemaReferenceType;
import java.math.BigInteger;
import java.net.URI;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Optional;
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
        assertTrue(KERNEL.constructor(CountType.class).isPresent());
        assertTrue(KERNEL.constructor(IntegerType.class).isEmpty());
        for (String name : List.of("integer", "int64", "int32")) {
            assertTrue(KERNEL.instance(name).isEmpty(), name);
        }
    }

    @Test
    void numericDeclaresTheIntegerFamilyAndItsHostClasses() {
        var integer = WITH_NUMERIC.constructor(IntegerType.class).orElseThrow().construct(IntegerType.UNCONSTRAINED);
        assertEquals(BigInteger.TEN.pow(30), integer.read("1" + "0".repeat(30)));
        assertEquals(Optional.of("integer"), WITH_NUMERIC.atomReading(BigInteger.class).orElseThrow().name());
        assertTrue(WITH_NUMERIC.instance("int64").isPresent());
    }

    @Test
    void aKernelOnlyVocabularyReadsNoBytes() {
        assertTrue(KERNEL.constructor(BytesType.class).isEmpty());
        assertTrue(KERNEL.instance("bytes").isEmpty());
        assertTrue(KERNEL.atomReading(byte[].class).isEmpty());
        assertTrue(KERNEL.atomWriting(byte[].class).isEmpty());
        byte[] octets = {1, 2, 3};
        assertSame(octets, KERNEL.identity(octets));
    }

    @Test
    void binaryDeclaresTheBytesFamilyItsNameAndItsHostClass() {
        assertTrue(WITH_BINARY.constructor(BytesType.class).isPresent());
        byte[] read = (byte[]) WITH_BINARY.instance("bytes").orElseThrow().read("AQID");
        assertEquals(ByteBuffer.wrap(new byte[] {1, 2, 3}), WITH_BINARY.identity(read));
        assertEquals(Optional.of("bytes"), WITH_BINARY.atomReading(byte[].class).orElseThrow().name());
        assertEquals(Optional.of("bytes"), WITH_BINARY.atomWriting(byte[].class).orElseThrow().name());
    }

    @Test
    void theKernelReadsTheFamilyAndNetTnReadsTheIris() {
        AtomVocabulary kernel = AtomVocabulary.of(List.of(TsonKernel.LIBRARY.atoms()));
        assertEquals(SchemaReference.class, kernel.constructor(SchemaReferenceType.class).orElseThrow()
                .construct(SchemaReferenceType.UNCONSTRAINED).naturalType());
        assertEquals(Optional.empty(), kernel.atomReading(SchemaReference.class).orElseThrow().name());
        assertEquals(Optional.empty(), kernel.atomWriting(SchemaReference.class).orElseThrow().name());
        assertTrue(kernel.instance("iri").isEmpty() && kernel.instance("iri_reference").isEmpty(),
                "the kernel names no IRI");
        assertTrue(kernel.constructor(IriType.class).isEmpty() && kernel.atomReading(Iri.class).isEmpty()
                && kernel.atomReading(URI.class).isEmpty(), "the IRI family is no kernel family");

        AtomVocabulary net = AtomVocabulary.of(List.of(TsonKernel.LIBRARY.atoms(), TsonInternet.LIBRARY.atoms()));
        assertTrue(net.constructor(IriType.class).isPresent());
        assertEquals(IriType.IRI, net.instance("iri").orElseThrow().definition());
        assertEquals(IriType.REFERENCE, net.instance("iri_reference").orElseThrow().definition());
        for (Class<?> host : List.of(Iri.class, URI.class)) {
            assertEquals(Optional.of("iri_reference"), net.atomReading(host).orElseThrow().name());
            assertEquals(Optional.of("iri_reference"), net.atomWriting(host).orElseThrow().name());
        }
    }
}
