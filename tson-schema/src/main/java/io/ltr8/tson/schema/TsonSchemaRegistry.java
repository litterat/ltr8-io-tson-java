package io.ltr8.tson.schema;

import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.base.CanonicalIdentity;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Optional;

/**
 * A store of linked schemas keyed by canonical identity ({@code [TSON-DATA] §2.2.1}), mirroring
 * Part 2 §10.1's "schema library" concept. {@link #register} only accepts a {@link
 * TsonSchema} -- proof, at the type level, that {@code TsonSchemaLinker.link} already ran (import
 * merging, subtype and kind indexes, reference validation) -- and does nothing
 * but store it; once admitted, a schema is never overwritten or removed, and its {@link TsonSchema#entries()} are
 * an unmodifiable map. So a registry is append-only, and every schema in it is closed over schemas in it.
 *
 * <p><b>A registry is a root or a fork.</b> {@link #fork} gives a new registry holding a copy of each of this one's
 * schemas, which loads from there; neither writes to the other. Every schema a registry holds names it as its {@link
 * TsonSchema#registry()}. The standard library's six bundled schemas are a locked root, and every registry a {@code
 * Tson} holds is forked from it. {@link #lock} closes a registry
 * to registration, which is a deployment's choice ([TSON-SCHEMA] §10.1).
 *
 * <p><b>Linking and storing are two operations, not one</b>, following the pipeline's own compiler
 * vocabulary (parse -&gt; resolve -&gt; link -&gt; register -&gt; compile -&gt; read): a caller calls
 * {@code TsonSchemaLinker.link} explicitly against this registry, which its {@code !!import}s and externs are
 * loaded from and which the linked schema names ({@link TsonSchema#registry()}), and only then calls
 * {@link #register}. Two consequences: {@code register} cannot silently do the wrong
 * thing with an unlinked schema (there's no overload that accepts one), and "has this been linked" is
 * answered by the compiler, not by a flag every caller has to remember to check.
 *
 * <p>Implements {@link TsonSchemaLoader} itself (a thin delegation to {@link #get}), so it can be handed where a
 * loader is taken.
 *
 * <p>Callers never need to compute a canonical identity themselves -- both {@link #register} (from
 * the schema's own {@code !!id}) and {@link #get} (from whatever raw URI a caller has, e.g. off a
 * document's {@code !!import} list) canonicalize internally.
 *
 * <p><b>{@link #register} refuses any schema whose {@link TsonSchema#bootstrap()} is {@code true}</b> -- the
 * kernel's pre-loaded form ([TSON-SCHEMA] §3.4). {@code bootstrap()} is a real, stored flag that only {@code
 * KernelBootstrapResolver.kernelSchema()} ever sets, so this guard keeps proving, continuously,
 * that the kernel's own identity can only ever be registered by something that genuinely came
 * from the real bootstrap reader -- not just something shaped like it. {@code
 * TsonSchemaLinker.linkBootstrap} is the one sanctioned way to turn the raw bootstrap form into a
 * {@link TsonSchema} without this rejection -- it lives there because it's a linking operation,
 * not a storage one, and this registry never stores its own result anyway
 * (a caller that also needs it *persisted* under its own identity still can't register that result
 * directly -- it's still {@code bootstrap() == true}); the one way the kernel's own identity can
 * actually be registered is resolving its document a second time, ordinarily (never setting {@code
 * bootstrap}), against a coordinator seeded from the one-off linked bootstrap result.
 */
public final class TsonSchemaRegistry implements TsonSchemaLoader {

    /**
     * Identity -&gt; schema. <b>Concurrent, and read without a lock</b>: every data read reaches a lookup here
     * (through the resolution cache above it), and in a server that registered its schemas at startup the
     * answer is present essentially every time. Writes and {@link #fork} take {@link #registration}, which no
     * lookup does. No iteration order is exposed, so nothing depends on the map's own.
     */
    private final Map<String, TsonSchema> schemas;
    private final ProcessorConfig config;
    /** Canonical identity -&gt; library, in the order given. */
    private final Map<String, TsonLibrary> libraries;
    private final List<TsonLibrary> inOrder;
    private final AtomVocabulary atoms;
    /**
     * The registry this one was forked from, {@code null} for a root: where a schema this one holds a copy of was
     * linked, this one or one up the chain.
     */
    private final TsonSchemaRegistry base;

    /**
     * Held by every registration, {@link #lock} and {@link #fork}. A schema is registered after the schemas it
     * depends on, but a copy of a concurrent map taken while they are registered can see the later entry and miss
     * the earlier; excluding registration while the copy is taken is what makes every fork closed.
     */
    private final Object registration = new Object();
    private volatile boolean locked;

