package io.ltr8.tson;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.ReadException;
import io.ltr8.tson.temporal.TsonTemporal;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * temporal.tn is a library a processor is composed with, not one of the standard libraries: {@link Tson#of} serves
 * neither its document nor its built-in names, and a {@code Tson} built with {@link TsonTemporal#LIBRARY} serves
 * both.
 */
class TemporalCompositionTest {

    private static final String SCHEMA = """
            !!id:"https://example.test/launch.tn"
            !!import:"https://tson.io/2027/41/m/core.tn"
            !!import:"https://tson.io/2027/41/m/temporal.tn"
            !schema { launch => { on: date } }
            """;

    public record Stamp(LocalDate on) {
    }

    @Test
    void aTsonOfTheStandardLibrariesRefusesASchemaImportingTemporalTn() {
        List<Diagnostic> problems = standardOnly().validateSchema(SCHEMA);

        assertEquals(1, problems.size(), problems.toString());
        assertEquals(Diagnostic.Code.SCHEMA_NOT_PERMITTED, problems.getFirst().code());
        assertEquals(TsonTemporal.ID, problems.getFirst().actual());
    }

    @Test
    void aTsonBuiltWithTheLibraryLoadsASchemaImportingTemporalTn() {
        Tson tson = BundledTson.builder().build();

        assertEquals(List.of(), tson.validateSchema(SCHEMA));
        assertEquals(List.of(), tson.validate("!!import:\"https://example.test/launch.tn\"\n!launch { on: 2026-01-15 }"));
        assertEquals(1, tson.validate("!!import:\"https://example.test/launch.tn\"\n!launch { on: 2026-02-30 }").size());
    }

    @Test
    void aSchemalessDateIsAnUnknownTypeWithoutTheLibrary() {
        List<Diagnostic> problems = standardOnly().validate("!date 2026-01-15");

        assertEquals(1, problems.size(), problems.toString());
        assertEquals(Diagnostic.Code.UNKNOWN_TYPE_REF, problems.getFirst().code());
        assertThrows(ReadException.class, () -> standardOnly().treeReader().read("!date 2026-01-15"));
        assertThrows(ReadException.class,
                () -> standardOnly().objectReader().read("{ on: !date 2026-01-15 }", Stamp.class));
    }

    @Test
    void aSchemalessDateIsReadWithTheLibrary() {
        Tson tson = BundledTson.of();

        assertEquals(List.of(), tson.validate("!date 2026-01-15"));
        assertEquals("2026-01-15", tson.treeReader().read("!date 2026-01-15").toString());
        assertEquals(new Stamp(LocalDate.of(2026, 1, 15)),
                tson.objectReader().read("{ on: !date 2026-01-15 }", Stamp.class));
        assertTrue(tson.objectWriter().toTson(new Stamp(LocalDate.of(2026, 1, 15))).contains("2026-01-15"));
    }
    /** A processor over the standard libraries alone, which do not hold temporal.tn. */
    private static Tson standardOnly() {
        return Tson.builder().libraries(BundledLibraries.STANDARD.subList(1, BundledLibraries.STANDARD.size())).build();
    }
}
