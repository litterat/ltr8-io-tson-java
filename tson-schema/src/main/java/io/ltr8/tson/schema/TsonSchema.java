package io.ltr8.tson.schema;

import io.ltr8.bind.annotation.AnnotatedMap;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.base.SourcePosition;
import io.ltr8.tson.schema.atom.CompiledAtoms;
import io.ltr8.tson.schema.meta.Alias;
import io.ltr8.tson.schema.meta.ApplyBody;
import io.ltr8.tson.schema.meta.Completion;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.Extern;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.meta.NamespaceBody;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.RecordExtensionType;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.unicode.identifier.Normalization;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * A linked schema: what {@code TsonSchemaLinker.link} ({@code tson-compiler}) produces, and what every phase after it
 * reads -- the registry stores it, both encodings compile it, readers and writers ask it. Its namespace is
 * self-contained ([TSON-SCHEMA] §2.2.3): {@link #entries} holds the schema's own entries and every entry of its
 * {@code !!import} closure, each reference resolved and judged. The resolver's output for one document is another
 * type, which the linker alone reads.
 *
 * <p><b>Linked is a type, not a flag.</b> {@link TsonSchemaRegistry#register} accepts only this type, and {@link
 * TsonSchemaLoader#load} returns it, so "link before you register" is checked by the compiler, not remembered by a
 * caller. A schema assembled by hand ({@link #TsonSchema(String, List, Map, TsonSchemaRegistry)}) is for a caller
 * with nothing to merge or judge.
 *
 * <p><b>{@code registry}</b> is the registry holding this schema: the one it was linked in, or one forked from it,
 * which holds a copy of it ({@link TsonSchemaRegistry#fork}). Every identity the schema reaches is there, and a lookup
 * by identity made on its behalf -- an extern's target ({@link #externTarget}), a compile reading an entry in the
 * scope of the schema declaring it ([TSON-SCHEMA] §7.9) -- goes through it. A schema holds no other schema by
 * reference, so two schemas belong to one registry exactly when their {@code registry} is one object. A schema is
 * compared by identity, so one document linked twice, in one registry or two, is two schemas, and a fork's copy is
 * another schema than its base's.
 *
 * <p><b>{@code contentHash}</b> is the content hash of the document this schema was read from ([TSON-DATA] §2.2.1),
 * which a reference's {@code ?sha256=} pin is verified against ({@link #verifyPin}). Empty for a schema no reference
 * may pin: one whose document has no line terminator after its {@code !!id} line, and one read from no document --
 * assembled by hand, the kernel's bootstrap form, a combination of imports. A fact of this schema rather than an
 * entry in a map beside it, because a map can lose an entry and a lost entry verifies nothing.
 *
 * <p><b>{@code entries}</b> is a value of {@value KernelNames#SCHEMA} with each key's annotations, and {@code facts}
 * what each entry's value cannot hold ({@link EntryFacts}), an import's as its own schema recorded them. A schema map
 * nested as an entry keys its members under their paths, the map's own value kept in step ({@link SchemaPaths}).
 *
 * <p><b>{@code bootstrap}</b> is {@code true} only for the kernel's pre-loaded form ([TSON-SCHEMA] §3.4), which the
 * registry refuses. A stored flag rather than a check of the identity: the kernel's identity is then only ever
 * registered from a schema the real reader produced, not from one that merely carries its {@code !!id}. It stays a
 * flag, unlike linked-ness, because it is true of one object only, and a type would only relocate it. Linked against
 * nothing, its {@code registry} is an empty one of its own.
 *
 * <p><b>{@code restatements}</b> holds, per entry, the fields restated over a source its closed chain does not reach
 * ({@link Restatement}): an importer's resolution takes them with the entries, so a parametric record's reach each
 * schema that applies it.
 *
 * <p><b>{@code entryOrigins} is the first fact only linking establishes.</b> Merging an {@code !!import} flattens
 * another schema's entries into this one's, which is what makes every reference resolvable in one namespace -- and
 * also what erases which document each entry was written in. A diagnostic against an imported entry needs that back:
 * {@code /int32} at line 110 is numeric.tn's, not the four-line schema a document named, and pairing the pointer with
 * the importing schema's identity would send a consumer to the wrong file. So the map is name -&gt; the canonical
 * identity ([TSON-DATA] §2.2.1) of the schema that declared it, populated as the merge happens and carried
 * transitively (an entry reached through two levels of import keeps its original author, not the intermediary). It
 * is no fact of an entry's value -- no constructor's record has such a field, and {@code facts} hold what one entry
 * is, not where a merge found it.
 *
 * <p><b>{@code enumForms} is the second</b>: each enum whose name type's {@code normalization} is not {@code NONE}
 * ([TSON-SCHEMA] §5.5), with that form, which its readers match members in -- the kernel's {@code meta.identifier} is
 * NFC, a schema's own case-folding identifier {@code NFKC_CASEFOLD}. An enum not listed matches its members as
 * written. No reader can derive it: a {@code name_type} the enum's constructor pinned names an entry of the
 * closure, which a resolved document does not hold and which linking is the last phase to see.
 * Like {@code entryOrigins} it is carried through {@code !!import}, each enum judged in the schema that declared it.
 *
 * <p><b>{@code nameTypes} is the third</b>, for the same reason: each record that states a {@code name_type}
 * ([TSON-SCHEMA] §5.2), with the value that type resolves to, by which its readers judge the field names a document
 * writes. A record not listed has identifiers for field names.
 */
public final class TsonSchema {

    private final String id;
    private final List<String> imports;
    private final Namespace<Top> entries;
    private final boolean bootstrap;
    private final Map<String, EntryFacts> facts;
    private final Map<String, List<Restatement>> restatements;
    private final Map<String, String> entryOrigins;
    private final Map<String, Normalization> enumForms;
    private final Map<String, Top> nameTypes;
    private final TsonSchemaRegistry registry;
    private final Optional<String> contentHash;
    private final CompiledAtoms atoms;

    public TsonSchema(String id, List<String> imports, Namespace<Top> entries, boolean bootstrap,
                      Map<String, EntryFacts> facts, Map<String, List<Restatement>> restatements,
                      Map<String, String> entryOrigins, Map<String, Normalization> enumForms,
                      Map<String, Top> nameTypes, TsonSchemaRegistry registry, Optional<String> contentHash) {
        Objects.requireNonNull(id, "!!id is required");
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(contentHash, "contentHash");
        // A Namespace's map is an immutable copy, which is part of a registered schema being locked.
        if (!KernelNames.SCHEMA.equals(entries.type())) {
            throw new IllegalArgumentException("a schema's entries are a value of '" + KernelNames.SCHEMA
                    + "', not of '" + entries.type() + "'");
        }
        Map<String, EntryFacts> kept = new LinkedHashMap<>();
        facts.forEach((name, fact) -> {
            if (!fact.isEmpty()) {
                kept.put(name, fact);
            }
        });
        Map<String, List<Restatement>> restated = new LinkedHashMap<>();
        restatements.forEach((name, fields) -> restated.put(name, List.copyOf(fields)));
        this(registry, id, List.copyOf(imports), SchemaPaths.synced(entries), bootstrap,
                Collections.unmodifiableMap(kept), Collections.unmodifiableMap(restated), Map.copyOf(entryOrigins),
                Map.copyOf(enumForms), Map.copyOf(nameTypes), contentHash, new CompiledAtoms(registry.atoms()));
    }

    /** Takes each value as the public constructor normalises it, and checks nothing. */
    private TsonSchema(TsonSchemaRegistry registry, String id, List<String> imports, Namespace<Top> entries,
                       boolean bootstrap, Map<String, EntryFacts> facts, Map<String, List<Restatement>> restatements,
                       Map<String, String> entryOrigins, Map<String, Normalization> enumForms,
                       Map<String, Top> nameTypes, Optional<String> contentHash, CompiledAtoms atoms) {
        this.id = id;
        this.imports = imports;
        this.entries = entries;
        this.bootstrap = bootstrap;
        this.facts = facts;
        this.restatements = restatements;
        this.entryOrigins = entryOrigins;
        this.enumForms = enumForms;
        this.nameTypes = nameTypes;
        this.registry = registry;
        this.contentHash = contentHash;
        this.atoms = atoms;
    }

    /**
     * This schema as {@code fork} holds it: every field shared, its {@code registry} the fork. The compiled atoms are
     * among them, since a fork reads in its base's vocabulary.
     */
    TsonSchema heldBy(TsonSchemaRegistry fork) {
        return new TsonSchema(fork, id, imports, entries, bootstrap, facts, restatements, entryOrigins, enumForms,
                nameTypes, contentHash, atoms);
    }

    /**
     * A schema assembled by hand in {@code registry}, every one of whose entries is its own: no facts, no
     * restatements, no fact of a link, not the kernel's bootstrap, and no content hash.
     */
    public TsonSchema(String id, List<String> imports, Map<String, Top> entries, TsonSchemaRegistry registry) {
        this(id, imports, new Namespace<>(KernelNames.SCHEMA, AnnotatedMap.of(entries)), false, Map.of(), Map.of(),
                Map.of(), Map.of(), Map.of(), registry, Optional.empty());
    }

    public String id() {
        return id;
    }

    public List<String> imports() {
        return imports;
    }

    public Namespace<Top> entries() {
        return entries;
    }

    public boolean bootstrap() {
        return bootstrap;
    }

    public Map<String, EntryFacts> facts() {
        return facts;
    }

    public Map<String, List<Restatement>> restatements() {
        return restatements;
    }

    public Map<String, String> entryOrigins() {
        return entryOrigins;
    }

    public Map<String, Normalization> enumForms() {
        return enumForms;
    }

    public Map<String, Top> nameTypes() {
        return nameTypes;
    }

    public TsonSchemaRegistry registry() {
        return registry;
    }

    /**
     * The atom each of this schema's bodies is, compiled in its registry's vocabulary on the first ask and held for as
     * long as the schema is.
     */
    public CompiledAtoms compiledAtoms() {
        return atoms;
    }

    public Optional<String> contentHash() {
        return contentHash;
    }

    @Override
    public String toString() {
        return "TsonSchema[" + id + "]";
    }

    /**
     * Verifies the {@code ?sha256=} pin {@code reference} carries, if any, against this schema, the one it resolves
     * to ({@link SchemaReference#verify}): every encoding calls this wherever a reference resolves, cached or
     * not, so a wrong pin is refused however the schema was reached. A schema with no {@link #contentHash} refuses
     * every pin.
     *
     * @throws io.ltr8.tson.base.ContentHashMismatchException if a pin is declared and this schema's content hash is
     *     absent or differs from it
     */
    public void verifyPin(SchemaReference reference) {
        reference.verify(contentHash);
    }

    /** {@code name}'s facts, {@link EntryFacts#NONE} for an entry with none or a name this schema lacks. */
    public EntryFacts factsOf(String name) {
        return facts.getOrDefault(name, EntryFacts.NONE);
    }

    /**
     * Where {@code name} was declared -- absent where no source text was read: the kernel's bootstrap entries, a
     * resolved form read as data, a hand-built schema.
     */
    public Optional<SourcePosition> positionOf(String name) {
        return factsOf(name).position();
    }

    /**
     * The application {@code name} is the instantiation of ([TSON-SCHEMA] §8.2): the {@code @meta.application} its key
     * carries. Empty for an entry that closes none, a construction among them.
     */
    public Optional<ApplyBody> applicationOf(String name) {
        return entries.getAnnotations(name).value(KernelNames.APPLICATION, ApplyBody.class);
    }

    /**
     * The incomplete entries {@code name}'s declaration completed ([TSON-SCHEMA] §8.1): the {@code @meta.completion}
     * its key carries. Empty for an entry that completes none.
     */
    public Optional<Completion> completionOf(String name) {
        return entries.getAnnotations(name).value(KernelNames.COMPLETION, Completion.class);
    }

    /**
     * The constructor {@code name}'s value applies: the one its facts record, and otherwise the one its Java class is
     * the body of ({@link EntryFacts#constructorOf(Top)}).
     */
    public Optional<String> constructorOf(String name) {
        Top value = entries.get(name);
        return factsOf(name).constructor()
                .or(() -> value == null ? Optional.empty() : Optional.of(EntryFacts.constructorOf(value)));
    }

    /**
     * The canonical identities of the schemas this schema's own externs name, in declaration order, each once: its
     * dependencies beside its {@code !!import}s, none of whose names enters its namespace ([TSON-SCHEMA] §3.4.1).
     */
    public List<String> externSchemas() {
        String own = identity();
        return entries().keySet().stream()
                .filter(name -> originOf(name).equals(own))
                .flatMap(name -> externTarget(name).map(ExternTarget::schema).stream())
                .distinct().toList();
    }

    /**
     * Every schema this schema depends on directly, as canonical identities, each once: its {@code !!import}s in
     * header order, then the schemas its own externs name ({@link #externSchemas}). What a caller walks to collect
     * the closure a schema needs -- to publish it, to warm a cache, to fetch it ahead of a read -- since a schema an
     * extern names loads with the imports ([TSON-SCHEMA] §3.4.1) though none of its names enters this namespace.
     */
    public List<String> dependencies() {
        return java.util.stream.Stream.concat(imports().stream().map(text -> SchemaReference.parse(text).identity()),
                externSchemas().stream()).distinct().toList();
    }

    /**
     * Where the extern {@code name} lands, its foreign schema found in {@link #registry} ({@link ExternTarget#of});
     * empty where {@code name} is no extern of this namespace, its own or an import's, or that schema is not found.
     * Found when asked, never held, so it costs an identity's parse: asked while a reader or a plan is built, never
     * per value.
     */
    public Optional<ExternTarget> externTarget(String name) {
        return entries().get(name) instanceof Extern extern ? ExternTarget.of(extern, registry)
                : Optional.empty();
    }

    /**
     * The foreign entry {@code name} lands on past its alias hops and its extern, alias hops on both sides of every
     * boundary followed ([TSON-SCHEMA] §5.13); empty where it lands through no extern, or through one landing nowhere
     * ({@link ExternTarget#landing}).
     */
    public Optional<ExternTarget.Landing> landing(String name) {
        return externTarget(terminal(name)).flatMap(ExternTarget::landing);
    }

    /**
     * The name at the end of {@code name}'s alias chain ({@link Alias#terminal}): the entry it denotes in this
     * namespace, an extern not followed.
     */
    public String terminal(String name) {
        return Alias.terminal(name, entries()::get);
    }

    /**
     * The identity of the entry {@code writtenName} denotes past its alias hops and its extern ({@link #landing}), in
     * the schema declaring it; empty where its chain reaches no entry -- a namespace a resolution is still building.
     */
    public Optional<EntryKey> entryKey(String writtenName) {
        Optional<ExternTarget.Landing> landing = landing(writtenName);
        TsonSchema holder = landing.map(ExternTarget.Landing::in).orElse(this);
        String entry = holder.terminal(landing.map(ExternTarget.Landing::name).orElse(writtenName));
        return holder.entries().containsKey(entry)
                ? Optional.of(new EntryKey(holder.declaringIdentity(entry), entry)) : Optional.empty();
    }

    /**
     * The entries a binder is asked for, in order, for a value of the type {@code name} denotes: the entry at the end of
     * its alias hops and its extern ({@link #landing}), asked in the namespace holding it.
     *
     * <p><b>A binding map is written in the names an author wrote</b> ([TSON-SCHEMA] §8.2). An entry with a source
     * position was declared, so it is asked under its own name only, and an alias naming it never redirects its
     * binding: otherwise an alias added anywhere in a closure would silently rebind its target. An entry with none --
     * one a kernel's bootstrap builds, or one read from a resolved form -- is asked first under every name whose alias
     * chain ends at it, at any depth, in declaration order, each such name meaning it (§8.3), then under its own. Last
     * come, for a constructor composed over another with no field added, its parent's ({@link #composedOver}). A name
     * that is no entry, a type written in place, is asked as it stands.
     */
    public List<EntryKey> bindingCandidates(String name) {
        Optional<ExternTarget.Landing> landing = landing(name);
        if (landing.isPresent()) {
            return landing.get().in().bindingCandidates(landing.get().name());
        }
        String entry = terminal(name);
        if (!entries().containsKey(entry)) {
            return List.of(new EntryKey(declaringIdentity(entry), entry));
        }
        List<EntryKey> candidates = new ArrayList<>();
        if (positionOf(entry).isEmpty()) {
            entries().forEach((written, definition) -> {
                if (definition instanceof Alias && terminal(written).equals(entry)) {
                    candidates.add(new EntryKey(declaringIdentity(written), written));
                }
            });
        }
        candidates.add(new EntryKey(declaringIdentity(entry), entry));
        composedOver(entry).ifPresent(parent -> bindingCandidates(parent).stream()
                .filter(key -> !candidates.contains(key)).forEach(candidates::add));
        return List.copyOf(candidates);
    }

    /** The form enum {@code entryName} matches its members in -- {@code NONE} for one {@link #enumForms} omits. */
    public Normalization enumForm(String entryName) {
        return enumForms.getOrDefault(entryName, Normalization.NONE);
    }

    /** What record {@code entryName}'s field names are judged by -- empty for one {@link #nameTypes} omits. */
    public Optional<Top> nameType(String entryName) {
        return Optional.ofNullable(nameTypes.get(entryName));
    }

    /**
     * What the record a reader is built for under {@code name} judges its field names by: an entry's as {@link
     * #nameType(String)} gives it, and for a record written in place, which no entry holds, the name type its body
     * states, past its alias hops. A record in place states its parametric record's (§5.10) and inherits none, being
     * IS-A nothing.
     */
    public Optional<Top> nameType(String name, Top definition) {
        if (entries().containsKey(name) || !(definition instanceof RecordBody record)) {
            return nameType(name);
        }
        return record.nameType().map(stated -> entries().get(terminal(stated)));
    }

    /** {@link #nameForm(String)} for the record a reader is built for under {@code name} ({@link #nameType(String,
     * Top)}). */
    public Normalization nameForm(String name, Top definition) {
        return nameForm(nameType(name, definition));
    }

    /**
     * The namespace type {@code entryName} is -- an instance of the kernel's {@code namespace}, whose values are read
     * as the map it describes -- or empty for any other entry.
     */
    public Optional<NamespaceBody> namespace(String entryName) {
        return entries().get(entryName) instanceof NamespaceBody namespace ? Optional.of(namespace)
                : Optional.empty();
    }

    /**
     * The form record {@code entryName}'s field names are matched in: its name type's {@code normalization}
     * ([TSON-SCHEMA] §5.5), so a document's name and a declared one that are one value of the type are one field --
     * the equality the linker judged the declared names distinct under. {@code NFC} for one {@link #nameTypes}
     * omits, the kernel's {@code meta.identifier} being NFC; no form compares lower than NFC.
     */
    public Normalization nameForm(String entryName) {
        return nameForm(nameType(entryName));
    }

    private static Normalization nameForm(Optional<Top> nameType) {
        return nameType
                .filter(IdentifierType.class::isInstance)
                .map(body -> ((IdentifierType) body).normalization())
                .filter(form -> form != Normalization.NONE)
                .orElse(Normalization.NFC);
    }

    /**
     * The canonical identity of the schema that declared {@code entryName} -- this schema's own {@code !!id}
     * for anything it declares itself or was never told about, since an entry with no recorded origin was
     * never merged in from anywhere else.
     */
    public String originOf(String entryName) {
        return entryOrigins.getOrDefault(entryName, id());
    }

    /**
     * {@link #originOf}, as a canonical identity ([TSON-DATA] §2.2.1): the namespace a host binds the entry's class
     * within, so one entry reached through several schemas is one, and two schemas' entries of one name are two. An
     * imported entry's origin is recorded canonical, and this schema's own entries are its {@link #identity()}.
     */
    public String declaringIdentity(String entryName) {
        String recorded = entryOrigins.get(entryName);
        return recorded != null ? recorded : identity();
    }

    /**
     * This schema's canonical identity ([TSON-DATA] §2.2.1): its {@code !!id} canonicalized, or as it stands where it
     * is already an identity rather than a reference (a stand-in named by identity).
     */
    public String identity() {
        try {
            return SchemaReference.parse(id()).identity();
        } catch (SchemaValidationException alreadyAnIdentity) {
            return id();
        }
    }

    /**
     * Whether {@code entryName} denotes the kernel's own entry of that name: declared by the kernel, meta.tn,
     * or merged in from it. What a base kind and a constructor are judged by
     * ([TSON-SCHEMA] §4.1), so a schema's own {@code namespace} or {@code top} is an ordinary declaration, the
     * kernel's being {@code meta.namespace} and {@code meta.top}.
     */
    public boolean isKernel(String entryName) {
        return entries().containsKey(entryName) && TsonBundledSchemas.isKernel(originOf(entryName));
    }

    /** Whether entry {@code name}, whose value is {@code value}, IS-A the kernel's {@code top} ({@link
     * TypeChain#isConstructor}). */
    public boolean isConstructor(String name, Top value) {
        return TypeChain.isConstructor(name, value, this::isKernel);
    }

    /**
     * The constructor {@code name}'s instances bind as where nothing binds {@code name}: its one direct parent, where
     * {@code name} is a constructor composed over a constructor of types that has instances and has the same field
     * names ([TSON-SCHEMA] §5.8). A composition adding no field only pins or defaults the parent's fields, so the
     * parent's body holds every value an instance writes, and its pins take effect where the instance is read.
     * Derived from the entries alone, so a resolved form read back binds as its source did. A field added, two
     * parents, or an abstract parent (a base kind, {@code meta.type}) leaves no body to bind as.
     *
     * <p><b>Only a constructor of types, and never {@code meta.record}.</b> What some constructions may write is
     * checked of the kernel's head by name -- a written {@code parameters} of {@code !meta.record} (§5.10), an
     * alias's or an extern's body by what it denotes -- so an instance built under another head would skip it. An
     * instance of a constructor composing {@code meta.top} alone is held as the value it is, and composing {@code
     * record} is open work of its own.
     */
    public Optional<String> composedOver(String name) {
        if (!(entries().get(name) instanceof RecordBody record) || record.isParametric()
                || !isConstructor(name, record)) {
            return Optional.empty();
        }
        Set<String> supertypes = terminals(TypeChain.supertypesOf(record));
        List<String> direct = supertypes.stream()
                .filter(supertype -> supertypes.stream().noneMatch(other -> !other.equals(supertype)
                        && terminals(TypeChain.supertypesOf(entries().get(other))).contains(supertype)))
                .toList();
        if (direct.size() != 1) {
            return Optional.empty();
        }
        String parentName = direct.getFirst();
        if (!(entries().get(parentName) instanceof RecordBody parent)
                || parent.extension() == RecordExtensionType.ABSTRACT
                || !TypeChain.supertypesOf(parent).contains(KernelNames.of("type")) || !isKernel(KernelNames.of("type"))
                || parentName.equals(KernelNames.of("record")) && isKernel(parentName)
                || !parent.fields().keySet().equals(record.fields().keySet())) {
            return Optional.empty();
        }
        return Optional.of(parentName);
    }

    /** The entries {@code names} denote past their alias hops, each once. */
    private Set<String> terminals(List<String> names) {
        Set<String> terminals = new LinkedHashSet<>();
        names.forEach(name -> terminals.add(terminal(name)));
        return terminals;
    }
}
