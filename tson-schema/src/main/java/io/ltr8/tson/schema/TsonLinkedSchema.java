package io.ltr8.tson.schema;

import io.ltr8.tson.base.CanonicalIdentity;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.base.SourcePosition;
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
import io.ltr8.unicode.Normalization;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The result of {@code TsonSchemaLinker.link} ({@code tson-compiler}) -- proof, at the type level, that a
 * {@link TsonResolvedSchema} has been through import merging and reference validation, and is therefore
 * self-contained (no dangling references) and safe to {@link TsonSchemaRegistry#register}.
 *
 * <p><b>Wraps a {@link TsonResolvedSchema} rather than duplicating its fields</b> -- a {@code TsonLinkedSchema}
 * *is* a {@code
 * TsonResolvedSchema} (the post-link {@code id}/{@code imports}/{@code entries}/{@code bootstrap}), plus the
 * extra type-level fact "this one has been linked." Not a subtype ({@link TsonResolvedSchema} is a record, and records are
 * implicitly final) and not interchangeable with one -- a plain {@code TsonResolvedSchema} means "resolved, but not
 * necessarily linked"; a {@code TsonLinkedSchema} means "linked." Keeping them nominally distinct means {@link
 * TsonSchemaRegistry#register} can declare it only accepts a {@code TsonLinkedSchema} and the compiler enforces "you
 * must link before you register" -- no flag to check, no way to forget.
 *
 * <p><b>{@link TsonSchemaRegistry} stores this type directly</b> -- every entry it ever holds arrived
 * via {@link TsonSchemaRegistry#register}, so every entry is, by construction, linked; there's no other
 * kind of thing to store. {@link TsonSchemaLoader#load} returns this type for the same reason.
 *
 * <p><b>{@code entryOrigins} is a fact linking establishes that {@link TsonResolvedSchema} cannot hold.</b>
 * Merging an {@code !!import} flattens another schema's entries into this one's {@link TsonResolvedSchema#entries()},
 * which is what makes every reference resolvable in one namespace -- and also what erases which document each
 * entry was written in. A diagnostic against an imported entry needs that back: {@code /int32} at line 110 is
 * numeric.tn's, not the four-line schema a document named, and pairing the pointer with the importing schema's
 * identity would send a consumer to the wrong file. So the map is name -&gt; the canonical identity ([TSON-DATA]
 * §2.2.1) of the schema that declared it, populated as the merge happens and carried transitively (an entry
 * reached through two levels of import keeps its original author, not the intermediary).
 *
 * <p>It lives here rather than on {@link TsonResolvedSchema} because it is not part of the resolved schema value the
 * spec defines -- no constructor's record has such a field, and {@link TsonResolvedSchema#facts} holds what one entry is,
 * not where a merge found it. It lives here rather than on the compiled schema because linking is the only
 * phase that still knows it.
 *
 * <p><b>{@code enumForms} is the second</b>: each enum whose name type's {@code normalization} is not {@code NONE}
 * ([TSON-SCHEMA] §5.5), with that form, which its readers match members in -- the kernel's {@code meta.identifier} is
 * NFC, a schema's own case-folding identifier {@code NFKC_CASEFOLD}. An enum not listed matches its members as
 * written. No reader can derive it: a {@code name_type} the enum's constructor pinned names an entry of the
 * closure, which the resolved {@link TsonResolvedSchema#entries()} do not hold and which linking is the last phase to see.
 * Like {@code entryOrigins} it is carried through {@code !!import}, each enum judged in the schema that declared it.
 *
 * <p><b>{@code nameTypes} is the third</b>, for the same reason: each record that states a {@code name_type}
 * ([TSON-SCHEMA] §5.2), with the value that type resolves to, by which its readers judge the field names a document
 * writes. A record not listed has identifiers for field names.
 *
 * <p><b>{@code externs} is the fourth</b>: each extern of the namespace ([TSON-SCHEMA] §5.13) with the entry it lands
 * on in its foreign schema, which only a link holding that schema can find. Carried through {@code !!import}, an
 * imported extern attached where its own schema linked.
 */
public record TsonLinkedSchema(TsonResolvedSchema schema, Map<String, String> entryOrigins,
                               Map<String, Normalization> enumForms, Map<String, Top> nameTypes,
                               Map<String, ExternTarget> externs) {

    public TsonLinkedSchema {
        Objects.requireNonNull(schema, "schema");
        entryOrigins = Map.copyOf(entryOrigins);
        enumForms = Map.copyOf(enumForms);
        nameTypes = Map.copyOf(nameTypes);
        externs = Map.copyOf(externs);
    }

    /** A schema whose namespace holds no extern. */
    public TsonLinkedSchema(TsonResolvedSchema schema, Map<String, String> entryOrigins,
                            Map<String, Normalization> enumForms, Map<String, Top> nameTypes) {
        this(schema, entryOrigins, enumForms, nameTypes, Map.of());
    }

    /** A schema whose records all have the kernel's identifiers for field names. */
    public TsonLinkedSchema(TsonResolvedSchema schema, Map<String, String> entryOrigins,
                            Map<String, Normalization> enumForms) {
        this(schema, entryOrigins, enumForms, Map.of());
    }

    /** A schema whose enums all match their members as written. */
    public TsonLinkedSchema(TsonResolvedSchema schema, Map<String, String> entryOrigins) {
        this(schema, entryOrigins, Map.of());
    }

    /**
     * A schema every one of whose entries is its own -- what {@code TsonSchemaLinker} produces for a document
     * with no {@code !!import}, and the shape a caller assembling a {@link TsonResolvedSchema} by hand wants.
     */
    public TsonLinkedSchema(TsonResolvedSchema schema) {
        this(schema, Map.of());
    }

    public String id() {
        return schema.id();
    }

    public List<String> imports() {
        return schema.imports();
    }

    public Namespace<Top> entries() {
        return schema.entries();
    }

    public boolean bootstrap() {
        return schema.bootstrap();
    }

    public Map<String, EntryFacts> facts() {
        return schema.facts();
    }

    public Map<String, List<Restatement>> restatements() {
        return schema.restatements();
    }

    public EntryFacts factsOf(String name) {
        return schema.factsOf(name);
    }

    public Optional<SourcePosition> positionOf(String name) {
        return schema.positionOf(name);
    }

    public Optional<ApplyBody> applicationOf(String name) {
        return schema.applicationOf(name);
    }

    public Optional<Completion> completionOf(String name) {
        return schema.completionOf(name);
    }

    public Optional<String> constructorOf(String name) {
        return schema.constructorOf(name);
    }

    /**
     * The canonical identities of the schemas this schema's own externs name, in declaration order, each once: its
     * dependencies beside its {@code !!import}s, none of whose names enters its namespace ([TSON-SCHEMA] §3.4.1).
     */
    public List<String> externSchemas() {
        String own = identity();
        return entries().keySet().stream()
                .filter(name -> externs.containsKey(name) && originOf(name).equals(own))
                .map(name -> externs.get(name).schema())
                .distinct().toList();
    }

    /**
     * Every schema this schema depends on directly, as canonical identities, each once: its {@code !!import}s in
     * header order, then the schemas its own externs name ({@link #externSchemas}). What a caller walks to collect
     * the closure a schema needs -- to publish it, to warm a cache, to fetch it ahead of a read -- since a schema an
     * extern names loads with the imports ([TSON-SCHEMA] §3.4.1) though none of its names enters this namespace.
     */
    public List<String> dependencies() {
        return java.util.stream.Stream.concat(imports().stream().map(CanonicalIdentity::canonicalize),
                externSchemas().stream()).distinct().toList();
    }

    /**
     * The foreign entry {@code name} lands on past its alias hops and its extern, alias hops on both sides of every
     * boundary followed ([TSON-SCHEMA] §5.13); empty where it lands through no extern this link attached.
     */
    public Optional<ExternTarget.Landing> landing(String name) {
        String terminal = terminal(name);
        if (!(entries().get(terminal) instanceof Extern)) {
            return Optional.empty();
        }
        ExternTarget target = externs.get(terminal);
        return target == null ? Optional.empty() : target.landing();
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
        TsonLinkedSchema holder = landing.map(ExternTarget.Landing::in).orElse(this);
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
            return CanonicalIdentity.canonicalize(id());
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
