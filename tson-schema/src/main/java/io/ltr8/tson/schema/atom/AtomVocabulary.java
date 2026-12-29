package io.ltr8.tson.schema.atom;

import io.ltr8.tson.schema.meta.Atom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * The atoms a set of {@link AtomLibrary libraries} declares, indexed by the questions a reader or writer asks: which
 * constructor builds a resolved body's atom, which atom a built-in name or a host class is, and what a decoded value
 * compares as.
 *
 * <p><b>Each index is built from the libraries' own statements, and refuses a key stated twice</b>, so a constructor
 * is declared once, by the document that defines it, and two documents claiming one name or one host class is a
 * failure to build rather than a silent precedence.
 */
public final class AtomVocabulary {

    private final Map<Class<?>, AtomTypeConstructor<?, ?>> constructors;
    private final Map<String, RuntimeAtom<?, ?>> instances;
    private final Map<Class<?>, Function<Object, ?>> identities;
    private final Map<Class<?>, AtomLibrary.Default> defaults;
    /** Each lookup by host class decided once: a binding asks per class, never per value. */
    private final Map<HostKey, HostAnswer> decided = new ConcurrentHashMap<>();

    /**
     * The atom a host class is read or written as where no schema type and no tag names one, its name, and which of
     * {@link #atomReading}'s steps decided it. {@code name} is empty for an atom a library declares the default against
     * a definition ({@link AtomLibrary.Builder#defaultFor(Class, Atom)}): such a value is written untagged.
     */
    public record HostAtom(Optional<String> name, RuntimeAtom<?, ?> atom, Decided decided) {

        public HostAtom {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(atom, "atom");
            Objects.requireNonNull(decided, "decided");
        }

        /** Whether the atom's carriage admits a token of {@code kind} ({@link AtomCarriage#admits}). */
        public boolean admits(AtomLibrary.Content kind) {
            return atom.carriage().admits(kind);
        }
    }

    /** The step of {@link #atomReading} that picked a host class's atom. */
    public enum Decided {
        /** The one candidate whose natural type the class is. */
        NATURAL_TYPE,
        /** The candidate a library declared the default for the class. */
        DECLARED
    }

    private record HostKey(Class<?> host, boolean read) {
    }

    /** Neither set where no atom reads the class. */
    private record HostAnswer(HostAtom atom, String refusal) {
    }

    private AtomVocabulary(Map<Class<?>, AtomTypeConstructor<?, ?>> constructors,
            Map<String, RuntimeAtom<?, ?>> instances, Map<Class<?>, Function<Object, ?>> identities,
            Map<Class<?>, AtomLibrary.Default> defaults) {
        this.constructors = Map.copyOf(constructors);
        this.instances = Map.copyOf(instances);
        this.identities = Map.copyOf(identities);
        this.defaults = Map.copyOf(defaults);
    }

    /**
     * The vocabulary {@code libraries} declare.
     *
     * @throws IllegalStateException where two statements claim one constructor's record, one instance name, one host
     *         class's identity, or one host class's default atom, naming it and the documents that claim it
     */
    public static AtomVocabulary of(List<AtomLibrary> libraries) {
        Index<Class<?>, AtomTypeConstructor<?, ?>> constructors = new Index<>("the constructor of");
        Index<String, RuntimeAtom<?, ?>> instances = new Index<>("the instance name");
        Index<Class<?>, Function<Object, ?>> identities = new Index<>("the identity of host class");
        Index<Class<?>, AtomLibrary.Default> defaults = new Index<>("the default atom of host class");
        for (AtomLibrary library : libraries) {
            String document = library.document();
            library.constructors().constructors().forEach((type, constructor) ->
                    constructors.put(type, constructor, document));
            library.constructors().instances().forEach((name, atom) -> instances.put(name, atom, document));
            for (AtomLibrary.Identity identity : library.identities()) {
                identities.put(identity.host(), identity.reduction(), document);
            }
            for (AtomLibrary.Default declared : library.defaults()) {
                defaults.put(declared.host(), declared, document);
            }
        }
        return new AtomVocabulary(constructors.entries, instances.entries, identities.entries, defaults.entries);
    }

    /**
     * The constructor of {@code definition}'s atoms, built with the reads and writes registered on its library's
     * builder, or empty where no library holds one.
     */
    @SuppressWarnings("unchecked") // Each is indexed under its own definitionClass().
    public <B extends Atom> Optional<AtomTypeConstructor<B, ?>> constructor(Class<B> definition) {
        return Optional.ofNullable((AtomTypeConstructor<B, ?>) constructors.get(definition));
    }

    /** The atom the built-in name {@code name} denotes, or empty where no library names one. */
    public Optional<RuntimeAtom<?, ?>> instance(String name) {
        return Optional.ofNullable(instances.get(name));
    }

