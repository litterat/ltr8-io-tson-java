package io.ltr8.tson.compiler;

import io.ltr8.tson.atom.StandardAtoms;
import io.ltr8.tson.base.io.ByteSource;
import io.ltr8.tson.base.*;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.base.policy.ProcessorPolicy;

import java.util.function.Function;
import java.util.List;
import java.util.Objects;
import io.ltr8.tson.compiler.stream.EventSkip;
import io.ltr8.tson.compiler.reader.SchemalessTreeReader;
import io.ltr8.tson.compiler.stream.DocumentEnd;
import io.ltr8.tson.compiler.stream.DocumentStart;
import io.ltr8.tson.compiler.stream.TsonEvent;
import io.ltr8.tson.tree.TsonArray;
import io.ltr8.tson.tree.TsonRecord;
import io.ltr8.tson.tree.TsonDocument;
import io.ltr8.tson.tree.TsonValue;

import java.io.InputStream;

/**
 * Reads a TSON data document into an immutable {@link TsonValue} tree -- the tree-producing read-side front
 * door, the inverse of {@link TsonTreeWriter} and the tree-shaped peer of {@link TsonObjectReader} (which
 * produces bound Java objects). Like Jackson's {@code readTree}.
 *
 * <p><b>Two modes, fixed at construction.</b> A reader from {@code Tson#treeReader()} (the {@code
 * (TsonCompiledSchemaRegistry)} constructor) is <i>schema-aware</i>: a document that declares an {@code
 * !!import} is validated against it as the tree is built -- the schema resolves through that environment's
 * own source and the document's root type-ref (e.g. {@code !person}) selects the type, so the tree is
 * structure-preserving (record vs map, array vs tuple) with the schema's own leaf types. A reader built
 * standalone ({@link #TsonTreeReader()}) is <i>schemaless</i> (Class 1): any {@code !!import} the document
 * declares is ignored and the wire is the source of truth -- an array is always an {@link
 * TsonArray} (only a schema-driven read produces a tuple), {@code {}} is an empty {@link
 * TsonRecord}, and leaves are typed by §4 base resolution or the built-in vocabulary.
 * When no {@code !!import} is present the two modes behave identically. {@link #readWithoutSchema} forces
 * the schemaless path on a schema-aware reader.
 *
 * <p>Either way the tree is streamed off the event source ({@link TsonDataStream}) directly, building nodes
 * as events arrive without an intermediate {@code DataValue} AST. A read is fail-fast by default: a malformed
 * document or an out-of-range typed value throws {@link ReadException} at the first problem. {@link
 * #withDiagnostics} swaps that for any other {@link DiagnosticsReceiver} -- a collector gathers every
 * problem in one pass, in schema-aware and schemaless mode alike, and a read that reported anything hands
 * back no tree: a partial one could not say which of its parts to trust ({@link CountingReceiver}). That is
 * what makes this reader, with a collecting receiver, exactly what {@code Tson#validate} delegates to.
 *
 * <p><b>Every problem with the document goes to the receiver, base syntax included.</b> A document that does
 * not lex or parse is reported like any other failure rather than thrown past the receiver, so a collecting
 * read never throws for a bad <i>document</i> -- it hands back no tree and the collector holds why, after
 * whatever it had already found. A fail-fast read still throws, because {@code throwing()} is what throws.
 * A fault in <i>this library</i> is not a document problem and still propagates as itself.
 *
 * <p>A schemaless read also checks type-refs: a built-in name of the libraries its registry is composed with
 * ({@code !uuid}, {@code !ipv4}; the standard libraries' alone without one) must sit on a token and that token must
 * satisfy the atom, and any other name -- having nothing to resolve against -- is
 * {@code UNKNOWN_TYPE_REF}. {@link #preservingUnknownTypeRefs} opts out of that last rule.
 *
 * <p>Wire annotations are captured in both modes: a node carries its own {@code annotations()} (§3.1).
 */
public final class TsonTreeReader {

    /** The schemaless engine this reader falls back to -- strict about type-refs unless {@link #preservingUnknownTypeRefs} said otherwise. */
    private final SchemalessTreeReader schemaless;

    /**
     * The tree-mode compiled-schema registry a schema-aware reader validates through, or {@code null} for a schemaless
     * reader (any {@code !!import} is then ignored).
     */
    private final TsonCompiledSchemaRegistry tree;

