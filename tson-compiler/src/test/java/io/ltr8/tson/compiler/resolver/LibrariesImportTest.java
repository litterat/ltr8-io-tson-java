package io.ltr8.tson.compiler.resolver;

import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.compiler.*;
import io.ltr8.tson.compiler.TsonTypeReader;
import io.ltr8.tson.compiler.ast.schema.SchemaDocument;
import io.ltr8.tson.compiler.reader.Dom;
import io.ltr8.tson.http.TsonHttp;
import io.ltr8.tson.internet.TsonInternet;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.bundled.BundledTexts;
import io.ltr8.internet.CidrInet4Network;
import io.ltr8.internet.CidrInet6Network;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.uuid.TsonUuid;
import io.ltr8.tson.bundled.BundledLibraries;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The same proof {@link NetSchemaImportTest} gives for net.tn, for the tests' own document importing every library:
 * registers the kernel explicitly (its own well-known bootstrap case, per {@link TsonCompiledVocabularyRegistry}'s own
 * Javadoc), then loads meta.tn and that document through the fully generic fetch-parse-resolve-register-compile path.
 */
class LibrariesImportTest {

    /**
     * The registered {@link TsonSchemaRegistry} plus the exact {@link TsonCompiledVocabularyRegistry}
     * that loaded everything into it -- a second call reusing this same loader hits {@code
     * TsonCompiledVocabularyRegistry}'s own cache (see {@link TsonCompiledVocabularyRegistry#loadVocabulary}'s own case
     * 1) rather than attempting to register the tests' document a second time, which {@link
     * TsonSchemaRegistry#register} would correctly reject as a duplicate identity.
     */
    private record Loaded(TsonSchemaRegistry schemaRegistry, TsonCompiledVocabularyRegistry registry) {
    }

    private static Loaded loadMetaKernelMetaAndLibraries() {
        TsonSchemaRegistry schemaRegistry = new TsonSchemaRegistry(ProcessorConfig.defaults()
                .withDataBindContext(BundledLibraries.schemaModelContext())
                .withSchemaAccess(SchemaAccess.of(BundledTexts::fetch)), BundledLibraries.LIBRARIES);
        TsonCompiledVocabularyRegistry registry = new TsonCompiledVocabularyRegistry(schemaRegistry);
        TsonCompiledSchemaLoader loader = registry;

        // meta.tn's own !!import needs the kernel present in the *shared* registry first --
        // the kernel's own bootstrap case (loader.load(META_KERNEL_ID)) is never cached in registry
        // itself (see TsonCompiledVocabularyRegistry's own Javadoc), so it's registered separately,
        // resolved ordinarily against this same loader (whose own bootstrap branch supplies the
        // structure namespace).
        SchemaDocument metaKernelDocument = new TsonSchemaParser(
                BundledTexts.fetch(TsonBundledSchemas.META_ID)).parseSchemaDocument();
        TsonResolvedSchema resolvedMetaKernel = new SchemaResolver(loader).resolveSchema(metaKernelDocument);
        registry.register(resolvedMetaKernel);

        loader.loadVocabulary(TsonBundledSchemas.META_ID);
        loader.resolveLinked(BundledLibraries.TEST_ID); // a non-meta import: resolved, not compiled here
        loader.resolveLinked(TsonInternet.ID); // and so is net.tn

        return new Loaded(schemaRegistry, registry);
    }

    /**
     * The network families are net.tn's: their instances at its root, their constructors under its {@code net}, and
     * a document importing it holds each by net.tn's identity.
     */
    @Test
    void theNetworkFamiliesAreNetTnsAndNotTheImportersOwn() {
        TsonSchemaRegistry schemaRegistry = loadMetaKernelMetaAndLibraries().schemaRegistry();
        TsonSchema net = schemaRegistry.get(TsonInternet.ID).orElseThrow();

        Set<String> network = Set.of("email", "ipv4", "ipv6", "cidr4", "cidr6", "mac", "eui64", "hostname", "host",
                "host_port", "uri_reference", "uri", "iri_reference", "iri", "uri_template");
        String own = SchemaReference.parse(TsonInternet.ID).identity();
        TsonSchema linkedNet = schemaRegistry.get(TsonInternet.ID).orElseThrow();
        assertEquals(network, net.entries().keySet().stream().filter(name -> linkedNet.originOf(name).equals(own))
                .filter(name -> !name.equals("net") && !name.startsWith("net.") && !name.startsWith("array_"))
                .collect(java.util.stream.Collectors.toSet()));
        assertTrue(net.entries().containsKey("net.ipv4_type"));
        TsonSchema all = schemaRegistry.get(BundledLibraries.TEST_ID).orElseThrow();
        assertTrue(network.stream().allMatch(name -> all.originOf(name).equals(own)),
                "the importer holds net.tn's names as net.tn's");
    }