    /** Every named atom, by its name. */
    public Map<String, RuntimeAtom<?, ?>> instances() {
        return instances;
    }

    /**
     * What {@code decoded} compares as: the reduction its class's library declares, or {@code decoded} itself, for
     * every host class whose Java equality is already its value equality. A subclass reduces as the nearest declared
     * superclass does: a {@code BigDecimal} subclass is still scaled.
     */
    public Object identity(Object decoded) {
        for (Class<?> type = decoded.getClass(); type != null; type = type.getSuperclass()) {
            Function<Object, ?> reduction = identities.get(type);
            if (reduction != null) {
                return reduction.apply(decoded);
            }
        }
        return decoded;
    }

    /** Each host class a library declares a default atom for, boxed. */
    public Set<Class<?>> defaulted() {
        return defaults.keySet();
    }

    /**
     * The atom that reads {@code host} where no schema type and no tag names one. The candidates are the named atoms
     * of every library whose reads include {@code host} exactly; the answer is the one whose natural type it is, or
     * else the one a library declared the default for it, named or not ({@link AtomLibrary.Builder#defaultFor}). A
     * primitive and its box are one class to both steps.
     *
     * @return empty where no atom reads {@code host}
     * @throws IllegalStateException where several do and neither step picks one, naming them and the fix: binding
     *         ambiguity is refused, never settled by precedence
     */
    public Optional<HostAtom> atomReading(Class<?> host) {
        return answer(new HostKey(Objects.requireNonNull(host, "host"), true));
    }

    /**
     * {@link #atomReading}'s rule over the atoms' writes; the value is written under the atom's name, or untagged
     * where it has none.
     *
     * @throws IllegalStateException as {@link #atomReading} does
     */
    public Optional<HostAtom> atomWriting(Class<?> host) {
        return answer(new HostKey(Objects.requireNonNull(host, "host"), false));
    }

    private Optional<HostAtom> answer(HostKey key) {
        HostAnswer answer = decided.computeIfAbsent(key, this::decide);
        if (answer.refusal() != null) {
            throw new IllegalStateException(answer.refusal());
        }
        return Optional.ofNullable(answer.atom());
    }

    private HostAnswer decide(HostKey key) {
        String verb = key.read() ? "read" : "write";
        List<String> candidates = new ArrayList<>();
        List<HostAtom> natural = new ArrayList<>();
        Class<?> boxed = AtomLibrary.boxed(key.host());
        for (Map.Entry<String, RuntimeAtom<?, ?>> named : new TreeMap<>(instances).entrySet()) {
            RuntimeAtom<?, ?> atom = named.getValue();
            if ((key.read() ? atom.readTypes() : atom.writeTypes()).contains(key.host())) {
                candidates.add(named.getKey());
                if (atom.naturalType() == boxed) {
                    natural.add(new HostAtom(Optional.of(named.getKey()), atom, Decided.NATURAL_TYPE));
                }
            }
        }
        if (natural.size() == 1) {
            return new HostAnswer(natural.getFirst(), null);
        }
        AtomLibrary.Default declared = defaults.get(boxed);
        if (declared != null && (key.read() ? declared.atom().readTypes() : declared.atom().writeTypes())
                .contains(key.host())) {
            return new HostAnswer(new HostAtom(Optional.ofNullable(declared.name()), declared.atom(),
                    Decided.DECLARED), null);
        }
        if (candidates.isEmpty()) {
            return new HostAnswer(null, null);
        }
        return new HostAnswer(null, "no atom is decided for " + verb + "ing " + key.host().getName() + ": "
                + String.join(", ", candidates) + " " + verb + " it, and "
                + (natural.isEmpty() ? "none" : "more than one") + " has it as its natural type"
                + (declared == null ? ", and no library declares its default"
                : ", and the declared default " + (declared.name() != null ? "'" + declared.name() + "'"
                : "unnamed atom") + " does not " + verb + " it")
                + ": declare one with defaultFor(" + key.host().getSimpleName() + ".class, name) on the library "
                + "that registers it");
    }

    private static final class Index<K, V> {

        private final String subject;
        private final Map<K, V> entries = new HashMap<>();
        private final Map<K, String> documents = new HashMap<>();

        Index(String subject) {
            this.subject = subject;
        }

        void put(K key, V value, String document) {
            String first = documents.putIfAbsent(key, document);
            if (first != null) {
                throw new IllegalStateException(subject + " '" + render(key) + "' is declared twice, by " + first
                        + (first.equals(document) ? "" : " and by " + document));
            }
            entries.put(key, value);
        }

        private static String render(Object key) {
            return key instanceof Class<?> type ? type.getName() : key.toString();
        }
    }
}
