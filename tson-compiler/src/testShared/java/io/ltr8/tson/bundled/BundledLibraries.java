package io.ltr8.tson.bundled;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.compiler.TsonCompiledSchemaRegistry;
import io.ltr8.tson.compiler.TsonContentHash;
import io.ltr8.tson.compiler.TsonCompiledVocabularyRegistry;
import io.ltr8.tson.compiler.TsonObjectReader;
import io.ltr8.tson.compiler.TsonObjectWriter;
import io.ltr8.tson.compiler.TsonTreeReader;
import io.ltr8.tson.compiler.TsonTreeWriter;
import io.ltr8.tson.compiler.config.ResolverBindContext;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.temporal.TsonTemporal;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;

/**
 * The libraries a test composes when it names none of its own: the standard libraries, temporal.tn's and the tests'
 * own document importing them all, and the registries, contexts, readers and writers over them. The one test source
 * naming the standard list, so the list changes here and nowhere else. Every reader and writer is built over a
 * registry composed as {@code Tson.Builder} composes one, so a schemaless read here is the one a processor makes. One
 * under the defaults is built once; a registry or a context is built per call, since a test registers into one and a
 * descriptor cache is a context's.
 */
public final class BundledLibraries {

    /** The standard list alone, for a test whose processor must lack temporal.tn's names. */
    public static final List<TsonLibrary> STANDARD = StandardLibraries.ALL;

    /** core.tn's library, which no module of its own holds. */
    public static final TsonLibrary CORE = StandardLibraries.CORE;

    /** The identity of {@link #TEST}'s document, the one import a test schema names to have every library's names. */
    public static final String TEST_ID = "https://tson.io/2027/41/io/ltr8/test/libraries.tn";

    /**
     * The tests' own document, importing every library here but the kernel and declaring nothing. No release fixes
     * its text, so its digest is the hash of the text as it stands, and an edit to it needs no restamp.
     */
    public static final TsonLibrary TEST = testLibrary();

    /** {@link #STANDARD}, {@link TsonTemporal#LIBRARY} and {@link #TEST}, in dependency order. */
    public static final List<TsonLibrary> LIBRARIES =
            Stream.concat(STANDARD.stream(), Stream.of(TsonTemporal.LIBRARY, TEST)).toList();

    public static final AtomVocabulary VOCABULARY = AtomVocabulary.of(
            LIBRARIES.stream().map(TsonLibrary::atoms).toList());

    /** The schema model's binder over {@link #LIBRARIES}. */
    public static final DataNameBinder MODEL_BINDER = SchemaModelNameBinder.of(LIBRARIES);

    private static final TsonTreeReader TREE_READER = treeReader(ProcessorPolicy.defaults());

    private static final TsonObjectReader OBJECT_READER = objectReader(DataBindContext.builder().build());

    private static final TsonTreeWriter TREE_WRITER =
            new TsonTreeWriter(processorRegistry(ProcessorConfig.defaults()).schemaRegistry().atoms());

    private static final TsonObjectWriter OBJECT_WRITER = objectWriter(resolverContext());

    private BundledLibraries() {
    }

