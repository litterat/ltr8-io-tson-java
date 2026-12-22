package io.ltr8.tson.compiler.resolver;

import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.compiler.*;
import io.ltr8.tson.compiler.TsonTypeReader;
import io.ltr8.tson.compiler.ast.schema.SchemaDocument;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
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
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The same proof {@link NetSchemaImportTest} gives for net.tn, for core.tn: registers the kernel explicitly (its own
 * well-known bootstrap case, per {@link TsonCompiledVocabularyRegistry}'s own Javadoc), then loads meta.tn and {@code
 * core.tn} through the fully generic fetch-parse-resolve-register-compile path -- exactly the sequence {@link
 * TsonBundledSchemas}'s own class Javadoc documents as the intended way to load this library's three bundled schema
 * documents.
 *
 * <p>Every real {@code core.tn} declaration resolves in a single source-order pass, the same way
 * meta.tn's own 31 do -- core.tn's own declaration order already places each dependency before its
 * use, so no {@code KernelBootstrapResolver}-style two-pass ordering is needed here either.
 */
class CoreSchemaImportTest {

    /**
     * The registered {@link TsonSchemaRegistry} plus the exact {@link TsonCompiledVocabularyRegistry}
     * that loaded everything into it -- a second call reusing this same loader hits {@code
     * TsonCompiledVocabularyRegistry}'s own cache (see {@link TsonCompiledVocabularyRegistry#loadVocabulary}'s own case
     * 1) rather than attempting to register {@code core.tn} a second time, which {@link
     * TsonSchemaRegistry#register} would correctly reject as a duplicate identity.
     */
    private record Loaded(TsonSchemaRegistry schemaRegistry, TsonCompiledVocabularyRegistry registry) {
    }

    private static Loaded loadMetaKernelMetaAndCore() {
        TsonSchemaRegistry schemaRegistry = new TsonSchemaRegistry(ProcessorConfig.defaults()
                .withDataBindContext(SchemaModelNameBinder.defaultContext())
                .withSchemaAccess(SchemaAccess.of(BundledTexts::fetch)), StandardLibraries.ALL);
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
        loader.resolveLinked(TsonBundledSchemas.CORE_ID); // core.tn is a non-meta import: resolved, not compiled here
        loader.resolveLinked(TsonInternet.ID); // and so is net.tn

        return new Loaded(schemaRegistry, registry);
    }

    @Test
    void resolvesAndRegistersEveryRealCoreTn1Declaration() {
        TsonSchemaRegistry schemaRegistry = loadMetaKernelMetaAndCore().schemaRegistry();

        Optional<TsonSchema> registered = schemaRegistry.get(TsonBundledSchemas.CORE_ID);
        assertTrue(registered.isPresent(), "expected core.tn to be registered");

        TsonSchema core = registered.get();
        String own = io.ltr8.tson.base.SchemaReference.parse(TsonBundledSchemas.CORE_ID).identity();
        assertEquals(6, core.entries().keySet().stream().filter(name -> registered.get().originOf(name).equals(own))
                .count(), "expected every core.tn declaration to resolve");
        assertTrue(core.entries().containsKey("title") && core.entries().containsKey("examples"));

        // A representative spread of the libraries' real declarations core.tn imports -- atom refinements (int32) and
        // constructor applications (float32, email, complex) -- all genuinely present in the validated, registered
        // namespace, which also holds the kernel's entries under `meta`: an import contributes its closure (§2.2.3).
        assertTrue(core.entries().containsKey("int32"));
        assertTrue(core.entries().containsKey("uint8"));
        assertTrue(core.entries().containsKey("bytes"));
        assertTrue(core.entries().containsKey("float32"));
        assertTrue(core.entries().containsKey("float64"));
        assertTrue(core.entries().containsKey("email"));
        assertTrue(core.entries().containsKey("complex"));
        assertTrue(core.entries().containsKey("meta.declared"));
        assertTrue(core.entries().containsKey("meta.record_field"));
        assertTrue(core.entries().containsKey("text"));
    }

