package io.ltr8.tson.json;

import io.ltr8.tson.base.CanonicalIdentity;
import io.ltr8.tson.encoding.TsonTypeBinding;
import io.ltr8.tson.encoding.plan.BindingTable;
import io.ltr8.tson.schema.EntryKey;
import io.ltr8.tson.schema.TsonLinkedSchema;
import io.ltr8.tson.schema.TsonResolvedSchema;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A linked schema with one {@link JsonTypeReader} compiled per entry -- the compile stage's noun, produced by
 * {@link JsonSchemaCompiler#compile} and holding no build logic of its own.
 *
 * <p><b>What crosses from the schema pipeline is {@link TsonLinkedSchema}, and that is the whole of it.</b>
 * Resolution, linking and registration are encoding-neutral -- they run over {@code schema.meta} values and
 * have never heard of an encoding -- so this module consumes their output and none of their machinery. That
 * output lives in {@code tson-schema}, a module requiring only {@code tson-base} and one {@code tson-atom}
 * already re-exports, which is why the schema-directed stack here costs no dependency on {@code
 * tson-compiler}.
 *
 * <p>Deliberately not {@code sealed} the way {@code TsonCompiledSchema} is: a schema compiles as vocabulary only
 * for another schema's resolution, which is the TSON side's business, and [TSON-JSON] §3.4 gives this encoding no
 * schema documents of its own to govern.
 */
public final class JsonCompiledSchema {

    /** How many declared names {@link #unknownTypeMessage} spells out before summarizing the rest. */
    private static final int NAMES_IN_MESSAGE = 8;

    private final TsonLinkedSchema linkedSchema;
    private final Map<String, JsonTypeReader<?>> entries;

    /** What the compile's readers bind each entry to, or null where they read trees. */
    private final BindingTable bindings;

    public JsonCompiledSchema(TsonLinkedSchema linkedSchema, Map<String, JsonTypeReader<?>> entries) {
        this(linkedSchema, entries, null);
    }

    /** The same, with the bindings a bind compile loaded and its readers bind by. */
    JsonCompiledSchema(TsonLinkedSchema linkedSchema, Map<String, JsonTypeReader<?>> entries, BindingTable bindings) {
        this.linkedSchema = linkedSchema;
        this.entries = Map.copyOf(entries);
        this.bindings = bindings;
    }

    /**
     * The host class the entry {@code writtenName} denotes binds to, past its alias hops and its extern ({@link
     * TsonLinkedSchema#entryKey}), as this schema's readers bind it: the answer they were built from, so it cannot
     * disagree with a read. Empty where nothing binds it, or the name is no entry.
     *
     * @throws IllegalStateException where this schema was compiled for trees, which binds no class
     */
    public Optional<TsonTypeBinding> binding(String writtenName) {
        return bindings().get(writtenName);
    }

    /**
     * The host class entry {@code key} binds to, as this schema's readers bind it; empty where nothing binds it, or
     * this schema reaches no such entry.
     *
     * @throws IllegalStateException where this schema was compiled for trees, which binds no class
     */
    public Optional<TsonTypeBinding> binding(EntryKey key) {
        return bindings().get(key);
    }

    private BindingTable bindings() {
        if (bindings == null) {
            throw new IllegalStateException("the schema " + linkedSchema.schema().id() + " was compiled for trees, so "
                    + "it binds no class: ask a schema a bind registry compiled");
        }
        return bindings;
    }

    /** The reader for {@code typeName}, or a refusal naming what this schema does declare. */
    public JsonTypeReader<?> get(String typeName) {
        JsonTypeReader<?> reader = entries.get(typeName);
        if (reader == null) {
            throw new IllegalArgumentException(unknownTypeMessage(typeName));
        }
        return reader;
    }

    /**
     * The reader for {@code typeName}, or empty if this schema has none -- the non-throwing counterpart to
     * {@link #get}, for a caller that treats an absent entry as a normal outcome.
     */
    public Optional<JsonTypeReader<?>> find(String typeName) {
        return Optional.ofNullable(entries.get(typeName));
    }

    /** The resolved schema this was compiled from. */
    public TsonResolvedSchema schema() {
        return linkedSchema.schema();
    }

    /** The linked schema this was compiled from -- what {@link JsonSchemaCompiler} was handed. */
    public TsonLinkedSchema linkedSchema() {
        return linkedSchema;
    }

    /**
     * Every declared type name, in schema order -- the closed set a root binding may name ([TSON-JSON] §3.4),
     * for the machine-readable {@code expected} of a diagnostic. Order comes from the resolved schema's own
     * insertion-ordered entries, not from {@link #entries}, which is an unordered immutable copy.
     */
    public String declaredTypeNames() {
        return String.join(" | ", schema().entries().keySet());
    }

    /**
     * Why {@code typeName} does not resolve, told the way a closed field list is told: name what <em>is</em>
     * declared, so the fix takes one step instead of a guess.
     *
     * <p><b>The schema's own declarations lead.</b> An {@code !!import} flattens the imported schema's
     * entries into this one and merges them first, so a schema declaring one type over core.tn has ~50
     * names of which the author wrote one — and listing them in namespace order shows fifty of core's and
     * none of theirs. An imported name is still a usable root type, so nothing is hidden; the count that
     * follows says how many more there are.
     */
    public String unknownTypeMessage(String typeName) {
        Collection<String> names = declaredHere();
        List<String> shown = names.stream().limit(NAMES_IN_MESSAGE).toList();
        StringBuilder message = new StringBuilder("'").append(typeName)
                .append("' is not in this compiled schema, whose types are (").append(String.join(" | ", shown));
        int rest = schema().entries().size() - shown.size();
        if (rest > 0) {
            message.append(", and ").append(rest).append(" more");
        }
        return message.append(")").toString();
    }

    /**
     * The entries this schema's author wrote, in schema order, or every entry when that leaves none.
     *
     * <p>Two filters, each removing names the author would not recognise. The <b>origin index</b> records
     * the schema that actually declared each name, transitively, so a name an {@code !!import} flattened in
     * carries the document it was written in. And an entry with <b>no source position</b> is one no source
     * text was read for -- the kernel's bootstrap entries, a resolved form read as data, a hand-built
     * schema. Both remain usable root types; this decides what to <em>show</em>, and the count that follows
     * covers the rest.
     */
    private List<String> declaredHere() {
        String own = CanonicalIdentity.canonicalize(schema().id());
        List<String> mine = schema().entries().entrySet().stream()
                .filter(entry -> own.equals(linkedSchema.originOf(entry.getKey())))
                .filter(entry -> schema().positionOf(entry.getKey()).isPresent())
                .map(Map.Entry::getKey).toList();
        return mine.isEmpty() ? List.copyOf(schema().entries().keySet()) : mine;
    }

    /**
     * Where a read entering through {@code typeName} roots its schema pointer: the name the caller named, not
     * the entry it resolves to. The two differ exactly when the name is an alias, and the target's reader --
     * shared by every name that reaches it -- cannot know which name a given read arrived through. Empty for a
     * name this schema does not declare.
     */
    Optional<JsonSchemaLocation> rootDeclaration(String typeName) {
        return Optional.ofNullable(schema().entries().get(typeName))
                .map(entry -> JsonSchemaLocation.of(linkedSchema.originOf(typeName), typeName,
                        schema().positionOf(typeName)));
    }
}
