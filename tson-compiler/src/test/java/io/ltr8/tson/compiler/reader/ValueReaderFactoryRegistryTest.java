package io.ltr8.tson.compiler.reader;

import io.ltr8.tson.atom.StandardAtoms;
import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.compiler.TestDocuments;
import io.ltr8.tson.compiler.TsonCompiledVocabularyRegistry;
import io.ltr8.tson.compiler.TsonTypeReader;
import io.ltr8.tson.compiler.TsonTypeReaderResolver;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.Alias;
import io.ltr8.tson.schema.meta.ApplyBody;
import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.tson.schema.meta.Extern;
import io.ltr8.tson.schema.meta.IncompleteEntry;
import io.ltr8.tson.schema.meta.NamespaceBody;
import io.ltr8.tson.schema.meta.ParametricEntry;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.DeclaredType;
import io.ltr8.tson.schema.meta.ValueEntry;
import io.ltr8.tson.tree.TsonValue;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link ValueReaderFactoryRegistry} is a fixed, non-extensible table with no builder to assemble a scoped subset, so
 * this only exercises {@link ValueReaderFactoryResolver#resolve} itself: an unregistered body still fails clearly, a
 * registered one dispatches to a real factory, every bundled body has one, and {@link
 * ValueReaderFactoryRegistry#tree}/{@link ValueReaderFactoryRegistry#bind} both read {@code boolean} as a
 * real {@code Boolean} (they share the object-binding enum factory; see {@link ValueReaderFactoryRegistry}'s
 * own Javadoc).
 */
class ValueReaderFactoryRegistryTest {

    private static final TsonTypeReaderResolver NEVER_CALLED = name -> {
        throw new UnsupportedOperationException("resolver not expected to be consulted for '" + name + "'");
    };

    // These atom/enum factories read no entry of the enclosing schema, only its registry's atoms, so an empty one
    // suffices.
    private static final ValueReaderContext CONTEXT =
            new ValueReaderContext(
                    new TsonSchema("id", List.of(), Map.of(),
                            new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardLibraries.ALL)),
                    NEVER_CALLED);

    @Test
    void resolveThrowsForAnUnregisteredConstructor() {
        ValueReaderFactoryRegistry registry = ValueReaderFactoryRegistry.tree();

        assertThrows(IllegalStateException.class,
                () -> registry.resolve(StandardAtoms.VOCABULARY, ApplyBody.of("pair", "text")));
    }

    @Test
    void resolveReturnsTheSameRegisteredFactoryEveryTime() {
        ValueReaderFactoryRegistry registry = ValueReaderFactoryRegistry.tree();

        Top record = RecordBody.of(RecordBody.fieldMap());
        assertSame(registry.resolve(StandardAtoms.VOCABULARY, record),
                registry.resolve(StandardAtoms.VOCABULARY, record));
    }

    /**
     * Every body a bundled schema's entry is compiled through a factory with has one, in both modes, so none of them
     * is a gap: an atom family a library leaves undeclared is named here, not met as an {@code ErrorReader} at read.
     */
    @Test
    void everyBundledBodyDispatchedToAFactoryHasOne() {
        TsonCompiledVocabularyRegistry standard = TsonCompiledVocabularyRegistry.withStandardLibrary(
                ProcessorConfig.defaults());
        List<String> gaps = new ArrayList<>();
        for (String id : StandardLibraries.ALL.stream().map(TsonLibrary::id).toList()) {
            TsonSchema linked = standard.resolveLinked(id);
            for (Map.Entry<String, Top> entry : linked.entries().entrySet()) {
                Top body = entry.getValue();
                if (ParametricEntry.isParametric(body) || body instanceof Alias || body instanceof Extern
                        || body instanceof ValueEntry || body instanceof IncompleteEntry) {
                    continue;
                }
                Top read = body instanceof NamespaceBody namespace ? namespace.read() : body;
                for (ValueReaderFactoryRegistry registry : List.of(ValueReaderFactoryRegistry.tree(),
                        ValueReaderFactoryRegistry.bind(SchemaModelNameBinder.defaultContext()))) {
                    try {
                        registry.resolve(StandardAtoms.VOCABULARY, read);
                    } catch (IllegalStateException gap) {
                        gaps.add(id + " " + entry.getKey() + " (" + (registry.binding() == null ? "tree" : "bind")
                                + "): " + gap.getMessage());
                    }
                }
            }
        }
        assertEquals(List.of(), gaps, "a bundled body no factory backs");
    }

    /**
     * <b>Every {@code ~}-marked constructor in the table builds a real reader</b> -- there is no
     * "registered to an {@code ErrorReader} so the schema still compiles" entry left. {@code
     * CoreSchemaImportTest} pins the same fact over core.tn's own entries; this pins it at the table, where a
     * new constructor would be added.
     *
     * <p>An entry the compiler can build no reader for is still possible and still becomes an
     * {@code ErrorReader} -- but only through a constructor a schema declares of its own, one this library has
     * never seen, which by construction is not in this table.
     * {@code TsonSchemaCompilerTest} is where that behaviour lives.
     */
    @Test
    void everyRegisteredConstructorBuildsARealReader() {
        Top declared = new DeclaredType();

        for (ValueReaderFactoryRegistry registry : List.of(ValueReaderFactoryRegistry.tree(),
                ValueReaderFactoryRegistry.bind(SchemaModelNameBinder.defaultContext()))) {
            TsonTypeReader<?> reader = registry.resolve(StandardAtoms.VOCABULARY, declared)
                    .create("declared", declared, CONTEXT);
            assertFalse(reader instanceof ErrorReader, () -> "declared_type errors: " + reader);
        }
    }

    @Test
    void treeAndBindBothReadBooleanEnumMembersAsRealBooleans() {
        Top booleanEntry = new EnumBody(List.of("true", "false"));

        TsonTypeReader<?> treeReader = ValueReaderFactoryRegistry.tree()
                .resolve(StandardAtoms.VOCABULARY, booleanEntry)
                .create("boolean", booleanEntry, CONTEXT);
        TsonTypeReader<?> bindReader = ValueReaderFactoryRegistry.bind(SchemaModelNameBinder.defaultContext())
                .resolve(StandardAtoms.VOCABULARY, booleanEntry).create("boolean", booleanEntry, CONTEXT);

        // Both use the object-binding enum factory, so boolean reads as a real Boolean (tree wraps it in a TsonAtom).
        assertEquals(Boolean.TRUE, Dom.of((TsonValue) treeReader.read(TestDocuments.document("true"))));
        assertEquals(Boolean.TRUE, bindReader.read(TestDocuments.document("true")));
    }

    @Test
    void treeAndBindReadAnOrdinaryEnumMemberAsItsText() {
        Top statusEntry = new EnumBody(List.of("ACTIVE", "INACTIVE"));

        TsonTypeReader<?> treeReader = ValueReaderFactoryRegistry.tree()
                .resolve(StandardAtoms.VOCABULARY, statusEntry)
                .create("status", statusEntry, CONTEXT);
        TsonTypeReader<?> bindReader = ValueReaderFactoryRegistry.bind(SchemaModelNameBinder.defaultContext())
                .resolve(StandardAtoms.VOCABULARY, statusEntry).create("status", statusEntry, CONTEXT);

        assertEquals("ACTIVE", Dom.of((TsonValue) treeReader.read(TestDocuments.document("ACTIVE"))));
        assertEquals("ACTIVE", bindReader.read(TestDocuments.document("ACTIVE")));
    }
}
