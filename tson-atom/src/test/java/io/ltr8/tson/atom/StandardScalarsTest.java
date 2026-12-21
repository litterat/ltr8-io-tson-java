package io.ltr8.tson.atom;

import io.ltr8.tson.base.bind.AtomContext;
import io.ltr8.tson.schema.TsonLibrary;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The standard libraries state, between them, every scalar a consumer's context is given by default. */
class StandardScalarsTest {

    @Test
    void theStandardLibrariesScalarsAreTheHostTypesAConsumerContextRegisters() {
        Set<Class<?>> scalars = new HashSet<>();
        for (TsonLibrary library : StandardLibraries.ALL) {
            scalars.addAll(library.scalars());
        }

        assertEquals(Set.copyOf(AtomContext.hostTypes()), scalars);
    }
}
