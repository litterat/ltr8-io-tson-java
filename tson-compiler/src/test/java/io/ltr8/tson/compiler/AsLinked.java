package io.ltr8.tson.compiler;

import io.ltr8.tson.schema.TsonLinkedSchema;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;

import java.util.Map;

/**
 * A resolved schema taken as linked without linking it: a test's namespace with nothing to merge or judge, whose
 * entries are all its own unless {@code entryOrigins} says otherwise.
 */
public final class AsLinked {

    private AsLinked() {
    }

    public static TsonLinkedSchema of(TsonResolvedSchema schema) {
        return of(schema, Map.of());
    }

    public static TsonLinkedSchema of(TsonResolvedSchema schema, Map<String, String> entryOrigins) {
        return new TsonLinkedSchema(schema.id(), schema.imports(), schema.entries(), schema.bootstrap(),
                schema.facts(), schema.restatements(), entryOrigins, Map.of(), Map.of(), Map.of());
    }
}