    /** Where this reader's reads report their problems -- fail-fast unless {@link #withDiagnostics} said otherwise. */
    private final DiagnosticsReceiver receiver;

    /** The schema {@link #readAs} validates against, or {@code null} until {@link #withSchema} names one. */
    private final List<String> schemaUris;

    /**
     * Everything this reader will admit and spend: [TSON-DATA] §8.2's two name and token surfaces, the
     * Unicode data version behind them, and §9.1's bounds. Fixed at construction: a schema-aware reader's is its
     * registry's, the policy its schemas were linked under, and no derivation changes it.
     */
    private final ProcessorPolicy policy;

    /**
     * Schema-aware -- validates a self-describing document against its {@code !!import}, resolved and
     * compiled through {@code tree}. Used by {@code Tson#treeReader()}.
     *
     * <p><b>Takes the registry rather than building one</b>, so a caller holding a registry shares its
     * compiled-schema cache with every reader made from it instead of each reader compiling the same schema
     * again. That matters most where readers are cheap and frequent: {@code Tson#validate} makes one per
     * call, and a reader that built its own cache would recompile the schema for every document validated.
     *
     * <p><b>Reads under the registry's processor policy</b> ({@code ProcessorConfig#processorPolicy}), the one its
     * schemas were linked under, and can be given no other: a document is judged by the rules its schema was.
     *
     * @throws IllegalArgumentException if {@code tree} is an object-binding registry, whose readers produce
     *         bound objects this reader cannot assemble into a tree
     */
    public TsonTreeReader(TsonCompiledSchemaRegistry tree) {
        this(requireTreeMode(tree), DiagnosticsReceiver.throwing(), null,
                new SchemalessTreeReader(tree.core().schemaRegistry().atoms()),
                tree.core().schemaRegistry().config().processorPolicy());
    }

    /**
     * The compiled-schema registry this reader validates through, or {@code null} if it is schemaless.
     * Package-private: a consumer picks a registry by which one they pass in, and the interesting property
     * -- that every reader derived from this one keeps the same instance, so a schema compiles once -- is
     * otherwise unobservable, since compiling twice differs from compiling once only in cost.
     */
    TsonCompiledSchemaRegistry compiledSchemas() {
        return tree;
    }

    /** Rejects a wrong-mode registry where it is handed over, rather than at the first value it fails to produce a node for. */
    private static TsonCompiledSchemaRegistry requireTreeMode(TsonCompiledSchemaRegistry tree) {
        if (tree.mode() != TsonCompiledSchemaRegistry.Mode.TREE) {
            throw new IllegalArgumentException("a TsonTreeReader needs a tree-mode registry (TsonCompiledSchemaRegistry"
                    + ".tree(core)) -- an object-binding one reads to bound Java objects, not TsonNodes");
        }
        return tree;
    }

    /**
     * Schemaless (Class 1) -- reads the wire structure into a tree, ignoring any {@code !!import} the document
     * declares -- under {@link ProcessorPolicy#defaults()}.
     */
    public TsonTreeReader() {
        this(ProcessorPolicy.defaults());
    }

    /**
     * {@link #TsonTreeReader()} under {@code policy}: [TSON-DATA] §8.2's identifier and token policies and §9.1's
     * limits, stated in code where a reader is built, so a relaxation is greppable and never ambient. A schemaless
     * read has no registry to take a policy from, so this is where it is stated.
     */
    public TsonTreeReader(ProcessorPolicy policy) {
        this(null, DiagnosticsReceiver.throwing(), null, new SchemalessTreeReader(StandardAtoms.VOCABULARY),
                Objects.requireNonNull(policy, "policy"));
    }

    /** Shares {@code tree} rather than rebuilding it -- a derived reader must keep the original's compiled-schema cache, not start an empty one. */
    private TsonTreeReader(TsonCompiledSchemaRegistry tree, DiagnosticsReceiver receiver, List<String> schemaUris,
                           SchemalessTreeReader schemaless, ProcessorPolicy policy) {
        this.tree = tree;
        this.receiver = receiver;
        this.schemaUris = schemaUris;
        this.schemaless = schemaless;
        this.policy = policy;
    }

