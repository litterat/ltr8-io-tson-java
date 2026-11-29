package io.ltr8.tson.schema;

import io.ltr8.annotation.AnnotatedMap;
import io.ltr8.annotation.Annotations;
import io.ltr8.tson.base.CanonicalIdentity;
import io.ltr8.tson.base.SourcePosition;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.ApplyBody;
import io.ltr8.tson.schema.meta.Completion;
import io.ltr8.tson.schema.resolved.HeldValue;
import io.ltr8.tson.schema.resolved.ValueByName;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * A resolved schema (Part 2 §8): a value of the kernel's {@code schema}, the namespace type
 * <code>{meta.type_name =&gt; declared}</code> ({@link #entries}, a {@link Namespace} typed {@value KernelNames#SCHEMA}),
 * plus the directives its own document header carried ({@code !!id}, {@code !!import}*, §2.2)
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
 * KernelNames#SCHEMA}, holds the same members by their own names and is rebuilt from the path entries whenever a
 * schema is built, so the two never disagree.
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

    public TsonResolvedSchema {
        Objects.requireNonNull(id, "!!id is required");
        imports = List.copyOf(imports);
        // A Namespace's map is an immutable copy, which is part of a registered schema being locked.
        if (!KernelNames.SCHEMA.equals(entries.type())) {
            throw new IllegalArgumentException("a schema's entries are a value of '" + KernelNames.SCHEMA + "', not of '"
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

    /** {@code entries}, a map with each key's annotations, as the schema map: a value of {@value KernelNames#SCHEMA}. */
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
        this(id, imports, new Namespace<>(KernelNames.SCHEMA, entries), bootstrap, valuesByName, heldValues,
                restatements, facts);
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
     * The schemas whose namespaces a schema's own namespace takes in, from the {@code !!import}s its header writes:
     * header order, a target named twice (in two spellings of one identity) listed once. One namespace per schema is
     * its own entries and every entry of these, transitively ([TSON-SCHEMA] §2.2.3). A schema naming itself is
     * listed, and refused as the import cycle it is. Asked of a document's header before it is resolved too.
     */
    public static List<String> namespaceSources(List<String> imports) {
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
        return annotations.value(KernelNames.APPLICATION, ApplyBody.class);
    }

    /** {@code annotations} with {@code @meta.application:application} added -- the key of an instantiation. */
    public static Annotations withApplication(Annotations annotations, ApplyBody application) {
        List<io.ltr8.annotation.Annotation> values = new java.util.ArrayList<>(annotations.values());
        values.removeIf(annotation -> annotation.name().equals(KernelNames.APPLICATION));
        values.add(io.ltr8.annotation.Annotation.of(KernelNames.APPLICATION, application));
        return Annotations.of(values);
    }

    /**
     * The incomplete entries {@code name}'s declaration completed ([TSON-SCHEMA] §8.1): the {@code @meta.completion}
     * its key carries. Empty for an entry that completes none, a completion written in place having no key.
     */
    public Optional<Completion> completionOf(String name) {
        return entries.getAnnotations(name).value(KernelNames.COMPLETION, Completion.class);
    }

    /** {@code annotations} with {@code @meta.completion:completion} added -- the key of a declared completion. */
    public static Annotations withCompletion(Annotations annotations, Completion completion) {
        List<io.ltr8.annotation.Annotation> values = new java.util.ArrayList<>(annotations.values());
        values.removeIf(annotation -> annotation.name().equals(KernelNames.COMPLETION));
        values.add(io.ltr8.annotation.Annotation.of(KernelNames.COMPLETION, completion));
        return Annotations.of(values);
    }

    /**
     * The constructor {@code name}'s value applies: the one its facts record, and otherwise the one its Java
     * class is the body of ({@link EntryFacts#constructorOf(Top)}).
     */
    public Optional<String> constructorOf(String name) {
        Top value = entries.get(name);
        return factsOf(name).constructor()
                .or(() -> value == null ? Optional.empty() : Optional.of(EntryFacts.constructorOf(value)));
    }
}
