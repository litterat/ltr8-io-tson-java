package io.ltr8.tson;
import io.ltr8.tson.base.ProcessorConfig;

import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.source.HttpSchemaSource;
import io.ltr8.tson.base.source.FileSchemaSource;
import io.ltr8.tson.base.SchemaFetchException;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.base.*;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.bind.DataBindContext;
import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.compiler.*;
import io.ltr8.tson.compiler.ast.schema.SchemaDocument;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.tree.TsonValue;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The front door -- a small, curated entry point over {@code tson-compiler}'s own, larger and more
 * mechanical surface (lexer, both grammars, resolution, linking-adjacent validation, compilation,
 * config wiring), the way Retrofit sits on top of OkHttp or Apache HttpClient5 sits on top of
 * HttpCore5. Doesn't reimplement anything -- every method here just constructs/returns the real
 * {@code tson-compiler}/{@code tson-schema} class underneath. Built via {@link #of(ProcessorConfig)}, or
 * {@link #standard()} for the defaults, each over a fresh, governed registry holding the eight standard libraries'
 * schemas (meta, numeric, binary, net, uuid, http, docs, core), or {@link #builder()} for one composed with other libraries
 * too, such as temporal.tn's and policy.tn's, or {@link #fork()} for a registry starting from this one's:
 *
 * <pre>{@code
 * Tson tson = Tson.standard();
 * tson.resolve(schemaText);                      // registers the schema by its own !!id
 * TsonValue value = tson.treeReader().withSchema(schemaId).readAs(dataText, "my_type");
 * }</pre>
 *
 * <p><b>Build one and share it.</b> An instance is immutable and <b>safe to read through from any number of
 * threads</b> -- which is the point of building one, since a schema compiles once per instance and a
 * per-request {@code Tson} recompiles every schema. Everything a read
 * touches is either immutable or per-read: the compiled readers hold no mutable state, a {@code Lexer} and
 * its stream are built per read and shared with nothing, and the two caches a read passes through are
 * concurrent maps whose hits take no lock. Even the first concurrent use of a schema this instance has not
 * seen is safe: two threads may both do the resolution work, and the caches settle it by keeping one entry
 * and handing it to both -- <b>work can be duplicated on a race, state never is</b>.
 *
 * <p><b>Registering is not part of that guarantee.</b> {@link #resolve} and {@link #validateSchema} mutate
 * this instance's registry, and registering one identity explicitly twice is an error however many threads
 * are involved -- so two threads resolving the same schema is a race one of them loses, not a way to warm a
 * cache. Resolve every schema the process needs at startup, then read, and {@link #lock()} to close the library
 * and meet every compile failure there; a {@link
 * io.ltr8.bind.DataBindContext} needs no such care: its configuration closes when it is built. The design
 * note {@code design/compiled-registries.md} has the mechanics, and {@code ReadPathConcurrencyTest} pins
 * the read-path half.
 *
 * <p><b>The read mode is which registry you hold, not a parameter.</b> {@link #treeRegistry()} reads into an
 * immutable, queryable {@code TsonValue} (structure-preserving, typed leaves -- the recommended default);
 * {@link #bindRegistry()} reads to real Java objects (bound via {@link #dataBindContext()}). Both sit over one shared, bind-mode
 * resolution core: resolving an {@code Instance}/{@code AtomRefinement} declaration (the kernel's/a library's own
 * {@code binary.bytes_encoding => !enum [...]}, {@code int32 => !integer ^ {...}}, and so on) binds it to a {@code
 * schema.meta.Top} object, which a non-binding reader's output can't stand in for -- so resolution is always
 * bind-anchored regardless of read mode, and {@link #resolve} takes no mode. Only the final compile of an
 * already-resolved, already-linked schema (a registry's own {@code compile}/{@code get}) picks a mode.
 *
 * <p><b>One binding serves schemas and data.</b> The core resolves through the same context the object readers bind
 * with, {@link #dataBindContext()}: the configured context with the libraries' vocabulary composed under its binder
 * and asked first ({@code SchemaModelNameBinder.over}), so every name the kernel or a library fixes binds to the
 * schema model, a consumer's binder answering another class for one a library binds is refused at {@link
 * Builder#build()}, and a schema's value entries ({@code create_order => !operation { ... }}) bind to the consumer's
 * classes as its data does. A value entry no class binds is held as a tree: the schema
 * loads and validates, and {@link #bindRegistry()} refuses it with {@code BIND_MISMATCH} at the entry.
 *
 * <p>Out of the box this serves only the eight standard libraries' schemas, meta.tn (the kernel), numeric.tn,
 * binary.tn, net.tn, uuid.tn, http.tn, docs.tn and core.tn, and a schemaless document has their built-in names and no
 * others: {@link SchemaSource#registeredOnly()} is the default source, so a schema importing anything
 * else has to be registered first, or reachable through a source configured on {@link ProcessorConfig} -- {@link
 * HttpSchemaSource} and {@link FileSchemaSource} ship, and both deny by default.
 *
 * <p>{@link TsonObjectReader}/{@link TsonObjectWriter} live in {@code tson-compiler}'s own root
 * package, alongside the other read-side front doors -- {@code DefinitionResolver}, part of that
 * module's own resolution engine, has a real, current dependency on {@link TsonObjectWriter}
 * (atom-refinement merging), so they can't move to a module that depends *on* {@code tson-compiler}
 * without a cycle. {@link #objectReader()}/{@link #objectWriter()} bind them to this instance's own
 * {@link #dataBindContext()} (configurable via {@link ProcessorConfig#dataBindContext}), so a caller gets
 * one consistent binding configuration without having to wire it up twice.
 */
public final class Tson {

    private final TsonCompiledVocabularyRegistry core;
    private final TsonCompiledSchemaRegistry tree;
    private final TsonCompiledSchemaRegistry bind;
    /** One for every caller: a tree writer is immutable, and building one copies its vocabulary's write table. */
    private final TsonTreeWriter treeWriter;

    /**
     * Read from the schema registry's config, the one statement of it: what the schemas are linked under is what
     * the readers apply and the accessors report.
     */
    private final DataBindContext dataBindContext;
    private final ProcessorPolicy policy;

    Tson(TsonCompiledVocabularyRegistry core) {
        ProcessorConfig config = core.schemaRegistry().config();
        this.policy = config.processorPolicy();
        this.core = core;
        this.treeWriter = new TsonTreeWriter(core.schemaRegistry().atoms());
        this.dataBindContext = config.dataBindContext();
        this.tree = TsonCompiledSchemaRegistry.tree(core);
        this.bind = TsonCompiledSchemaRegistry.bind(core);
    }

    /**
     * The unconfigured environment: the bundled standard library, nothing else fetchable, and the default
     * policy. {@code Json.standard()} is the other encoding's counterpart, and the two answer alike on
     * purpose -- a caller who needs no configuration should not have to name a configuration to say so.
     */
    public static Tson standard() {
        return of(ProcessorConfig.defaults());
    }

    /**
     * The governed environment for {@code config}, over a fork of the standard library under it: the bundled schemas
     * are in its registry, linked once and shared with every other {@code Tson} over them. It is {@code
     * builder().standard().config(config).build()}.
     *
     * <p>The configuration is a value and lives in {@code tson-base}, so the same one configures every
     * encoding; what cannot live there is this method, which names the compiler's own registry. That split
     * is the whole of why construction is here and settings are there.
     */
    public static Tson of(ProcessorConfig config) {
        return builder().standard().config(config).build();
    }

    /**
     * A builder of a {@code Tson} over the libraries it is given, starting with the kernel's ({@link
     * TsonKernel#LIBRARY}) alone and the defaults: {@code Tson.builder().library(StandardLibraries.NUMERIC)
     * .build()} serves meta.tn and numeric.tn and nothing else.
     */
    public static Builder builder() {
        return new Builder();
    }

    /** Builds a {@code Tson}: each library is loaded after those before it, so it follows every one it imports. */
    public static final class Builder {

        private final List<TsonLibrary> libraries = new ArrayList<>(List.of(TsonKernel.LIBRARY));
        private ProcessorConfig config = ProcessorConfig.defaults();

        private Builder() {
        }

        /** Appends {@code library}. */
        public Builder library(TsonLibrary library) {
            libraries.add(Objects.requireNonNull(library, "library"));
            return this;
        }

        /**
         * Appends the standard libraries after the kernel, in their order: numeric.tn, binary.tn, net.tn, uuid.tn,
         * http.tn, docs.tn and core.tn ({@link StandardLibraries#ALL} past {@link TsonKernel#LIBRARY}). A library of the
         * caller's own that imports any of them is appended after this.
         */
        public Builder standard() {
            return libraries(StandardLibraries.ALL.subList(1, StandardLibraries.ALL.size()));
        }

        /** Appends each of {@code libraries}, in order. */
        public Builder libraries(List<TsonLibrary> libraries) {
            for (TsonLibrary library : libraries) {
                library(library);
            }
            return this;
        }

        public Builder config(ProcessorConfig config) {
            this.config = Objects.requireNonNull(config, "config");
            return this;
        }

        /**
         * A {@code Tson} whose registry is a fork, under the config, of a root holding the libraries' documents.
         * Builds over the same libraries in the same order share one root whatever their config, so a build after the
         * first costs a fork while its list is among those built over most recently ({@link
         * TsonCompiledVocabularyRegistry#withLibraries}).
         *
         * @throws IllegalArgumentException if two libraries name one identity, two bind one name, or one binds a name
         *         the kernel declares or a class under a name no entry of a library's document declares, or the
         *         config's binder answers a class for a name a library binds other than the library's; the message
         *         names each such name, its library, both classes and the fix
         * @throws SchemaFetchException if a library's document imports one no library before it holds
         * @throws IllegalStateException if a library's text does not hash to its digest
         */
        public Tson build() {
            // The registry states the config its schemas are linked under, so it holds the context they are actually
            // bound with: the configured one, the libraries' names composed under its binder. The access's source is
            // consulted only for URIs outside the libraries.
            List<TsonLibrary> stated = List.copyOf(libraries);
            DataBindContext context = SchemaModelNameBinder.over(config.dataBindContext(), stated);
            return new Tson(TsonCompiledVocabularyRegistry.withLibraries(config.withDataBindContext(context), stated));
        }
    }

    /**
     * A new {@code Tson} over a fork of this one's schema registry: it holds a copy of every schema registered here
     * so far, sharing its content, whose {@link TsonSchema#registry()} is the fork's; what it resolves or loads
     * afterwards is its own -- this instance never sees it, nor does the fork see what this instance registers
     * later. The per-request environment for schemas that must not reach
     * this instance, such as a document under validation whose {@code !!id} another request may send differently.
     *
     * <p>The fork has this instance's configuration and the same {@link #dataBindContext()}, so a class described
     * through one is described through the other. Its compiled schemas are its own: the first read of a schema
     * through the fork compiles it again.
     */
    public Tson fork() {
        // The registry's config already holds the composed context; going back through of(config) would compose the
        // kernel's names over it a second time and build a second context with its own descriptor cache.
        return new Tson(new TsonCompiledVocabularyRegistry(schemaRegistry().fork()));
    }

    /**
     * Reads {@code source}'s header and stops, handing back the rest of the document on the same stream --
     * for a caller that must know what a document declares <em>before</em> choosing how to read it.
     *
     * <p><b>Nothing is rewound, because nothing is re-read.</b> §2.2's header is the stream's first event,
     * so a reader continues from just past it: {@code objectReader().read(peek, Invoice.class)}, or the
     * tree reader's equivalent. That is what makes this work on a source that cannot be read twice -- an
     * HTTP request body, a socket, a pipe.
     *
     * <p>The read that continues may be <b>any</b> reader sharing this instance's {@link ProcessorPolicy},
     * which is what a version dispatch needs: a schema version names a bind context, a bind context names a
     * compiled registry, so v1 and v2 are two {@code Tson} instances rather than one reconfigured.
     *
     * <pre>{@code
     * TsonDocumentPeek peek = v1.begin(request.getInputStream());
     * Tson version = isV2(peek.header()) ? v2 : v1;
     * Invoice invoice = version.objectReader().read(peek, Invoice.class);
     * }</pre>
     *
     * <p>Total in the document's own content: a malformed header yields {@link TsonDocumentHeader#NONE}
     * rather than throwing, and the read that follows reports the real problem through its own receiver.
     * {@code source} is not closed here, and must not be read directly afterwards.
     */
    public TsonDocumentPeek begin(InputStream source) {
        return TsonDocumentPeek.of(source, policy);
    }

    /** {@link #begin(InputStream)} over text already in hand. */
    public TsonDocumentPeek begin(String source) {
        return TsonDocumentPeek.of(source, policy);
    }

    /**
     * A schema-aware {@link TsonObjectReader} over this instance -- reads TSON text into bound Java objects
     * (via {@link #dataBindContext()}), validating against a self-describing document's {@code !!import},
     * schemaless when it declares none. Built over {@link #bindRegistry()}, so every reader from this
     * instance shares one compiled-schema cache: a schema is compiled once here, not once per reader.
     *
     * <p><b>It reads under this instance's processor policy</b>, its registry's, and can be given no other: a reader
     * built here judges the names in a document under the same policy the linker judged the schema's declared names
     * under. They are one processor, and {@link #processorPolicy()} reports one answer for it.
     */
    public TsonObjectReader objectReader() {
        return new TsonObjectReader(bind);
    }

    /**
     * A schema-aware {@link TsonTreeReader} over this instance -- reads TSON text into an immutable,
     * queryable {@code TsonValue} tree, validating against a self-describing document's {@code !!import},
     * schemaless when it declares none. The tree-producing peer of {@link #objectReader()}, and built over
     * {@link #treeRegistry()} on the same shared-cache terms -- which is what keeps {@link #validate}, which
     * makes a reader per call, from recompiling the schema for every document it checks.
     *
     * <p>Reads under this instance's processor policy, for the reason {@link #objectReader()} states.
     */
    public TsonTreeReader treeReader() {
        return new TsonTreeReader(tree);
    }

    /**
     * A {@link TsonObjectWriter} over {@link #bindRegistry()}, binding under {@link #dataBindContext()} -- the inverse
     * of {@link #objectReader()}. It writes schemalessly unless derived with {@code describing}; describing a schema
     * this instance holds reads its bindings from the same compiled schemas the readers bind by.
     */
    public TsonObjectWriter objectWriter() {
        return new TsonObjectWriter(bind);
    }

    /** A {@link TsonTreeWriter} -- an immutable {@code TsonValue} tree back to TSON text, the inverse of {@link #treeReader()}. */
    public TsonTreeWriter treeWriter() {
        return treeWriter;
    }

    /**
     * Everything this instance will admit and spend -- [TSON-DATA] §8.2's two Unicode policies
     * ({@link ProcessorConfig#withIdentifierPolicy} over declared names, {@link ProcessorConfig#withTokenPolicy} over token
     * values), the Unicode data version they are computed against, and §9.1's resource limits
     * ({@link ProcessorConfig#withLimits}) -- under the names that configured them.
     *
     * <p><b>What a run or a response states beside its diagnostics</b>, and what a deployment can publish
     * with no document in hand at all. §8.2's rules read data the UCD does not freeze and are applied at a
     * level this deployment chose, so the same bytes may be accepted here and refused elsewhere; this is the
     * only statement of why, and the only one a sender can consult <em>before</em> writing a document rather
     * than after being refused. It is the policy of this instance's schema registry, which every reader this
     * instance hands out reads under.
     */
    public ProcessorPolicy processorPolicy() {
        return policy;
    }

    /**
     * The [TSON-DATA] §9.1 resource limits this instance applies -- {@link ProcessorConfig#withLimits}, and
     * {@link #processorPolicy()}'s {@code limits} component in one call.
     *
     * <p>A limit is the reading deployment's own choice, so the same bytes may be read here and refused
     * elsewhere; a sender that can consult the bound writes a document that fits, where one that cannot
     * learns it from a refusal. It is one component of one policy rather than a value of its own because a
     * deployment states one policy -- and it stays a component, independent of the two beside it: changing
     * a limit says nothing about what this processor admits as a name.
     */
    public LimitsPolicy limitsPolicy() {
        return policy.limits();
    }

    /** The {@link DataBindContext} {@link #objectReader()}/{@link #objectWriter()}/
            {@link #bindRegistry()} bind against -- see {@link ProcessorConfig#dataBindContext} to customize it. */
    public DataBindContext dataBindContext() {
        return dataBindContext;
    }

    /**
     * Resolves, links, and registers {@code schemaText} -- every {@code !!import} it carries must already be registered
     * here (the bundled schemas are) or be servable by the configured source. Deliberately stops short of compiling --
     * compiling in a chosen mode is a registry's job ({@link #treeRegistry()}/{@link #bindRegistry()}), independent of
     * the object-binding mode this always used internally.
     *
     * @throws IllegalStateException if this instance is {@linkplain #lock() locked}
     */
    public TsonSchema resolve(String schemaText) {
        refuseLocked("resolve");
        TsonSchemaParser parser = new TsonSchemaParser(schemaText);
        SchemaDocument document = parser.parseSchemaDocument();
        return core.register(core.resolveAndLink(document, parser.schemaPositions()));
    }

    /**
     * The recommended read registry -- reads user schemas into an immutable, queryable {@link
     * TsonValue} tree: structure-preserving (record vs map, array vs tuple) with
     * typed leaves and null-safe navigation, and no Java class per schema type. This is what {@link
     * #validate} reads through.
     */
    public TsonCompiledSchemaRegistry treeRegistry() {
        return tree;
    }

    /** The object-binding read registry over this instance's resolution core -- reads user schemas to real Java objects, bound via {@link #dataBindContext()}. */
    public TsonCompiledSchemaRegistry bindRegistry() {
        return bind;
    }

    /**
     * Validates a data document, working out on its own whether a schema applies. If the document
     * declares an {@code !!import}, that URI selects the schema (resolved through this instance's own
     * {@link ProcessorConfig#schemaAccess} and compiled once, in tree mode) and the document's root type-ref
     * (e.g. {@code !person}) selects the type; with no {@code !!import} it's validated schemalessly
     * (Class 1: base syntax, plus the built-in type vocabulary for whatever the wire tags).
     *
     * <p>Returns every problem found, an empty list meaning valid. A problem specific to this document
     * that isn't a value error -- malformed syntax, a schema document where data was expected, a {@code
     * !!import} the source can't provide, a root type the schema doesn't declare, a missing root type-ref
     * -- comes back as a {@link Diagnostic} in the list too, so a caller has one shape to render and never
     * has to catch an exception for a bad input document.
     *
     * <p><b>This <em>is</em> {@link #treeReader()} with a collecting receiver</b>, both halves of it. The
     * reader already resolves an {@code !!import}, selects the root type, checks a schemaless document's own
     * type-refs, and reports every failure around all of that as a diagnostic; validating is that read with
     * its result thrown away. There is no second implementation to drift from this one.
     */
    public List<Diagnostic> validate(String data) {
        return validate(new ByteArrayInputStream(data.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * {@link #validate(String)} straight off a stream -- the real body, since the reader underneath decodes
     * UTF-8 bytes rather than characters and every non-trivial caller (the CLI included) already holds a
     * stream. {@code data} is read incrementally and is not closed here.
     */
    public List<Diagnostic> validate(InputStream data) {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        // No catch: a collecting read reports a base-syntax failure through the receiver like every other
        // problem, so it arrives in `problems` in the order it was found, after whatever the read had already
        // reported. A fault in this library still throws itself out of here, which is the intended difference.
        treeReader().withDiagnostics(problems).read(data);
        return problems.diagnostics();
    }

    /**
     * Validates a *schema* document, the schema-side peer of {@link #validate(String)}: resolves, links,
     * registers and compiles it, and returns every problem found, an empty list meaning it is sound. Like
     * {@link #validate}, it never throws for a bad input document -- malformed syntax, a broken declaration,
     * an unresolved reference and an unloadable {@code !!import} all come back as {@link Diagnostic}s.
     *
     * <p><b>It stops at the first phase that reports anything</b> ([TSON-DATA] §8.1's four error categories
     * are per layer). Parsing is such a phase too: every declaration is parsed and each syntax error reported,
     * and a document that didn't parse whole is not resolved at all -- resolving what survived would report
     * every reference to a broken declaration as unresolved, on top of the syntax error that is the real
     * problem. Then every declaration is resolved
     * before the verdict is given, and only if resolution was clean does linking run -- so a schema with three broken declarations
     * reports three, but a schema with a broken declaration *and* an unresolved reference reports only the
     * former, since the reference may well resolve once the declaration does. Both javac and Swift draw the
     * boundary here: javac attributes every entry before {@code shouldStopPolicyIfError} blocks the next
     * phase, and Swift never reaches SILGen after a Sema error. The alternative -- carrying placeholders
     * forward -- reports consequences of the first error as though they were independent problems.
     *
     * <p><b>A schema is registered only if it is sound.</b> Nothing is added to this instance's registry when
     * the returned list is non-empty, so a failed call leaves no half-resolved entry behind for a later one
     * to trip over.
     *
     * @throws IllegalStateException if this instance is {@linkplain #lock() locked}: a locked instance registers
     *                               nothing, and a refusal of the call is no verdict on the document
     */
    public List<Diagnostic> validateSchema(String schemaText) {
        refuseLocked("validateSchema");
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        try {
            TsonSchemaParser parser = new TsonSchemaParser(schemaText);
            Optional<SchemaDocument> parsed = parser.parseSchemaDocument(problems);
            if (parsed.isEmpty()) {
                return problems.diagnostics();
            }
            SchemaDocument document = parsed.get();

            TsonSchema linked = core.resolveAndLink(document, parser.schemaPositions(), problems);
            if (linked == null) {
                return problems.diagnostics();
            }
            treeRegistry().compile(core.register(linked));
        } catch (SchemaFetchException e) {
            // An !!import naming an identity no configured source will serve. The document fails
            // either way, but it was never checked: nothing here saw the imported schema, so "this schema
            // is wrong" is a verdict this call has no grounds for. Same root pointer as the rest -- what
            // differs is the code and the exception's own Reason, which say respectively that no schema was
            // obtained and whose doing that was.
            problems.report(TsonDiagnostics.ofSchemaUnavailable("", "", e, Optional.empty()));
        } catch (BindMismatchException e) {
            // A class bound to a constructor this schema imports cannot work with it -- a record component
            // the binder cannot analyse, say. The schema may be perfectly good and this call cannot say either way,
            // so it reports the wiring mistake rather than letting a bare runtime exception past a caller who
            // asked for a list of problems, which would read as a fault in this library.
            problems.report(TsonDiagnostics.ofSchemaBindMismatch("", "", e, Optional.empty()));
        } catch (ContentHashMismatchException e) {
            // A ?sha256= pin -- this document's own !!id, or one on an !!import -- against
            // content that does not hash to it. §2.2.1's integrity failure is a verdict on the reference,
            // so it is reported like the rest rather than escaping a call that promised a list.
            problems.report(TsonDiagnostics.ofSchemaError("", "", e.getMessage(), Optional.empty()));
        } catch (SchemaValidationException e) {
            // Whatever the phases still raise rather than report: a document with no !!id, an !!import that
            // loaded and would not link. Author errors about the document as
            // a whole, so they carry the root pointer rather than naming a declaration.
            problems.report(TsonDiagnostics.ofSchemaError("", "", e.getMessage(), Optional.empty()));
        } catch (RuntimeException e) {
            // Base syntax is this document's problem; anything else is a fault in this library and rethrows
            // itself from here rather than being laundered into a false verdict. The schema-side factory,
            // because this document is a schema: the position belongs at the schema end, not the data end.
            problems.report(TsonDiagnostics.ofSchemaSyntaxError("", e));
        }
        return problems.diagnostics();
    }

    /**
     * Closes this instance's schema library ([TSON-SCHEMA] §10.1) and compiles every schema it holds in both read
     * modes, so a schema that does not compile, or a class that cannot be described, fails here rather than on the
     * first read naming it. From here on nothing more is loaded: a document naming a schema this instance does not
     * hold is refused, {@code SCHEMA_NOT_PERMITTED}, and {@link #resolve} and {@link #validateSchema} throw. Reads
     * of the schemas it holds are unchanged. Locking again is harmless; a {@link #fork()} starts unlocked.
     *
     * <p>The registry stays locked when a compile fails.
     *
     * @throws RuntimeException the first compile failure, as the read registry raised it
     */
    public void lock() {
        schemaRegistry().lock();
        for (TsonSchema schema : schemaRegistry().schemas()) {
            tree.get(schema.id());
            bind.get(schema.id());
        }
    }

    /**
     * {@link #lock()}, reporting every compile failure to {@code receiver}, at the root of the schema it is in,
     * rather than throwing the first. A fault in this library still throws.
     */
    public void lock(DiagnosticsReceiver receiver) {
        Objects.requireNonNull(receiver, "receiver");
        schemaRegistry().lock();
        for (TsonSchema schema : schemaRegistry().schemas()) {
            for (TsonCompiledSchemaRegistry registry : List.of(tree, bind)) {
                try {
                    registry.get(schema.id(), receiver);
                } catch (RuntimeException e) {
                    receiver.report(TsonDiagnostics.ofSchemaFailure(SchemaReference.parse(schema.id()).identity(), e));
                }
            }
        }
    }

    private void refuseLocked(String call) {
        if (schemaRegistry().isLocked()) {
            throw new IllegalStateException(call + " loads a schema, and this Tson is locked and loads nothing more: "
                    + "load every schema before lock(), or load this one in a fork()");
        }
    }

    /** The underlying resolved-schema registry -- e.g. for {@code schemaRegistry().get(uri)} on an already-registered identity. */
    public TsonSchemaRegistry schemaRegistry() {
        return core.schemaRegistry();
    }

    /**
     * The resolution core as the on-demand loader -- e.g. {@code
     * loader().loadVocabulary(TsonNumeric.ID)} to reach a schema's compiled vocabulary directly.
     */
    public TsonCompiledSchemaLoader loader() {
        return core;
    }
}
