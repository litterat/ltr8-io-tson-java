package io.ltr8.tson.atom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.atom.parser.IntegerParser;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.meta.CountType;
import io.ltr8.tson.schema.numeric.IntegerType;
import java.math.BigInteger;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The kernel's atoms count, and the integer family is numeric.tn's ([TSON-SCHEMA] §9). */
class KernelAtomsTest {

    private static final AtomVocabulary KERNEL = AtomVocabulary.of(List.of(StandardLibraries.META.atoms()));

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
        assertEquals(IntegerParser.UNCONSTRAINED, WITH_NUMERIC.forBody(IntegerType.UNCONSTRAINED).orElseThrow());
        assertEquals(IntegerParser.UNCONSTRAINED, WITH_NUMERIC.forNumberContent(BigInteger.class).orElseThrow());
        assertTrue(WITH_NUMERIC.forName("int64").isPresent());
    }
}