    /**
     * The network families are net.tn's: their instances at its root, their constructors under its {@code net}, and
     * core.tn, importing it, holds each by net.tn's identity.
     */
    @Test
    void theNetworkFamiliesAreNetTnsAndNotCores() {
        TsonSchemaRegistry schemaRegistry = loadMetaKernelMetaAndCore().schemaRegistry();
        TsonSchema net = schemaRegistry.get(TsonInternet.ID).orElseThrow();
        TsonSchema core = schemaRegistry.get(TsonBundledSchemas.CORE_ID).orElseThrow();

        Set<String> network = Set.of("email", "ipv4", "ipv6", "cidr4", "cidr6", "mac", "hostname", "host",
                "uri_reference", "uri", "iri_reference", "iri");
        String own = io.ltr8.tson.base.SchemaReference.parse(TsonInternet.ID).identity();
        TsonSchema linkedNet = schemaRegistry.get(TsonInternet.ID).orElseThrow();
        assertEquals(network, net.entries().keySet().stream().filter(name -> linkedNet.originOf(name).equals(own))
                .filter(name -> !name.equals("net") && !name.startsWith("net.") && !name.startsWith("array_"))
                .collect(java.util.stream.Collectors.toSet()));
        assertTrue(net.entries().containsKey("net.ipv4_type"));
        TsonSchema linkedCore = schemaRegistry.get(TsonBundledSchemas.CORE_ID).orElseThrow();
        assertTrue(network.stream().allMatch(name -> linkedCore.originOf(name).equals(own)),
                "core.tn holds net.tn's names as net.tn's");
    }

    /**
     * {@code uuid} and {@code media_type} are each a document's of their own, uuid.tn's and http.tn's, which core.tn
     * imports beside net.tn: net.tn declares neither, and core.tn holds each family by its own document's identity.
     */
    @Test
    void theUuidAndMediaTypeFamiliesAreTheirOwnDocumentsAndNotNets() {
        TsonSchemaRegistry schemaRegistry = loadMetaKernelMetaAndCore().schemaRegistry();
        TsonSchema net = schemaRegistry.get(TsonInternet.ID).orElseThrow();
        TsonSchema core = schemaRegistry.get(TsonBundledSchemas.CORE_ID).orElseThrow();

        for (String name : List.of("uuid", "media_type")) {
            assertFalse(net.entries().containsKey(name), "net.tn declares " + name);
        }
        String uuid = io.ltr8.tson.base.SchemaReference.parse(TsonUuid.ID).identity();
        String http = io.ltr8.tson.base.SchemaReference.parse(TsonHttp.ID).identity();
        assertEquals(uuid, core.originOf("uuid"));
        assertEquals(http, core.originOf("media_type"));
        assertEquals(http, core.originOf("http.media_type_type"));
        assertEquals(uuid, core.originOf("uuid_type"));
    }

    /**
     * {@link TsonCompiledVocabularyRegistry#register} (reached via {@code loader.load}, inside {@link
     * #loadMetaKernelMetaAndCore}) already compiled every one of core.tn's own entries as a side
     * effect of registering it -- but {@link TsonSchemaCompiler}'s own per-entry build-failure
     * deferral means a broken entry wouldn't have failed that step; it would silently have compiled to
     * an {@code ErrorReader} instead (see that class's own Javadoc), only throwing once someone
     * actually tries to {@code read} it. So this walks every entry and asserts the set is empty: core.tn is
     * the whole standard library, so "every one of these reads" is the strongest single statement about the
     * compiled reader stack this repo can make, and a regression here is silent everywhere else.
     *
     * <p>Written as a set rather than a boolean so a new gap names itself.
     */
    @Test
    void noCoreEntryCompilesToAnErrorReader() {
        Loaded loaded = loadMetaKernelMetaAndCore();
        TsonSchema core = loaded.schemaRegistry().get(TsonBundledSchemas.CORE_ID).orElseThrow();

        // core.tn's readers are compiled per mode in a read registry, exactly as they are when a user schema
        // imports it. DOM mode is enough to check which entries error.
        TsonCompiledSchema compiledCore =
                TsonCompiledSchemaRegistry.tree(loaded.registry()).get(TsonBundledSchemas.CORE_ID);

        Set<String> errored = new TreeSet<>();
        for (String name : core.entries().keySet()) {
            TsonTypeReader<?> reader = compiledCore.get(name);
            if (reader.getClass().getSimpleName().equals("ErrorReader")) {
                errored.add(name);
            }
        }

        assertEquals(Set.of(), errored, () -> "an entry with no compiled reader: " + errored);
    }

    /** As above, for net.tn. */
    @Test
    void noNetEntryCompilesToAnErrorReader() {
        Loaded loaded = loadMetaKernelMetaAndCore();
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
        Loaded loaded = loadMetaKernelMetaAndCore();
        TsonCompiledSchema compiledNet =
                TsonCompiledSchemaRegistry.tree(loaded.registry()).get(TsonInternet.ID);

        assertEquals(CidrInet4Network.parse("10.0.0.0/8"),
                Dom.of((TsonValue) compiledNet.get("cidr4").read(TestDocuments.document("\"10.0.0.0/8\""))));
        assertEquals(CidrInet6Network.parse("2001:db8::/32"),
                Dom.of((TsonValue) compiledNet.get("cidr6").read(TestDocuments.document("\"2001:db8::/32\""))));
    }
}