    private static TsonLibrary testLibrary() {
        byte[] text;
        try (InputStream in = BundledLibraries.class.getResourceAsStream("libraries.tn")) {
            text = in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String document = new String(text, StandardCharsets.UTF_8);
        return TsonLibrary.of(TEST_ID, TsonContentHash.sha256(text), () -> document).build();
    }

    /** A context carrying the libraries' scalars and the schema model's own registrations. */
    public static DataBindContext resolverContext() {
        return ResolverBindContext.registerDefaults(DataBindContext.builder(), LIBRARIES).build();
    }

    /** {@link #resolverContext()} binding the schema model's names over {@link #LIBRARIES}. */
    public static DataBindContext schemaModelContext() {
        return modelContext(MODEL_BINDER);
    }

    /** {@link #schemaModelContext()} asking {@code additional} for every name outside the schema model's. */
    public static DataBindContext contextExtendedWith(DataNameBinder additional) {
        return modelContext(SchemaModelNameBinder.extendedWith(additional, LIBRARIES));
    }

    private static DataBindContext modelContext(DataNameBinder binder) {
        return ResolverBindContext.registerDefaults(DataBindContext.builder().nameBinder(binder), LIBRARIES).build();
    }

    /** A core over a fork under {@code config} of the root holding {@link #LIBRARIES}' documents. */
    public static TsonCompiledVocabularyRegistry registry(ProcessorConfig config) {
        return TsonCompiledVocabularyRegistry.withLibraries(config, LIBRARIES);
    }

    /** {@link #registry(ProcessorConfig)} under the defaults with {@code context} and {@code source}. */
    public static TsonCompiledVocabularyRegistry registry(DataBindContext context, SchemaSource source) {
        return registry(configOf(context, source));
    }

    /** {@link #registry(ProcessorConfig)}, its context composed as {@code Tson.Builder} composes it. */
    public static TsonCompiledVocabularyRegistry processorRegistry(ProcessorConfig config) {
        return registry(config.withDataBindContext(SchemaModelNameBinder.over(config.dataBindContext(), LIBRARIES)));
    }

    /** A core over a registry holding no document yet, under the defaults with {@code context}, fetching nothing. */
    public static TsonCompiledVocabularyRegistry emptyRegistry(DataBindContext context) {
        return emptyRegistry(context, SchemaSource.registeredOnly());
    }

    /** {@link #emptyRegistry(DataBindContext)} fetching from {@code source}. */
    public static TsonCompiledVocabularyRegistry emptyRegistry(DataBindContext context, SchemaSource source) {
        return new TsonCompiledVocabularyRegistry(new TsonSchemaRegistry(configOf(context, source), LIBRARIES));
    }

    private static ProcessorConfig configOf(DataBindContext context, SchemaSource source) {
        return ProcessorConfig.defaults().withDataBindContext(context).withSchemaAccess(SchemaAccess.of(source));
    }

    /**
     * A tree reader over {@link #processorRegistry} under the defaults, as {@code Tson.treeReader()} is: it reads a
     * document's {@code !!import}, and one naming none schemalessly.
     */
    public static TsonTreeReader treeReader() {
        return TREE_READER;
    }

    /** {@link #treeReader()} over a registry under {@code policy}, the policy every read from it applies. */
    public static TsonTreeReader treeReader(ProcessorPolicy policy) {
        return new TsonTreeReader(TsonCompiledSchemaRegistry.tree(
                processorRegistry(ProcessorConfig.defaults().withProcessorPolicy(policy))));
    }

    /** An object reader over {@link #processorRegistry}, binding through a context binding no class of the caller's. */
    public static TsonObjectReader objectReader() {
        return OBJECT_READER;
    }

    /** An object reader over {@link #processorRegistry} with {@code context}, as {@code Tson.objectReader()} is. */
    public static TsonObjectReader objectReader(DataBindContext context) {
        return objectReader(context, ProcessorPolicy.defaults());
    }

    public static TsonObjectReader objectReader(DataBindContext context, ProcessorPolicy policy) {
        return new TsonObjectReader(bind(ProcessorConfig.defaults().withDataBindContext(context)
                .withProcessorPolicy(policy)));
    }

    public static TsonTreeWriter treeWriter() {
        return TREE_WRITER;
    }

    /** An object writer over {@link #processorRegistry} with {@link #resolverContext()}. */
    public static TsonObjectWriter objectWriter() {
        return OBJECT_WRITER;
    }

    /** {@link #objectReader(DataBindContext)}'s writer, as {@code Tson.objectWriter()} is. */
    public static TsonObjectWriter objectWriter(DataBindContext context) {
        return new TsonObjectWriter(bind(ProcessorConfig.defaults().withDataBindContext(context)));
    }

    private static TsonCompiledSchemaRegistry bind(ProcessorConfig config) {
        return TsonCompiledSchemaRegistry.bind(processorRegistry(config));
    }
}