    /**
     * {@code uuid} and {@code media_type} are each a document's of their own, uuid.tn's and http.tn's: net.tn declares
     * neither, and a document importing all three holds each family by its own document's identity.
     */
    @Test
    void theUuidAndMediaTypeFamiliesAreTheirOwnDocumentsAndNotNets() {
        TsonSchemaRegistry schemaRegistry = loadMetaKernelMetaAndLibraries().schemaRegistry();
        TsonSchema net = schemaRegistry.get(TsonInternet.ID).orElseThrow();
        TsonSchema all = schemaRegistry.get(BundledLibraries.TEST_ID).orElseThrow();

        for (String name : List.of("uuid", "media_type")) {
            assertFalse(net.entries().containsKey(name), "net.tn declares " + name);
        }
        String uuid = SchemaReference.parse(TsonUuid.ID).identity();
        String http = SchemaReference.parse(TsonHttp.ID).identity();
        assertEquals(uuid, all.originOf("uuid"));
        assertEquals(http, all.originOf("media_type"));
        assertEquals(http, all.originOf("http.media_type_type"));
        assertEquals(uuid, all.originOf("uuid_type"));
    }

    /**
     * {@link TsonCompiledVocabularyRegistry#register} (reached via {@code loader.load}, inside {@link
     * #loadMetaKernelMetaAndLibraries}) already compiled every entry of the tests' document as a side
     * effect of registering it -- but {@link TsonSchemaCompiler}'s own per-entry build-failure
     * deferral means a broken entry wouldn't have failed that step; it would silently have compiled to
     * an {@code ErrorReader} instead (see that class's own Javadoc), only throwing once someone
     * actually tries to {@code read} it. So this walks every entry and asserts the set is empty: the document's
     * closure is every bundled library, so "every one of these reads" is the strongest single statement about the
     * compiled reader stack this repo can make, and a regression here is silent everywhere else.
     *
     * <p>Written as a set rather than a boolean so a new gap names itself.
     */
    @Test
    void noLibraryEntryCompilesToAnErrorReader() {
        Loaded loaded = loadMetaKernelMetaAndLibraries();
        TsonSchema all = loaded.schemaRegistry().get(BundledLibraries.TEST_ID).orElseThrow();

        // The readers are compiled per mode in a read registry, exactly as they are when a user schema imports the
        // libraries. DOM mode is enough to check which entries error.
        TsonCompiledSchema compiledAll =
                TsonCompiledSchemaRegistry.tree(loaded.registry()).get(BundledLibraries.TEST_ID);

        Set<String> errored = new TreeSet<>();
        for (String name : all.entries().keySet()) {
            TsonTypeReader<?> reader = compiledAll.get(name);
            if (reader.getClass().getSimpleName().equals("ErrorReader")) {
                errored.add(name);
            }
        }

        assertEquals(Set.of(), errored, () -> "an entry with no compiled reader: " + errored);
    }

    /** As above, for net.tn. */
    @Test
    void noNetEntryCompilesToAnErrorReader() {
        Loaded loaded = loadMetaKernelMetaAndLibraries();
        TsonSchema net = loaded.schemaRegistry().get(TsonInternet.ID).orElseThrow();
        TsonCompiledSchema compiledNet =
                TsonCompiledSchemaRegistry.tree(loaded.registry()).get(TsonInternet.ID);

        Set<String> errored = new TreeSet<>();
        for (String name : net.entries().keySet()) {
            if (compiledNet.get(name).getClass().getSimpleName().equals("ErrorReader")) {
                errored.add(name);
            }
        }

        assertEquals(Set.of(), errored, () -> "an entry with no compiled reader: " + errored);
    }

    /**
     * The compiled-reader half of the entry above: {@code cidr4}/{@code cidr6} don't merely stop being
     * {@code ErrorReader}s, they read real values against net.tn's own declarations -- the schema-driven
     * path, next to {@code TsonObjectReaderTest}'s coverage of the schemaless one.
     */
    @Test
    void theCidrEntriesReadRealValuesAgainstNetTnsOwnDeclarations() {
        Loaded loaded = loadMetaKernelMetaAndLibraries();
        TsonCompiledSchema compiledNet =
                TsonCompiledSchemaRegistry.tree(loaded.registry()).get(TsonInternet.ID);

        assertEquals(CidrInet4Network.parse("10.0.0.0/8"),
                Dom.of((TsonValue) compiledNet.get("cidr4").read(TestDocuments.document("\"10.0.0.0/8\""))));
        assertEquals(CidrInet6Network.parse("2001:db8::/32"),
                Dom.of((TsonValue) compiledNet.get("cidr6").read(TestDocuments.document("\"2001:db8::/32\""))));
    }
}
