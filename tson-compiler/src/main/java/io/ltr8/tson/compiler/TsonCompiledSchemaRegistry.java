package io.ltr8.tson.compiler;

import io.ltr8.tson.base.CountingReceiver;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.tson.encoding.plan.UnboundValues;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.compiler.reader.ValueReaderFactoryRegistry;
import io.ltr8.tson.compiler.reader.ValueReaderFactoryResolver;
import io.ltr8.tson.base.SchemaReference;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * A per-mode registry of compiled <b>user</b> schemas, over a shared {@link TsonCompiledVocabularyRegistry}
 * (the bind-mode resolution core). The parallel to that class: {@code TsonCompiledVocabularyRegistry} holds the
 * compiled vocabulary every schema resolves against; this holds compiled user schemas, read in one mode.
 * Built via {@link #tree} or {@link #bind} -- the read mode is which factory the registry was made with,
 * not a parameter threaded through compile, so two registries over one core read the same schema as a
 * queryable {@code TsonValue} tree or as real Java objects.
 *
 * <p><b>Resolution is always bind-anchored, so it is delegated to the core regardless of this registry's
 * own read mode.</b> Resolving a schema's own {@code !enum}/{@code !integer} instances binds them to
 * {@code schema.meta} objects (a DOM reader's {@code Map} output can't stand in), so every mode shares the
 * one bind-mode core for resolution; only the final compile of the already-resolved, already-linked schema
 * runs in this registry's mode, through the mode's factory set alone: the schema's constructor usage was already
 * validated when it was linked.
 */
public final class TsonCompiledSchemaRegistry {

    /**
     * Which of the two factory sets this registry was built with. The read mode is otherwise invisible in
     * the type -- both modes are a {@code TsonCompiledSchemaRegistry} -- so a reader handed one can check
     * that it is the mode it can actually consume, rather than casting whatever comes back and failing at
     * the first value read. Package-private: a consumer picks a mode by calling {@link #tree} or {@link
     * #bind}, and never needs to ask afterwards.
     */
    enum Mode {
        TREE, BIND
    }

    private final TsonCompiledVocabularyRegistry core;
    private final ValueReaderFactoryResolver factories;
    private final Mode mode;
    private final Map<String, TsonCompiledSchema> compiled = new ConcurrentHashMap<>();

    /**
     * How many combinations of imports a registry holds compiled. Whoever sends a document chooses its imports, so
     * the combinations a registry can be asked for grow with the subsets of what it holds. Two small schemas over the
     * bundled data-format libraries retain about 180 KB, and one evicted costs its next reader a link and a compile.
     */
    static final int COMBINATIONS = 64;

    /** Each combination's compile, by its members' canonical identities in canonical order. */
    private final Map<List<String>, TsonCompiledSchema> combinations = new ConcurrentHashMap<>();

    /** {@link #combinations}' keys in the order they went in, the eldest evicted first. */
    private final Queue<List<String>> combinationsInserted = new ConcurrentLinkedQueue<>();

    private TsonCompiledSchemaRegistry(TsonCompiledVocabularyRegistry core, ValueReaderFactoryResolver factories,
                                       Mode mode) {
        this.core = core;
        this.factories = factories;
        this.mode = mode;
    }

    /** The read mode this registry compiles in -- see {@link Mode}. */
    Mode mode() {
        return mode;
    }

    /**
     * A registry that reads user schemas into an immutable, queryable {@link
     * io.ltr8.tson.tree.TsonValue} tree -- structure-preserving (record vs map, array vs tuple) with
     * typed leaves and null-safe navigation, and no Java class per schema type (hence no {@code
     * DataBindContext}). The recommended read mode; {@link #bind} is the object-binding alternative.
     */
    public static TsonCompiledSchemaRegistry tree(TsonCompiledVocabularyRegistry core) {
        return new TsonCompiledSchemaRegistry(core, ValueReaderFactoryRegistry.tree(), Mode.TREE);
    }

    /**
     * A registry that reads user schemas to real, object-bound Java values -- a {@code RecordBindReader}
     * produces a bound object (a caller's own class), not a plain {@code Map}. It binds under the context of the
     * config the core's schemas are linked under, and takes no other: a second one would bind data to classes
     * other than the ones the same types' value entries were bound to. A schema obtained here is refused where its
     * closure holds a value entry no class binds ({@code UnboundValues}).
     */
    public static TsonCompiledSchemaRegistry bind(TsonCompiledVocabularyRegistry core) {
        return new TsonCompiledSchemaRegistry(core,
                ValueReaderFactoryRegistry.bind(core.schemaRegistry().config().dataBindContext()), Mode.BIND);
    }

    /**
     * The compiled reader for the schema at {@code uri} -- resolved through the core, compiled in this
     * registry's mode, cached by canonical identity so repeated reads of the same schema compile once. The
     * core resolves the schema (into its own linked form) but does not compile it; this registry compiles
     * that linked form in its own mode, so a user schema is never bind-compiled in the core just to be read
     * here. The core is asked to resolve on every call (not only on a cache miss) so this reference's own
     * {@code ?sha256=} pin is verified against the identity's content each time ([TSON-SCHEMA] §10.2); the
     * core caches the resolution itself, so a repeat is cheap.
     */
    public TsonCompiledSchema get(String uri) {
        SchemaReference reference = SchemaReference.parse(uri);
        TsonSchema linked = core.resolveLinked(uri, reference, null);
        refuseUnbound(linked, null);
        return compiledFor(reference.identity(), linked);
    }

    /**
     * {@link #get(String)} reporting every problem in the schema through {@code receiver} rather than
     * throwing at the first, returning {@code null} when anything was reported.
     *
     * <p>What a *data* read uses to say what is wrong with the schema the document names, so `tson validate`
     * and `tson compile` give the same account of the same broken schema instead of one flattening it to its
     * first error. Nothing is cached for a schema that reported: only a schema that resolved, linked and
     * compiled cleanly gets an entry.
     */
    public TsonCompiledSchema get(String uri, DiagnosticsReceiver receiver) {
        return get(uri, SchemaReference.parse(uri), receiver);
    }

    private TsonCompiledSchema get(String uri, SchemaReference reference, DiagnosticsReceiver receiver) {
        TsonSchema linked = core.resolveLinked(uri, reference, receiver);
        if (linked == null || refuseUnbound(linked, receiver)) {
            return null;
        }
        return compiledFor(reference.identity(), linked);
    }

    /**
     * {@link #get(String, DiagnosticsReceiver)} for a read under several schemas, as a data document importing all of
     * them is read ([TSON-DATA] §2.2): one namespace over their closures, with the collision rule a schema's imports
     * are judged by ([TSON-SCHEMA] §2.2.3) -- a name two of them declare differently refuses the whole namespace.
     * One import (in any number of spellings) is that schema's own compilation.
     *
     * <p>Several are linked as a schema of no entries of its own importing each of them, under an identity derived
     * from theirs ({@link #combinationIdentity}) that is never registered. Order carries nothing (§2.2.3), so one
     * set is one compilation whatever order and spellings name it: the link is handed the members in canonical
     * order, each by its identity alone, so what a read observes of it, down to the order a diagnostic lists names
     * in, is a function of the set. A registry holds {@link #COMBINATIONS} of them and evicts the eldest, which its
     * next read links and compiles again, to the same answer. Each import is resolved on every call, its pin
     * verified, before any of that is consulted.
     */
    public TsonCompiledSchema get(List<String> imports, DiagnosticsReceiver receiver) {
        return get(imports, imports.stream().map(SchemaReference::parse).toList(), receiver);
    }

    /** {@link #get(List, DiagnosticsReceiver)} over {@code imports} already read, {@code references} in their order. */
    TsonCompiledSchema get(List<String> imports, List<SchemaReference> references, DiagnosticsReceiver receiver) {
        List<String> members = references.stream().map(SchemaReference::identity).distinct().sorted().toList();
        if (members.size() == 1) {
            for (int i = 1; i < imports.size(); i++) {
                // Another spelling of the one identity: a second, distinct pin is an error in either order (§2.2.3).
                if (core.resolveLinked(imports.get(i), references.get(i), receiver) == null) {
                    return null;
                }
            }
            return get(imports.getFirst(), references.getFirst(), receiver);
        }
        for (int i = 0; i < imports.size(); i++) {
            // Each resolved on its own first: its pin verified, and every problem in it reported as for one import.
            if (core.resolveLinked(imports.get(i), references.get(i), receiver) == null) {
                return null;
            }
        }
        TsonCompiledSchema cached = combinations.get(members);
        if (cached != null) {
            return cached;
        }
        CountingReceiver counting = new CountingReceiver(receiver);
        TsonSchema linked = TsonSchemaLinker.link(new TsonResolvedSchema(combinationIdentity(members),
                members.stream().map(TsonCompiledSchemaRegistry::referenceTo).toList(), Map.of()),
                core.schemaRegistry(), counting);
        return counting.reported() || refuseUnbound(linked, receiver) ? null : remembered(members, compile(linked));
    }

    /**
     * {@code fresh}, held unless a race held another first. <b>Eviction is on the insert path alone</b>, so a hit
     * stays one {@code get}: racing inserts may hold one more each than the bound until each evicts, and two
     * evicting together may take more than they need, which costs a relink and never changes an answer.
     */
    private TsonCompiledSchema remembered(List<String> members, TsonCompiledSchema fresh) {
        TsonCompiledSchema raced = combinations.putIfAbsent(members, fresh);
        if (raced != null) {
            return raced;
        }
        combinationsInserted.add(members);
        while (combinations.size() > COMBINATIONS) {
            List<String> eldest = combinationsInserted.poll();
            if (eldest == null) {
                break;
            }
            combinations.remove(eldest);
        }
        return fresh;
    }

    int combinationsHeld() {
        return combinations.size();
    }

    /**
     * The identity a combination is linked under: a path-only identity ([TSON-DATA] §2.2.1) named by a digest of its
     * members' canonical identities in canonical order.
     */
    private static String combinationIdentity(List<String> members) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(String.join("\n", members).getBytes(StandardCharsets.UTF_8));
            return "/imports/" + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required of every Java platform", e);
        }
    }

    /** The canonical text of an unpinned reference naming {@code identity} ({@link SchemaReference#toString}). */
    private static String referenceTo(String identity) {
        return identity.startsWith("/") ? identity : "https://" + identity;
    }

    /**
     * The cached compilation for {@code identity}, compiling on a miss. <b>A plain {@code get}, then the compile
     * outside any lock, then {@code putIfAbsent}</b>: every read reaches this and all but the first hit, so the
     * hit takes no lock; and a compile reaches this again for each schema an extern names ([TSON-SCHEMA] §7.9),
     * which a compile inside {@code computeIfAbsent} could not do on one map. On the miss the race is harmless --
     * two threads compiling one schema, the first entry kept and handed to both.
     */
    private TsonCompiledSchema compiledFor(String identity, TsonSchema linked) {
        TsonCompiledSchema cached = compiled.get(identity);
        if (cached != null) {
            return cached;
        }
        TsonCompiledSchema fresh = compile(linked);
        TsonCompiledSchema raced = compiled.putIfAbsent(identity, fresh);
        return raced != null ? raced : fresh;
    }

    /**
     * Compiles an already-resolved, already-linked schema in this registry's mode, uncached; a schema one of its
     * externs names is compiled once, through this registry's cache, and shared.
     */
    public TsonCompiledSchema compile(TsonSchema linked) {
        refuseUnbound(linked, null);
        return TsonSchemaCompiler.compile(linked, factories, foreignSchemas, true);
    }

    /**
     * This registry's cache, as a compile obtains the schema a foreign value is read in, and as a writer obtains the
     * compiled schema of each scope it tags in ({@link TsonObjectWriter#describing(TsonSchema, String)}).
     */
    private final TsonSchemaCompiler.ForeignSchemas foreignSchemas =
            linked -> compiledFor(SchemaReference.parse(linked.id()).identity(), linked);

    /**
     * The compiled schema of {@code linked}, a schema held in this registry's schema registry or one its externs
     * reach, through the cache a compile obtains a foreign schema from: compiled once, on the first ask.
     */
    TsonCompiledSchema compiled(TsonSchema linked) {
        return foreignSchemas.compiled(linked);
    }

    /** {@code bind}, refused where it is a tree-mode registry, as a facade binding objects is handed it. */
    static TsonCompiledSchemaRegistry requireBindMode(TsonCompiledSchemaRegistry bind, String facade) {
        if (bind.mode != Mode.BIND) {
            throw new IllegalArgumentException("a " + facade + " needs an object-binding registry "
                    + "(TsonCompiledSchemaRegistry.bind(core)) -- a tree-mode one reads to TsonNodes");
        }
        return bind;
    }

    /** {@code UnboundValues.refuse}, in a bind registry; a tree registry refuses nothing. */
    private boolean refuseUnbound(TsonSchema linked, DiagnosticsReceiver receiver) {
        return mode == Mode.BIND && UnboundValues.refuse(linked, receiver);
    }

    /** The bind-mode resolution core this registry reads user schemas against. */
    public TsonCompiledVocabularyRegistry core() {
        return core;
    }
}
