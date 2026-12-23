package io.ltr8.tson.compiler;

import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.tson.bundled.BundledLibraries;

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
        return new TsonSchema(schema.id(), schema.imports(), schema.entries(), schema.bootstrap(),
                schema.facts(), schema.restatements(), entryOrigins, Map.of(), Map.of(), registry,
                schema.contentHash());
    }
}
