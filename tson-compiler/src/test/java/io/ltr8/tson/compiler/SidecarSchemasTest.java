package io.ltr8.tson.compiler;

import io.ltr8.tson.compiler.ast.schema.SchemaDocument;
import io.ltr8.tson.compiler.resolver.SchemaResolver;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.bundled.WithTemporal;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.tson.suite.SuiteBindings;
import io.ltr8.tson.suite.SuiteCheckout;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Loads and resolves every {@code schemas/*.tn} file in the shared {@code ltr8-io-tson-test-suite}
 * checkout against the real bundled bundled chain -- those are the real TSON schemas that
 * repo's own README uses to formally describe its sidecar format (replacing ad hoc BNF), so this is
 * exactly the kind of drift this whole exercise exists to catch: if a spec revision bump or a
 * resolver change ever breaks one of them, this fails loudly instead of the schema silently going
 * stale relative to the toolchain it's meant to be validated against.
 *
 * <p>Skipped via {@link Assumptions}, not failed, when no suite checkout is found -- same
 * convention, and the same {@link SuiteCheckout} search, {@link ConformanceSuiteTest} uses.
 */
class SidecarSchemasTest {

    /** The identity prefix the suite's own schemas are published under; anything else is a bundled schema. */
    private static final String SUITE_SCHEMA_PREFIX = "https://tson.io/test-suite/schemas/";

    @TestFactory
    Stream<DynamicTest> sidecarSchemasResolve() {
        SuiteCheckout.assumeAvailable();
        Path schemasRoot = SuiteCheckout.schemasRoot().orElseThrow();
        // Listed rather than enumerated in a constant here: a layer schema added upstream is one this
        // has to resolve, and a hardcoded list would leave it unchecked with nothing to say so.
        return schemaFiles(schemasRoot).stream()
                .map(fileName -> DynamicTest.dynamicTest(fileName, () -> checkSchemaResolves(schemasRoot, fileName)));
    }

    private static List<String> schemaFiles(Path schemasRoot) {
        // Walked rather than listed: the link layer's §2.2.3 vectors need real schemas to import, and the
        // corpus publishes them under `schemas/fixtures/`. A fixture has to resolve on its own -- the
        // collisions those vectors are about exist only in the importer, so a fixture that did not load
        // would be testing the wrong failure.
        try (Stream<Path> files = Files.walk(schemasRoot)) {
            // A data fixture is there to be imported and refused (an import target must be a schema), so only the
            // schema documents are resolved here.
            // A `cycle-` fixture is on a reference cycle with the subject naming it, which no order resolves.
            return files.filter(p -> p.getFileName().toString().endsWith(".tn"))
                    .filter(p -> !p.getFileName().toString().startsWith("cycle-"))
                    .filter(SidecarSchemasTest::isSchemaDocument)
                    .map(p -> schemasRoot.relativize(p).toString())
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean isSchemaDocument(Path file) {
        return TsonDocumentPeek.of(read(file)).isSchemaDocument();
    }

    private static void checkSchemaResolves(Path schemasRoot, String fileName) {
        String source = read(schemasRoot.resolve(fileName));
        SchemaDocument document = new TsonSchemaParser(source).parseSchemaDocument();

        // The bundled schemas loaded first, temporal.tn's among them: a schema importing core.tn alone reaches
        // meta.tn through core's pinned import, which only a registry already holding it serves. A fresh registry per
        // schema file, deliberately, so one file's own failure doesn't leave a shared registry in a half-registered
        // state for the next. Bound as the class2 runner binds, since a fixture's namespace values read only into
        // classes.
        TsonCompiledSchemaLoader loader = WithTemporal.registry(ProcessorConfig.defaults()
                .withDataBindContext(SuiteBindings.context())
                .withSchemaAccess(SchemaAccess.of(id -> fetch(schemasRoot, id))));

        TsonResolvedSchema resolved = new SchemaResolver(loader).resolveSchema(document);
        // A schema declaring nothing resolves to nothing (SPEC-FEEDBACK.md #25); one declaring something must not.
        assertEquals(document.body().declarations().isEmpty(), resolved.entries().isEmpty(),
                fileName + " resolved with entries " + resolved.entries().keySet());
    }

    /**
     * Serves the suite's own schemas beside the bundled ones. The layer schemas {@code !!import}
     * {@code sidecar-common.tn}, so a fetcher that only knows the bundled schemas cannot resolve any of
     * them -- and the shared declarations they used to duplicate are exactly what that import
     * exists to stop.
     *
     * <p>An identity maps to a file name directly: these schemas are published under one prefix and
     * named after the file they live in, so there is nothing to look up.
     */
    private static String fetch(Path schemasRoot, String id) {
        if (id.startsWith(SUITE_SCHEMA_PREFIX)) {
            return read(schemasRoot.resolve(id.substring(SUITE_SCHEMA_PREFIX.length())));
        }
        return TsonBundledSchemas.fetch(id);
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
