package io.ltr8.tson;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.compiler.TsonContentHash;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.Extern;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.TypeRef;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static io.ltr8.tson.ExternWorld.ORDER_1;
import static io.ltr8.tson.ExternWorld.extern;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An extern in resolved output ([TSON-SCHEMA] §8.1) is the entry by its schema reference and the foreign name, and a
 * use of it the local name.
 */
class ExternResolvedFormTest {

    private final ExternWorld world = new ExternWorld();

    private TsonSchema envelope(Tson tson) {
        tson.resolve(ExternWorld.text("https://example.test/envelope.tn",
                extern("order_v1", ORDER_1, "order") + "envelope => { id: text  body: order_v1 }"));
        return tson.schemaRegistry().get("https://example.test/envelope.tn").orElseThrow();
    }

    @Test
    void theEntryIsWrittenByItsReferenceAndReadsBack() {
        Tson tson = world.tson();
        Extern resolved = assertInstanceOf(Extern.class, envelope(tson).entries().get("order_v1"));
        assertEquals(new Extern(SchemaReference.parse(ORDER_1), "order"), resolved);

        String written = tson.objectWriter().toTson(resolved);
        assertEquals(resolved, tson.objectReader().withSchema(BundledLibraries.TEST_ID)
                .readAs(written, "meta.extern", Object.class), written);
    }

    /**
     * An extern's schema is a {@code meta.schema_reference}, whose value is the identity and the pin: another spelling
     * of one reference resolves to the one value, and is written by its canonical text, untagged, the family having no
     * name a schemaless reader reads.
     */
    @Test
    void theSchemaIsReadToItsReferenceAndWrittenInCanonicalForm() {
        Tson tson = world.tson();
        String pin = "?sha256=" + TsonContentHash.sha256(world.documents.get(ORDER_1).getBytes(StandardCharsets.UTF_8));
        tson.resolve(ExternWorld.text("https://example.test/spelled.tn",
                extern("order_v1", "http://Example.TEST/order-1.tn" + pin, "order")));
        Extern resolved = assertInstanceOf(Extern.class, tson.schemaRegistry().get("https://example.test/spelled.tn")
                .orElseThrow().entries().get("order_v1"));

        assertEquals(new Extern(SchemaReference.parse(ORDER_1 + pin), "order"), resolved);
        String written = tson.objectWriter().toTson(resolved);
        assertTrue(written.contains("schema: \"" + ORDER_1 + pin + "\""), written);
    }

    /**
     * The type is no wider than a reference: a text an {@code !!import} may not be is no value of {@code meta.extern},
     * refused where the value is read as a text outside any atom's grammar is, a resolver error ([TSON-DATA] §8.1).
     */
    @Test
    void aTextNoImportMayBeIsNoValueOfAnExternsSchema() {
        Tson tson = world.tson();
        for (String schema : List.of("mailto:a@example.com", "ftp://example.test/order-1.tn", "order-1.tn",
                ORDER_1 + "#order", ORDER_1 + "?v=1")) {
            List<Diagnostic> problems = new ArrayList<>();
            tson.treeReader().withImports(List.of(TsonBundledSchemas.META_ID)).withDiagnostics(problems::add)
                    .readAs("{ schema: \"" + schema + "\"  type: order }", "meta.extern");
            assertEquals(List.of(Diagnostic.Code.ATOM_FORM_INVALID), problems.stream().map(Diagnostic::code).toList(),
                    schema + ": " + problems);
        }
    }

    @Test
    void aUseIsWrittenByTheLocalName() {
        RecordBody envelope = assertInstanceOf(RecordBody.class,
                envelope(world.tson()).entries().get("envelope"));
        assertEquals("order_v1", assertInstanceOf(TypeRef.class, envelope.fields().get("body").type()).name());
    }
}
