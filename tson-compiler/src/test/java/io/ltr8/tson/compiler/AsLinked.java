package io.ltr8.tson.compiler;

import io.ltr8.bind.annotation.AnnotatedMap;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.schema.Entry;
import io.ltr8.tson.schema.KernelNames;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.tson.bundled.BundledLibraries;

import java.util.List;
import java.util.Map;

/**
 * A resolved schema taken as linked without linking it: a test's namespace with nothing to merge or judge, whose
 * entries are all its own unless {@code entryOrigins} says otherwise, in {@code registry} or an empty one of its own.
 */
public final class AsLinked {

    private AsLinked() {
    }

    public static TsonSchema of(TsonResolvedSchema schema) {
        return of(schema, Map.of());
    }

    public static TsonSchema of(TsonResolvedSchema schema, Map<String, String> entryOrigins) {
        return of(schema, entryOrigins, new TsonSchemaRegistry(ProcessorConfig.defaults(), BundledLibraries.LIBRARIES));
    }

    public static TsonSchema of(TsonResolvedSchema schema, TsonSchemaRegistry registry) {
        return of(schema, Map.of(), registry);
    }

    public static TsonSchema of(TsonResolvedSchema schema, Map<String, String> entryOrigins,
                                TsonSchemaRegistry registry) {
        AnnotatedMap<String, Entry> entries = new AnnotatedMap<>();
        schema.entries().annotatedEntrySet().forEach(held -> {
            String name = held.getKey().value();
            Entry entry = Entry.of(held.getValue()).withFacts(schema.factsOf(name))
                    .withRestatements(schema.restatements().getOrDefault(name, List.of()));
            entries.put(name, entryOrigins.containsKey(name) ? entry.withOrigin(entryOrigins.get(name)) : entry,
                    held.getKey().annotations());
        });
        return new TsonSchema(schema.id(), schema.imports(), new Namespace<>(KernelNames.SCHEMA, entries),
                schema.bootstrap(), registry, schema.contentHash());
    }
}
