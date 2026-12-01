package io.ltr8.tson;

import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.ltr8.tson.ExternWorld.extern;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

/** {@link TsonSchema#registry()}: the registry a schema was linked in, and the lookups made through it. */
class SchemaLinkedInTest {

    private static final String SUBJECT = "https://example.test/linked-in.tn";

    @Test
    void aSchemaLinkedThroughATsonAnswersItsRegistry() {
        Tson tson = Tson.standard();
        TsonSchema resolved = tson.resolve("""
                !!id:"%s"
                !!import:"%s"
                !schema { thing => { t: text } }
                """.formatted(SUBJECT, TsonBundledSchemas.CORE_ID));

        assertSame(tson.schemaRegistry(), resolved.registry());
        assertSame(resolved, tson.schemaRegistry().get(SUBJECT).orElseThrow());
    }

    /**
     * The six are linked once, in a registry holding them alone, and every other is a fork of it holding them by
     * reference, so each answers that registry and not the one it sits in.
     */
    @Test
    void theBundledSchemasAnswerTheStandardLibrarysRegistry() {
        TsonSchemaRegistry one = Tson.standard().schemaRegistry();
        TsonSchemaRegistry two = Tson.standard().schemaRegistry();
        TsonSchemaRegistry library = one.get(TsonBundledSchemas.META_ID).orElseThrow().registry();

        for (String id : TsonBundledSchemas.IDS) {
            TsonSchema bundled = one.get(id).orElseThrow();
            assertSame(bundled, two.get(id).orElseThrow(), id);
            assertSame(library, bundled.registry(), id);
            assertSame(bundled, library.get(id).orElseThrow(), id);
        }
        assertNotSame(one, library);
        assertNotSame(two, library);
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
