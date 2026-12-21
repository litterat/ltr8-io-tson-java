package io.ltr8.tson.compiler;

import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.bind.annotation.Union;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.compiler.config.ResolverBindContext;
import io.ltr8.tson.base.bind.AtomContext;
import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.base.CanonicalIdentity;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The two per-mode flavors of {@link TsonCompiledSchemaRegistry} ({@link TsonCompiledSchemaRegistry#tree}
 * and {@link TsonCompiledSchemaRegistry#bind}) over one shared {@link TsonCompiledVocabularyRegistry} resolution
 * core. Proves the overlay the split is built for: a single bind-mode core resolves a user schema once,
 * and each registry reads the same schema in its own mode -- a queryable TsonValue tree, object-binding to
 * a caller's own Java class -- so the "read mode" is which registry you hold, not a parameter threaded
 * through compile.
 */
class TsonCompiledSchemaRegistryTest {

    /**
     * The Java shape {@code my_record => { value: int32 }} binds to in object-binding mode -- outside {@code
     * io.ltr8.tson.schema}, so {@link SchemaModelNameBinder}'s own convention can't find it by accident.
     */
    public record MyRecord(Integer value) implements Valued {
    }

    /** An open union, whose member a document names by a name only the context's binder resolves. */
    @Union
    public interface Valued {
    }

    public record ValuedHolder(Valued valued) {
    }

    private static final String SCHEMA_ID = "https://example.test/read-registry.tn";
    private static final String SCHEMA = """
            !!id:"https://example.test/read-registry.tn"
            !!import:"https://tson.io/2026/40/m/meta.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema {
              my_record => { value: int32 }
            }
            """;
    private static final String DATA = "{ value: 7 }";

    /**
     * Resolves {@code my_record} to {@link MyRecord}, falling back to {@link SchemaModelNameBinder}'s own convention
     * for the composite constructors (record/array/...) the compile still needs.
     */
    private static final DataNameBinder MANUAL_BINDER = name -> "my_record".equals(name)
            ? MyRecord.class
            : SchemaModelNameBinder.INSTANCE.resolve(name);

    /** {@link #MANUAL_BINDER} with the schema model's own registrations beside it. */
    private static final DataBindContext MANUAL_CONTEXT = ResolverBindContext.registerAbsent(DataBindContext.builder()
            .nameBinder(MANUAL_BINDER).registerAtoms(AtomContext.hostTypes())).build();

    /** {@link #core(DataBindContext)} under the schema model's default context, which binds no class of this test. */
    private static TsonCompiledVocabularyRegistry core() {
        return core(SchemaModelNameBinder.defaultContext());
    }

    /** A fresh core with the standard library loaded and the one user schema fetchable through the source. */
    private static TsonCompiledVocabularyRegistry core(DataBindContext context) {
        SchemaSource source = uri -> {
            if (CanonicalIdentity.sameIdentity(uri, SCHEMA_ID)) {
                return SCHEMA;
            }
            throw new IllegalStateException("unexpected fetch: " + uri);
        };
        return TsonCompiledVocabularyRegistry.withStandardLibrary(context, source);
    }

    @Test
    void treeRegistryReadsAUserSchemaIntoATree() {
        TsonCompiledSchemaRegistry tree = TsonCompiledSchemaRegistry.tree(core());
        Object value = tree.get(SCHEMA_ID).get("my_record").read(TestDocuments.document(DATA));
        TsonValue node = assertInstanceOf(TsonValue.class, value);
        assertEquals(7, node.get("value").asInt().orElseThrow());
    }

    /**
     * The bind registry takes no context of its own, so the class a read returns is the one the core's registry is
     * configured to bind: data cannot bind under a context other than the one the schemas' value entries were.
     */
    @Test
    void bindRegistryReadsUnderTheContextItsCoresSchemasAreLinkedUnder() {
        TsonCompiledSchemaRegistry bind = TsonCompiledSchemaRegistry.bind(core(MANUAL_CONTEXT));
        Object value = bind.get(SCHEMA_ID).get("my_record").read(TestDocuments.document(DATA));
        assertEquals(new MyRecord(7), value);
    }

    @Test
    void oneCoreBacksBothModes() {
        TsonCompiledVocabularyRegistry core = core(MANUAL_CONTEXT);
        TsonCompiledSchemaRegistry tree = TsonCompiledSchemaRegistry.tree(core);
        TsonCompiledSchemaRegistry bind = TsonCompiledSchemaRegistry.bind(core);

        Object treeValue = tree.get(SCHEMA_ID).get("my_record").read(TestDocuments.document(DATA));
        Object bindValue = bind.get(SCHEMA_ID).get("my_record").read(TestDocuments.document(DATA));

        assertInstanceOf(TsonValue.class, treeValue);
        assertEquals(new MyRecord(7), bindValue);
    }

    @Test
    void everyCoreHoldsItsOwnCopyOfTheBundledSchemasLinkedOnce() {
        TsonSchemaRegistry one = core().schemaRegistry();
        TsonSchemaRegistry two = TsonCompiledVocabularyRegistry
                .withStandardLibrary(MANUAL_CONTEXT, SchemaSource.registeredOnly()).schemaRegistry();

        for (String id : StandardLibraries.ALL.stream().map(TsonLibrary::id).toList()) {
            String identity = CanonicalIdentity.canonicalize(id);
            TsonSchema inOne = one.getByCanonicalIdentity(identity).orElseThrow();
            TsonSchema inTwo = two.getByCanonicalIdentity(identity).orElseThrow();
            assertSame(one, inOne.registry(), id);
            assertSame(two, inTwo.registry(), id);
            assertSame(inOne.entries(), inTwo.entries(), id);
        }
    }

    /**
     * A resolution reads every value through readers of its own checkpoints, and the kernel's through its pre-loaded
     * stand-in, so resolving the bundled schemas registers each and caches no compiled vocabulary.
     */
    @Test
    void aResolutionCompilesNothingIntoTheCore() {
        TsonCompiledVocabularyRegistry core = core();

        for (String id : StandardLibraries.ALL.stream().map(TsonLibrary::id).toList()) {
            assertTrue(core.schemaRegistry().get(id).isPresent(), id);
            assertTrue(core.get(id).isEmpty(), id);
        }
    }

    // ── Facade readers over a registry (one compiled-schema cache, not one per reader) ──

    @Test
    void aFacadeReaderKeepsTheRegistryItWasGivenRatherThanBuildingOne() {
        TsonCompiledSchemaRegistry tree = TsonCompiledSchemaRegistry.tree(core());

        assertSame(tree, new TsonTreeReader(tree).compiledSchemas());
    }

    /** Every derivation shares it too, so deriving a reader never costs a recompile of the same schema. */
    @Test
    void everyDerivedReaderSharesThatSameRegistry() {
        TsonCompiledSchemaRegistry tree = TsonCompiledSchemaRegistry.tree(core());
        TsonTreeReader reader = new TsonTreeReader(tree);

        assertSame(tree, reader.withDiagnostics(DiagnosticsReceiver.collecting()).compiledSchemas());
        assertSame(tree, reader.withSchema(SCHEMA_ID).compiledSchemas());
        assertSame(tree, reader.preservingUnknownTypeRefs().compiledSchemas());
    }

    @Test
    void anObjectReaderKeepsItsRegistryToo() {
        TsonCompiledSchemaRegistry bind = TsonCompiledSchemaRegistry.bind(core(MANUAL_CONTEXT));

        assertSame(bind, new TsonObjectReader(bind).compiledSchemas());
    }

    /** A document with no {@code !!import} binds to the classes the same document under its schema would. */
    @Test
    void anObjectReadersSchemalessPathBindsUnderItsRegistrysContext() {
        TsonObjectReader reader = new TsonObjectReader(TsonCompiledSchemaRegistry.bind(core(MANUAL_CONTEXT)));

        ValuedHolder read = reader.withHostTypes().read("{ valued: !my_record { value: 7 } }", ValuedHolder.class);

        assertEquals(new MyRecord(7), read.valued());
    }

    /**
     * The mode is invisible in the registry's type, so each reader checks the one it is handed. Without
     * this a tree-mode registry in an object reader would read cleanly right up to the first value, then
     * fail on a cast nothing in the message would connect back to the registry choice.
     */
    @Test
    void aReaderRejectsARegistryOfTheWrongMode() {
        TsonCompiledVocabularyRegistry core = core(MANUAL_CONTEXT);
        TsonCompiledSchemaRegistry tree = TsonCompiledSchemaRegistry.tree(core);
        TsonCompiledSchemaRegistry bind = TsonCompiledSchemaRegistry.bind(core);

        assertThrows(IllegalArgumentException.class, () -> new TsonTreeReader(bind));
        assertThrows(IllegalArgumentException.class, () -> new TsonObjectReader(tree));
    }

    @Test
    void readingAUserSchemaResolvesItInTheCoreButDoesNotCompileItThere() {
        TsonCompiledVocabularyRegistry core = core();
        TsonCompiledSchemaRegistry.tree(core).get(SCHEMA_ID).get("my_record").read(TestDocuments.document(DATA));

        // The core resolved+registered the user schema -- its linked form is available -- but never
        // compiled or cached it; the read registry owns the compile, in its own mode.
        assertTrue(core.schemaRegistry().get(SCHEMA_ID).isPresent());
        assertTrue(core.get(SCHEMA_ID).isEmpty());
    }
}
