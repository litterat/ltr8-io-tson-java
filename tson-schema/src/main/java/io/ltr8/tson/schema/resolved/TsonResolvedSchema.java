package io.ltr8.tson.schema.resolved;

import io.ltr8.annotation.AnnotatedMap;
import io.ltr8.annotation.Annotations;
import io.ltr8.tson.base.CanonicalIdentity;
import io.ltr8.tson.base.SourcePosition;
import io.ltr8.tson.schema.EntryFacts;
import io.ltr8.tson.schema.KernelNames;
import io.ltr8.tson.schema.Restatement;
import io.ltr8.tson.schema.SchemaPaths;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.ApplyBody;
import io.ltr8.tson.schema.meta.Completion;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * A resolved schema (Part 2 §8) of one document: the resolver's output and the linker's input, and nothing else. A
 * value of the kernel's {@code schema}, the namespace type <code>{meta.type_name =&gt; declared}</code> ({@link
 * #entries}, a {@link Namespace} typed {@value KernelNames#SCHEMA}), plus the directives its own document header
 * carried ({@code !!id}, {@code !!import}*, §2.2). {@code entries}' insertion order is preserved, matching {@code
 * SchemaMap.declarations}' own ordering guarantee. What every later phase reads is the {@link TsonSchema} the
 * linker builds from it, whose namespace holds the import closure too.
 *
 * <p><b>An entry is its value</b> ([TSON-SCHEMA] §8.1): a name maps to the body it resolves to -- a {@code
 * RecordBody} (a parametric record's included), an atom family's instance, an {@code Alias}, a {@code ValueEntry} --
 * and a type body carries its own IS-A chain ({@code Type.chain}). A schema map nested as an entry keys its members
 * under their paths, the map's own value kept in step ({@link SchemaPaths}). {@link #facts} holds what a value's Java
 * shape cannot ({@link EntryFacts}).
 *
 * <p><b>An instantiation's application is a key annotation</b>, {@code @meta.application} ({@link #applicationOf}):
 * the entry's value is the closed record, which states its fields and its chain and not the head it was substituted
 * from, so the fact sits beside it, where resolved output writes it and ingest reads it as stated.
 *
 * <p><b>{@code id} is required, not {@code Optional}</b>: the grammar marks {@code !!id} optional, but resolution
 * refuses a document without one before constructing this.
 *
 * <p><b>{@link #bootstrap()}</b> is {@code true} only for the kernel's form {@code KernelBootstrapResolver} produces
 * ([TSON-SCHEMA] §3.4); the linked schema carries it, and says why it is a stored flag.
 *
 * <p><b>{@link #valuesByName()}</b> -- for each value entry ({@code ValueEntry}), the references that value holds
 * by name ([TSON-SCHEMA] §5.12), each with the slot it fills and that slot's declared type, as the resolver's read
 * collected them: the reader at a reference-typed slot records the name it read there whatever the host class holds,
 * so the list depends on nothing the host declares. The linker resolves each and judges it against the slot's
 * declared type. A fact the resolver hands the linker, never part of §8's output: no resolved document writes it.
 *
 * <p><b>{@link #heldValues()}</b> -- for each value entry, the dependent fields' values it holds as written
 * ([TSON-SCHEMA] §5.2), which the linker judges against the type each one's sibling names in this schema's namespace
 * ({@link HeldValue}). A fact the resolver hands the linker, as {@link #valuesByName()} is.
 *
 * <p><b>{@link #restatements()}</b> -- for each entry, the fields restated over a source its closed chain does not
 * reach ({@link Restatement}), judged by the linker as a restatement over a supertype is, and carried on the linked
 * schema for an importer's resolution.
 *
 * <p><b>{@link #contentHash()}</b> -- the content hash of the document resolved ([TSON-DATA] §2.2.1), which the
 * linked schema carries ({@link TsonSchema#contentHash()}); empty for a schema resolved from no document's text, or
 * from one that cannot be content-addressed.
 */
public record TsonResolvedSchema(String id, List<String> imports, Namespace<Top> entries,
                                 boolean bootstrap, Map<String, List<ValueByName>> valuesByName,
                                 Map<String, List<HeldValue>> heldValues, Map<String, List<Restatement>> restatements,
                                 Map<String, EntryFacts> facts, Optional<String> contentHash) {

    public TsonResolvedSchema {
        Objects.requireNonNull(id, "!!id is required");
        Objects.requireNonNull(contentHash, "contentHash");
        imports = List.copyOf(imports);
        if (!KernelNames.SCHEMA.equals(entries.type())) {
            throw new IllegalArgumentException("a schema's entries are a value of '" + KernelNames.SCHEMA
                    + "', not of '" + entries.type() + "'");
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
                restatements, facts, Optional.empty());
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
                heldValues, restatements, facts, contentHash);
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
