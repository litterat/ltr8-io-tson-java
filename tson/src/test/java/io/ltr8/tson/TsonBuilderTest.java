package io.ltr8.tson;

import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.SchemaFetchException;
import io.ltr8.tson.base.policy.TokenPolicy;
import io.ltr8.tson.compiler.TsonCompiledVocabularyRegistry;
import io.ltr8.tson.compiler.TsonSchemaParser;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.temporal.TsonTemporal;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.bundled.BundledTson;
import io.ltr8.tson.numeric.TsonNumeric;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A {@code Tson} serves the libraries it is built over, each after those it imports, and no others. */
class TsonBuilderTest {

    private static final String SHAPES_ID = "https://example.test/lib/shapes.tn";

    private static final String SHAPES = """
            !!id:"https://example.test/lib/shapes.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !schema
            {
              point => { x: meta.count  y: meta.count }
              label => { text: text  at: point }
            }
            """;

    private static TsonLibrary library(String text) {
        return TsonLibrary.of(new TsonSchemaParser(text).parseSchemaDocument().id().orElseThrow(),
                new TsonSchemaParser(text).contentHash().orElseThrow(), () -> text).build();
    }

    private static final String IMPORTS_TEMPORAL = """
            !!id:"https://example.test/meeting.tn"
            !!import:"https://tson.io/2027/41/m/temporal.tn"
            !schema
            {
              meeting => { on: date }
            }
            """;

    @Test
    void aSchemaImportingALibraryTheTsonWasNotBuiltOverIsRefused() {
        Tson numericOnly = Tson.builder().library(TsonNumeric.LIBRARY).build();

        assertFalse(numericOnly.validateSchema(IMPORTS_TEMPORAL).isEmpty());
        assertTrue(numericOnly.schemaRegistry().get(TsonTemporal.ID).isEmpty());
    }

    @Test
    void aSchemaImportingALibraryTheTsonWasBuiltOverLoads() {
        Tson withTemporal = Tson.builder().library(TsonNumeric.LIBRARY).library(TsonTemporal.LIBRARY)
                .build();

        assertEquals(List.of(), withTemporal.validateSchema(IMPORTS_TEMPORAL));
        assertEquals(List.of(), withTemporal.validate("""
                !!import:"https://example.test/meeting.tn"
                !meeting { on: 2026-12-21 }
                """));
    }

    @Test
    void aLibraryOfItsOwnIsServedUnderTheDefaultSource() {
        Tson tson = Tson.builder().library(library(SHAPES)).build();

        tson.resolve("""
                !!id:"https://example.test/drawing.tn"
                !!import:"https://example.test/lib/shapes.tn"
                !schema
                {
                  drawing => { labels: [label] }
                }
                """);

        assertTrue(tson.schemaRegistry().get(SHAPES_ID).isPresent());
        assertEquals(List.of(), tson.validate("""
                !!import:"https://example.test/drawing.tn"
                !drawing { labels: [ { text: origin  at: { x: 0  y: 0 } } ] }
                """));
    }

    @Test
    void aLibraryWhoseTextDoesNotHashToItsDigestIsRefused() {
        TsonLibrary misstated = TsonLibrary.of(SHAPES_ID, "0".repeat(64), () -> SHAPES).build();

        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> Tson.builder().library(misstated).build());

        assertTrue(refused.getMessage().contains("example.test/lib/shapes.tn"), refused.getMessage());
    }

    @Test
    void twoLibrariesOfOneIdentityAreRefused() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> Tson.builder().library(TsonNumeric.LIBRARY).library(TsonNumeric.LIBRARY).build());

        assertTrue(refused.getMessage().contains("tson.io/2027/41/m/numeric.tn"), refused.getMessage());
    }

    @Test
    void aListNotStartingWithTheKernelIsRefusedNamingTheFix() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> TsonCompiledVocabularyRegistry.withLibraries(ProcessorConfig.defaults(),
                        List.of(TsonNumeric.LIBRARY, TsonKernel.LIBRARY)));

        assertTrue(refused.getMessage().contains("TsonKernel.LIBRARY"), refused.getMessage());
    }

    @Test
    void aLibraryImportingOneNotBeforeItIsRefusedNamingTheImport() {
        TsonLibrary importsTemporal = library("""
                !!id:"https://example.test/lib/calendar.tn"
                !!import:"https://tson.io/2027/41/m/temporal.tn"
                !schema
                {
                  holiday => { on: date }
                }
                """);

        SchemaFetchException refused = assertThrows(SchemaFetchException.class,
                () -> Tson.builder().library(importsTemporal).library(TsonTemporal.LIBRARY).build());

        assertTrue(refused.getMessage().contains("temporal.tn"), refused.getMessage());
    }

    private static TsonSchemaRegistry root(Tson tson) {
        return tson.schemaRegistry().base().orElseThrow();
    }

    @Test
    void processorsOverOneListShareARootWhateverTheirConfigAndOneOverAnotherListDoesNot() {
        TsonLibrary shapes = library(SHAPES);

        Tson first = BundledTson.builder().library(shapes).build();
        Tson second = BundledTson.builder().library(shapes)
                .config(ProcessorConfig.defaults().withTokenPolicy(TokenPolicy.highlyRestrictive())).build();
        Tson other = Tson.builder().library(shapes).build();

        assertSame(root(first), root(second));
        assertNotSame(root(first), root(other));
    }

    @Test
    void twoLibrariesStatingOneDocumentLinkARootEach() {
        Tson one = Tson.builder().library(library(SHAPES)).build();
        Tson another = Tson.builder().library(library(SHAPES)).build();

        assertNotSame(root(one), root(another));
    }

    @Test
    void aListRefusedOnceIsRefusedAgainTheSameWay() {
        Tson.Builder misstated = Tson.builder().library(TsonLibrary.of(SHAPES_ID, "0".repeat(64), () -> SHAPES).build());
        Tson.Builder twice = Tson.builder().library(TsonNumeric.LIBRARY).library(TsonNumeric.LIBRARY);

        assertEquals(assertThrows(IllegalStateException.class, misstated::build).getMessage(),
                assertThrows(IllegalStateException.class, misstated::build).getMessage());
        assertEquals(assertThrows(IllegalArgumentException.class, twice::build).getMessage(),
                assertThrows(IllegalArgumentException.class, twice::build).getMessage());
    }

    @Test
    void theStandardStepAppendsTheStandardLibrariesAfterTheKernel() {
        Tson standard = Tson.builder().standard().build();

        assertEquals(StandardLibraries.ALL, standard.schemaRegistry().libraries());
        assertSame(root(Tson.standard()), root(standard));
    }
}
