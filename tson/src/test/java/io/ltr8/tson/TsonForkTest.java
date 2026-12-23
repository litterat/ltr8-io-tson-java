package io.ltr8.tson;

import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.temporal.TsonTemporal;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.schema.meta.ValueRef;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link Tson#fork()}, over a fork of its registry, and the standard library every registry is forked from. */
class TsonForkTest {

    private static final String SUBJECT = "https://example.test/forked.tn";

    private static String schema(String body) {
        return """
                !!id:"%s"
                !!import:"%s"
                !schema { %s }
                """.formatted(SUBJECT, TsonBundledSchemas.CORE_ID, body);
    }

    private static String data(String root) {
        return "!!import:\"" + SUBJECT + "\"\n" + root;
    }

    /** The per-request validator: two requests sending different documents under one {@code !!id}. */
    @Test
    void twoForksEachLoadTheirOwnDocumentUnderOneIdentityAndTheBaseHoldsNeither() {
        Tson base = BundledTson.of();
        Tson one = base.fork();
        Tson two = base.fork();

        assertEquals(List.of(), one.validateSchema(schema("first => { a: text }")));
        two.resolve(schema("second => { b: int32 }"));

        assertTrue(one.schemaRegistry().get(SUBJECT).orElseThrow().entries().containsKey("first"));
        assertTrue(two.schemaRegistry().get(SUBJECT).orElseThrow().entries().containsKey("second"));
        assertEquals(List.of(), one.validate(data("!first { a: x }")));
        assertEquals(List.of(), two.validate(data("!second { b: 3 }")));
        assertFalse(one.validate(data("!second { b: 3 }")).isEmpty());
        assertTrue(base.schemaRegistry().get(SUBJECT).isEmpty());
    }

    @Test
    void aForkHoldsACopyOfEachSchemaItsBaseHeldAndReadsThroughIt() {
        Tson base = BundledTson.of();
        TsonSchema resolved = base.resolve(schema("first => { a: text }"));

        Tson fork = base.fork();
        fork.resolve("""
                !!id:"https://example.test/later.tn"
                !!import:"%s"
                !schema { later => { f: first } }
                """.formatted(SUBJECT));

        TsonSchema copy = fork.schemaRegistry().get(SUBJECT).orElseThrow();
        assertNotSame(resolved, copy);
        assertSame(fork.schemaRegistry(), copy.registry());
        assertSame(resolved.entries(), copy.entries());
        assertEquals(List.of(), fork.validate(data("!first { a: x }")));
        assertTrue(base.schemaRegistry().get("https://example.test/later.tn").isEmpty());
    }

    private static final String LIB = "https://example.test/fork-lib.tn";
    private static final String USER = "https://example.test/fork-user.tn";

    public record Order(String id) {
    }

    public record Holder(Order o, OffsetDateTime at, ValueRef<Object> r) {
    }

    /**
     * A fork's copy of a schema finds every schema it reaches -- across an extern into a user schema, across one into
     * a bundled schema, and through a reference over an extern -- among the fork's own copies, and reads through them.
     */
    @Test
    void aForksCopiesReachTheForksOwnSchemasAcrossTheirExternsAndReadThroughThem() {
        ExternWorld world = new ExternWorld()
                .schema(LIB, "order => { id: text }\nstandard => !order { id: x }\n")
                .schema(USER, ExternWorld.extern("o1", LIB, "order")
                        + ExternWorld.extern("when", TsonTemporal.ID, "datetime")
                        + "holder => { o: o1  at: when  r: meta.ref<o1> }\n", LIB);
        Tson base = world.tson(Map.of("holder", Holder.class, "order", Order.class));
        String document = "!!import:\"" + USER + "\"\n!holder { o: { id: a }  at: \"2026-08-24T10:00:00Z\"  r: standard }";
        assertEquals(List.of(), base.validate(document));

        Tson fork = base.fork();
        TsonSchemaRegistry registry = fork.schemaRegistry();
        TsonSchema user = registry.get(USER).orElseThrow();
        TsonSchema lib = registry.get(LIB).orElseThrow();
        TsonSchema temporal = registry.get(TsonTemporal.ID).orElseThrow();

        for (TsonSchema held : List.of(user, lib, temporal, registry.get(TsonBundledSchemas.CORE_ID).orElseThrow())) {
            assertSame(registry, held.registry(), held.id());
        }
        assertSame(lib, user.externTarget("o1").orElseThrow().foreign());
        assertSame(lib, user.landing("o1").orElseThrow().in());
        assertSame(temporal, user.externTarget("when").orElseThrow().foreign());
        assertSame(temporal, user.landing("when").orElseThrow().in());

        assertEquals(List.of(), fork.validate(document));
        assertTrue(fork.treeReader().read(document).toString().contains("standard"));
        Holder holder = fork.objectReader().read(document, Holder.class);
        assertEquals(new Order("a"), holder.o());
        assertEquals(OffsetDateTime.parse("2026-08-24T10:00:00Z"), holder.at());
        assertEquals(new Order("x"), holder.r().get());
    }

    /** Going back through {@link Tson#of} would compose the kernel's names over an already composed context. */
    @Test
    void aForkHasItsBasesConfigAndBindContextAsTheyAre() {
        Tson base = BundledTson.of(ProcessorConfig.defaults().withLimits(LimitsPolicy.defaults().withMaxDepth(40)));
        Tson fork = base.fork();

        assertSame(base.dataBindContext(), fork.dataBindContext());
        assertSame(base.schemaRegistry().config(), fork.schemaRegistry().config());
        assertSame(base.processorPolicy(), fork.processorPolicy());
        assertNotSame(base.schemaRegistry(), fork.schemaRegistry());
        assertNotSame(base.treeRegistry(), fork.treeRegistry());
    }

    @Test
    void everyTsonsRegistryIsAForkOfTheStandardLibraryAndAForkIsNotForkedUnderAnotherConfig() {
        TsonSchemaRegistry registry = BundledTson.of().schemaRegistry();
        TsonSchemaRegistry library = registry.base().orElseThrow();

        assertTrue(library.base().isEmpty());
        assertThrows(IllegalStateException.class, () -> registry.fork(ProcessorConfig.defaults()));
        TsonSchemaRegistry other = library.fork(ProcessorConfig.defaults());
        for (String id : BundledLibraries.LIBRARIES.stream().map(TsonLibrary::id).toList()) {
            assertSame(library.get(id).orElseThrow().entries(), other.get(id).orElseThrow().entries(), id);
            assertSame(library.get(id).orElseThrow().entries(), registry.get(id).orElseThrow().entries(), id);
        }
    }

    /** The standard library is shared by the whole process, so nothing registers into it. */
    @Test
    void theStandardLibrarysRegistryIsLocked() {
        TsonSchemaRegistry library = BundledTson.of().schemaRegistry().base().orElseThrow();

        assertTrue(library.isLocked());
        assertThrows(IllegalStateException.class,
                () -> library.register(new TsonSchema(SUBJECT, List.of(), Map.of(), library)));
        assertTrue(library.get(SUBJECT).isEmpty());
    }

    @Test
    void aSchemaLinkedInAnotherTsonIsNotRegistered() {
        TsonSchema elsewhere = BundledTson.of().resolve(schema("first => { a: text }"));
        Tson tson = BundledTson.of();

        assertThrows(IllegalArgumentException.class, () -> tson.schemaRegistry().register(elsewhere));
        assertTrue(tson.schemaRegistry().get(SUBJECT).isEmpty());
    }
}