    /**
     * An empty root registry, whose schemas are linked under {@code config} and read with the atoms {@code
     * libraries} declare. It links none of the libraries' documents: {@code TsonCompiledVocabularyRegistry} does.
     *
     * @throws IllegalArgumentException if two of {@code libraries} name one identity
     */
    public TsonSchemaRegistry(ProcessorConfig config, List<TsonLibrary> libraries) {
        this(Objects.requireNonNull(config, "config"), byIdentity(libraries), List.copyOf(libraries),
                AtomVocabulary.of(libraries.stream().map(TsonLibrary::atoms).toList()), null, new ConcurrentHashMap<>());
    }

    private TsonSchemaRegistry(ProcessorConfig config, Map<String, TsonLibrary> libraries, List<TsonLibrary> inOrder,
            AtomVocabulary atoms, TsonSchemaRegistry base, Map<String, TsonSchema> schemas) {
        this.config = config;
        this.libraries = libraries;
        this.inOrder = inOrder;
        this.atoms = atoms;
        this.base = base;
        this.schemas = schemas;
    }

    private static Map<String, TsonLibrary> byIdentity(List<TsonLibrary> libraries) {
        Map<String, TsonLibrary> byIdentity = new LinkedHashMap<>();
        for (TsonLibrary library : Objects.requireNonNull(libraries, "libraries")) {
            String identity = CanonicalIdentity.canonicalize(library.id());
            if (byIdentity.putIfAbsent(identity, library) != null) {
                throw new IllegalArgumentException("two libraries name the identity '" + identity + "'");
            }
        }
        return Collections.unmodifiableMap(byIdentity);
    }

    /** The registry this one was forked from, empty for a root. */
    public Optional<TsonSchemaRegistry> base() {
        return Optional.ofNullable(base);
    }

    /**
     * Whether this registry was forked from {@code other}, directly or through the forks between. Every schema held
     * here was linked in this registry, or is a copy of one linked in a registry this answers {@code true} for.
     */
    public boolean isForkOf(TsonSchemaRegistry other) {
        for (TsonSchemaRegistry up = base; up != null; up = up.base) {
            if (up == other) {
                return true;
            }
        }
        return false;
    }

    /**
     * The configuration the schemas linked in this registry are linked under, and that a resolution core over it
     * resolves, links and binds with. A fork has its base's, except a root's fork under another ({@link
     * #fork(ProcessorConfig)}), whose copies of the root's schemas were linked under the root's. The six bundled
     * schemas are that case: linked once, under the defaults, in the standard library's registry, the root every
     * registry a {@code Tson} holds is forked from under that {@code Tson}'s config.
     */
    public ProcessorConfig config() {
        return config;
    }

    /**
     * The atoms every lookup made on behalf of a schema held here reads, the ones its {@link #libraries()} declare: a
     * fork has its base's, so a schema and its copies in the forks read alike.
     */
    public AtomVocabulary atoms() {
        return atoms;
    }

    /** The libraries this registry was built over, in the order given; a fork has its base's. */
    public List<TsonLibrary> libraries() {
        return inOrder;
    }

    /** The library naming {@code uri}'s identity, in any spelling of it. */
    public Optional<TsonLibrary> library(String uri) {
        return Optional.ofNullable(libraries.get(CanonicalIdentity.canonicalize(uri)));
    }

    /**
     * A new, unlocked registry under this one's config, holding a copy of each of this one's schemas whose {@link
     * TsonSchema#registry()} is the fork, every other field shared with the original. It loads from there and never
     * writes to this registry, nor this one to it. The copies are taken with registration excluded, so every identity
     * a schema in the fork depends on is in the fork.
     */
    public TsonSchemaRegistry fork() {
        return forkUnder(config);
    }

    /**
     * {@link #fork()} under {@code config}, which only a root registry allows: a fork's schemas were linked under
     * its config, so a fork of it holding them under another would state guarantees they were never linked under.
     * A second policy or profile is a second fork of the root, such as the standard library's six, which no
     * configuration reaches.
     *
     * @throws IllegalStateException if this registry is itself a fork
     */
    public TsonSchemaRegistry fork(ProcessorConfig config) {
        Objects.requireNonNull(config, "config");
        if (base != null) {
            throw new IllegalStateException("this registry is a fork, and a fork takes its base's config with its "
                    + "schemas, which were linked under it: fork the root registry under the other config instead");
        }
        return forkUnder(config);
    }

    private TsonSchemaRegistry forkUnder(ProcessorConfig config) {
        synchronized (registration) {
            TsonSchemaRegistry fork = new TsonSchemaRegistry(config, libraries, inOrder, atoms, this,
                    new ConcurrentHashMap<>(schemas.size()));
            schemas.forEach((identity, schema) -> fork.schemas.put(identity, schema.heldBy(fork)));
            return fork;
        }
    }

    /**
     * Closes this registry to registration: {@link #register} and {@link #registerIfAbsent} refuse from here on, so
     * a resolution core over it loads nothing more and refuses a reference to a schema it does not hold. Lookups and
     * {@link #fork} are unaffected, a fork starts unlocked, and locking twice is locking once.
     */
    public void lock() {
        synchronized (registration) {
            locked = true;
        }
    }

    public boolean isLocked() {
        return locked;
    }

