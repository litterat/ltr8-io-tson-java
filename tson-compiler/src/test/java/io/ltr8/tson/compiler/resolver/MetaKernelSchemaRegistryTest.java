package io.ltr8.tson.compiler.resolver;

import io.ltr8.tson.atom.StandardAtoms;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.compiler.TsonCompiledSchemaLoader;
import io.ltr8.bind.DataBindContext;
import io.ltr8.tson.compiler.TsonCompiledVocabularyRegistry;
import io.ltr8.tson.compiler.TsonSchemaParser;
import io.ltr8.tson.compiler.ast.schema.SchemaDocument;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.RecordField;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.compiler.TsonSchemaLinker;
import io.ltr8.tson.compiler.AsLinked;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Proves {@code TsonSchemaRegistry}/{@code TsonSchemaLinker} (both in {@code tson-schema}) actually work
 * end-to-end against the real {@code meta.tn} fixture -- this test lives here, not in
 * {@code tson-schema}'s own test tree, because it's the only module with both {@link
 * KernelBootstrapResolver} and {@code tson-schema} available (that module has no dependency on {@code
 * tson-compiler} at all).
 *
 * <p>Uses {@link TsonSchemaLinker#linkBootstrap}, not {@link TsonSchemaLinker#link} directly, to turn
 * the raw bootstrap output into a usable {@link TsonSchema} -- {@code register} refuses
 * <i>any</i> self-referential {@link TsonSchema} whose {@code schema().bootstrap() ==
 * true}, no matter how it got linked (tightened 2026-07-27, on the user's own explicit direction,
 * from an earlier version that only rejected the unlinked form -- see {@code TsonSchemaRegistry}'s own
 * Javadoc). {@code registeringTheRawBootstrapMetaKernelDirectlyIsRejected} and {@code
 * neitherRawNorLinkedBootstrapFormCanEverBeRegistered} below cover that rejection in both forms;
 * {@code registeringTheOrdinarilyResolvedNonBootstrapMetaKernelSucceeds} covers the one way
 * the kernel's own identity can actually end up registered -- resolved via ordinary {@code
 * SchemaResolver.resolveSchema} (which never sets {@code bootstrap}), using the loader's own
 * bootstrap branch as the structure-namespace ground truth, mirroring {@code
 * MetaTn1CompiledEndToEndTest#registerMeta}'s own pattern.
 */
class MetaKernelSchemaRegistryTest {

    @Test
    void linksTheRealMetaKernelSchemaWhoseSugarFormsTheDesugarPhaseAlreadyResolved() {
        TsonResolvedSchema raw = KernelBootstrapResolver.kernelSchema();

        TsonSchema linked = TsonSchemaLinker.linkBootstrap(raw);

        // The linker adds no entry: every entry is one the kernel declares.
        assertEquals(raw.entries().keySet(), linked.entries().keySet());

        // Every §5.3 `[X]` at a field is the array written in place there, so no entry is added for one: the
        // discriminators of a record hold `[text; 1..]` at the field. An enum's member set is a declaration the fixture
        // writes, `meta.enum_set`, and `record.fields` the fixture's own ordered `field_map`.
        assertTrue(linked.entries().keySet().stream().noneMatch(name -> name.matches(".*_[0-9a-f]{8}")),
                linked.entries().keySet().toString());
        RecordBody record = (RecordBody) linked.entries().get("meta.record");
        assertEquals(new io.ltr8.tson.schema.meta.TypeInline(new io.ltr8.tson.schema.meta.ArrayBody(TypeRef.of("text"),
                false, true, false, java.util.Optional.of(1L), java.util.Optional.empty())),
                record.fields().get("discriminators").type());

        Top enumDef = linked.entries().get("meta.enum_type");
        RecordBody enumBody = (RecordBody) enumDef;
        RecordField membersField = enumBody.fields().entrySet().stream()
                .filter(f -> f.getKey().equals("members"))
                .map(java.util.Map.Entry::getValue).findFirst().orElseThrow();
        assertEquals(TypeRef.of("meta.enum_set"), membersField.type());
    }

    /**
     * The raw bootstrap output, wrapped (not genuinely linked -- {@code register} only takes a
     * {@link TsonSchema} now, so there's no other way to even attempt this) is refused --
     * the kernel declares every constructor it applies, so nothing can resolve it the ordinary way,
     * whatever form it is in.
     */
    @Test
    void registeringTheRawBootstrapMetaKernelDirectlyIsRejected() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardAtoms.VOCABULARY);
        TsonSchema unlinked = AsLinked.of(KernelBootstrapResolver.kernelSchema());

        SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                () -> registry.register(unlinked));
        assertTrue(thrown.getMessage().contains("bootstrap"));
    }

    /**
     * {@code linked-ness} alone used to be what let a bootstrap-flagged schema through {@link
     * TsonSchemaRegistry#register} (back when it was a runtime {@code materialised} flag) -- no
     * longer: the guard now rejects *any* self-referential schema with {@code bootstrap() ==
     * true}, genuinely linked or not. Confirmed directly here, not just implied by {@code
     * registeringTheRawBootstrapMetaKernelDirectlyIsRejected}'s own (unlinked-only) case.
     */
    @Test
    void neitherRawNorLinkedBootstrapFormCanEverBeRegistered() {
        TsonResolvedSchema raw = KernelBootstrapResolver.kernelSchema();
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardAtoms.VOCABULARY);
        TsonSchema linked = TsonSchemaLinker.linkBootstrap(raw);

        assertTrue(raw.bootstrap());
        assertTrue(linked.bootstrap());
        assertEquals(raw.id(), linked.id());
        assertEquals(raw.imports(), linked.imports());
        assertEquals(83, raw.entries().size());
        assertEquals(83, linked.entries().size());

        assertThrows(SchemaValidationException.class, () -> registry.register(AsLinked.of(raw)));
        assertThrows(SchemaValidationException.class, () -> registry.register(linked));
    }

    /**
     * The one way the kernel's own identity can actually end up registered: resolved via ordinary
     * {@code SchemaResolver.resolveSchema} against a loader whose own bootstrap branch supplies the
     * complete structure namespace (so even a forward-referencing declaration like {@code boolean =>
     * !enum [...]} resolves correctly, the same as {@code KernelBootstrapResolver}'s own two-pass logic
     * achieves, just via the generic mechanism instead) -- {@code resolveSchema} never sets {@code
     * bootstrap}, so the result passes {@link TsonSchemaRegistry#register}'s guard even though its own
     * entries are identical to the real, linked the kernel. Mirrors {@code
     * MetaTn1CompiledEndToEndTest#registerMeta}'s own pattern, scoped down to the kernel alone.
     */
    @Test
    void registeringTheOrdinarilyResolvedNonBootstrapMetaKernelSucceeds() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardAtoms.VOCABULARY);

        DataBindContext context = SchemaModelNameBinder.defaultContext();
        TsonCompiledVocabularyRegistry compiledRegistry = new TsonCompiledVocabularyRegistry(context);
        TsonCompiledSchemaLoader loader = compiledRegistry;

        String source = TsonBundledSchemas.fetch(TsonBundledSchemas.META_ID);
        SchemaDocument document = new TsonSchemaParser(source).parseSchemaDocument();
        TsonResolvedSchema resolved = new SchemaResolver(loader).resolveSchema(document);
        assertFalse(resolved.bootstrap());

        TsonSchema registered = registry.register(TsonSchemaLinker.link(resolved, registry));
        assertEquals(83, registered.entries().size());
        assertThrows(SchemaValidationException.class, () -> registry.register(registered));
    }
}