    /**
     * This reader bound to the schema {@code schemaUri} names, for {@link #readAs} -- a new reader, leaving
     * this one unchanged, sharing its compiled-schema registry. The schema is resolved through the same
     * source and cache a self-describing document's own {@code !!import} goes through, so it must already be
     * registered (e.g. via {@code Tson#resolve}) or be servable by the configured {@code SchemaSource}.
     */
    public TsonTreeReader withSchema(String schemaUri) {
        if (tree == null) {
            throw new IllegalStateException("a schemaless TsonTreeReader has no schema environment to resolve '"
                    + schemaUri + "' through -- obtain one from Tson.treeReader()");
        }
        return new TsonTreeReader(tree, receiver, List.of(schemaUri), schemaless, policy);
    }

    /**
     * This reader bound to the schemas {@code imports} name, for {@link #readAs} -- {@link #withSchema} for a read
     * under several, as a document importing all of them is read: one namespace over their closures, a name two of
     * them declare differently being the collision it is in a schema ([TSON-SCHEMA] §2.2.3).
     */
    public TsonTreeReader withImports(List<String> imports) {
        if (imports.isEmpty()) {
            throw new IllegalArgumentException("withImports needs at least one schema to read under");
        }
        withSchema(imports.getFirst()); // refuses a schemaless reader, naming the schema
        return new TsonTreeReader(tree, receiver, List.copyOf(imports), schemaless, policy);
    }

    /**
     * This reader, keeping a type-ref that names no built-in type instead of reporting it -- a new reader,
     * leaving this one unchanged, sharing its compiled-schema registry.
     *
     * <p>A schemaless read has nothing to resolve {@code !person} against, so by default it is {@code
     * UNKNOWN_TYPE_REF}: §5's vocabulary is a schemaless document's only source of type names
     * ([TSON-DATA] §3.2). This is the opt-out for a caller who wants the wire back as authored, which is a
     * reading of the structure and not a verdict on the document: reading the structure of a document whose
     * {@code !!import} defines those names but is deliberately out of scope, or round-tripping a tree through
     * {@link TsonTreeWriter}. Built-in type-refs
     * are still checked -- {@code !uuid nope} is a problem either way. Affects the schemaless path only; a
     * schema-aware read resolves type-refs against its compiled schema.
     */
    public TsonTreeReader preservingUnknownTypeRefs() {
        return new TsonTreeReader(tree, receiver, schemaUris, schemaless.preserving(), policy);
    }

    /**
     * This reader, reporting through {@code receiver} instead of throwing at the first problem -- a new reader,
     * leaving this one unchanged, sharing its compiled-schema registry.
     *
     * <p>A receiver sees <b>every</b> problem with the document: a value the schema rejects, an unresolvable
     * {@code !!import}, and a document that will not lex or parse. Only a fault in this library is left to
     * throw past it, which is the one thing a caller collecting problems must not have folded into their
     * list.</p>
     *
     * <pre>{@code
     * var problems = DiagnosticsReceiver.collecting();
     * TsonValue tree = tson.treeReader().withDiagnostics(problems).read(source);
     * problems.diagnostics();      // every problem; tree is null if there was any
     * }</pre>
     *
     * <p>Applies to the whole-document entry points only. {@link #read(TsonReadContext)} takes a context that
     * carries its own receiver, and that one wins.
     */
    public TsonTreeReader withDiagnostics(DiagnosticsReceiver receiver) {
        return new TsonTreeReader(tree, receiver, schemaUris, schemaless, policy);
    }

    /**
     * Everything this reader will admit and spend -- the two Unicode policies, the data version behind them,
     * and the resource limits -- what a caller states beside the diagnostics from a read, and what a
     * deployment publishes so a sender never writes a document that would be refused.
     *
     * <p>A schema-aware reader's is its registry's ({@link #TsonTreeReader(TsonCompiledSchemaRegistry)}); a
     * schemaless reader's is the one it was constructed with.
     */
    public ProcessorPolicy processorPolicy() {
        return policy;
    }

    /**
     * The resource limits this reader applies -- {@link #processorPolicy()}'s {@code limits} component, in
     * one call for a caller who wants only that half.
     */
    public LimitsPolicy limitsPolicy() {
        return policy.limits();
    }

    // ── Whole-document entry points ──────────────────────────────────────

    /**
     * Reads {@code source} -- the general entry the {@code String} and {@code InputStream} forms adapt to.
     * {@code ByteSource.of} covers a {@code byte[]}, a {@code ByteBuffer}, a {@code Path} and a mapped file
     * besides, so a further source costs no method here; and a source already in memory is read without a
     * copy ({@code ByteSource.resident()}).
     */
    public TsonValue read(ByteSource source) {
        return counted(r -> r.readRoot(new TsonDataStream(source, policy, r.receiver), false));
    }

