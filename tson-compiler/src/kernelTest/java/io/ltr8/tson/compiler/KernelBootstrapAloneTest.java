package io.ltr8.tson.compiler;

import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.compiler.resolver.KernelBootstrapResolver;
import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.tree.TsonValue;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The engine bootstraps, links and reads over the kernel with no library module on its classpath. */
class KernelBootstrapAloneTest {

    private static final List<TsonLibrary> KERNEL = List.of(TsonKernel.LIBRARY);

    @Test
    void noLibraryIsOnTheClasspath() {
        for (String library : List.of("io.ltr8.tson.numeric.TsonNumeric", "io.ltr8.tson.binary.TsonBinary",
                "io.ltr8.tson.internet.TsonInternet", "io.ltr8.tson.uuid.TsonUuid", "io.ltr8.tson.http.TsonHttp",
                "io.ltr8.tson.docs.TsonDocs", "io.ltr8.tson.temporal.TsonTemporal", "io.ltr8.tson.policy.TsonPolicy")) {
            assertThrows(ClassNotFoundException.class, () -> Class.forName(library), library);
        }
    }

    @Test
    void theKernelBootstrapsAndLinks() {
        TsonSchema linked = TsonSchemaLinker.linkBootstrap(KernelBootstrapResolver.kernelSchema());

        assertTrue(linked.entries().containsKey("meta.record"));
    }

    @Test
    void aRegistryOverTheKernelReadsSchemalessly() {
        ProcessorConfig defaults = ProcessorConfig.defaults();
        TsonCompiledVocabularyRegistry registry = TsonCompiledVocabularyRegistry.withLibraries(
                defaults.withDataBindContext(SchemaModelNameBinder.over(defaults.dataBindContext(), KERNEL)), KERNEL);

        TsonValue value = new TsonTreeReader(TsonCompiledSchemaRegistry.tree(registry)).read("{ name: \"Ada\" }");

        assertEquals("Ada", value.get("name").asString().orElseThrow());
    }
}
