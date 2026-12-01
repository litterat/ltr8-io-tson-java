package io.ltr8.tson;

import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import org.junit.jupiter.api.Test;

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
        Tson base = Tson.standard();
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
    void aForkHoldsTheSchemasItsBaseHeldAndReadsThroughThem() {
        Tson base = Tson.standard();
        TsonSchema resolved = base.resolve(schema("first => { a: text }"));

        Tson fork = base.fork();
        fork.resolve("""
                !!id:"https://example.test/later.tn"
                !!import:"%s"
                !schema { later => { f: first } }
                """.formatted(SUBJECT));

        assertSame(resolved, fork.schemaRegistry().get(SUBJECT).orElseThrow());
        assertEquals(List.of(), fork.validate(data("!first { a: x }")));
        assertTrue(base.schemaRegistry().get("https://example.test/later.tn").isEmpty());
    }

    /** Going back through {@link Tson#of} would compose the kernel's names over an already composed context. */
    @Test
    void aForkHasItsBasesConfigAndBindContextAsTheyAre() {
        Tson base = Tson.of(ProcessorConfig.defaults().withLimits(LimitsPolicy.defaults().withMaxDepth(40)));
        Tson fork = base.fork();

        assertSame(base.dataBindContext(), fork.dataBindContext());
        assertSame(base.schemaRegistry().config(), fork.schemaRegistry().config());
        assertSame(base.processorPolicy(), fork.processorPolicy());
        assertNotSame(base.schemaRegistry(), fork.schemaRegistry());
        assertNotSame(base.treeRegistry(), fork.treeRegistry());
    }

    @Test
    void everyTsonsRegistryIsAForkOfTheStandardLibraryAndAForkIsNotForkedUnderAnotherConfig() {
        TsonSchemaRegistry registry = Tson.standard().schemaRegistry();
        TsonSchemaRegistry library = registry.get(TsonBundledSchemas.META_ID).orElseThrow().registry();

        assertThrows(IllegalStateException.class, () -> registry.fork(ProcessorConfig.defaults()));
        TsonSchemaRegistry other = library.fork(ProcessorConfig.defaults());
        for (String id : TsonBundledSchemas.IDS) {
            assertSame(registry.get(id).orElseThrow(), other.get(id).orElseThrow(), id);
        }
    }

    /** The standard library is shared by the whole process, so nothing registers into it. */
    @Test
    void theStandardLibrarysRegistryIsLocked() {
        TsonSchemaRegistry library = Tson.standard().schemaRegistry().get(TsonBundledSchemas.META_ID).orElseThrow()
                .registry();

        assertTrue(library.isLocked());
        assertThrows(IllegalStateException.class,
                () -> library.register(new TsonSchema(SUBJECT, List.of(), Map.of(), library)));
        assertTrue(library.get(SUBJECT).isEmpty());
    }

    @Test
    void aSchemaLinkedInAnotherTsonIsNotRegistered() {
        TsonSchema elsewhere = Tson.standard().resolve(schema("first => { a: text }"));
        Tson tson = Tson.standard();

        assertThrows(IllegalArgumentException.class, () -> tson.schemaRegistry().register(elsewhere));
        assertTrue(tson.schemaRegistry().get(SUBJECT).isEmpty());
    }
}
