package io.ltr8.tson.compiler;

import io.ltr8.tson.base.DiagnosticsCollector;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.compiler.resolver.SchemaResolver;
import io.ltr8.tson.schema.ExternTarget;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.tson.bundled.BundledLibraries;

import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * A schema holds no foreign schema: each extern of its namespace, its own or one it has by import, is resolved through
 * the registry it was linked in to the very schema that registry holds ([TSON-SCHEMA] §5.13), and one its link refused
 * lands nowhere.
 */
class ExternTargetResolutionTest {

    private static final String ORDER = "https://example.test/order.tn";
    private static final String LIB = "https://example.test/lib.tn";
    private static final String USER = "https://example.test/user.tn";
    private static final String REFUSING = "https://example.test/refusing.tn";

    private static final Map<String, String> SOURCES = Map.of(ORDER, """
            !!id:"https://example.test/order.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              order => { ref: text }
              order_alias => order
              an_order    => !order { ref: r }
            }
            """, LIB, """
            !!id:"https://example.test/lib.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              lib_order => !meta.extern { schema: "https://example.test/order.tn"  type: order_alias }
            }
            """, USER, """
            !!id:"https://example.test/user.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !!import:"https://example.test/lib.tn"
            !schema {
              own_order => !meta.extern { schema: "https://example.test/order.tn"  type: order }
              holder    => { a: own_order  b: lib_order }
            }
            """, REFUSING, """
            !!id:"https://example.test/refusing.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              x => !meta.extern { schema: "https://example.test/order.tn"  type: an_order }
            }
            """);

    private final TsonCompiledVocabularyRegistry core = BundledLibraries.registry(
            BundledLibraries.schemaModelContext(), SchemaSource.ofMap(SOURCES));

    @Test
    void anOwnExternResolvesToTheForeignSchemaItsRegistryHolds() {
        TsonSchema user = core.resolveLinked(USER);
        TsonSchema order = registered(user.registry(), ORDER);

        ExternTarget target = user.externTarget("own_order").orElseThrow();

        assertSame(order, target.foreign());
        assertEquals("order", target.type());
        assertSame(order, user.landing("own_order").orElseThrow().in());
    }

    @Test
    void anImportedExternResolvesToTheForeignSchemaItsRegistryHolds() {
        TsonSchema user = core.resolveLinked(USER);
        TsonSchema order = registered(user.registry(), ORDER);

        ExternTarget target = user.externTarget("lib_order").orElseThrow();

        assertSame(order, target.foreign());
        assertSame(order, registered(user.registry(), LIB).externTarget("lib_order").orElseThrow().foreign());
        ExternTarget.Landing landing = user.landing("lib_order").orElseThrow();
        assertSame(order, landing.in());
        assertEquals("order", landing.name());
    }

    @Test
    void aNameThatIsNoExternHasNoTarget() {
        TsonSchema user = core.resolveLinked(USER);

        assertEquals(Optional.empty(), user.externTarget("holder"));
        assertEquals(Optional.empty(), user.externTarget("absent"));
    }

    /** A schema read at a checkpoint, or returned by a link that reported, is never registered, and reads so too. */
    @Test
    void anExternItsLinkRefusedLandsNowhere() {
        TsonSchemaParser parser = new TsonSchemaParser(SOURCES.get(REFUSING));
        TsonResolvedSchema resolved = new SchemaResolver(core)
                .resolveSchema(parser.parseSchemaDocument(), parser.schemaPositions());
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();

        TsonSchema linked = TsonSchemaLinker.link(resolved, core.schemaRegistry(), problems);

        assertEquals(1, problems.diagnostics().size(), () -> problems.diagnostics().toString());
        assertSame(registered(core.schemaRegistry(), ORDER), linked.externTarget("x").orElseThrow().foreign());
        assertEquals(Optional.empty(), linked.landing("x"));
    }

    private static TsonSchema registered(TsonSchemaRegistry registry, String uri) {
        return registry.get(uri).orElseThrow();
    }
}
