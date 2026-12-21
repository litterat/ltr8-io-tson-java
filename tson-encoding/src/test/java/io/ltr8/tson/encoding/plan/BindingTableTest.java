package io.ltr8.tson.encoding.plan;

import io.ltr8.tson.atom.StandardLibraries;
import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataBindException;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.Tson;
import io.ltr8.tson.base.BindMismatchException;
import io.ltr8.tson.base.MissingBindingException;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.bind.AtomContext;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.encoding.TsonTypeBinding;
import io.ltr8.tson.schema.EntryKey;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.schema.meta.Alias;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.schema.meta.VoidType;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BindingTableTest {

    private static final String HOST = "https://example.test/host.tn";

    private static final String LIB = "https://example.test/lib.tn";

    private static final String IDENTITY = "example.test/host.tn";

    private static final Map<String, String> SOURCES = Map.of(HOST, """
            !!id:"https://example.test/host.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema {
              t    => { n: int32 }
              near => t
              u    => { url: uri }
              y    => !meta.extern { schema: "https://example.test/lib.tn"  type: x }
              box  => <V> { item: V }
            }
            """, LIB, """
            !!id:"https://example.test/lib.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema {
              x => { n: int32 }
            }
            """);

    public record T(int n) {
    }

    public record X(int n) {
    }

    /** {@code java.net.URL} has no conversion in {@code ltr8-bind}, so a record holding one cannot be described. */
    public record U(java.net.URL url) {
    }

    /** The class a code generator emits for a parametric record: its component erases to {@code Object}. */
    public record Box<V>(V item) {
    }

    private static final TsonSchema HOST_SCHEMA = Tson.of(ProcessorConfig.defaults()
            .withSchemaAccess(SchemaAccess.of(SchemaSource.ofMap(SOURCES)))).resolve(SOURCES.get(HOST));

    private static DataBindContext context(DataNameBinder binder) {
        return DataBindContext.builder().nameBinder(binder).registerAtoms(AtomContext.hostTypes()).build();
    }

    private static BindingTable strict(Map<String, Class<?>> bound) {
        return BindingTable.strict(HOST_SCHEMA, context(DataNameBinder.ofMap(bound)));
    }

    private static EntryKey key(String name) {
        return new EntryKey(IDENTITY, name);
    }

    @Test
    void aBoundEntryIsFoundByItsKeyAndByItsName() {
        BindingTable table = strict(Map.of("t", T.class));

        TsonTypeBinding t = table.require(key("t"));
        assertEquals(key("t"), t.key());
        assertEquals(key("t"), t.boundAs());
        assertEquals(T.class, t.dataClass().typeClass());
        assertInstanceOf(RecordBody.class, t.definition());
        assertEquals(Optional.of(t), table.get(key("t")));
        assertEquals(Optional.of(t), table.get("t"));
        assertTrue(table.isStrict());
    }

    @Test
    void anAliasIsAnsweredForTheEntryItReaches() {
        BindingTable table = strict(Map.of("t", T.class));

        assertSame(table.require(key("t")), table.get("near").orElseThrow());
    }

    @Test
    void anUnboundEntryIsAbsentAndRequiringItSaysWhatTheBinderHolds() {
        BindingTable table = strict(Map.of("near", T.class));

        assertTrue(table.get("t").isEmpty());
        MissingBindingException missing = assertThrows(MissingBindingException.class, () -> table.require(key("t")));
        assertEquals("no bound Java class for 't': nothing in this bind context resolves that schema type name. Map "
                + "it (ProcessorConfig.withDataBindContext) or give the context a DataNameBinder that can find it -- "
                + "'t' is not bound: the binding map holds [near]", missing.getMessage());
    }

    @Test
    void aKeyNoEntryOfTheSchemaHasIsRefused() {
        BindingTable table = strict(Map.of());

        assertTrue(table.get("absent").isEmpty());
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> table.require(key("absent")));
        assertEquals("'absent' of example.test/host.tn is no entry example.test/host.tn reaches",
                refused.getMessage());
    }

    @Test
    void aClassTheContextCannotDescribeFailsAStrictLoad() {
        BindMismatchException refused = assertThrows(BindMismatchException.class, () -> strict(Map.of("u", U.class)));

        assertEquals("'u' of example.test/host.tn binds " + U.class.getName() + ", which cannot be analysed: "
                + "Unable to find a valid data conversion for class: class java.net.URL. Bind 'u' to a class this bind "
                + "context can describe, or leave it out of the binding map", refused.getMessage());
        assertInstanceOf(DataBindException.class, refused.getCause());
    }

    /**
     * A checkpoint's load is a resolution's: its bind context is the consumer's, so what fails a strict load is held
     * as absent, and the read reaching it fails.
     */
    @Test
    void aClassTheContextCannotDescribeIsAbsentWithItsReasonAtACheckpoint() {
        BindingTable checkpoint = BindingTable.checkpoint(HOST_SCHEMA, context(DataNameBinder.ofMap(
                Map.of("u", U.class))));

        assertTrue(checkpoint.get("u").isEmpty());
        assertFalse(checkpoint.isStrict());
        MissingBindingException missing = assertThrows(MissingBindingException.class,
                () -> checkpoint.require(key("u")));
        assertEquals("'u' of example.test/host.tn binds " + U.class.getName() + ", which cannot be analysed: "
                + "Unable to find a valid data conversion for class: class java.net.URL. Bind 'u' to a class this bind "
                + "context can describe, or leave it out of the binding map", missing.getMessage());
    }

    @Test
    void aBinderThatFailsFailsAStrictLoad() {
        IllegalStateException broken = new IllegalStateException("no binder here");
        BindMismatchException refused = assertThrows(BindMismatchException.class,
                () -> BindingTable.strict(HOST_SCHEMA, context(name -> {
                    if (name.equals("t")) {
                        throw broken;
                    }
                    throw new DataBindException("'" + name + "' is not bound");
                })));

        assertEquals("'t' of example.test/host.tn could not be asked of the binder, which failed: "
                + "java.lang.IllegalStateException: no binder here. A DataNameBinder answers a name it binds no class "
                + "for by throwing DataBindException", refused.getMessage());
        assertSame(broken, refused.getCause());
    }

    /** No position names a parametric record bare ([TSON-SCHEMA] §5.10), so its class is never described. */
    @Test
    void aParametricRecordIsNotAskedOfTheBinder() {
        BindingTable table = strict(Map.of("box", Box.class));

        assertTrue(table.get("box").isEmpty());
        MissingBindingException missing = assertThrows(MissingBindingException.class,
                () -> table.require(key("box")));
        assertEquals("'box' is a parametric record, which nothing reads bare ([TSON-SCHEMA] §5.10): a value is read "
                + "through an application of it, bound under the name the application is declared by",
                missing.getMessage());
    }

    /** An extern is the entry it lands on ([TSON-SCHEMA] §5.13), asked in the schema declaring that entry. */
    @Test
    void anExternIsAnsweredForTheEntryItLandsOn() {
        BindingTable table = BindingTable.strict(HOST_SCHEMA, context(new DataNameBinder() {
            @Override
            public Class<?> resolve(String name) throws DataBindException {
                throw new DataBindException("'" + name + "' is asked without its schema");
            }

            @Override
            public Class<?> resolve(String namespace, String name) throws DataBindException {
                if (namespace.equals("example.test/lib.tn") && name.equals("x")) {
                    return X.class;
                }
                throw new DataBindException("'" + name + "' of " + namespace + " is not bound");
            }
        }));

        TsonTypeBinding y = table.get("y").orElseThrow();
        assertEquals(new EntryKey("example.test/lib.tn", "x"), y.key());
        assertEquals(X.class, y.dataClass().typeClass());
        assertSame(y, table.require(new EntryKey("example.test/lib.tn", "x")));
    }

    /**
     * A constructor composed over another with no field added binds as its parent ([TSON-SCHEMA] §5.8): its entry is
     * found under its own key, bound as the parent.
     */
    @Test
    void aConstructorComposedOverItsParentIsBoundAsIt() {
        DataBindContext context = SchemaModelNameBinder.defaultContext();
        TsonSchema composed = Tson.of(ProcessorConfig.defaults().withDataBindContext(context)).resolve("""
                !!id:"https://example.test/composed.tn"
                !!import:"https://tson.io/2026/40/m/meta.tn"
                !!import:"https://tson.io/2026/40/m/core.tn"
                !schema {
                  my_list => meta.array & { min_items?: = 1 }
                }
                """);
        BindingTable table = BindingTable.strict(composed, context);

        TsonTypeBinding myList = table.get("my_list").orElseThrow();
        assertEquals(new EntryKey("example.test/composed.tn", "my_list"), myList.key());
        assertEquals(new EntryKey("tson.io/2026/40/m/meta.tn", "meta.array"), myList.boundAs());
    }

    /** Every candidate is asked once, at load, and no question afterwards reaches the binder. */
    @Test
    void theBinderIsAskedAtLoadOnlyAndEachCandidateOnce() {
        AtomicInteger asks = new AtomicInteger();
        DataNameBinder map = DataNameBinder.ofMap(Map.of("t", T.class));
        DataNameBinder counting = name -> {
            asks.incrementAndGet();
            return map.resolve(name);
        };
        BindingTable table = BindingTable.strict(HOST_SCHEMA, context(counting));
        int atLoad = asks.get();

        table.get("t");
        table.get("near");
        assertThrows(MissingBindingException.class, () -> table.require(key("u")));

        assertEquals(atLoad, asks.get());
        assertTrue(atLoad <= HOST_SCHEMA.entries().size(), atLoad + " asks");
    }

    @Test
    void aChainReachingNoEntryIsPassedOverAtACheckpointAndRefusedOtherwise() {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("lost", new Alias(TypeRef.of("pending")));
        entries.put("v", new VoidType());
        TsonSchema building = new TsonSchema("https://example.test/building.tn", List.of(), entries,
                new TsonSchemaRegistry(ProcessorConfig.defaults(), StandardLibraries.ALL));
        DataBindContext context = context(DataNameBinder.ofMap(Map.of()));

        assertTrue(BindingTable.checkpoint(building, context).get("lost").isEmpty());
        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> BindingTable.strict(building, context));
        assertEquals("'lost' of example.test/building.tn reaches no entry, which linking refuses", refused.getMessage());
    }
}
