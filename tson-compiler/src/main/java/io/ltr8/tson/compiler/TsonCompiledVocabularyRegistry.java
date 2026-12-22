package io.ltr8.tson.compiler;

import io.ltr8.tson.base.SchemaFetchException;
import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.base.*;
import io.ltr8.bind.DataBindContext;
import io.ltr8.tson.base.policy.IdentifierPolicy;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.compiler.ast.schema.SchemaDocument;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.compiler.reader.ValueReaderFactoryRegistry;
import io.ltr8.tson.compiler.reader.ValueReaderFactoryResolver;
import io.ltr8.tson.compiler.resolver.KernelBootstrapResolver;
import io.ltr8.tson.compiler.resolver.SchemaResolver;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.base.SchemaValidationException;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * The resolution core: the on-demand {@link TsonCompiledSchemaLoader} over a {@link TsonSchemaRegistry}'s store of
 * resolved schemas. Every schema is <i>resolved</i> here -- registered into the paired {@link TsonSchemaRegistry} via
 * {@link #resolveLinked} -- and compiled per mode for reading data in a {@link TsonCompiledSchemaRegistry}. A
 * resolution reads its values through readers of its own ({@link #compileReady}); the one compiled vocabulary kept
 * here is the kernel's ({@link #loadVocabulary}), which the kernel's own resolution reads through.
 *
 * <p><b>It holds no configuration of its own.</b> It resolves, links, binds and fetches under its registry's
 * {@link TsonSchemaRegistry#config()}, so the registry states the guarantees every schema it links there was
 * linked under, and no second core over the same registry can link under others.
 *
 * <p><b>As a loader</b> it resolves a schema on demand from its URI, so a resolver reaching an {@code !!import}
 * target needn't have it pre-registered -- {@link #loadVocabulary} for a schema's compiled vocabulary, {@link
 * #resolveLinked} for its resolved form. Both, in order: a cache hit; the kernel's own well-known identity, answered
 * by its bootstrap until the kernel is registered (the kernel is pre-loaded and never resolved from a document,
 * [TSON-SCHEMA] §3.4); otherwise fetch via the registry's configured {@link SchemaSource}, parse, resolve via a fresh {@code
 * SchemaResolver} bound to this same loader (so the document's own {@code !!import}s resolve recursively, all the
 * way down). A fetched import target that is not a schema document -- its root not tagged {@code !schema} -- fails
 * to parse as one, which is how importing a data document is refused. A {@linkplain TsonSchemaRegistry#lock locked}
 * registry fetches nothing: a reference to a schema it does not hold is refused, {@code NOT_PERMITTED}, whether a data
 * document, an {@code !!import} or an extern makes it, and a hit reads as it does unlocked.
 * A reference's {@code ?sha256=} pin is verified along the way against the content fetched and against the schema it
 * resolves to ({@link TsonSchema#verifyPin}, [TSON-DATA] §2.2.1, [TSON-SCHEMA] §10.2).
 *
 * <p><b>{@link #withLibraries} is the ordinary entry point</b>: it builds a core over a fork, under a config, of a
 * root holding the documents of a list of {@link TsonLibrary libraries} -- read from each library's own text, so it
 * works whatever the configured source -- and {@link #withStandardLibrary} is that over {@link
 * StandardLibraries#ALL}. The plain constructors leave the registry empty, for a caller that populates it itself.
 *
 * <p><b>Keyed by canonical identity</b> ({@link SchemaReference#identity}, scheme and query
 * stripped), matching the paired {@link TsonSchemaRegistry}. So two differently-spelled-but-equivalent
 * URIs for one schema -- in particular a hash-pinned {@code ?sha256=} reference and a plain one -- find
 * the same entry, which is what lets a pinned reference resolve against an already-registered schema
 * without re-fetching or double-registering ([TSON-DATA] §2.2.1: the pin is verification metadata, not
 * identity).
 *
 * <p><b>Concurrent resolution of one identity is safe; it is not serialized.</b> {@link #get} is {@code
 * synchronized}, but {@link #loadVocabulary}/{@link #resolveLinked} deliberately are not: they recurse into
 * themselves and holding a lock across a fetch would serialize unrelated loads. So two threads reaching the same
 * cold identity both do the work, and the caches settle it -- {@link TsonSchemaRegistry#registerIfAbsent} and
 * {@link #compiled} both keep the first entry and hand it to everyone, rather than failing the loser or leaving two
 * equivalent instances for one identity. What is duplicated on a race is work, never state.
 *
 * <p>Explicit registration keeps its strictness: {@link #register} and {@code TsonSchemaRegistry.register}
 * still reject an identity that is already there, because registering the same schema twice on purpose is a
 * caller error however many threads are involved.
 */
public final class TsonCompiledVocabularyRegistry implements TsonCompiledSchemaLoader {

    private static final String KERNEL_IDENTITY =
            SchemaReference.parse(TsonBundledSchemas.META_ID).identity();

    private final TsonSchemaRegistry schemaRegistry;
    /** Binds with the registry's context, so every namespace value the resolver reads is bound under it. */
    private final ValueReaderFactoryResolver resolver;
    /** The registered kernel's compiled vocabulary, once {@link #loadVocabulary} or {@link #register} compiled it. */
    private TsonCompiledVocabulary kernel;
    /**
     * The kernel's bootstrap stand-in, compiled on the first lookup of its identity and reused until the
     * ordinarily resolved kernel is registered. The bootstrap is a function of the bundled bytes and this
     * registry's resolver alone, so two threads racing here build equal values and either may win.
     */
    private volatile TsonCompiledVocabulary bootstrapped;

    /** Each schema a foreign value is read in, compiled once per mode for every checkpoint ({@link Foreign}). */
    private final Foreign foreignTreeSchemas = new Foreign(ValueReaderFactoryRegistry.tree());

    /** {@link #foreignTreeSchemas}, compiled in this registry's object-binding mode. */
    private final Foreign foreignBoundSchemas;

    /**
     * The identities this thread is part-way through resolving, outermost first -- [TSON-SCHEMA] §2.2.3's
     * import-cycle guard ({@link #loadVocabulary} reaches every link through {@link #resolveLinked}, and a
     * document held as text enters it first, through {@link #resolveAndLink}).
     *
     * <p><b>Why a guard is needed at all:</b> an {@code !!import} is resolved through this
     * registry, and a schema is registered only once it is fully linked -- so while {@code a.tn} is resolving it is in
     * no cache, and {@code b.tn} importing it back re-enters {@link #resolveLinked} for an identity already in flight.
     * Unguarded that is unbounded recursion ending in a {@link StackOverflowError}: an {@link Error} from ordinary
     * author input, which no diagnostic ever sees and which the exception policy cannot classify.
     *
     * <p><b>Per thread, not per registry.</b> Concurrent resolution of one identity by two threads is
     * documented as safe here and settles at the caches; a registry-wide set would make the second thread's
     * ordinary in-flight entry look like a cycle to the first. Recursion through {@code !!import} is
     * strictly within one thread, so per-thread is both correct and exactly the scope of the
     * question being asked.
     */
    private final ThreadLocal<Map<String, String>> resolving = ThreadLocal.withInitial(LinkedHashMap::new);

    /**
     * The edge a link in {@link #resolving} was reached by: an extern's names its entry, an import's is null, as is
     * the outermost link's.
     */
    private static final String IMPORT = null;

    /**
     * A core over {@code schemaRegistry}, resolving, linking and binding under its {@link
     * TsonSchemaRegistry#config() config}: the bind context its namespace values are bound under (always
     * object-binding mode, since a DOM resolver can't resolve the {@code !enum}/{@code !integer} instances a schema
     * declares), the source a not-yet-registered schema is fetched from, the identifier policy a schema's names are
     * linked under and the limits it is resolved under.
     */
    public TsonCompiledVocabularyRegistry(TsonSchemaRegistry schemaRegistry) {
        this.schemaRegistry = schemaRegistry;
        this.resolver = ValueReaderFactoryRegistry.bind(schemaRegistry.config().dataBindContext());
        this.foreignBoundSchemas = new Foreign(resolver);
    }

    /** A core over a fresh, empty registry under the defaults with {@code context}, fetching nothing. */
    public TsonCompiledVocabularyRegistry(DataBindContext context) {
        this(context, SchemaSource.registeredOnly());
    }

    /** A core over a fresh, empty registry under the defaults with {@code context} and {@code source}. */
    public TsonCompiledVocabularyRegistry(DataBindContext context, SchemaSource source) {
        this(new TsonSchemaRegistry(configOf(context, source), StandardLibraries.ALL));
    }

    private static ProcessorConfig configOf(DataBindContext context, SchemaSource source) {
        return ProcessorConfig.defaults().withDataBindContext(context).withSchemaAccess(SchemaAccess.of(source));
    }

    /**
     * The paired {@link TsonSchemaRegistry} -- a caller resolving a declaration against one of the schemas
     * registered here (an {@code !!import} target, ...) reads its resolved entries from there;
     * this registry only adds the compiled half.
     */
    public TsonSchemaRegistry schemaRegistry() {
        return schemaRegistry;
    }

    /**
     * Compiles {@code linked} against this registry's own object-binding resolver as vocabulary ({@link
     * TsonCompiledVocabulary#compile}), without registering or caching it. The one-off/bootstrap path: it is how
     * the kernel itself is first compiled, pre-loaded ([TSON-SCHEMA] §3.4). {@code linked} is expected to come from
     * {@code TsonSchemaLinker#linkBootstrap} for that case. Also compiles an already-resolved entry set that never went
     * through this registry's own fetch/resolve pipeline.
     */
    public TsonCompiledVocabulary bootstrap(TsonSchema linked) {
        return TsonCompiledVocabulary.compile(linked, resolver);
    }

    /**
     * {@link #withLibraries} over {@link StandardLibraries#ALL}, whose root is linked once per process and shared by
     * every core this builds.
     */
    public static TsonCompiledVocabularyRegistry withStandardLibrary(ProcessorConfig config) {
        return withLibraries(config, StandardLibraries.ALL);
    }

    /**
     * A core over a fork under {@code config} of a locked root holding a copy of each document {@code libraries}
     * names, linked in the order given, so each library follows every one its document imports. {@link
     * StandardLibraries#ALL} has the root {@link #withStandardLibrary} shares; any other list links a root of its own.
     *
     * @throws IllegalArgumentException if {@code libraries} does not start with {@link StandardLibraries#META}, or
     *         two of them name one identity
     * @throws SchemaFetchException if a library's document imports one no library before it holds
     * @throws IllegalStateException if a library's text does not hash to its digest
     */
    public static TsonCompiledVocabularyRegistry withLibraries(ProcessorConfig config, List<TsonLibrary> libraries) {
        Objects.requireNonNull(config, "config");
        TsonSchemaRegistry root = libraries.equals(StandardLibraries.ALL) ? StandardLibrary.registry()
                : linkedRoot(libraries);
        return new TsonCompiledVocabularyRegistry(root.fork(config));
    }

    /**
     * A locked registry holding the documents of {@code libraries} and nothing else. They resolve under the default
     * limits, link under the default identifier policy and bind through the schema model's own context, so a root is
     * a function of the libraries alone, and a linked form is immutable. A core still compiles the kernel's
     * vocabulary itself, against its own bind context.
     */
    private static TsonSchemaRegistry linkedRoot(List<TsonLibrary> libraries) {
        if (libraries.isEmpty() || libraries.getFirst() != StandardLibraries.META) {
            throw new IllegalArgumentException("the libraries start with " + (libraries.isEmpty() ? "none"
                    : libraries.getFirst()) + ", and a list starts with the kernel's, StandardLibraries.META: "
                    + "it is pre-loaded by special resolution ([TSON-SCHEMA] §3.4), so put it first");
        }
        TsonCompiledVocabularyRegistry loader = new TsonCompiledVocabularyRegistry(new TsonSchemaRegistry(
                configOf(SchemaModelNameBinder.over(DataBindContext.builder().build(), libraries),
                        SchemaSource.registeredOnly()),
                libraries));
        for (TsonLibrary library : libraries) {
            loader.registerLibrary(library);
        }
        loader.schemaRegistry.lock();
        return loader.schemaRegistry;
    }

    /** {@link #withStandardLibrary(ProcessorConfig)} under the defaults with {@code context} and {@code source}. */
    public static TsonCompiledVocabularyRegistry withStandardLibrary(DataBindContext context, SchemaSource source) {
        return withStandardLibrary(configOf(context, source));
    }

    private ProcessorConfig config() {
        return schemaRegistry.config();
    }

    @Override
    public IdentifierPolicy identifierPolicy() {
        return config().processorPolicy().identifierPolicy();
    }

    @Override
    public LimitsPolicy limits() {
        return config().processorPolicy().limits();
    }

    @Override
    public AtomVocabulary atoms() {
        return schemaRegistry.atoms();
    }

    @Override
    public TsonCompiledSchema compileReady(TsonResolvedSchema ready, Set<String> pending, boolean tree) {
        TsonSchema linked = TsonSchemaLinker.linkReady(ready, schemaRegistry, pending);
        return tree ? TsonSchemaCompiler.compileReady(linked, ValueReaderFactoryRegistry.tree(), pending, foreignTreeSchemas)
                : TsonCompiledVocabulary.compileReady(linked, resolver, pending, foreignBoundSchemas);
    }

    /**
     * The schemas an extern names, compiled in one mode for a checkpoint's read through the extern ([TSON-SCHEMA]
     * §7.9), once per identity: every checkpoint of every resolution shares each. A miss compiles outside any lock and
     * {@code putIfAbsent}s, the compile reaching this cache again for each schema the foreign one's externs name.
     */
    private final class Foreign implements TsonSchemaCompiler.ForeignSchemas {

        private final ValueReaderFactoryResolver factories;
        private final Map<String, TsonCompiledSchema> compiled = new ConcurrentHashMap<>();

        Foreign(ValueReaderFactoryResolver factories) {
            this.factories = factories;
        }

        @Override
        public TsonCompiledSchema compiled(TsonSchema linked) {
            String identity = SchemaReference.parse(linked.id()).identity();
            TsonCompiledSchema cached = compiled.get(identity);
            if (cached != null) {
                return cached;
            }
            TsonCompiledSchema fresh = TsonSchemaCompiler.compile(linked, factories, this, false);
            TsonCompiledSchema raced = compiled.putIfAbsent(identity, fresh);
            return raced != null ? raced : fresh;
        }
    }

    /**
     * {@link #linkedRoot} over {@link StandardLibraries#ALL}, linked once per process: the root every registry {@link
     * #withStandardLibrary} builds is forked from, shared because no configuration reaches it.
     */
    private static final class StandardLibrary {

        /**
         * Loaded once, under the class's monitor on a miss: a library loaded twice would link each bundled schema
         * again for the cores forked from it.
         */
        private static volatile TsonSchemaRegistry loaded;

        static TsonSchemaRegistry registry() {
            TsonSchemaRegistry library = loaded;
            if (library == null) {
                synchronized (StandardLibrary.class) {
                    library = loaded;
                    if (library == null) {
                        library = linkedRoot(StandardLibraries.ALL);
                        loaded = library;
                    }
                }
            }
            return library;
        }
    }

    /**
     * Reads {@code library}'s own text (never the configured {@code source}), checks it against the library's digest
     * and identity, resolves it against this registry and registers it. The kernel is resolved against its
     * pre-loaded stand-in ({@link #loadVocabulary}).
     */
    private TsonSchema registerLibrary(TsonLibrary library) {
        TsonSchemaParser parser = new TsonSchemaParser(library.text());
        SchemaReference reference = SchemaReference.parse(library.id());
        verifyContent(parser.contentHash(), reference);
        SchemaDocument document = parser.parseSchemaDocument();
        crossCheckId(document, library.id(), reference);
        // A library's schemas are resolved under the default limits: a deployment's configuration should not be able
        // to break the libraries it is built over.
        TsonResolvedSchema resolved = new SchemaResolver(this, LimitsPolicy.defaults())
                .resolveSchema(document, parser.schemaPositions());
        return schemaRegistry.register(TsonSchemaLinker.link(resolved, schemaRegistry));
    }

    /**
     * Resolves {@code uri} to its compiled vocabulary, fetching/resolving/compiling on demand -- the kernel's compile
     * once cached ({@link #get}), the kernel's pre-loaded bootstrap while the kernel is not yet registered (built once
     * per registry, the kernel being pre-loaded, [TSON-SCHEMA] §3.4), or {@link #resolveLinked} then compile. Only the
     * kernel's is cached: no resolution reads through another schema's.
     * Deliberately not {@code synchronized}: it recurses into itself (via {@link #resolveLinked}), and
     * holding a lock across a whole fetch would serialize unrelated loads for no real benefit.
     */
    @Override
    public TsonCompiledVocabulary loadVocabulary(String uri) {
        SchemaReference reference = SchemaReference.parse(uri);
        String identity = reference.identity();
        Optional<TsonCompiledVocabulary> cached = cachedVocabulary(identity);
        if (cached.isPresent()) {
            // Already compiled: verify *this* reference's own pin against the schema it resolves to. A
            // conflicting pin errors here rather than silently resolving to the cached instance (§10.2).
            cached.get().schema().verifyPin(reference);
            return cached.get();
        }
        if (KERNEL_IDENTITY.equals(identity) && schemaRegistry.getByCanonicalIdentity(identity).isEmpty()) {
            // The bootstrap's own output, linked and compiled but never registered -- TsonSchemaRegistry
            // refuses a bootstrap schema outright. The permanent, shared registry entry for the kernel comes
            // from an explicit "load it and register it" step done once elsewhere, resolving the kernel
            // ordinarily against this one; until then this stand-in, built once per registry, answers every
            // lookup, so nothing is ever left unable to resolve.
            // The stand-in is read from no document, so it has no content hash: the pin is checked against the
            // bytes it is built from.
            verifyContent(TsonContentHash.sha256IfAddressable(
                    TsonBundledSchemas.fetch(TsonBundledSchemas.META_ID).getBytes(StandardCharsets.UTF_8)), reference);
            TsonCompiledVocabulary standIn = bootstrapped;
            if (standIn == null) {
                standIn = bootstrap(TsonSchemaLinker.linkBootstrap(KernelBootstrapResolver.kernelSchema()));
                bootstrapped = standIn;
            }
            return standIn;
        }
        return compiled(resolveLinked(uri, reference, null, IMPORT));
    }

    /**
     * Resolves {@code uri} to its linked form -- fetching/resolving/linking/registering into the paired
     * {@link #schemaRegistry} on demand, but <b>not</b> compiling it or caching a compiled result. This is
     * what a per-mode {@link TsonCompiledSchemaRegistry} reads a user schema through, and what an {@code
     * !!import} target is resolved through: the schema is resolved once here (bind-anchored, so its own
     * {@code !enum}/{@code !integer} instances bind correctly), and each read registry compiles the
     * returned linked form itself, in its own mode -- so a schema is never compiled and cached in this core just
     * to be read or imported. Idempotent via {@link #schemaRegistry} (a second call is a
     * cache hit); this reference's own {@code ?sha256=} pin is verified each call (§10.2).
     *
     * <p>For ordinary schemas only -- not the kernel's pre-loaded bootstrap, which {@link
     * #loadVocabulary} owns (the kernel's stand-in is never registered, so it has no linked form here to hand back).
     */
    @Override
    public TsonSchema resolveLinked(String uri) {
        return resolveLinked(uri, null);
    }

    /**
     * {@link #resolveLinked(String)} reporting every problem in the schema through {@code receiver} rather
     * than throwing at the first, with the same phase boundary {@code Tson.validateSchema} draws: every
     * declaration parses before a verdict, resolution runs only if the whole document parsed, and linking
     * only if resolution was clean.
     *
     * <p>Exists so a *read* of a data document can say what is wrong with the schema it names. Without it a
     * reader can only catch the first exception and flatten it, losing the other problems along with the
     * declaration each belongs to.
     *
     * <p><b>Returns {@code null} when anything was reported</b>, rather than a partly-resolved schema: the
     * placeholders resolution leaves behind are not a schema anyone should read against, and the caller has
     * the diagnostics that say why. A caller passing {@code null} for {@code receiver} gets the fail-fast
     * behaviour of the other overload, which never returns {@code null}.
     */
    public TsonSchema resolveLinked(String uri, DiagnosticsReceiver receiver) {
        return resolveLinked(uri, SchemaReference.parse(uri), receiver);
    }

    /**
     * {@link #resolveLinked(String, DiagnosticsReceiver)} for a caller that has already read {@code uri} as
     * {@code reference}: a read reads its reference once, for this and for its own compiled-schema cache.
     */
    TsonSchema resolveLinked(String uri, SchemaReference reference, DiagnosticsReceiver receiver) {
        return resolveLinked(uri, reference, receiver, IMPORT);
    }

    /**
     * {@inheritDoc}
     *
     * <p>A closure reaching the kernel of another revision through the extern is refused before anything fetches it:
     * this library pre-loads its own kernel alone, and an extern's schema holds the importer's.
     */
    @Override
    public TsonSchema resolveLinkedForExtern(String uri, String entry) {
        return resolveLinked(uri, SchemaReference.parse(uri), null, entry);
    }

    private TsonSchema resolveLinked(String uri, SchemaReference reference, DiagnosticsReceiver receiver,
                                     String edge) {
        String identity = reference.identity();
        Optional<TsonSchema> cached = schemaRegistry.getByCanonicalIdentity(identity);
        if (cached.isPresent()) {
            cached.get().verifyPin(reference);
            return cached.get();
        }
        return inFlight(identity, edge, () -> {
            if (!KERNEL_IDENTITY.equals(identity) && TsonBundledSchemas.isKernelOfAnyRevision(identity)
                    && resolving.get().values().stream().anyMatch(Objects::nonNull)) {
                throw new SchemaValidationException("its closure holds the kernel '" + identity + "', and the "
                        + "schema naming it holds the kernel '" + KERNEL_IDENTITY + "' -- an extern's schema holds "
                        + "the importer's kernel, one kernel by identity ([TSON-SCHEMA] §5.13)");
            }
            return resolveUncached(uri, reference, receiver);
        });
    }

    /**
     * Resolves and links {@code document}, a schema a caller holds as text rather than reaching by reference,
     * registering nothing. Throws at the first problem.
     *
     * <p>The document is in flight under its own {@code !!id} meanwhile, as a schema reached by reference is: any
     * import or extern reaching that identity, its own or one further down, closes a cycle ([TSON-SCHEMA] §2.2.3,
     * §3.4.1, §5.13) rather than fetching the identity from the source as another document.
     */
    public TsonSchema resolveAndLink(SchemaDocument document, SchemaPositions positions) {
        return inFlightAsItself(document, () -> resolvedAndLinked(document, positions, null));
    }

    /**
     * {@link #resolveAndLink(SchemaDocument, SchemaPositions)} reporting each problem to {@code problems}, linking
     * only if resolution reported nothing, and returning {@code null} when anything was reported.
     */
    public TsonSchema resolveAndLink(SchemaDocument document, SchemaPositions positions,
                                     DiagnosticsCollector problems) {
        Objects.requireNonNull(problems, "problems");
        return inFlightAsItself(document, () -> resolvedAndLinked(document, positions, problems));
    }

    /** A document with no {@code !!id} has no identity to be in flight under; resolution refuses it. */
    private TsonSchema inFlightAsItself(SchemaDocument document, Supplier<TsonSchema> work) {
        return document.id().isEmpty() ? work.get()
                : inFlight(SchemaReference.parse(document.id().get()).identity(), IMPORT, work);
    }

    private TsonSchema inFlight(String identity, String edge, Supplier<TsonSchema> work) {
        Map<String, String> chain = resolving.get();
        if (chain.containsKey(identity)) {
            throw referenceCycle(chain, identity, edge);
        }
        chain.put(identity, edge);
        try {
            return work.get();
        } finally {
            chain.remove(identity);
        }
    }

    /**
     * A cycle over the reference relation, named by the path that closes it: §2.2.3's import cycle, or one an
     * extern takes part in ([TSON-SCHEMA] §5.13), each extern edge marked with the entry it is. A schema is
     * registered only once it has linked, so the cycle cannot be found by a cache lookup -- being <em>in
     * flight</em> is the whole signal, and the chain of identities in flight is what makes the message actionable:
     * any one of its links is the edge to break.
     *
     * <p>An author error, not a library gap: the verdict does not change when this library improves. It
     * throws even where a {@link DiagnosticsReceiver} is in play, on the same footing as an
     * {@code !!import} that will not load -- what fails is the namespace
     * itself, and carrying on would report every reference into the unresolvable half as a second problem.
     */
    private static SchemaValidationException referenceCycle(Map<String, String> chain, String identity,
                                                           String closing) {
        StringBuilder path = new StringBuilder();
        boolean fromCycleStart = false;
        boolean throughExtern = closing != IMPORT;
        for (Map.Entry<String, String> link : chain.entrySet()) {
            if (fromCycleStart) {
                path.append(edge(link.getValue()));
                throughExtern |= link.getValue() != IMPORT;
            }
            fromCycleStart |= link.getKey().equals(identity);
            if (fromCycleStart) {
                path.append(link.getKey());
            }
        }
        path.append(edge(closing)).append(identity);
        if (!throughExtern) {
            return new SchemaValidationException("'" + identity + "' is part of an import cycle ("
                    + path + ") -- a schema cannot depend, directly or transitively, on one that "
                    + "depends on it, since neither can be resolved before the other ([TSON-SCHEMA] §2.2.3). "
                    + "Break the cycle by moving what both need into a third schema they each import");
        }
        return new SchemaValidationException("'" + identity + "' is part of a reference cycle through an extern ("
                + path + ") -- the reference relation over imports and externs together is acyclic, so a schema "
                + "reaches itself through neither, nor through a mix of the two ([TSON-SCHEMA] §3.4.1, §5.13). "
                + "Break the cycle by moving what both need into a third schema they each reference");
    }

    private static String edge(String entry) {
        return entry == IMPORT ? " -> " : " -[extern '" + entry + "']-> ";
    }

    /**
     * The source's text for {@code uri}, with the one thing the contract cannot express in a type checked
     * here: a {@code null} return.
     *
     * <p><b>{@link SchemaSource} permits exactly one way to say "cannot supply this"</b>, a {@link
     * SchemaFetchException}, and that is what lets {@code SchemaFailure} tell an unavailable schema from
     * a fault by type. A {@code null} says it a second way that carries no {@link
     * SchemaFetchException.Reason} at all, so the deployment refusing a reference and the host that did
     * not answer arrive indistinguishable -- and unguarded it arrives instead as a {@code
     * NullPointerException} several frames further in, nowhere near the source that caused it.
     *
     * <p><b>An {@link IllegalStateException}, so it stays a fault.</b> A source is the caller's own code and
     * a broken one is a bug in the deployment, not a verdict on the document that happened to name the
     * schema: {@code SchemaFailure}'s default rethrows it rather than reporting the document invalid, which
     * is right, and it must not become a fetch failure -- treating {@code null} as a miss would
     * make the wrong spelling work and hide every later one.
     *
     * <p>The trap this catches is {@code schemaSource(schemas::get)}, so the message names {@link
     * SchemaSource#ofMap} -- the thing that call meant.
     *
     * <p>The kernel is never asked of the source: it is the revision this library was built for, read from {@link
     * TsonBundledSchemas}.
     */
    private String fetch(String uri, SchemaReference reference) {
        if (KERNEL_IDENTITY.equals(reference.identity())) {
            // The kernel is the one the software was built for, whatever the source would answer: it is read from
            // the library's own bytes, so a schema importing it resolves
            // under any source, as the pre-loaded stand-in does.
            return TsonBundledSchemas.fetch(TsonBundledSchemas.META_ID);
        }
        SchemaSource source = config().schemaAccess().source();
        String sourceText = source.fetch(uri);
        if (sourceText == null) {
            throw new IllegalStateException("the SchemaSource " + source.getClass().getName()
                    + " returned null for '" + uri + "'. A source signals \"cannot supply this\" by throwing "
                    + "SchemaFetchException and nothing else, so that an unavailable schema can be told "
                    + "from a fault by type and carries a Reason saying which; null is neither. If this "
                    + "source is a map lookup, SchemaSource.ofMap(Map) is that lookup done to contract");
        }
        return sourceText;
    }

    /** {@link #resolveLinked(String, DiagnosticsReceiver)}'s body, with the cycle guard already held. */
    private TsonSchema resolveUncached(String uri, SchemaReference reference, DiagnosticsReceiver receiver) {
        if (schemaRegistry.isLocked()) {
            throw notHeld(uri);
        }
        TsonSchemaParser parser = new TsonSchemaParser(fetch(uri, reference));
        // §2.2.1's MUST-verify, before the content is used: a transitive pinned !!import is verified likewise
        // when its own resolveLinked reaches here.
        verifyContent(parser.contentHash(), reference);
        if (receiver == null) {
            SchemaDocument document = parser.parseSchemaDocument();
            crossCheckId(document, uri, reference);
            return registered(resolvedAndLinked(document, parser.schemaPositions(), null), uri, reference);
        }
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        Optional<SchemaDocument> parsed = parser.parseSchemaDocument(problems);
        if (parsed.isPresent()) {
            crossCheckId(parsed.get(), uri, reference);
            TsonSchema linked = resolvedAndLinked(parsed.get(), parser.schemaPositions(), problems);
            if (linked != null) {
                return registered(linked, uri, reference);
            }
        }
        problems.diagnostics().forEach(receiver::report);
        return null;
    }

    /**
     * {@code linked} registered, or the schema a concurrent resolution of its identity registered first, with
     * {@code uri}'s pin verified against whichever is returned: the pin was checked against the bytes this thread
     * fetched, and a source may answer two fetches differently, so the schema handed back is the one it must match.
     */
    private TsonSchema registered(TsonSchema linked, String uri, SchemaReference reference) {
        TsonSchema registered;
        try {
            registered = schemaRegistry.registerIfAbsent(linked);
        } catch (IllegalStateException e) {
            // Locked while this resolution was in flight, which is a reference the registry does not hold.
            if (!schemaRegistry.isLocked()) {
                throw e;
            }
            throw notHeld(uri);
        }
        registered.verifyPin(reference);
        return registered;
    }

    /**
     * A locked registry's miss ([TSON-SCHEMA] §10.1): refused, since a closed library will not load it, which is never
     * "not found". The message is for whoever sent the document; the deployer's hint rides as the cause.
     */
    private static SchemaFetchException notHeld(String uri) {
        return new SchemaFetchException(uri, SchemaFetchException.Reason.NOT_PERMITTED,
                "this deployment holds no schema with that identity, and loads none it does not hold",
                new LockedRegistryException());
    }

    /**
     * The phase boundary {@code Tson.validateSchema} draws, for a document already in flight: link only if
     * resolution reported nothing, and {@code null} when anything was reported. {@code problems} is {@code null} to
     * throw at the first problem instead.
     */
    private TsonSchema resolvedAndLinked(SchemaDocument document, SchemaPositions positions,
                                         DiagnosticsCollector problems) {
        SchemaResolver resolver = new SchemaResolver(this);
        if (problems == null) {
            return TsonSchemaLinker.link(resolver.resolveSchema(document, positions), schemaRegistry);
        }
        TsonResolvedSchema resolved = resolver.resolveSchema(document, positions, problems);
        if (!problems.isEmpty()) {
            return null;
        }
        TsonSchema linked = TsonSchemaLinker.link(resolved, schemaRegistry, problems);
        return problems.isEmpty() ? linked : null;
    }

    /**
     * Registers an already-linked schema a caller resolved from text it holds ({@link #resolveAndLink}), with the
     * document's own {@code !!id} pin verified against its content hash on the way past (an id line may carry the
     * document's own hash, [TSON-DATA] §2.2.1). A later pinned reference is checked against the schema's own hash
     * ({@link TsonSchema#contentHash}), so a schema registered here is verified as one fetched is.
     */
    public TsonSchema register(TsonSchema linked) {
        verifyContent(linked.contentHash(), SchemaReference.parse(linked.id()));
        return schemaRegistry.register(linked);
    }

    /**
     * Links {@code schema} (via {@link TsonSchemaLinker#link}, using the paired {@link
     * #schemaRegistry} itself as the lookup source for {@code !!import} targets) and
     * registers the result (via {@link TsonSchemaRegistry#register}, so the usual {@code
     * !!import}-merging/reference-validation rules all apply exactly as they would calling that
     * directly), then compiles the *registered* result as vocabulary (never the raw input -- a compiled
     * reader needs linking already done), caching it where it is the kernel's.
     */
    public synchronized TsonCompiledVocabulary register(TsonResolvedSchema schema) {
        TsonSchema registered = schemaRegistry.register(TsonSchemaLinker.link(schema, schemaRegistry));
        return compiled(registered);
    }

    /**
     * Compiles an already-linked, already-registered schema as vocabulary ({@link TsonCompiledVocabulary#compile}),
     * the kernel's cached.
     *
     * <p><b>First one wins, rather than last.</b> {@link #loadVocabulary} checks the cache before doing the work,
     * so two threads reaching the uncached kernel together both compile it; storing both would leave two
     * equivalent instances, with whichever readers were built against the loser holding a reference nothing else
     * shares.
     */
    private synchronized TsonCompiledVocabulary compiled(TsonSchema registered) {
        if (!KERNEL_IDENTITY.equals(SchemaReference.parse(registered.id()).identity())) {
            return TsonCompiledVocabulary.compile(registered, resolver);
        }
        if (kernel == null) {
            kernel = TsonCompiledVocabulary.compile(registered, resolver);
        }
        return kernel;
    }

    /**
     * The compiled vocabulary cached under {@code id}, if any -- matched by canonical identity ({@link
     * SchemaReference#identity}), so any spelling (pinned or plain) finds it. Only the registered kernel's is
     * cached, once {@link #loadVocabulary} or {@link #register} compiled it.
     */
    public Optional<TsonCompiledVocabulary> get(String id) {
        return cachedVocabulary(SchemaReference.parse(id).identity());
    }

    private synchronized Optional<TsonCompiledVocabulary> cachedVocabulary(String identity) {
        return KERNEL_IDENTITY.equals(identity) ? Optional.ofNullable(kernel) : Optional.empty();
    }

    /**
     * A document obtained via a reference must own the identity it was fetched under: its embedded
     * {@code !!id} canonical identity MUST equal the reference's ([TSON-DATA] §2.2.1), so a source can't
     * return content under the wrong identity. A hash-pinned reference's target MUST carry an {@code
     * !!id} at all; a plain reference to an id-less development artifact is allowed here (registration
     * requires an id separately).
     *
     * <p>Both failures are {@link SchemaValidationException}s, not library faults: the reference and the
     * document it names disagree, which is an authoring or publishing error whose verdict does not change
     * when this library improves, which is what lets {@code Tson.validateSchema} report them rather than rethrow.
     */
    private void crossCheckId(SchemaDocument document, String referenceUri, SchemaReference reference) {
        String identity = reference.identity();
        if (document.id().isEmpty()) {
            if (reference.pin().isPresent()) {
                throw new SchemaValidationException("the hash-pinned reference \"" + referenceUri
                        + "\" resolved to a document with no !!id -- a hashed reference's target must carry one "
                        + "([TSON-DATA] §2.2.1)");
            }
            return;
        }
        String embedded = SchemaReference.parse(document.id().get()).identity();
        if (!embedded.equals(identity)) {
            throw new SchemaValidationException("identity mismatch: reference \"" + referenceUri
                    + "\" (identity \""
                    + identity + "\") resolved to a document whose own !!id is \"" + document.id().get()
                    + "\" (identity \"" + embedded + "\") -- refusing content obtained under the wrong identity "
                    + "([TSON-DATA] §2.2.1)");
        }
    }

    /**
     * Verifies a document's content hash before its schema is used or registered: a library's text against the
     * digest it states ({@link TsonSchemaRegistry#library}), and {@code reference}'s own pin against the hash ({@link
     * SchemaReference#verify}). Verification comes first, so a rejected fetch registers nothing and cannot stand
     * in for a later, valid one ([TSON-SCHEMA] §10.2).
     */
    private void verifyContent(Optional<String> contentHash, SchemaReference reference) {
        // A library's digest is the authoritative one a pinned reference to its document is checked against.
        schemaRegistry.library(reference.toString()).ifPresent(library -> {
            if (!contentHash.equals(Optional.of(library.sha256()))) {
                throw new IllegalStateException("the library \"" + SchemaReference.parse(library.id()).identity()
                        + "\" has text hashing to "
                        + contentHash.orElse("nothing (no line terminator after its !!id line)")
                        + " but states the digest " + library.sha256()
                        + " -- its text is not the document its digest names");
            }
        });
        reference.verify(contentHash);
    }
}