    /**
     * Stores {@code schema}, which was linked in this registry. A schema linked in another is refused, a fork's
     * base among them: what a fork holds of its base's it has from {@link #fork}, and a schema linked in the base
     * since may depend on schemas the fork does not hold.
     *
     * @throws SchemaValidationException if a schema is already registered under its identity
     * @throws IllegalArgumentException if its {@link TsonSchema#registry()} is another registry
     * @throws IllegalStateException if this registry is locked
     */
    public TsonSchema register(TsonSchema schema) {
        String identity = checkRegistrable(schema);
        checkLinkedHere(schema);
        synchronized (registration) {
            checkOpen(schema);
            if (schemas.putIfAbsent(identity, schema) != null) {
                throw new SchemaValidationException("a schema is already registered under '" + identity + "'");
            }
        }
        return schema;
    }

    /**
     * Registers {@code schema} if its identity is free, and otherwise returns the schema already registered
     * under it -- {@link #register} for a caller whose own contract is <em>idempotent</em> resolution rather
     * than "register this, and fail if it is already there".
     *
     * <p><b>Why this exists as a second method rather than softening the first.</b> The on-demand resolve
     * path (a data document naming a schema this registry has not seen) is a lookup that fills the cache on
     * a miss, so two threads reaching the miss together both resolve the same document from the same source
     * and both arrive here with equivalent results; the registration lock orders their puts and nothing more.
     * Under {@link #register} the loser gets "a schema is already registered under ...", which on a read
     * surfaces as a {@code SCHEMA_ERROR} against a document that has nothing wrong with it. Taking the winner's
     * entry is the answer there, and everything downstream keys on identity, so which of two equivalent linked
     * forms wins does not matter.
     *
     * <p>{@link #register} stays strict, because registering the same identity twice <em>explicitly</em> is
     * still an error and "no overwrite" is half of what makes a registry append-only. Nothing here overwrites
     * either: the first entry for an identity is the only one that ever exists.
     *
     * <p>A locked registry still hands back a schema it holds under the identity, since that registers nothing: a
     * resolution that raced the lock and lost the race to register is answered as one that started after it.
     *
     * @throws IllegalArgumentException and {@link IllegalStateException} as {@link #register} does
     */
    public TsonSchema registerIfAbsent(TsonSchema schema) {
        String identity = checkRegistrable(schema);
        checkLinkedHere(schema);
        synchronized (registration) {
            TsonSchema existing = schemas.get(identity);
            if (existing != null) {
                return existing;
            }
            checkOpen(schema);
            schemas.put(identity, schema);
            return schema;
        }
    }

    /** The validation both registration paths share; returns the canonical identity to key on. */
    private static String checkRegistrable(TsonSchema schema) {
        if (schema.bootstrap()) {
            throw new SchemaValidationException("'" + schema.id() + "' is the kernel's pre-loaded form "
                    + "(bootstrap() == true) -- the kernel's own identity "
                    + "must be registered via a schema resolved ordinarily, which never sets bootstrap, "
                    + "never the bootstrap-produced form directly, "
                    + "materialized or not");
        }
        return CanonicalIdentity.canonicalize(schema.id());
    }

    private void checkOpen(TsonSchema schema) {
        if (locked) {
            throw new IllegalStateException("'" + schema.id() + "' cannot be registered in " + this
                    + ": the registry is locked and registers nothing more; register it in a fork of it instead");
        }
    }

    /**
     * A schema linked here found every schema it depends on here, and none is ever replaced, so admitting only
     * those keeps this registry closed.
     */
    private void checkLinkedHere(TsonSchema schema) {
        if (schema.registry() != this) {
            throw new IllegalArgumentException("'" + schema.id() + "' belongs to " + schema.registry()
                    + " and cannot be registered in " + this + ": a schema is registered where it was linked, the "
                    + "registry holding what it depends on");
        }
    }

    /** The schemas this registry holds, ordered by canonical identity. */
    public List<TsonSchema> schemas() {
        return schemas.entrySet().stream().sorted(Map.Entry.comparingByKey()).map(Map.Entry::getValue).toList();
    }

    @Override
    public Optional<TsonSchema> load(String canonicalIdentity) {
        return getByCanonicalIdentity(canonicalIdentity);
    }

    public Optional<TsonSchema> get(String uri) {
        return getByCanonicalIdentity(CanonicalIdentity.canonicalize(uri));
    }

    /**
     * {@link #get} for a caller that has <b>already</b> canonicalized -- the identity is taken as given and
     * not checked, so passing a raw URI here silently misses.
     *
     * <p>Exists because canonicalizing is a {@code new URI(...)} parse and the read path was doing it three
     * times for one document: once here, once in the resolution cache above it, once in the compiled-schema
     * cache above that. One canonicalization now happens at the top of a read and is passed down. {@link
     * #get} stays the door for anyone holding a URI as written.
     */
    public Optional<TsonSchema> getByCanonicalIdentity(String canonicalIdentity) {
        return Optional.ofNullable(schemas.get(canonicalIdentity));
    }
}
