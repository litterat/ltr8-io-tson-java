package io.ltr8.tson.compiler.resolver;

import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.compiler.TsonCompiledSchemaLoader;
import io.ltr8.bind.DataBindContext;
import io.ltr8.tson.compiler.TsonCompiledVocabularyRegistry;
import io.ltr8.tson.compiler.TsonSchemaParser;
import io.ltr8.tson.compiler.ast.schema.SchemaDocument;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.internet.TsonInternet;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.internet.schema.Ipv4Type;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.compiler.TsonSchemaLinker;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@code !!import} merging against a real bundled document importing the kernel: net.tn, resolved via {@link
 * SchemaResolver#resolveSchema} over a registered kernel, whose own constructors under {@code net} compose the
 * kernel's {@code meta.atom} and {@code atom.specification} -- names visible only through the merge.
 */
class NetSchemaImportTest {

    /**
     * The kernel resolved the ordinary way and registered (the registry refuses the raw bootstrap output,
     * {@code bootstrap() == true}), then net.tn's own document resolved over it -- its raw, unregistered, local-only result,
     * so {@code TsonSchemaRegistry#register}'s import merge runs one stage later, in the test.
     */
    private static TsonResolvedSchema parseNet(TsonSchemaRegistry registry) {
        DataBindContext context = SchemaModelNameBinder.defaultContext();
        TsonCompiledVocabularyRegistry compiledRegistry = new TsonCompiledVocabularyRegistry(context);
        TsonCompiledSchemaLoader loader = compiledRegistry;

        for (String id : List.of(TsonBundledSchemas.META_ID)) {
            SchemaDocument document = new TsonSchemaParser(TsonBundledSchemas.fetch(id)).parseSchemaDocument();
            TsonResolvedSchema resolved = new SchemaResolver(loader).resolveSchema(document);
            registry.register(TsonSchemaLinker.link(resolved, registry));
            compiledRegistry.register(resolved);
        }

        SchemaDocument netDocument = new TsonSchemaParser(TsonInternet.LIBRARY.text())
                .parseSchemaDocument();
        return new SchemaResolver(loader).resolveSchema(netDocument);
    }

    @Test
    void mergesTheKernelIntoNetTnsOwnDeclarations() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardLibraries.ALL);

        TsonResolvedSchema net = parseNet(registry);
        // `net`, its twelve members (ten constructors, `scheme_set` and `scheme_name`) and the twelve instances at the
        // root; the arrays its fields write, `within`/`excluding` being `[cidr4]` or `[cidr6]`, are written in place.
        assertEquals(25, net.entries().size(), "expected every net.tn declaration to resolve");

        TsonSchema registered = registry.register(TsonSchemaLinker.link(net, registry));

        // The kernel's imported entries are visible in the merged, validated namespace.
        assertTrue(registered.entries().containsKey("meta.atom"));
        assertTrue(registered.entries().containsKey("atom.specification"));
        // net.tn's own composition against an imported supertype resolved and validated correctly.
        assertTrue(registered.entries().containsKey("net.ipv4_type"));
        assertEquals(Ipv4Type.UNCONSTRAINED, registered.entries().get("ipv4"));
    }

    @Test
    void registeringAConstructorWithoutItsImportedVocabularyCorrectlyFailsValidation() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardLibraries.ALL);

        TsonResolvedSchema net = parseNet(registry);
        Top cidr4Type = net.entries().get("net.cidr4_type");

        // net.cidr4_type's facets are typed by the kernel's entries, which this schema, importing nothing, lacks.
        TsonResolvedSchema withConstructorOnly =
                new TsonResolvedSchema(net.id(), List.of(), Map.of("net.cidr4_type", cidr4Type));

        assertThrows(io.ltr8.tson.base.SchemaValidationException.class,
                () -> registry.register(TsonSchemaLinker.link(withConstructorOnly, registry)));
    }
}
