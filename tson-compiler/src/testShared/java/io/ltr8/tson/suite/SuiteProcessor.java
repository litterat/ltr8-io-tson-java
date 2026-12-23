package io.ltr8.tson.suite;

import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.compiler.TsonCompiledSchemaRegistry;
import io.ltr8.tson.compiler.TsonCompiledVocabularyRegistry;
import io.ltr8.tson.compiler.TsonTreeReader;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import java.util.List;

/**
 * The processor {@code RUNNER.md} asks a runner for: the kernel alone. A processor composed with more libraries would
 * pass a vector that reaches one and hide that it does; over the kernel alone the vector fails.
 */
public final class SuiteProcessor {

    public static final List<TsonLibrary> LIBRARIES = List.of(TsonKernel.LIBRARY);

    public static final AtomVocabulary VOCABULARY = AtomVocabulary.of(List.of(TsonKernel.LIBRARY.atoms()));

    private SuiteProcessor() {
    }

    /** A core over the kernel under {@code config}, its context composed as {@code Tson.Builder} composes it. */
    public static TsonCompiledVocabularyRegistry registry(ProcessorConfig config) {
        return TsonCompiledVocabularyRegistry.withLibraries(
                config.withDataBindContext(SchemaModelNameBinder.over(config.dataBindContext(), LIBRARIES)), LIBRARIES);
    }

    /** A schemaless tree reader over {@link #registry} under the defaults. */
    public static TsonTreeReader treeReader() {
        return new TsonTreeReader(TsonCompiledSchemaRegistry.tree(registry(ProcessorConfig.defaults())));
    }
}
