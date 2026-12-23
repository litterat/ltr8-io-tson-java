package io.ltr8.tson;

import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.ltr8.tson.ExternWorld.extern;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

/** {@link TsonSchema#registry()}: the registry holding a schema, and the lookups made through it. */
class SchemaLinkedInTest {

    private static final String SUBJECT = "https://example.test/linked-in.tn";

    @Test
    void aSchemaLinkedThroughATsonAnswersItsRegistry() {
        Tson tson = BundledTson.of();
        TsonSchema resolved = tson.resolve("""
                !!id:"%s"
                !!import:"%s"
                !schema { thing => { t: text } }
                """.formatted(SUBJECT, TsonBundledSchemas.CORE_ID));

        assertSame(tson.schemaRegistry(), resolved.registry());
        assertSame(resolved, tson.schemaRegistry().get(SUBJECT).orElseThrow());
    }

    /**
     * The six are linked once, in a registry holding them alone, and every other is a fork of it holding a copy of
     * each, so each copy answers the registry it sits in and shares what was linked.
     */
    @Test
    void eachRegistryHoldsItsOwnCopyOfTheBundledSchemasLinkedOnce() {
        TsonSchemaRegistry one = BundledTson.of().schemaRegistry();
        TsonSchemaRegistry two = BundledTson.of().schemaRegistry();
        TsonSchemaRegistry library = one.base().orElseThrow();

        for (String id : BundledLibraries.LIBRARIES.stream().map(TsonLibrary::id).toList()) {
            TsonSchema linked = library.get(id).orElseThrow();
            assertSame(library, linked.registry(), id);
            assertSame(one, one.get(id).orElseThrow().registry(), id);
            assertSame(two, two.get(id).orElseThrow().registry(), id);
            assertSame(linked.entries(), one.get(id).orElseThrow().entries(), id);
            assertSame(linked.entries(), two.get(id).orElseThrow().entries(), id);
        }
        assertNotSame(one, library);
        assertSame(library, two.base().orElseThrow());
    }

    /**
     * A value entry's dependent value read across an extern into a third schema ([TSON-SCHEMA] §5.2, §7.9): the
     * link judges it through a compile of its own, which reads {@code rush} in the scope of {@code g.tn}, the schema
     * declaring it, found in the registry the schema is being linked in.
     */
    @Test
    void aHeldValueReadAcrossAnExternIsReadInTheScopeOfTheSchemaDeclaringItsTag() {
        String f = "https://example.test/f.tn";
        String g = "https://example.test/g.tn";
        ExternWorld world = new ExternWorld()
                .schema(f, "order => { id: text }\n")
                .schema(g, "rush => order & { fast: boolean }\n", f);

        List<String> problems = world.validateText(ExternWorld.text(SUBJECT, extern("o_ext", f, "order") + """
                later   => { o: o_ext }
                setting => { kind: meta.type_ref  v?: kind! }
                s1      => !setting { kind: later  v: { o: !rush { id: x  fast: true } } }
                """, g));

        assertEquals(List.of(), problems);
    }
}
