package io.ltr8.tson.schema;

import io.ltr8.annotation.AnnotatedMap;
import io.ltr8.annotation.Annotations;
import io.ltr8.annotation.Typename;
import io.ltr8.tson.base.CanonicalIdentity;
import io.ltr8.tson.base.SourcePosition;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.ApplyBody;
import io.ltr8.tson.schema.meta.Completion;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.schema.meta.ValueRef;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * A resolved schema (Part 2 §8): a value of the kernel's {@code schema}, the namespace type
 * <code>{meta.type_name =&gt; declared}</code> ({@link #entries}, a {@link Namespace} typed {@value #SCHEMA}), plus the
 * directives its own document header carried ({@code !!id}, {@code !!import}*, §2.2)
 * -- the "produced schema" this module exists for, as opposed to {@code tson-compiler}'s grammar-only {@code
 * SchemaDocument}/{@code SchemaMap}. {@code entries}' insertion order is preserved, matching {@code
 * SchemaMap.declarations}' own ordering guarantee.
 *
 * <p><b>An entry is its value</b> ([TSON-SCHEMA] §8.1): a name maps to the body it resolves to -- a {@code
 * RecordBody} (a parametric record's included), an atom family's instance, an {@code Alias}, a {@code ValueEntry} -- and a
 * type body carries its own IS-A chain ({@code Type.chain}).
 *
 * <p><b>A schema map nested as an entry keys its members under their paths</b> ({@link SchemaPaths}): {@code
 * geo.address} is an entry of {@link #entries} beside {@code geo}, whose value, a {@code ValueEntry} of {@value
 * #SCHEMA}, holds the same members by their own names and is rebuilt from the path entries whenever a schema is built,
 * so the two never disagree.
 *
 * <p><b>{@link #facts} holds what a value's Java shape cannot</b>, per entry ({@link EntryFacts}): where it was
 * declared, the annotations written on its value and the constructor its value applies. None of it is a field of any
 * constructor, so binding a value never fills it, and none of it is written.
 *
 * <p><b>An instantiation's application is a key annotation</b>, {@code @meta.application} ({@link #applicationOf}):
 * the entry's value is the closed record, which states its fields and its chain and not the head it was substituted
 * from, so the fact sits beside it, where resolved output writes it and ingest reads it as stated.
 *
 * <p><b>{@code id} is required, not {@code Optional}</b> -- the grammar itself marks {@code !!id} optional (a raw
 * parsed {@code SchemaDocument} can genuinely lack one), but a {@code TsonResolvedSchema} value -- the *resolved*,
 * actually-usable thing this module represents -- always needs a real identity. A document with no {@code !!id}
 * simply never becomes a {@code TsonResolvedSchema} at all: resolution refuses it before constructing one.
 *
 * <p><b>A record</b>, genuinely immutable: the compact constructor defensively copies every collection, and
 * convenience constructors cover the common case (fresh, non-bootstrap, nothing held by name) without every caller
 * spelling out the trailing components.
 *
 * <p><b>No {@code materialised} flag</b> -- "has this schema been
 * through linking" is a *type* distinction, not a runtime-checked boolean: {@code
 * TsonSchemaLinker.link} is the only thing that produces a {@link TsonLinkedSchema}, and {@link
 * TsonSchemaRegistry#register} only accepts one, so "you can't register something that hasn't been
 * linked" is enforced at compile time, not by a flag every caller has to remember to check. See
 * {@link TsonLinkedSchema}'s own Javadoc for why it's a deliberately separate, unrelated record
 * with the identical shape, not a subtype (records are implicitly final -- couldn't be one anyway)
 * and not interchangeable with this class, even though {@link TsonSchemaRegistry}'s own storage stays
 * plain {@code TsonResolvedSchema} (a {@code TsonLinkedSchema} is unwrapped back into one the moment it's
 * actually stored -- see {@link TsonSchemaRegistry#register}'s own Javadoc for why linked-ness stops
 * mattering once a schema is safely registered).
 *
 * <p><b>{@link #bootstrap()}</b> -- {@code true} <i>only</i> for a schema {@code KernelBootstrapResolver}
 * itself produced (the kernel, pre-loaded by special resolution, [TSON-SCHEMA] §3.4). A real, stored flag,
 * not derived from the identity -- a *derived* check can't tell "this schema really
 * was produced by reading meta.tn through the real bootstrap reader" apart from
 * "this schema merely happens to carry the kernel's {@code !!id}," and the whole point
 * of gating {@link TsonSchemaRegistry#register}/{@code TsonSchemaLinker.linkBootstrap} on it is to keep
 * proving, continuously, that the real reader is what produces whatever ever gets registered under
 * the kernel's own identity -- not just that something of the right shape did. This one stays a flag
 * rather than becoming a type, unlike linked-ness above: it's true for exactly one
 * object in the entire system, ever, so a dedicated type would only relocate the flag (it would
 * still need to survive linking, so {@link TsonLinkedSchema} would need to carry it too) without
 * buying any safety a universal property like linked-ness actually needs.
 *
 * <p><b>{@link #valuesByName()}</b> -- for each value entry ({@code ValueEntry}), the references that value holds
 * by name ([TSON-SCHEMA] §5.12), each with the
 * slot it fills and that slot's declared type, as the resolver's read collected them: the reader at a reference-typed
 * slot records the name it read there whatever the host class holds, so the list depends on nothing the host
 * declares. The linker resolves each and judges it against the slot's declared type. A fact the
 * resolver hands the linker, never part of §8's output: no resolved document writes it.
 *
 * <p><b>{@link #heldValues()}</b> -- for each value entry, the dependent fields' values it holds as written
 * ([TSON-SCHEMA] §5.2), which the linker judges against the type each one's sibling names in this schema's namespace
 * ({@link HeldValue}). A fact the resolver hands the linker, as {@link #valuesByName()} is.
 *
 * <p><b>{@link #restatements()}</b> -- for each entry, the fields restated over a source its closed chain does not
 * reach ({@link Restatement}), judged by the linker as a restatement over a supertype is. An import's travel with its
 * entries, so a parametric record's reach each schema that applies it. A fact the resolver hands the linker, as
 * {@link #valuesByName()} is.
 */
public record TsonResolvedSchema(String id, List<String> imports, Namespace<Top> entries,
                                 boolean bootstrap, Map<String, List<ValueByName>> valuesByName,
                                 Map<String, List<HeldValue>> heldValues, Map<String, List<Restatement>> restatements,
                                 Map<String, EntryFacts> facts) {

    /**
     * An entry's facts beyond its value ({@link TsonResolvedSchema}'s own Javadoc). {@code position} is where the
     * declaration's name sits in the schema text it was resolved from. {@code annotations} are those written after
     * {@code =>}, on the value (§6): the value's own Java shape has no slot for them, and the ones written before the
     * name are the key's ({@link #entries}). {@code constructor} is the constructor the value applies -- the tag
     * resolved output writes, {@code !numeric.integer_type}, {@code !meta.enum_type}, a schema's own {@code !list_type}
     * -- which binding erases into a class that several constructors share. All of it is provenance, and none of it is
     * written ([TSON-SCHEMA] §8.1).
     */
    public record EntryFacts(Optional<SourcePosition> position, Annotations annotations,
                             Optional<String> constructor) {

        /** An entry with none of the three. */
        public static final EntryFacts NONE = new EntryFacts(Optional.empty(), Annotations.empty(), Optional.empty());

        public EntryFacts {
            position = position == null ? Optional.empty() : position;
            annotations = annotations == null ? Annotations.empty() : annotations;
            constructor = constructor == null ? Optional.empty() : constructor;
        }

        /** Whether this holds nothing at all -- the facts a schema need not record. */
        public boolean isEmpty() {
            return position.isEmpty() && annotations.isEmpty() && constructor.isEmpty();
        }

        public EntryFacts withPosition(Optional<SourcePosition> position) {
            return new EntryFacts(position, annotations, constructor);
        }

        public EntryFacts withAnnotations(Annotations annotations) {
            return new EntryFacts(position, annotations, constructor);
        }

        public EntryFacts withConstructor(Optional<String> constructor) {
            return new EntryFacts(position, annotations, constructor);
        }

        /** An entry declared at {@code position}. */
        public static EntryFacts at(Optional<SourcePosition> position) {
            return NONE.withPosition(position);
        }

        /** An entry whose value applies {@code constructor}. */
        public static EntryFacts constructedBy(String constructor) {
            return NONE.withConstructor(Optional.of(constructor));
        }
    }

    /**
     * One reference a value body holds by name: {@code slot} is the path from the body to the position it
     * fills -- a field name at a record, a key at a map, an index at an array, as the read descended --, {@code
     * type} that position's declared type, as the reader that read the name knows it, and {@code reference} the
     * reference read there, its {@code name} the qualified name as written; {@code cell} is the host's {@code ValueRef}
     * where the host holds one.
     */
    public record ValueByName(List<String> slot, SlotType type, TypeRef reference,
                              Optional<ValueRef<?>> cell) {

        public ValueByName {
            slot = List.copyOf(slot);
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(reference, "reference");
        }
    }

    /**
     * A dependent field's value a value body holds as written ([TSON-SCHEMA] §5.2), to be judged when the schema
     * links against the type its sibling names: that type is one of the reading schema's namespace, which the readers
     * of the layer governing the document do not hold. {@code slot} is the path from the body to the value, as for
     * {@link ValueByName}; {@code field} and {@code sibling} name the dependent field and its sibling. {@code named}
     * is the type the sibling holds in this instance -- its pin, the value written, or its default: a name, or a type
     * written in place -- and is empty where the read produced none there, a refusal it has reported. {@code
     * written} is the value as written, opaque to this model: what the engine that read it replays to judge it.
     */
    public record HeldValue(List<String> slot, String field, String sibling,
                            Optional<io.ltr8.tson.schema.meta.TypeExpr> named, Object written) {

        public HeldValue {
            slot = List.copyOf(slot);
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(sibling, "sibling");
            Objects.requireNonNull(named, "named");
            Objects.requireNonNull(written, "written");
        }
    }

    /**
     * A field a record restates over a source no record on its closed chain is ([TSON-SCHEMA] §5.8): an application
     * at a composition operand, which gives no edge to its head (§5.10), or an operand of a subtraction, which leaves
     * the chain empty (§5.9). {@code source} is the operand, an application written in place or a name; {@code
     * inherited} and {@code restated} are the field before and after the restatement. Inside a parametric record each
     * may hold its parameters, substituted wherever the record is applied or absorbed.
     */
    public record Restatement(io.ltr8.tson.schema.meta.TypeExpr source, String field,
                              io.ltr8.tson.schema.meta.RecordField inherited,
                              io.ltr8.tson.schema.meta.RecordField restated) {

        public Restatement {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(inherited, "inherited");
            Objects.requireNonNull(restated, "restated");
        }
    }

    /**
     * The declared type of a slot holding a reference by name, in the namespace of the schema declaring the slot's
     * record, which the reading schema's closure contains: what the reader of that slot was built from, so the linker
     * judges the name without walking the path back through the declarations. {@code of} is the slot's reference's
     * {@code of}; {@code name} is the declared type as a message names it, {@code meta.ref<record>} or
     * {@code meta.type_ref}. The role is how the read read the name; the linker judges it by what {@code of} names, a
     * constructor's names being types' and any other type's values'.
     */
    public record SlotType(Role role, String of, String name) {

        /** What the slot holds, which decides how the name it holds is judged. */
        public enum Role {
            /** A type's name, read where {@code of} is a constructor ({@code meta.ref<record>}, {@code meta.type_ref}). */
            TYPE_NAME,
            /** A value's qualified name, read where {@code of} is any other type ({@code meta.ref<method>}). */
            VALUE_NAME
        }

        public SlotType {
            Objects.requireNonNull(role, "role");
            Objects.requireNonNull(of, "of");
            Objects.requireNonNull(name, "name");
        }

        /** A slot typed by a reference over the constructor {@code of}, named {@code name} where an author named it. */
        public static SlotType typeName(String of, String name) {
            return new SlotType(Role.TYPE_NAME, of, name != null ? name : "meta.ref<" + of + ">");
        }

        /** A slot typed by a reference over the type {@code of}, named {@code name} where an author named it. */
        public static SlotType valueName(String of, String name) {
            return new SlotType(Role.VALUE_NAME, of, name != null ? name : "meta.ref<" + of + ">");
        }
    }

    public TsonResolvedSchema {
        Objects.requireNonNull(id, "!!id is required");
        imports = List.copyOf(imports);
        // A Namespace's map is an immutable copy, which is part of a registered schema being locked.
        if (!SCHEMA.equals(entries.type())) {
            throw new IllegalArgumentException("a schema's entries are a value of '" + SCHEMA + "', not of '"
                    + entries.type() + "'");
        }
        entries = SchemaPaths.synced(entries);
        Map<String, List<ValueByName>> held = new LinkedHashMap<>();
        valuesByName.forEach((name, values) -> held.put(name, List.copyOf(values)));
        valuesByName = Collections.unmodifiableMap(held);
        Map<String, List<HeldValue>> asWritten = new LinkedHashMap<>();
        heldValues.forEach((name, values) -> asWritten.put(name, List.copyOf(values)));
        heldValues = Collections.unmodifiableMap(asWritten);
        Map<String, List<Restatement>> restated = new LinkedHashMap<>();
        restatements.forEach((name, fields) -> restated.put(name, List.copyOf(fields)));
        restatements = Collections.unmodifiableMap(restated);
        Map<String, EntryFacts> kept = new LinkedHashMap<>();
        facts.forEach((name, fact) -> {
            if (!fact.isEmpty()) {
                kept.put(name, fact);
            }
        });
        facts = Collections.unmodifiableMap(kept);
    }

    /**
     * No value held by name and no facts -- a schema assembled by hand, whose entries were declared nowhere a
     * position could name.
     */
    public TsonResolvedSchema(String id, List<String> imports, AnnotatedMap<String, Top> entries,
                              boolean bootstrap) {
        this(id, imports, entries, bootstrap, Map.of(), Map.of());
    }

    /** {@code entries}, a map with each key's annotations, as the schema map: a value of {@value #SCHEMA}. */
    public TsonResolvedSchema(String id, List<String> imports, AnnotatedMap<String, Top> entries,
                              boolean bootstrap, Map<String, List<ValueByName>> valuesByName,
                              Map<String, EntryFacts> facts) {
        this(id, imports, entries, bootstrap, valuesByName, Map.of(), facts);
    }

    /** The same, with the dependent fields' values each value entry holds as written ({@link #heldValues()}). */
    public TsonResolvedSchema(String id, List<String> imports, AnnotatedMap<String, Top> entries,
                              boolean bootstrap, Map<String, List<ValueByName>> valuesByName,
                              Map<String, List<HeldValue>> heldValues, Map<String, EntryFacts> facts) {
        this(id, imports, entries, bootstrap, valuesByName, heldValues, Map.of(), facts);
    }

    /** The same, with the fields each entry restates over a source its chain does not reach ({@link #restatements()}). */
    public TsonResolvedSchema(String id, List<String> imports, AnnotatedMap<String, Top> entries,
                              boolean bootstrap, Map<String, List<ValueByName>> valuesByName,
                              Map<String, List<HeldValue>> heldValues, Map<String, List<Restatement>> restatements,
                              Map<String, EntryFacts> facts) {
        this(id, imports, new Namespace<>(SCHEMA, entries), bootstrap, valuesByName, heldValues, restatements, facts);
    }

    /**
     * {@code entries} as a plain map -- the ordinary case, where no declaration name carries annotations.
     * §6 binds an annotation written before a declaration's name to that name, which in resolved form is
     * the schema map's key, so the {@link Namespace}'s {@link AnnotatedMap} is what holds them; a caller with none
     * to carry need not know.
     */
    public TsonResolvedSchema(String id, List<String> imports, Map<String, Top> entries,
                              boolean bootstrap) {
        this(id, imports, AnnotatedMap.of(entries), bootstrap);
    }

    /** {@code bootstrap} defaults to {@code false} -- the common case: an ordinary, non-bootstrap schema. */
    public TsonResolvedSchema(String id, List<String> imports, Map<String, Top> entries) {
        this(id, imports, entries, false);
    }

    /** This schema with {@code name}'s own annotations recorded -- everything else unchanged. */
    public TsonResolvedSchema withNameAnnotations(String name, Annotations annotations) {
        return new TsonResolvedSchema(id, imports, entries.withAnnotations(name, annotations), bootstrap, valuesByName,
                heldValues, restatements, facts);
    }

    /**
     * The schemas whose namespaces this schema's own namespace takes in: its {@code !!import}s in header order, a
     * target named twice (in two spellings of one identity) listed once. One namespace per schema is its own entries
     * and every entry of these, transitively ([TSON-SCHEMA] §2.2.3). A schema naming itself is listed, and refused as
     * the import cycle it is.
     */
    public List<String> namespaceSources() {
        Map<String, String> sources = new LinkedHashMap<>();
        for (String imported : imports) {
            sources.putIfAbsent(CanonicalIdentity.canonicalize(imported), imported);
        }
        return List.copyOf(sources.values());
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
     * carries, which the resolver writes on a declaration that names a parametric record's application, {@code
     * page_order => page<order>}. Empty for an entry that closes none, a construction among them.
     */
    public Optional<ApplyBody> applicationOf(String name) {
        return applicationOf(entries.getAnnotations(name));
    }

    /** The application a key's {@code annotations} name, if they carry {@code @meta.application}. */
    public static Optional<ApplyBody> applicationOf(Annotations annotations) {
        return annotations.value(APPLICATION, ApplyBody.class);
    }

    /** {@code annotations} with {@code @meta.application:application} added -- the key of an instantiation. */
    public static Annotations withApplication(Annotations annotations, ApplyBody application) {
        List<io.ltr8.annotation.Annotation> values = new java.util.ArrayList<>(annotations.values());
        values.removeIf(annotation -> annotation.name().equals(APPLICATION));
        values.add(io.ltr8.annotation.Annotation.of(APPLICATION, application));
        return Annotations.of(values);
    }

    /**
     * The incomplete entries {@code name}'s declaration completed ([TSON-SCHEMA] §8.1): the {@code @meta.completion}
     * its key carries. Empty for an entry that completes none, a completion written in place having no key.
     */
    public Optional<Completion> completionOf(String name) {
        return entries.getAnnotations(name).value(COMPLETION, Completion.class);
    }

    /** {@code annotations} with {@code @meta.completion:completion} added -- the key of a declared completion. */
    public static Annotations withCompletion(Annotations annotations, Completion completion) {
        List<io.ltr8.annotation.Annotation> values = new java.util.ArrayList<>(annotations.values());
        values.removeIf(annotation -> annotation.name().equals(COMPLETION));
        values.add(io.ltr8.annotation.Annotation.of(COMPLETION, completion));
        return Annotations.of(values);
    }

    /** The kernel's {@code completion} annotation, derived and never author-written (§8.1). */
    public static final String COMPLETION = "meta.completion";

    /** The kernel's {@code schema}, the namespace type the schema map is a value of. */
    public static final String SCHEMA = "meta.schema";

    /** The kernel's {@code application} annotation, derived and never author-written (§8.2). */
    public static final String APPLICATION = "meta.application";

    /**
     * The constructor {@code name}'s value applies: the one its facts record, and otherwise the one its Java
     * class is the body of ({@link #constructorOf(Top)}).
     */
    public Optional<String> constructorOf(String name) {
        Top value = entries.get(name);
        return factsOf(name).constructor()
                .or(() -> value == null ? Optional.empty() : Optional.of(constructorOf(value)));
    }

    /**
     * The constructor {@code value}'s class is named for, by its {@link Typename}: the constructor past its alias
     * hops, where an entry's own facts record the tag as written, which is why they are asked first. A
     * value entry names its own: the type it is a value of; an incomplete entry the constructor it builds.
     */
    public static String constructorOf(Top value) {
        if (value instanceof io.ltr8.tson.schema.meta.ValueEntry entry) {
            return entry.type();
        }
        if (value instanceof io.ltr8.tson.schema.meta.IncompleteEntry incomplete) {
            return incomplete.constructor();
        }
        Typename typename = value.getClass().getAnnotation(Typename.class);
        if (typename == null) {
            throw new IllegalStateException(value.getClass() + " has no @Typename -- every Top leaf carries one, "
                    + "naming the constructor it is the body of");
        }
        return typename.name();
    }
}