    /**
     * Reads {@code source}'s whole document into a {@link TsonValue} tree, fail-fast -- validated against
     * its {@code !!import} if this reader is schema-aware and the document declares one, schemaless
     * otherwise.
     */
    public TsonValue read(String source) {
        try (ByteSource bytes = ByteSource.of(source)) {
            return counted(r -> r.readRoot(new TsonDataStream(bytes, policy, r.receiver), false));
        }
    }

    /** {@link #read(String)} straight off a stream -- reads {@code source}'s bytes (UTF-8) incrementally, never buffering the whole document into a {@code String} first; {@code source} is not closed here. */
    public TsonValue read(InputStream source) {
        try (ByteSource bytes = ByteSource.of(source)) {
            return counted(r -> r.readRoot(new TsonDataStream(bytes, policy, r.receiver), false));
        }
    }

    /** {@link #read(ByteSource)} with the header kept -- see {@link #readDocument(String)}. */
    public TsonDocument readDocument(ByteSource source) {
        return counted(r -> r.readDocument(new TsonDataStream(source, policy, r.receiver)));
    }

    /**
     * Reads {@code source} into a {@link TsonDocument} -- the value <b>and</b> the header directives that
     * govern it, where {@link #read} keeps only the value.
     *
     * <p><b>For a caller who must reproduce or re-route the document without having held its URI.</b> A
     * schema-driven read already records each node's type, which is what lets a writer put the root's
     * {@code !typeName} back; what it discarded was the document's own {@code !!import} and {@code !!id},
     * so round-tripping worked only for a caller who still remembered what governed it. That is fine when
     * the reader and the writer are the same code and a nuisance the moment a tree is handed on -- a server
     * routing a body it has parsed cannot ask the sender again.
     *
     * <p>Reads exactly as {@link #read} does, validating against the document's {@code !!import} where this
     * reader is schema-aware and one is declared. A document declaring no directives is not an error: its
     * header components come back empty.
     *
     * @return the document, or {@code null} where {@link #read} would also return nothing -- a document that
     *         will not lex or parse, reported through this read's receiver rather than thrown past it
     */
    public TsonDocument readDocument(String source) {
        try (ByteSource bytes = ByteSource.of(source)) {
            return counted(r -> r.readDocument(new TsonDataStream(bytes, policy, r.receiver)));
        }
    }

    /** {@link #readDocument(String)} straight off a stream; {@code source} is not closed here. */
    public TsonDocument readDocument(InputStream source) {
        try (ByteSource bytes = ByteSource.of(source)) {
            return counted(r -> r.readDocument(new TsonDataStream(bytes, policy, r.receiver)));
        }
    }

    /**
     * Like {@link #read(String)} but always schemaless -- reads the wire structure, even when the document declares an
     * {@code !!import}. (A schemaless reader's {@link #read} already does this.)
     */
    public TsonValue readWithoutSchema(String source) {
        try (ByteSource bytes = ByteSource.of(source)) {
            return counted(r -> r.readRoot(new TsonDataStream(bytes, policy, r.receiver), true));
        }
    }

    /** {@link #readWithoutSchema(String)} straight off a stream. */
    public TsonValue readWithoutSchema(InputStream source) {
        try (ByteSource bytes = ByteSource.of(source)) {
            return counted(r -> r.readRoot(new TsonDataStream(bytes, policy, r.receiver), true));
        }
    }

    /** {@link #read(ByteSource)} against {@code typeName} -- see {@link #readAs(String, String)}. */
    public TsonValue readAs(ByteSource source, String typeName) {
        return counted(r -> r.readRootAs(new TsonDataStream(source, policy, r.receiver), typeName));
    }

    /**
     * Reads {@code source} as {@code typeName}, declared by the schema {@link #withSchema} named -- for data
     * that isn't self-describing, where you hold the schema out of band. The caller supplies what an {@code
     * !!import} plus a root type-ref would otherwise say, and validation is identical either way; a root
     * type-ref the data does carry is read as part of the value, not used to select the type.
     */
    public TsonValue readAs(String source, String typeName) {
        try (ByteSource bytes = ByteSource.of(source)) {
            return counted(r -> r.readRootAs(new TsonDataStream(bytes, policy, r.receiver), typeName));
        }
    }

