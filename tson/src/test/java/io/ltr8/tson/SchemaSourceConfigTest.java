package io.ltr8.tson;

import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.source.FileSchemaSource;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link SchemaAccess#httpSchemas} and {@link SchemaAccess#fileSchemas} -- the short forms of the two
 * sources this library ships, alongside {@link SchemaAccess#of} rather than instead of it -- and
 * {@link SchemaSource#ofMap}, the third form, for schemas a caller already holds, reaching the loader
 * through {@link ProcessorConfig#schemaAccess}.
 */
class SchemaSourceConfigTest {

    private static final String HOST = "schemas.example.test";
    private static final String SCHEMA_URI = "https://" + HOST + "/order-1.tn";

    private static final String SCHEMA = """
            !!id:"%s"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              order => { sku: text  quantity: int32 }
            }
            """.formatted(SCHEMA_URI);

    private static final String DOCUMENT = """
            !!import:"%s"
            !order { sku: "ABC-1"  quantity: 3 }""".formatted(SCHEMA_URI);

    /** The whole point of the short form: one call where the long form is a builder and a wiring step. */
    @Test
    void fileSchemasServesADocumentEndToEnd(@TempDir Path dir) throws IOException {
        Files.writeString(dir.resolve("order-1.tn"), SCHEMA);

        Tson tson = BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.fileSchemas(HOST, dir)));
        TsonValue order = tson.treeReader().read(DOCUMENT);

        assertEquals("ABC-1", order.get("sku").asString().orElseThrow());
    }

    /**
     * The general seam carries the same arc with the source built rather than named -- the short form is a
     * convenience over {@link SchemaAccess#of}, not a second path into the loader.
     */
    @Test
    void theGeneralSeamServesTheSameArcAsTheShortForm(@TempDir Path dir) throws IOException {
        Files.writeString(dir.resolve("order-1.tn"), SCHEMA);
        FileSchemaSource source = FileSchemaSource.builder().mapHost(HOST, dir).build();

        Tson tson = BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(source)));
        tson.resolve(source.fetch(SCHEMA_URI));

        assertEquals("ABC-1", tson.treeReader().read(DOCUMENT).get("sku").asString().orElseThrow());
        assertEquals(2, tson.validate("""
                !!import:"%s"
                !order { }""".formatted(SCHEMA_URI)).size(), "both required fields are missing");
    }

    /**
     * Repeatable: each call maps another host into the one source, rather than replacing the last -- and
     * both reach the loader. The repeatability is {@link SchemaAccess.Builder}'s and pinned there; what this
     * adds is that an access holding two hosts serves both through a {@link Tson}.
     */
    @Test
    void anAccessMappingTwoHostsServesBoth(@TempDir Path dir) throws IOException {
        Path first = Files.createDirectory(dir.resolve("first"));
        Path second = Files.createDirectory(dir.resolve("second"));
        Files.writeString(first.resolve("order-1.tn"), SCHEMA);
        String otherUri = "https://other.example.test/thing-1.tn";
        Files.writeString(second.resolve("thing-1.tn"), SCHEMA.replace(SCHEMA_URI, otherUri));

        Tson tson = BundledTson.of(ProcessorConfig.defaults()
                .withSchemaAccess(SchemaAccess.builder()
                        .fileSchemas(HOST, first)
                        .fileSchemas("other.example.test", second)
                        .build()));

        assertEquals("ABC-1", tson.treeReader().read(DOCUMENT).get("sku").asString().orElseThrow());
        assertEquals(List.of(), tson.validate(DOCUMENT.replace(SCHEMA_URI, otherUri)));
    }

    /**
     * Deny by default survives the short form -- a host not named is not served, and says so as a diagnostic.
     * The refusal names the host and the rule, never the hosts that are mapped ([TSON-SCHEMA] §11.2), and no
     * failure names the directory behind a host.
     */
    @Test
    void anUnnamedHostIsNotServed(@TempDir Path dir) throws IOException {
        Files.writeString(dir.resolve("order-1.tn"), SCHEMA);
        Tson tson = BundledTson.of(ProcessorConfig.defaults()
                .withSchemaAccess(SchemaAccess.fileSchemas("elsewhere.example.test", dir)));

        String refusal = onlyMessage(tson.validate(DOCUMENT));
        assertFalse(refusal.contains("elsewhere.example.test"), refusal);
        assertFalse(refusal.contains(dir.toString()), refusal);
        assertTrue(refusal.contains("host '" + HOST + "' is not an allowed host"), refusal);
    }

    /**
     * [TSON-DATA] §7.1: a schema document whose octets are not UTF-8 is refused, never read with U+FFFD in place of
     * them. It was obtained and is not a schema, so the read reports a verdict on the schema, naming the reference
     * and the offset, and no fetch code a retry could change.
     */
    @Test
    void aSchemaDocumentThatIsNotUtf8IsASchemaError(@TempDir Path dir) throws IOException {
        String schema = SCHEMA.replace("sku: text", "sku: text ^ { pattern: \"A?\" }");
        byte[] octets = schema.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int offset = schema.indexOf("A?");
        octets[offset] = (byte) 0xFF;
        Files.write(dir.resolve("order-1.tn"), octets);
        Tson tson = BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.fileSchemas(HOST, dir)));

        List<Diagnostic> problems = tson.validate(DOCUMENT);
        assertEquals(1, problems.size(), problems::toString);
        assertEquals(Diagnostic.Code.SCHEMA_ERROR, problems.getFirst().code());
        assertTrue(problems.getFirst().message().contains("'" + SCHEMA_URI + "'"), problems::toString);
        assertTrue(problems.getFirst().message().contains("0xFF at index " + offset), problems::toString);
    }

    /** A mapped host with no file behind the reference says so without naming the directory it looked in. */
    @Test
    void aMissingFileDoesNotNameItsDirectory(@TempDir Path dir) {
        Tson tson = BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.fileSchemas(HOST, dir)));

        String missing = onlyMessage(tson.validate(DOCUMENT));
        assertFalse(missing.contains(dir.toString()), missing);
        assertTrue(missing.contains("no file backs it"), missing);
    }

    /** A reference resolving outside its host's directory is refused without naming either path. */
    @Test
    void anEscapeDoesNotNameTheDirectoryOrTheFile(@TempDir Path dir) throws IOException {
        Path served = Files.createDirectory(dir.resolve("served"));
        Path secret = Files.writeString(dir.resolve("secret.tn"), SCHEMA);
        try {
            Files.createSymbolicLink(served.resolve("order-1.tn"), secret);
        } catch (UnsupportedOperationException | IOException noSymlinks) {
            return; // a filesystem without symlinks has nothing to test here
        }
        Tson tson = BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.fileSchemas(HOST, served)));

        String refusal = onlyMessage(tson.validate(DOCUMENT));
        assertFalse(refusal.contains(dir.toString()), refusal);
        assertFalse(refusal.contains(dir.toRealPath().toString()), refusal);
        assertTrue(refusal.contains("resolves outside the directory its host is mapped to"), refusal);
    }

    /** `httpSchemas` allows a host without fetching anything, so this needs no server to be worth asserting. */
    @Test
    void httpSchemasAllowsOnlyTheHostsItNames() {
        Tson tson = BundledTson.of(ProcessorConfig.defaults()
                .withSchemaAccess(SchemaAccess.httpSchemas("allowed.example.test", "internal.corp.example")));

        String refusal = onlyMessage(tson.validate("""
                !!import:"https://denied.example.test/order-1.tn"
                !order { }"""));
        assertFalse(refusal.contains("allowed.example.test"), refusal);
        assertFalse(refusal.contains("internal.corp.example"), refusal);
        assertTrue(refusal.contains("host 'denied.example.test' is not an allowed host"), refusal);
    }

    private static String onlyMessage(List<Diagnostic> problems) {
        assertEquals(1, problems.size(), problems::toString);
        return problems.getFirst().message();
    }

    // --- schemas a caller already holds ---

    private static final String UNPUBLISHED = """
            !!import:"https://schemas.example.test/unpublished-1.tn"
            !order { sku: "ABC-1"  quantity: 3 }""";

    /** The short form for a caller who already has the text: no host, no directory, no fetching. */
    @Test
    void ofMapServesADocumentEndToEnd() {
        Tson tson = BundledTson.of(ProcessorConfig.defaults()
                .withSchemaAccess(SchemaAccess.of(SchemaSource.ofMap(Map.of(SCHEMA_URI, SCHEMA)))));

        assertEquals("ABC-1", tson.treeReader().read(DOCUMENT).get("sku").asString().orElseThrow());
    }

    /**
     * <b>And a schema it does not hold is a refusal, not a verdict</b> -- {@code SCHEMA_NOT_PERMITTED}: this
     * deployment will not supply it, which a server routes on to answer the sender rather than blaming itself.
     * The identity comes from the document, so this is the branch any caller can reach.
     */
    @Test
    void ofMapReportsASchemaItDoesNotHoldAsUnavailable() {
        Tson tson = BundledTson.of(ProcessorConfig.defaults()
                .withSchemaAccess(SchemaAccess.of(SchemaSource.ofMap(Map.of(SCHEMA_URI, SCHEMA)))));

        List<Diagnostic> problems = tson.validate(UNPUBLISHED);

        assertEquals(1, problems.size(), problems::toString);
        assertEquals(Diagnostic.Code.SCHEMA_NOT_PERMITTED, problems.getFirst().code());
        assertFalse(problems.getFirst().code().verdict(), "nothing was read, so nothing is being judged");
        assertTrue(problems.getFirst().code().isRefusal(), "this deployment would not supply it");
    }

    /**
     * <b>The trap {@code ofMap} exists to remove.</b> {@code schemas::get} reads as a source, compiles, and
     * serves every identity in the map -- then returns {@code null} for the one the document actually named.
     * A {@code null} is not a way to say "cannot supply this": it carries no {@code Reason}, so a deployment
     * refusing a reference and a host that did not answer would be indistinguishable.
     *
     * <p>So it is refused where the loader calls the source, naming the rule and the call the author meant.
     * Unguarded this was a {@code NullPointerException} several frames inside the registry, nowhere near the
     * line that caused it.
     */
    @Test
    void aSourceReturningNullSaysSoRatherThanFailingDeeperIn() {
        Map<String, String> schemas = Map.of(SCHEMA_URI, SCHEMA);
        Tson tson = BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(schemas::get)));

        IllegalStateException thrown =
                assertThrows(IllegalStateException.class, () -> tson.treeReader().read(UNPUBLISHED));

        assertTrue(thrown.getMessage().contains("returned null"), thrown::getMessage);
        assertTrue(thrown.getMessage().contains("SchemaFetchException"), thrown::getMessage);
        assertTrue(thrown.getMessage().contains("ofMap"), thrown::getMessage);
    }

    /**
     * <b>And it stays a fault under a collector.</b> {@code validate} promises never to throw for a bad
     * <em>document</em>, which this is not: the document is fine and the deployment's source is broken.
     * Reporting it as a fetch failure would make the wrong spelling work and hide every later one.
     */
    @Test
    void aSourceReturningNullIsAFaultEvenWhenCollecting() {
        Map<String, String> schemas = Map.of(SCHEMA_URI, SCHEMA);
        Tson tson = BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(schemas::get)));

        assertThrows(IllegalStateException.class, () -> tson.validate(UNPUBLISHED));
    }
}
