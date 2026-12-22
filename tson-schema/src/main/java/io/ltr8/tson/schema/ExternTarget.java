package io.ltr8.tson.schema;

import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.schema.meta.Alias;
import io.ltr8.tson.schema.meta.Extern;
import io.ltr8.tson.schema.meta.IncompleteEntry;
import io.ltr8.tson.schema.meta.ParametricEntry;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.ValueEntry;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Where an extern ({@link Extern}) lands: the entry {@code type} names in the namespace of the linked schema {@code
 * foreign} ([TSON-SCHEMA] §5.13). Found from the extern's value whenever it is asked ({@link #of}), so no schema
 * holds another by reference; the extern's value states only what was written.
 *
 * <p>Every judgement through the hop compares the {@link #landing()}: the entry at the end of the foreign alias hops
 * and of any further externs, in the namespace that holds it, so an extern, an import of the entry it names and an
 * extern of that extern are one type (§8.3).
 */
public record ExternTarget(TsonSchema foreign, String type) {

    /**
     * {@code extern}'s target in {@code registry}: empty where its schema is no schema reference or {@code registry}
     * does not hold it.
     */
    public static Optional<ExternTarget> of(Extern extern, TsonSchemaRegistry registry) {
        String identity;
        try {
            identity = SchemaReference.parse(extern.schema()).identity();
        } catch (SchemaValidationException notAReference) {
            return Optional.empty();
        }
        return registry.getByCanonicalIdentity(identity).map(foreign -> new ExternTarget(foreign, extern.type()));
    }

    /** The canonical identity of the schema the extern names. */
    public String schema() {
        return SchemaReference.parse(foreign.id()).identity();
    }

    /**
     * The entry the hop finally names, or empty where a hop names nothing, the walk closes on itself, or it ends on
     * no type an extern may name ({@link #noType}): exactly the hops a link refuses, so a schema whose link reported
     * a refused extern, read at a checkpoint, lands nowhere through it.
     */
    public Optional<Landing> landing() {
        TsonSchema in = foreign;
        String name = type;
        Set<String> seen = new HashSet<>();
        while (seen.add(in.originOf(name) + "#" + name)) {
            Top definition = in.entries().get(name);
            if (definition instanceof Alias alias) {
                name = alias.target().name();
            } else if (definition instanceof Extern) {
                Optional<ExternTarget> next = in.externTarget(name);
                if (next.isEmpty()) {
                    return Optional.empty();
                }
                in = next.get().foreign();
                name = next.get().type();
            } else {
                return definition == null || noType(in, name, definition).isPresent() ? Optional.empty()
                        : Optional.of(new Landing(in, name));
            }
        }
        return Optional.empty();
    }

    /**
     * What makes entry {@code name} of {@code in}, whose value is {@code definition}, no type a value can have, which
     * an extern therefore may not name, or empty where it is one ([TSON-SCHEMA] §5.13).
     */
    public static Optional<String> noType(TsonSchema in, String name, Top definition) {
        if (SchemaPaths.isNestedMap(definition)) {
            return Optional.of("is a schema map, and an extern names one type");
        }
        if (definition instanceof ValueEntry) {
            return Optional.of("is a value entry, which is a value and no type");
        }
        if (definition instanceof IncompleteEntry) {
            return Optional.of("is an incomplete entry, which is no type until it is completed");
        }
        if (ParametricEntry.isParametric(definition)) {
            return Optional.of("is a parametric record, which denotes no type until it is applied (§5.10)");
        }
        if (in.isConstructor(name, definition)) {
            return Optional.of("is a constructor, whose values are types and which an extern can neither apply "
                    + "nor extend");
        }
        return Optional.empty();
    }

    /**
     * An entry reached through externs: {@code name} in the namespace of {@code in}. Its identity is the schema that
     * declared it and its path there ([TSON-SCHEMA] §8.3).
     */
    public record Landing(TsonSchema in, String name) {

        public Top definition() {
            return in.entries().get(name);
        }

        /** The canonical identity of the schema declaring the entry ([TSON-DATA] §2.2.1). */
        public String declaringSchema() {
            return in.declaringIdentity(name);
        }
    }
}