    /** {@link #readAs(String, String)} straight off a stream. */
    public TsonValue readAs(InputStream source, String typeName) {
        try (ByteSource bytes = ByteSource.of(source)) {
            return counted(r -> r.readRootAs(new TsonDataStream(bytes, policy, r.receiver), typeName));
        }
    }

    /**
     * Reads one value at {@code ctx}'s current position into a tree -- the low-level form for a caller
     * managing their own {@link TsonReadContext}. Always schemaless and frame-free: it neither inspects a
     * {@code !!import} (an arbitrary position carries no document framing to hold one) nor checks for
     * trailing content; use the {@code String}/{@code InputStream} entry points for a whole document.
     */
    public TsonValue read(TsonReadContext ctx) {
        return schemaless.read(ctx);
    }


    /**
     * Reads the document {@code peek} opened into a tree -- <b>continuing on its stream, not re-reading
     * it</b>. The header is already in hand, so this is the same read the {@code InputStream} entry point
     * performs, minus the part that has happened.
     *
     * <p>The point is choosing <em>this</em> reader after seeing the header -- a different {@code
     * withSchema}, a different receiver -- on a source that cannot be read twice.
     *
     * @throws IllegalArgumentException if this reader's {@code ProcessorPolicy} is not the one the peek was
     *                                  opened under -- the header's tokens were already read under that one
     */
    public TsonValue read(TsonDocumentPeek peek) {
        return counted(r -> r.readPeeked(peek, false));
    }

    /** {@link #read(TsonDocumentPeek)}, ignoring any {@code !!import} the document declares. */
    public TsonValue readWithoutSchema(TsonDocumentPeek peek) {
        return counted(r -> r.readPeeked(peek, true));
    }

    /** {@link #read(TsonDocumentPeek)} with the header kept -- see {@link #readDocument(String)}. */
    public TsonDocument readDocument(TsonDocumentPeek peek) {
        return counted(r -> r.readDocumentPeeked(peek));
    }

    private TsonDocument readDocumentPeeked(TsonDocumentPeek peek) {
        if (peek.failure() != null) {
            readFailure(peek.failure());
            return null;
        }
        try {
            return documentFrom(continuing(peek), requireDataDocument(peek));
        } catch (RuntimeException e) {
            readFailure(e);
            return null;
        }
    }

    /** {@link #read(TsonDocumentPeek)} against {@code typeName} -- see {@link #readAs(String, String)}. */
    public TsonValue readAs(TsonDocumentPeek peek, String typeName) {
        return counted(r -> r.readPeekedAs(peek, typeName));
    }

    private TsonValue readPeekedAs(TsonDocumentPeek peek, String typeName) {
        if (schemaUris == null) {
            throw new IllegalStateException("readAs needs a schema -- call withSchema(uri) or withImports(uris) first");
        }
        if (peek.failure() != null) {
            return readFailure(peek.failure());
        }
        try {
            TsonReadContext ctx = continuing(peek); // any !!import it declares is overridden by withSchema
            if (HeaderReferences.judged(peek.start(), receiver) == null) {
                return refusedHeader(ctx);
            }
            TsonValue result = readAgainstSchema(schemaUris, null, ctx, typeName);
            requireDocumentEnd(ctx);
            return result;
        } catch (RuntimeException e) {
            return readFailure(e);
        }
    }

    private TsonValue readPeeked(TsonDocumentPeek peek, boolean ignoreSchema) {
        if (peek.failure() != null) {
            return readFailure(peek.failure());
        }
        try {
            return valueFrom(continuing(peek), requireDataDocument(peek), ignoreSchema);
        } catch (RuntimeException e) {
            return readFailure(e);
        }
    }

    // ── Internals ────────────────────────────────────────────────────────

    /**
     * One whole-document read, run on a copy of this reader whose receiver counts: a read that reported
     * anything returns no value ({@link CountingReceiver}). Every whole-document entry point comes through here,
     * so the rule is stated once rather than at each of them.
     */
    private <T> T counted(Function<TsonTreeReader, T> read) {
        CountingReceiver counting = new CountingReceiver(receiver);
        T value = read.apply(new TsonTreeReader(tree, counting, schemaUris, schemaless, policy));
        return counting.reported() ? null : value;
    }

