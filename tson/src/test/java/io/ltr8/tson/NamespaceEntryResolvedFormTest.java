package io.ltr8.tson;

import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.ValueEntry;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.suite.SuiteBindings;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * An entry built with a namespace type in resolved output ([TSON-SCHEMA] §8.1): written as written, the constructor's
 * tag on the map, and read back under the schema that declares the constructor to the same {@link Namespace} --
 * the read a Class 2 schema-layer vector's expected side takes ({@link ResolvedForm#readResolved}).
 */
class NamespaceEntryResolvedFormTest {

    private static final String META = "https://example.test/meta-api.tn";

    private static final String META_TEXT = """
            !!id:"https://example.test/meta-api.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !schema {
              status_name => meta.identifier
              method      => { request?: meta.ref<meta.record>  response?: meta.type_ref  errors?: [meta.ref<meta.record>]
                               replies?: {status_name => meta.ref<meta.record>} }
              api         => !meta.namespace { key_type: meta.identifier  value_type: method }
            }
            """;

    private static final String SCHEMA = """
            !!id:"https://example.test/api.tn"
            !!import:"https://example.test/meta-api.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              order      => { sku: text }
              order_list => [order]
              myapi      => !api {
                get_orders  => { response: order_list }
                place_order => !method { request: order  response: order }
              }
            }""";

    private static Tson tson() {
        return BundledTson.of(ProcessorConfig.defaults()
                .withDataBindContext(SuiteBindings.context())
                .withSchemaAccess(SchemaAccess.of(SchemaSource.ofMap(Map.of(META, META_TEXT)))));
    }

    @Test
    void aNamespaceEntryWritesAsWrittenAndReadsBackAsANamespace() {
        Tson tson = tson();
        Top myapi = tson.resolve(SCHEMA).entries().get("myapi");

        String written = tson.objectWriter().toTson(myapi);
        assertEquals("!api { get_orders => { response: order_list } place_order => { request: order response: order } }",
                written.replaceAll("\\s+", " "));

        Map<String, Object> read = ResolvedForm.readResolved(tson, "!schema { myapi => " + written + " }", List.of(META));
        Namespace<?> back = assertInstanceOf(Namespace.class, read.get("myapi"));
        assertEquals(((ValueEntry) myapi).value(), back);
        assertEquals(List.of("get_orders", "place_order"), List.copyOf(back.entries().keySet()));
        assertEquals(ResolvedForm.rendered(myapi), ResolvedForm.rendered(back));
    }
}
