package io.ltr8.tson.cli;

import io.ltr8.tson.Tson;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.compiler.TsonContentHash;
import io.ltr8.tson.compiler.TsonDocumentHeader;
import io.ltr8.tson.compiler.TsonDocumentPeek;
import io.ltr8.tson.binary.TsonBinary;
import io.ltr8.tson.docs.TsonDocs;
import io.ltr8.tson.http.TsonHttp;
import io.ltr8.tson.internet.TsonInternet;
import io.ltr8.tson.jsonpointer.TsonJsonPointer;
import io.ltr8.tson.numeric.TsonNumeric;
import io.ltr8.tson.policy.TsonPolicy;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.temporal.TsonTemporal;
import io.ltr8.tson.uuid.TsonUuid;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The processor every command builds, over the libraries {@code cli.tn}'s header imports, in its order. A
 * schemaless document has the built-in names of the libraries a processor is composed with and no others, so a
 * command that built its own would read {@code !date} as an unknown type where another reads a date.
 *
 * <p>The document decides and this class checks: cli.tn's content against {@link #SHA256}, and each import's pin
 * against the library holding that identity. Both are this module's packaging, never a user's input, so any
 * disagreement is an {@link IllegalStateException} that names the restamp. cli.tn is a schema declaring nothing,
 * and no library: nothing registers it, so a schema importing its identity obtains nothing.
 */
final class CliProcessor {

    /** cli.tn's content hash ([TSON-DATA] §2.2.1), stamped by {@code scripts/restamp-bundled-schemas.sh}. */
    static final String SHA256 = "6831f7d6a7b46c049a3f9da559311188dea6b90fc4cf50b5ba0dc245f1df25fa";

    private static final String RESTAMP = "run scripts/restamp-bundled-schemas.sh";

    /** Every library this module has on hand; cli.tn names which of them the command is built over. */
    private static final List<TsonLibrary> CANDIDATES = List.of(TsonNumeric.LIBRARY, TsonBinary.LIBRARY,
            TsonTemporal.LIBRARY, TsonInternet.LIBRARY, TsonUuid.LIBRARY, TsonHttp.LIBRARY, TsonDocs.LIBRARY,
            TsonJsonPointer.LIBRARY, TsonPolicy.LIBRARY);

    /**
     * Composed on first use rather than in a static initializer: a broken invariant then reaches the command's
     * handler as itself, and exit 70, rather than as an {@code ExceptionInInitializerError}.
     */
    private static List<TsonLibrary> libraries;

    private CliProcessor() {
    }

    static Tson of(ProcessorConfig config) {
        return Tson.builder().libraries(libraries()).config(config).build();
    }

    /** After the kernel, which {@link Tson#builder()} starts with. */
    static synchronized List<TsonLibrary> libraries() {
        if (libraries == null) {
            libraries = compose(document(), SHA256, CANDIDATES);
        }
        return libraries;
    }

    static byte[] document() {
        try (InputStream in = CliProcessor.class.getResourceAsStream("/cli.tn")) {
            if (in == null) {
                throw new IllegalStateException("cli.tn is not on the classpath -- tson-cli is packaged without it");
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static List<TsonLibrary> compose(byte[] document, String sha256, List<TsonLibrary> candidates) {
        String digest = TsonContentHash.sha256(document);
        if (!digest.equals(sha256)) {
            throw new IllegalStateException("cli.tn's content hashes to " + digest + " where tson-cli holds "
                    + sha256 + " -- " + RESTAMP);
        }
        TsonDocumentHeader header = TsonDocumentPeek.of(new String(document, StandardCharsets.UTF_8)).header();
        if (header.id().isEmpty()) {
            // A header that does not read peeks as no directives, which would compose the kernel alone.
            throw new IllegalStateException("cli.tn's header does not read: it has no !!id");
        }
        Map<String, TsonLibrary> byIdentity = candidates.stream()
                .collect(Collectors.toMap(library -> SchemaReference.parse(library.id()).identity(),
                        Function.identity()));
        List<TsonLibrary> composed = new ArrayList<>();
        for (String written : header.imports()) {
            SchemaReference reference = SchemaReference.parse(written);
            String identity = reference.identity();
            TsonLibrary library = byIdentity.get(identity);
            if (library == null) {
                throw new IllegalStateException("cli.tn imports '" + identity + "', which is the identity of no "
                        + "library tson-cli holds -- remove the import or add the library to the module");
            }
            Optional<String> pin = reference.pin();
            if (pin.isEmpty()) {
                throw new IllegalStateException("cli.tn imports '" + identity + "' with no ?sha256= pin, which "
                        + "every one of its imports carries -- pin it, then " + RESTAMP);
            }
            if (!pin.get().equals(library.sha256())) {
                throw new IllegalStateException("cli.tn pins '" + identity + "' at sha256=" + pin.get()
                        + " where the library holds " + library.sha256() + " -- " + RESTAMP);
            }
            composed.add(library);
        }
        return List.copyOf(composed);
    }
}