    /**
     * The document's header, refused if it opens a <em>schema</em> document -- one whose root is tagged {@code
     * !schema} ([TSON-DATA] §2.2), looked for past the root's annotations and consuming nothing. {@link
     * TsonDataStream} reports that tag rather than refusing it -- classifying a document is §7.1's point, and the
     * schema parser sits on the same stream -- so the Class 1 verdict is taken here, where a data read is what was
     * actually asked for. {@code readAs} does not ask: a caller naming the root's type has said how to read it, which
     * is how a resolved form, a data document rooted {@code !schema}, is read back.
     */
    static DocumentStart requireDataDocument(TsonReadContext ctx) {
        DocumentStart start = (DocumentStart) ctx.next();
        if (DocumentStart.isSchemaTag(EventSkip.typeRefAhead(ctx))) {
            throw new TsonUnsupportedDocumentException(start.position());
        }
        return start;
    }

    /** The same verdict over a document a {@link TsonDocumentPeek} already classified. */
    static DocumentStart requireDataDocument(TsonDocumentPeek peek) {
        if (peek.isSchemaDocument()) {
            throw new TsonUnsupportedDocumentException(peek.start().position());
        }
        return peek.start();
    }

    /**
     * The context this reader continues {@code peek} on -- its own receiver and identifier policy over the
     * stream the peek holds. The lexical half cannot be this reader's: the token policy and §9.1's limits
     * were applied to the tokens the header is made of, so a reader that disagrees with the one that opened
     * the peek is refused rather than quietly reading under a policy it did not state.
     */
    private TsonReadContext continuing(TsonDocumentPeek peek) {
        if (!peek.policy().equals(policy)) {
            throw new IllegalArgumentException("this reader's processor policy differs from the one this "
                    + "document was opened under, and the header has already been read under that one -- "
                    + "continue with a reader sharing it, or read the document from the start");
        }
        peek.stream().reportTokenPolicyTo(receiver);
        return TsonReadContext.of(peek.stream(), receiver, policy.identifierPolicy());
    }

    /**
     * The whole document, header included. Structured as {@link #readRoot} is and for the same reason -- the
     * {@code DocumentStart} event already carries both directives, so keeping them costs a field read rather
     * than a second pass over the source.
     */
    private TsonDocument readDocument(TsonDataStream stream) {
        try {
            TsonReadContext ctx = TsonReadContext.of(stream, receiver, policy.identifierPolicy());
            return documentFrom(ctx, requireDataDocument(ctx));
        } catch (RuntimeException e) {
            readFailure(e);
            return null;
        }
    }

    /** The document's value and header, from a header already read -- shared by the source and peek routes. */
    private TsonDocument documentFrom(TsonReadContext ctx, DocumentStart start) {
        List<SchemaReference> references = HeaderReferences.judged(start, receiver);
        if (references == null) {
            refusedHeader(ctx);
            return null;
        }
        TsonValue root = (tree == null || start.imports().isEmpty())
                ? schemaless.read(ctx)
                : readAgainstSchema(start.imports(), references, ctx, null);
        requireDocumentEnd(ctx);
        return new TsonDocument(start.id(), start.imports(), root);
    }

    private TsonValue readRoot(TsonDataStream stream, boolean ignoreSchema) {
        try {
            TsonReadContext ctx = TsonReadContext.of(stream, receiver, policy.identifierPolicy());
            return valueFrom(ctx, requireDataDocument(ctx), ignoreSchema);
        } catch (RuntimeException e) {
            return readFailure(e);
        }
    }

    /** The document's value alone, from a header already read -- shared by the source and peek routes. */
    private TsonValue valueFrom(TsonReadContext ctx, DocumentStart start, boolean ignoreSchema) {
        List<SchemaReference> references = HeaderReferences.judged(start, receiver);
        if (references == null) {
            return refusedHeader(ctx);
        }
        boolean schemaless = ignoreSchema || tree == null || start.imports().isEmpty();
        if (schemaless && !start.imports().isEmpty()) {
            // A document naming a schema, read without it: its field names are that schema's to judge.
            DefaultTsonReadContext.leavingFieldNamesToTheSchema(ctx);
        }
        TsonValue result = schemaless
                ? this.schemaless.read(ctx)
                : readAgainstSchema(start.imports(), references, ctx, null);
        requireDocumentEnd(ctx);
        return result;
    }

