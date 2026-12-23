package io.ltr8.tson.bundled;

import io.ltr8.bind.DataBindContext;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.tson.json.Json;
import io.ltr8.tson.json.JsonObjectReader;
import io.ltr8.tson.json.JsonObjectWriter;

/**
 * The JSON stack's schemaless front door over {@link BundledLibraries#LIBRARIES}, and the readers and writers a {@link
 * Json} over them hands out: {@link BundledLibraries}' peer, held here because that class's module has no JSON stack.
 * One under the defaults is built once.
 */
public final class BundledJson {

    private static final Json JSON = json(ProcessorConfig.defaults());

    private BundledJson() {
    }

    /** Under the defaults. */
    public static Json json() {
        return JSON;
    }

    public static Json json(ProcessorConfig config) {
        return Json.of(config, BundledLibraries.LIBRARIES);
    }

    /** {@link #json()}'s reader, binding through a context binding no class of the caller's. */
    public static JsonObjectReader objectReader() {
        return JSON.objectReader();
    }

    public static JsonObjectReader objectReader(ProcessorPolicy policy) {
        return json(ProcessorConfig.defaults().withProcessorPolicy(policy)).objectReader();
    }

    public static JsonObjectReader objectReader(DataBindContext context) {
        return json(ProcessorConfig.defaults().withDataBindContext(context)).objectReader();
    }

    public static JsonObjectReader objectReader(DataBindContext context, ProcessorPolicy policy) {
        return json(ProcessorConfig.defaults().withDataBindContext(context).withProcessorPolicy(policy)).objectReader();
    }

    /** {@link #json()}'s writer. */
    public static JsonObjectWriter objectWriter() {
        return JSON.objectWriter();
    }

    public static JsonObjectWriter objectWriter(DataBindContext context) {
        return json(ProcessorConfig.defaults().withDataBindContext(context)).objectWriter();
    }
}
