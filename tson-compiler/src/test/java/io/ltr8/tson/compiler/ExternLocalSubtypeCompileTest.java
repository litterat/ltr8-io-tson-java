package io.ltr8.tson.compiler;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.base.CanonicalIdentity;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.bind.AtomContext;
import io.ltr8.tson.base.io.ByteSource;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.compiler.reader.ValueReaderFactoryRegistry;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.tree.TsonValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A compile with no registry of a schema declaring a subtype of its own extern's target by the target's imported name
 * ([TSON-SCHEMA] §7.9): a tag naming the subtype at the extern's position is read by this compile's own reader for it,
 * the schema declaring it being the one compiled.
 */
class ExternLocalSubtypeCompileTest {

    private static final String ORDER = "https://example.test/order.tn";
    private static final String LOCAL = "https://example.test/local.tn";

    private static final Map<String, String> SOURCES = Map.of(ORDER, """
            !!id:"https://example.test/order.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema {
              order => { ref: text }
            }
            """, LOCAL, """
            !!id:"https://example.test/local.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !!import:"https://example.test/order.tn"
            !schema {
              o2     => !meta.extern { schema: "https://example.test/order.tn"  type: order }
              memo   => { note: text }
              mine   => order & { at: text  memo: memo }
              holder => { o: o2 }
            }
            """);

    private static final String MINE = "!holder { o: !mine { ref: r  at: noon  memo: !memo { note: n } } }";

    public sealed interface Ordered permits Order, Mine {
    }

    public record Order(String ref) implements Ordered {
    }

    public record Memo(String note) {
    }

    public record Mine(String ref, String at, Memo memo) implements Ordered {
    }

    public record Holder(Ordered o) {
    }

    private static TsonSchema linked() {
        return TsonCompiledVocabularyRegistry.withStandardLibrary(SchemaModelNameBinder.defaultContext(),
                SchemaSource.ofMap(SOURCES)).resolveLinked(LOCAL);
    }

    private static Object read(TsonCompiledSchema compiled, String value, List<Diagnostic> problems) {
        TsonReadContext ctx = TsonReadContext.of(new TsonDataStream(ByteSource.of(value)), problems::add);
        ctx.next();
        return compiled.get("holder").read(ctx);
    }

    @Test
    void aTreeCompileReadsTheLocalSubtypeWithItsOwnFields() {
        TsonCompiledSchema compiled = TsonSchemaCompiler.compile(linked(), ValueReaderFactoryRegistry.tree());
        List<Diagnostic> problems = new ArrayList<>();
        TsonValue read = (TsonValue) read(compiled, MINE, problems);
        assertEquals(List.of(), problems);
        assertEquals(Optional.of("mine"), read.get("o").typeRef());
        assertEquals(Optional.of("noon"), read.at("/o/at").asString());
        assertEquals(Optional.of("n"), read.at("/o/memo/note").asString());
    }

    @Test
    void aBindCompileBindsTheLocalSubtypeToItsOwnClass() {
        DataBindContext context = DataBindContext.builder().nameBinder(DataNameBinder.byNamespace(Map.of(
                        CanonicalIdentity.canonicalize(LOCAL), DataNameBinder.ofMap(Map.of("holder", Holder.class,
                                "mine", Mine.class, "memo", Memo.class)),
                        CanonicalIdentity.canonicalize(ORDER), DataNameBinder.ofMap(Map.of("order", Order.class))),
                DataNameBinder.ofMap(Map.of()))).registerAtoms(AtomContext.hostTypes()).build();
        TsonCompiledSchema compiled = TsonSchemaCompiler.compile(linked(), ValueReaderFactoryRegistry.bind(context));
        List<Diagnostic> problems = new ArrayList<>();
        assertEquals(new Holder(new Mine("r", "noon", new Memo("n"))), read(compiled, MINE, problems));
        assertEquals(List.of(), problems);
        assertEquals(new Holder(new Order("r")), read(compiled, "!holder { o: !o2 { ref: r } }", problems));
        assertEquals(List.of(), problems);
    }
}