    private TsonValue readRootAs(TsonDataStream stream, String typeName) {
        if (schemaUris == null) {
            throw new IllegalStateException("readAs needs a schema -- call withSchema(uri) or withImports(uris) first");
        }
        try {
            TsonReadContext ctx = TsonReadContext.of(stream, receiver, policy.identifierPolicy());
            // The header: any !!import it declares is overridden by withSchema, and still judged.
            if (HeaderReferences.judged((DocumentStart) ctx.next(), receiver) == null) {
                return refusedHeader(ctx);
            }
            TsonValue result = readAgainstSchema(schemaUris, null, ctx, typeName);
            requireDocumentEnd(ctx);
            return result;
        } catch (RuntimeException e) {
            return readFailure(e);
        }
    }

    /**
     * A document that will not lex or parse, reported through this read's own receiver rather than thrown
     * past it -- so a collecting read never throws for a bad <i>document</i>, and a fail-fast one still
     * throws, because its receiver does when handed this.
     *
     * <p><b>Why the receiver rather than the caller.</b> The lexer is fail-fast and the stream is lazy, so a
     * base-syntax failure surfaces mid-read, after any earlier value-level problem has already been reported
     * -- which used to leave a collecting caller holding a populated collector <em>and</em> an exception,
     * with no way to tell that the two belonged to one document. Reporting it is also the only way the
     * problem reaches a caller who asked for problems: {@code TsonDiagnostics.ofBaseSyntaxError} is public
     * precisely because one of the three exception types is not nameable outside this module, and having
     * every caller invoke it was the library conceding the classification is required while making each of
     * them ask for it.
     *
     * <p>Nothing continues past this, and nothing pretends to: the read is over and hands back no tree. That
     * is the same shape an unreachable {@code !!import} already had ({@link #readAgainstSchema}) -- report
     * once, abandon the value -- rather than a new one.
     *
     * <p>{@code ofBaseSyntaxError} rethrows anything that is not one of §8.1's three base-syntax failures,
     * so a fault in this library still reaches the caller as itself: a bug is not a verdict on the document.
     *
     * <p><b>A limit refusal comes through here too, and is classified apart</b> ([TSON-DATA] §9.1): the read
     * ends the same way -- report once, hand back nothing -- but what is reported says this processor
     * declined rather than that the document is malformed, which is the whole of {@link
     * Diagnostic#ofLimitExceeded}'s reason for existing beside {@code ofBaseSyntaxError}.
     */
    private TsonValue readFailure(RuntimeException e) {
        receiver.report(e instanceof LimitExceededException limit
                ? Diagnostic.ofLimitExceeded(limit)
                : TsonDiagnostics.ofBaseSyntaxError(e));
        return null;
    }

    /** A document whose header named no schema reference, reported already: its value is skipped unjudged. */
    private static TsonValue refusedHeader(TsonReadContext ctx) {
        DefaultTsonReadContext.discardUnjudged(ctx);
        requireDocumentEnd(ctx);
        return null;
    }

    /**
     * Pulls the event after the document's value, which must be {@code DocumentEnd}.
     *
     * <p><b>The pull is the point, not the assertion.</b> {@link TsonDataStream} is lazy, and its root frame
     * is what rejects trailing content -- but only when something asks for an event past the root value. Drop
     * this call and {@code "{ a: 1 } junk"} reads clean. The {@code instanceof} check is then belt-and-braces:
     * the pull itself throws {@code ParseException} first on any real document.
     */
    private static void requireDocumentEnd(TsonReadContext ctx) {
        TsonEvent trailing = ctx.next();
        if (!(trailing instanceof DocumentEnd)) {
            throw new IllegalStateException("unexpected trailing event after the document's value: " + trailing);
        }
    }

