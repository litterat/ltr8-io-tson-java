package io.ltr8.tson.compiler.resolver;

import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.compiler.TestDocuments;
import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.compiler.TsonCompiledVocabularyRegistry;
import io.ltr8.tson.compiler.TsonCompiledSchema;
import io.ltr8.tson.compiler.TsonCompiledSchemaLoader;
import io.ltr8.tson.compiler.TsonCompiledSchemaRegistry;
import io.ltr8.tson.compiler.TsonSchemaParser;
import io.ltr8.tson.compiler.ast.schema.SchemaDocument;
import io.ltr8.tson.compiler.config.ResolverBindContext;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.bundled.BundledTexts;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.tson.compiler.TsonSchemaLinker;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.bundled.BundledLibraries;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * A small, user-defined schema -- not one of this library's own bundled documents -- that imports
 * the tests' document (and {@code meta.tn}) and uses two
 * of its real declarations, plus a small, locally-declared one-field record bound to a real Java
 * class the caller supplies manually (not resolved via {@link SchemaModelNameBinder}'s own {@code
 * io.ltr8.tson.schema} convention -- {@code my_record} has no class there at all). The point:
 * proving the tests' document can be {@code !!import}ed by an *ordinary* consuming schema, not just
 * registered on its own the way {@link CoreSchemaImportTest} does, and that a real consumer's own
 * record type -- composed with the tests' document's vocabulary as a field -- compiles and reads
 * cleanly in object-binding mode with nothing more than a manual {@link DataNameBinder} entry.
 *
 * <p>{@code my_int} is a bare reference (§8.3) to numeric.tn's own {@code int32}; {@code
 * my_percentage} further atom-refines numeric.tn's own {@code integer}; {@code my_record} is
 * a fresh, one-field record (§8.1, no supertypes) whose own field type is numeric.tn's own {@code
 * int32}. All three prove the import reached real, usable vocabulary, not just a well-formed URI --
 * {@code resolveComposition}/atom-refinement resolution, and an ordinary field's own type-ref, all
 * look a name straight up in the merged type-name namespace with no fallback, so none of them would
 * resolve at all if {@code !!import} weren't genuinely merging the tests' document's entries in.
 */
class TinySchemaImportsCoreTn1Test {

    /**
     * The Java shape {@code my_record => { value: int32 }} is manually bound to below -- deliberately outside {@code
     * io.ltr8.tson.schema}, so {@link SchemaModelNameBinder}'s own namespace convention can't find it by accident.
     */
    public record MyRecord(Integer value) {
    }

    private static final String TINY_DOCUMENT = """
            !!id:"https://example.test/tiny-core-import.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              my_int => int32
              my_percentage => !integer ^ { min: 1  max: 100 }
              my_record => { value: int32 }
            }
            """;

    /**
     * A {@link DataNameBinder} that manually resolves {@code "my_record"} to {@link MyRecord}
     * directly, falling back to {@link SchemaModelNameBinder#INSTANCE}'s own {@code
     * io.ltr8.tson.schema} convention for every other name this test's own compile still needs
     * (the kernel's/meta.tn's/the libraries' own composite constructors -- {@code record}, {@code
     * array}, ...) -- exactly the pattern {@link SchemaModelNameBinder}'s own class Javadoc describes
     * for "a caller binding their own schema to their own Java library."
     */
    private static final DataNameBinder MANUAL_BINDER = schemaTypeName -> "my_record".equals(schemaTypeName)
            ? MyRecord.class
            : BundledLibraries.MODEL_BINDER.resolve(schemaTypeName);

    @Test
    void aTinySchemaThatImportsCoreTn1RegistersAndCompilesCleanly() {
        // The schema model's own atom registrations (a reference's text form among them) beside the binder.
        DataBindContext context = ResolverBindContext.registerDefaults(DataBindContext.builder()
                .nameBinder(MANUAL_BINDER), BundledLibraries.LIBRARIES).build();
        TsonSchemaRegistry schemaRegistry = new TsonSchemaRegistry(ProcessorConfig.defaults()
                .withDataBindContext(context).withSchemaAccess(SchemaAccess.of(BundledTexts::fetch)),
                BundledLibraries.LIBRARIES);
        TsonCompiledVocabularyRegistry registry = new TsonCompiledVocabularyRegistry(schemaRegistry);
        TsonCompiledSchemaLoader loader = registry;

        // the kernel's own bootstrap case, registered explicitly -- see TsonBundledSchemas's own
        // class Javadoc for why this step can't just be another loader.load(...) call.
        SchemaDocument metaKernelDocument = new TsonSchemaParser(
                BundledTexts.fetch(TsonBundledSchemas.META_ID)).parseSchemaDocument();
        TsonResolvedSchema resolvedMetaKernel = new SchemaResolver(loader).resolveSchema(metaKernelDocument);
        registry.register(resolvedMetaKernel);

        loader.loadVocabulary(TsonBundledSchemas.META_ID);
        // Registered before the tiny schema's own !!import can find it.
        loader.resolveLinked(BundledLibraries.TEST_ID);

        SchemaDocument tinyDocument = new TsonSchemaParser(TINY_DOCUMENT).parseSchemaDocument();
        TsonResolvedSchema resolvedTiny = new SchemaResolver(loader).resolveSchema(tinyDocument);

        // Imported entries are visible during resolution but never part of the resolved schema's own
        // entries() -- only the three local declarations should be here.
        assertEquals(Set.of("my_int", "my_percentage", "my_record"), resolvedTiny.entries().keySet());

        Top myInt = resolvedTiny.entries().get("my_int");
        assertInstanceOf(io.ltr8.tson.schema.meta.Alias.class, myInt);
        Top myRecord = resolvedTiny.entries().get("my_record");
        assertInstanceOf(io.ltr8.tson.schema.meta.RecordBody.class, myRecord);

        // Links (merging the tests' document's entries in, via the shared schemaRegistry this time --
        // TsonSchemaLinker's own import-merge, a separate pass from resolveSchema's own above) and
        // compiles the tiny user schema through an object-binding read registry over the core -- the
        // tiny schema is not a meta, so it is compiled here in a read registry, never in the core.
        // my_record's own field dispatches to a real, manually-bound RecordBindReader via MANUAL_BINDER.
        TsonCompiledSchema compiledTiny = TsonCompiledSchemaRegistry.bind(registry)
                .compile(TsonSchemaLinker.link(resolvedTiny, schemaRegistry));

        // Reading real data through the compiled readers proves the tests' document's vocabulary was
        // genuinely reached, not just referenced at the resolver level.
        Object myIntValue = compiledTiny.get("my_int")
                .read(TestDocuments.document("42"));
        assertEquals(42, myIntValue);

        Object myPercentageValue = compiledTiny.get("my_percentage")
                .read(TestDocuments.document("50"));
        // An unbound position reads its atom's natural value: a range a byte holds is a Byte.
        assertEquals((byte) 50, myPercentageValue);

        // The record case: real TSON data binds directly to the manually-registered MyRecord class,
        // its own "value" field narrowed through numeric.tn's own int32 the same way an ordinary
        // schema-declared field would be.
        Object myRecordValue = compiledTiny.get("my_record")
                .read(TestDocuments.document("{ value: 7 }"));
        assertEquals(new MyRecord(7), myRecordValue);
    }
}
