package io.ltr8.tson.bundled;

import io.ltr8.bind.DataBindContext;
import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.compiler.TsonCompiledSchemaRegistry;
import io.ltr8.tson.compiler.TsonCompiledVocabularyRegistry;
import io.ltr8.tson.compiler.TsonObjectReader;
import io.ltr8.tson.compiler.TsonObjectWriter;
import io.ltr8.tson.compiler.TsonTreeReader;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.temporal.TsonTemporal;
import java.util.List;
import java.util.stream.Stream;

/**
 * The standard libraries and temporal.tn's, for a test that reads a temporal type: no main module but the CLI composes
 * temporal.tn, so a test that needs it composes it here, once.
 */
public final class WithTemporal {

    /** {@link StandardLibraries#ALL} and {@link TsonTemporal#LIBRARY}, in dependency order. */
    public static final List<TsonLibrary> LIBRARIES = Stream.concat(StandardLibraries.ALL.stream(),
            Stream.of(TsonTemporal.LIBRARY)).toList();

    /** {@link #LIBRARIES} after the kernel, which {@code Tson.builder()} starts with. */
    public static final List<TsonLibrary> AFTER_KERNEL = LIBRARIES.subList(1, LIBRARIES.size());

    public static final AtomVocabulary VOCABULARY = AtomVocabulary.of(
            LIBRARIES.stream().map(TsonLibrary::atoms).toList());

    private WithTemporal() {
    }

    /** A core over {@link #LIBRARIES} under {@code config}, its context composed as {@code Tson.Builder} composes it. */
    public static TsonCompiledVocabularyRegistry registry(ProcessorConfig config) {
        return TsonCompiledVocabularyRegistry.withLibraries(
                config.withDataBindContext(SchemaModelNameBinder.over(config.dataBindContext(), LIBRARIES)), LIBRARIES);
    }

    /** A tree reader over {@link #registry} under the defaults, whose schemaless read has temporal.tn's names. */
    public static TsonTreeReader treeReader() {
        return new TsonTreeReader(TsonCompiledSchemaRegistry.tree(registry(ProcessorConfig.defaults())));
    }

    /** An object reader over {@link #registry} binding through {@code context}, temporal.tn's scalars added. */
    public static TsonObjectReader objectReader(DataBindContext context) {
        return new TsonObjectReader(bind(context));
    }

    /** {@link #objectReader}'s writer. */
    public static TsonObjectWriter objectWriter(DataBindContext context) {
        return new TsonObjectWriter(bind(context));
    }

    private static TsonCompiledSchemaRegistry bind(DataBindContext context) {
        return TsonCompiledSchemaRegistry.bind(registry(ProcessorConfig.defaults().withDataBindContext(context)));
    }
}