    /**
     * Reads the root value against {@code schemaUris}'s type -- {@code typeName} when {@link #readAs} supplied
     * one, else the document's own root type-ref.
     *
     * <p>A problem reaching the schema is reported through {@code ctx} like any other, so a fail-fast reader
     * still throws while a collecting one gets it as a {@link Diagnostic} -- the same promise {@link
     * Tson#validate} makes. The document's own value is then skipped so the stream still lands on {@code
     * DocumentEnd} and {@link #requireDocumentEnd} stays meaningful -- parsed, so a syntax error still reports,
     * and judged by no other rule, since no schema is judging it ({@link DefaultTsonReadContext#discardUnjudged}).
     */
    private TsonValue readAgainstSchema(List<String> schemaUris, List<SchemaReference> references,
            TsonReadContext ctx, String typeName) {
        TsonCompiledSchema compiled;
        try {
            // Every problem with the schema, not just the first, and each keeping the declaration and
            // position it was reported against. They go to this reader's own receiver rather than through
            // ctx.report, which would rebuild them from the *data* cursor -- stamping a data position on a
            // problem in a schema and discarding the schema pointer, which is the misattribution this
            // reports its way out of.
            compiled = references == null ? tree.get(schemaUris, receiver)
                    : tree.get(schemaUris, references, receiver);
        } catch (RuntimeException e) {
            // No compiled schema at all: one problem, and there is nothing to enumerate. What kind of
            // problem is SchemaFailure's -- an unfetchable or malformed schema is the author's, a bind
            // mismatch is the reading application's, and coding them alike would make the second read as
            // the first.
            SchemaFailure failure = SchemaFailure.of(e);
            return abandon(ctx, failure, e.getMessage(), String.join(" ", schemaUris));
        }
        if (compiled == null) {
            // Reported above; skip the value so the stream still lands on DocumentEnd.
            DefaultTsonReadContext.discardUnjudged(ctx);
            return null;
        }
        String name = typeName;
        if (name == null) {
            // Past any leading annotations, which are part of the root value rather than something before it:
            // `@doc:"..." !api { ... }` annotates and types one value ([TSON-DATA] §3.3), and TSON having no
            // comment syntax makes an annotation the only way a document can say what it is for. Looked past
            // rather than consumed, so the reader below still builds them into what it returns.
            String found = EventSkip.typeRefAhead(ctx).orElse(null);
            if (found == null) {
                return abandon(ctx, Diagnostic.Code.VALIDATION_ERROR,
                        "data imports a schema but has no root type-ref (e.g. `!person`) to select a type",
                        "a root type-ref", "(none)");
            }
            name = found;
        }
        TsonTypeReader<?> reader = compiled.find(name).orElse(null);
        if (reader == null) {
            // The root-position analogue of an unrecognized field, answered the same way: the prose names
            // the nearest declared type, and `expected` carries the closed set the ref could have named.
            return abandon(ctx, Diagnostic.Code.UNKNOWN_TYPE, compiled.unknownTypeMessage(name),
                    compiled.declaredTypeNames(), name);
        }
        // Seeded with the name the author wrote, so a pointer read through an alias says /pct/... rather than
        // naming the entry it reaches -- see rootDeclaration.
        return (TsonValue) reader.read(rooted(ctx, compiled, name));
    }

    /** {@code ctx} rooted at the declaration a read entered through, when the schema declares one. */
    private static TsonReadContext rooted(TsonReadContext ctx, TsonCompiledSchema compiled, String typeName) {
        return compiled.rootDeclaration(typeName).map(ctx::underDeclaration).orElse(ctx);
    }

    /**
     * Reports {@code code}/{@code message}, discards the root value unjudged ({@link
     * DefaultTsonReadContext#discardUnjudged}), and yields no tree -- see {@link
     * #readAgainstSchema}. There is deliberately no overload that omits {@code expected}/{@code actual}: a
     * facade-level failure is exactly the kind a machine consumer must be able to act on without reading
     * prose, and the omitting overload this used to have is how three of them ended up with a blank
     * structured half. See {@code design/diagnostic-model.md} on what each field is for.
     */
    private static TsonValue abandon(TsonReadContext ctx, Diagnostic.Code code, String message, String expected,
            String actual) {
        ctx.report(code, message, expected, actual);
        DefaultTsonReadContext.discardUnjudged(ctx);
        return null;
    }

    /**
     * {@link #abandon}, for the one failure that has something to say beyond its code: a schema that could
     * not be obtained carries {@code SchemaFetchException.Reason}, and dropping it here is dropping it
     * everywhere, since a collecting receiver is how almost every read of a fetched schema now hears about
     * one. The classification and the reason are one value, so they travel as one rather than as a code
     * beside a field a later call site can forget.
     */
    private static TsonValue abandon(TsonReadContext ctx, SchemaFailure failure, String message, String actual) {
        ctx.report(failure.code(), message, failure.expected(), actual);
        DefaultTsonReadContext.discardUnjudged(ctx);
        return null;
    }
}
