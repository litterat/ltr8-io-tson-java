package io.ltr8.tson.cli;

import io.ltr8.tson.Tson;
import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.compiler.TsonContentHash;
import io.ltr8.tson.compiler.TsonDocumentHeader;
import io.ltr8.tson.compiler.TsonDocumentPeek;
import io.ltr8.tson.policy.TsonPolicy;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.temporal.TsonTemporal;
import io.ltr8.tson.binary.TsonBinary;
import io.ltr8.tson.docs.TsonDocs;
import io.ltr8.tson.http.TsonHttp;
import io.ltr8.tson.internet.TsonInternet;
import io.ltr8.tson.jsonpointer.TsonJsonPointer;
import io.ltr8.tson.numeric.TsonNumeric;
import io.ltr8.tson.uuid.TsonUuid;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CliProcessorTest {

    private static final List<TsonLibrary> CANDIDATES = List.of(TsonKernel.LIBRARY, TsonNumeric.LIBRARY,
            TsonBinary.LIBRARY, TsonTemporal.LIBRARY, TsonInternet.LIBRARY, TsonUuid.LIBRARY,
            TsonHttp.LIBRARY, TsonDocs.LIBRARY, TsonJsonPointer.LIBRARY, TsonPolicy.LIBRARY);

    private static final String TEMPORAL_IMPORT =
            "!!import:\"" + TsonTemporal.ID + "?sha256=" + TsonTemporal.SHA256 + "\"\n";

    @Test
    void theComposedLibrariesAreCliTnsImportsInItsOrder() {
        List<String> imported = header().imports().stream().map(text -> SchemaReference.parse(text).identity()).toList();
        List<String> composed = CliProcessor.libraries().stream()
                .map(library -> SchemaReference.parse(library.id()).identity()).toList();

        assertEquals(imported, composed);
    }

    /**
     * The document the command is built from is never one the command itself would reject: it resolves and links
     * under the processor it describes, in a fork, which the command's own registry never sees.
     */
    @Test
    void cliTnResolvesAndLinksUnderTheProcessorItDescribes() {
        String text = new String(CliProcessor.document(), StandardCharsets.UTF_8);
        String identity = SchemaReference.parse(header().id().orElseThrow()).identity();
        Tson command = CliProcessor.of(ProcessorConfig.defaults());
        Tson fork = command.fork();

        assertEquals(List.of(), fork.validateSchema(text));
        assertTrue(fork.schemaRegistry().getByCanonicalIdentity(identity).isPresent());
        assertTrue(command.schemaRegistry().getByCanonicalIdentity(identity).isEmpty());
    }

    /** cli.tn without temporal.tn's import, restamped, composes no temporal library: the document decides. */
    @Test
    void droppingAnImportFromCliTnDropsItsLibrary() {
        byte[] withoutTemporal = text().replace(TEMPORAL_IMPORT, "").getBytes(StandardCharsets.UTF_8);

        List<TsonLibrary> composed =
                CliProcessor.compose(withoutTemporal, TsonContentHash.sha256(withoutTemporal), CANDIDATES);

        assertFalse(composed.contains(TsonTemporal.LIBRARY), composed.toString());
        assertEquals(CliProcessor.libraries().size() - 1, composed.size());
    }

    /**
     * cli.tn is no library and nothing registers it, so it is not among the processor's schemas and a schema
     * importing its identity obtains nothing: here as from any registry holding the standard libraries alone.
     */
    @Test
    void cliTnIsPrivateASchemaImportingItIsRefused() {
        String id = header().id().orElseThrow();
        Tson tson = CliProcessor.of(ProcessorConfig.defaults());

        assertTrue(tson.schemaRegistry().getByCanonicalIdentity(SchemaReference.parse(id).identity()).isEmpty());
        assertTrue(tson.schemaRegistry().library(id).isEmpty());
        List<Diagnostic> diagnostics = tson.validateSchema("""
                !!id:"https://example.test/uses-cli.tn"
                !!import:"%s"
                !schema { a => { b: text } }
                """.formatted(id));
        assertEquals(1, diagnostics.size(), diagnostics.toString());
        assertEquals(Diagnostic.Code.SCHEMA_NOT_PERMITTED, diagnostics.getFirst().code(), diagnostics.toString());
    }

    @Test
    void cliTnWhoseContentDisagreesWithTheHeldDigestIsRefused() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> CliProcessor.compose(CliProcessor.document(), "0".repeat(64), CANDIDATES));

        assertTrue(e.getMessage().contains("cli.tn's content hashes to " + CliProcessor.SHA256), e.getMessage());
        assertTrue(e.getMessage().contains("restamp-bundled-schemas.sh"), e.getMessage());
    }

    @Test
    void anUnpinnedImportIsRefused() {
        IllegalStateException e = refusal(text().replace("?sha256=" + TsonTemporal.SHA256, ""));

        assertTrue(e.getMessage().contains("'" + SchemaReference.parse(TsonTemporal.ID).identity() + "' with no "
                + "?sha256= pin"), e.getMessage());
        assertTrue(e.getMessage().contains("restamp-bundled-schemas.sh"), e.getMessage());
    }

    @Test
    void aPinDisagreeingWithTheLibrarysDigestIsRefused() {
        IllegalStateException e = refusal(text().replace(TsonTemporal.SHA256, "0".repeat(64)));

        assertTrue(e.getMessage().contains("where the library holds " + TsonTemporal.SHA256), e.getMessage());
        assertTrue(e.getMessage().contains("restamp-bundled-schemas.sh"), e.getMessage());
    }

    @Test
    void anImportNoLibraryHoldsIsRefused() {
        IllegalStateException e = refusal(text().replace(TEMPORAL_IMPORT,
                TEMPORAL_IMPORT + "!!import:\"https://example.test/elsewhere.tn?sha256=" + "0".repeat(64) + "\"\n"));

        assertTrue(e.getMessage().contains("'example.test/elsewhere.tn', which is the identity of no library"),
                e.getMessage());
    }

    /** {@code text}, restamped, so the refusal is the import's and not the digest's. */
    private static IllegalStateException refusal(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        return assertThrows(IllegalStateException.class,
                () -> CliProcessor.compose(bytes, TsonContentHash.sha256(bytes), CANDIDATES));
    }

    private static String text() {
        String text = new String(CliProcessor.document(), StandardCharsets.UTF_8);
        assertTrue(text.contains(TEMPORAL_IMPORT), "cli.tn imports temporal.tn at its held digest");
        return text;
    }

    private static TsonDocumentHeader header() {
        return TsonDocumentPeek.of(new String(CliProcessor.document(), StandardCharsets.UTF_8)).header();
    }
}
