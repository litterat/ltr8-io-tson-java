package io.ltr8.tson;

import io.ltr8.tson.base.ContentHashMismatchException;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.compiler.TsonContentHash;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A schema carries the content hash of the document it was read from ([TSON-DATA] §2.2.1, [TSON-SCHEMA] §10.2). */
class SchemaContentHashTest {

    private static final String ID = "https://example.test/hashed-1.tn";

    private static final String SCHEMA = """
            !!id:"https://example.test/hashed-1.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              point => { x: int32  y: int32 }
            }
            """;

    private static final String HASH = TsonContentHash.sha256(SCHEMA.getBytes(StandardCharsets.UTF_8));

    @Test
    void aSchemaRegisteredFromTextCarriesItsDocumentsHash() {
        assertEquals(Optional.of(HASH), BundledTson.of().resolve(SCHEMA).contentHash());
    }

    @Test
    void aFetchedSchemaCarriesItsDocumentsHash() {
        Tson tson = BundledTson.of(ProcessorConfig.defaults()
                .withSchemaAccess(SchemaAccess.of((SchemaSource) uri -> SCHEMA)));
        assertEquals(Optional.of(HASH), tson.treeRegistry().get(ID).schema().contentHash());
    }

    @Test
    void aBundledSchemaCarriesTheDigestTheLibraryHolds() {
        for (String id : BundledLibraries.LIBRARIES.stream().map(TsonLibrary::id).toList()) {
            assertEquals(BundledTson.of().schemaRegistry().library(id).map(TsonLibrary::sha256),
                    BundledTson.of().schemaRegistry().get(id).orElseThrow().contentHash(), id);
        }
    }

    @Test
    void aSchemaWithNoLineTerminatorAfterItsIdHasNoHash() {
        String oneLine = "!!id:\"https://example.test/one-line-1.tn\" "
                + "!!import:\"https://tson.io/2027/41/m/meta.tn\" "
                + "!!import:\"https://tson.io/2027/41/io/ltr8/test/libraries.tn\" !schema { point => { x: int32 } }";
        assertEquals(Optional.empty(), BundledTson.of().resolve(oneLine).contentHash());
    }

    /**
     * A schema read from no document has no hash, so a pin naming it has nothing to be verified against: accepted,
     * it would read exactly as a verified pin.
     */
    @Test
    void aPinnedReferenceToASchemaReadFromNoDocumentIsRefused() {
        Tson tson = BundledTson.of();
        TsonSchemaRegistry registry = tson.schemaRegistry();
        String byHand = "https://example.test/by-hand-1.tn";
        registry.register(new TsonSchema(byHand, List.of(), Map.of(), registry));

        ContentHashMismatchException refused = assertThrows(ContentHashMismatchException.class,
                () -> tson.treeRegistry().get(byHand + "?sha256=" + "a".repeat(64)));
        assertTrue(refused.getMessage().contains("no content hash"), refused.getMessage());
        assertEquals(byHand, tson.treeRegistry().get(byHand).schema().id());
    }

    /** A schema loaded with no pin is the one a later pinned reference is checked against ([TSON-SCHEMA] §10.2). */
    @Test
    void aPinnedImportOfASchemaLoadedUnpinnedIsCheckedAgainstTheLoadedBytes() {
        Tson tson = BundledTson.of();
        TsonSchema loaded = tson.resolve(SCHEMA);

        TsonSchema importer = tson.resolve(importing("right-1", ID + "?sha256=" + HASH));

        assertTrue(importer.entries().containsKey("point"));
        assertSame(loaded, tson.schemaRegistry().get(ID).orElseThrow());
    }

    @Test
    void aWronglyPinnedImportOfASchemaLoadedUnpinnedIsRefusedAndTheLoadedSchemaStands() {
        Tson tson = BundledTson.of();
        TsonSchema loaded = tson.resolve(SCHEMA);

        assertThrows(ContentHashMismatchException.class,
                () -> tson.resolve(importing("wrong-1", ID + "?sha256=" + "a".repeat(64))));

        assertSame(loaded, tson.schemaRegistry().get(ID).orElseThrow());
        assertTrue(tson.schemaRegistry().get("https://example.test/wrong-1.tn").isEmpty());
    }

    private static String importing(String name, String reference) {
        return """
                !!id:"https://example.test/%s.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !!import:"%s"
                !schema {
                  line => { from: point  to: point }
                }
                """.formatted(name, reference);
    }
}
