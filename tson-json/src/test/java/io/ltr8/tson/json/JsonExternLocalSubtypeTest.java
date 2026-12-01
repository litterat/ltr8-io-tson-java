package io.ltr8.tson.json;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.Tson;
import io.ltr8.tson.base.CanonicalIdentity;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.SchemaFetchException;
import io.ltr8.tson.base.bind.AtomContext;
import io.ltr8.tson.base.io.ByteSource;
import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.json.reader.ValueReaderFactoryRegistry;
import io.ltr8.tson.json.stream.JsonStream;
import io.ltr8.tson.json.tree.JsonValue;
import io.ltr8.tson.schema.TsonSchema;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A subtype of an extern's target that the schema holding the extern declares itself, by the target's imported name
 * ([TSON-JSON] §8.6, [TSON-SCHEMA] §7.9): a {@code $type} naming it at the extern's position is admitted, and the value
 * is read under the schema declaring it, the one being compiled, so its names resolve in the enclosing namespace. Every
 * route compiles it: a compiled registry in each mode, and a compile with no registry.
 */
class JsonExternLocalSubtypeTest {

    static final String CORE = "https://tson.io/2026/40/m/core.tn";
    static final String ORDER = "https://example.test/order.tn";
    static final String LOCAL = "https://example.test/local.tn";

    static final Map<String, String> DOCUMENTS = new LinkedHashMap<>();

    static {
        schema(ORDER, "order => { ref: text  lines: [line] }\nline => { sku: text }\n");
        schema(LOCAL, """
                o2     => !meta.extern { schema: "https://example.test/order.tn"  type: order }
                memo   => { note: text }
                mine   => order & { at: text  memo?: memo }
                holder => { o: o2 }
                """, ORDER);
    }

    static void schema(String id, String body, String... imports) {
        StringBuilder text = new StringBuilder("!!id:\"" + id + "\"\n!!import:\"" + CORE + "\"\n");
        for (String each : imports) {
            text.append("!!import:\"").append(each).append("\"\n");
        }
        DOCUMENTS.put(id, text.append("!schema {\n").append(body.indent(2)).append("}\n").toString());
    }

    public sealed interface Ordered permits Order, Mine {
    }

    public record Line(String sku) {
    }

    public record Order(String ref, List<Line> lines) implements Ordered {
    }

    public record Memo(String note) {
    }

    public record Mine(String ref, List<Line> lines, String at, Memo memo) implements Ordered {
    }

    public record Holder(Ordered o) {
    }

    private static final DataBindContext BINDING = DataBindContext.builder().nameBinder(DataNameBinder.byNamespace(
            Map.of(CanonicalIdentity.canonicalize(LOCAL), DataNameBinder.ofMap(Map.of("holder", Holder.class,
                            "mine", Mine.class, "memo", Memo.class)),
                    CanonicalIdentity.canonicalize(ORDER), DataNameBinder.ofMap(Map.of("order", Order.class,
                            "line", Line.class))),
            DataNameBinder.ofMap(Map.of()))).registerAtoms(AtomContext.hostTypes()).build();

    private static ProcessorConfig config() {
        SchemaSource source = uri -> DOCUMENTS.entrySet().stream()
                .filter(document -> CanonicalIdentity.sameIdentity(uri, document.getKey()))
                .map(Map.Entry::getValue).findFirst()
                .orElseThrow(() -> new SchemaFetchException(uri, SchemaFetchException.Reason.NOT_FOUND,
                        "no document is served under '" + uri + "'", null));
        return ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(source)).withDataBindContext(BINDING);
    }

    private static final Tson TSON = Tson.of(config());
    private static final Json JSON = Json.of(config()).withSchemas(TSON.schemaRegistry());

    static {
        DOCUMENTS.values().forEach(TSON::resolve);
    }

    static final String MINE = """
            {"o": {"$type": "mine", "ref": "r", "lines": [{"$type": "line", "sku": "s"}], "at": "noon",
             "memo": {"$type": "memo", "note": "n"}}}""";

    private static final Mine BOUND = new Mine("r", List.of(new Line("s")), "noon", new Memo("n"));

    private static List<Diagnostic> problems(String json) {
        List<Diagnostic> problems = new ArrayList<>();
        JSON.treeReader().withSchema(LOCAL).withDiagnostics(problems::add).readAs(json, "holder");
        return problems;
    }

    private static List<String> shown(List<Diagnostic> problems) {
        return problems.stream().map(d -> d.code() + " " + d.path().orElse("") + ": " + d.message()).toList();
    }

    @Test
    void theSchemaCompilesInBothModes() {
        assertTrue(JsonCompiledSchemaRegistry.tree(TSON.schemaRegistry()).get(LOCAL).isPresent());
        assertTrue(JSON.bindRegistry().get(LOCAL).isPresent());
    }

    @Test
    void theLocalSubtypeReadsWithItsOwnFields() {
        List<Diagnostic> problems = new ArrayList<>();
        JsonValue read = JSON.treeReader().withSchema(LOCAL).withDiagnostics(problems::add).readAs(MINE, "holder");
        assertEquals(List.of(), shown(problems));
        assertEquals("{\"o\":{\"ref\":\"r\",\"lines\":[{\"sku\":\"s\"}],\"at\":\"noon\",\"memo\":{\"note\":\"n\"}}}",
                JSON.treeWriter().toJson(read));
    }

    @Test
    void anUntaggedValueAndTheExternsNameReadAsTheTarget() {
        assertEquals(List.of(), shown(problems("{\"o\": {\"ref\": \"r\", \"lines\": []}}")));
        assertEquals(List.of(), shown(problems("{\"o\": {\"$type\": \"o2\", \"ref\": \"r\", \"lines\": []}}")));
        assertEquals(List.of("UNRECOGNIZED_FIELD /o/at"), problems("{\"o\": {\"ref\": \"r\", \"lines\": [], "
                + "\"at\": \"noon\"}}").stream().map(d -> d.code() + " " + d.path().orElse("")).toList());
    }

    /** {@code memo} is no name of the foreign schema: inside {@code mine} a name resolves in the enclosing one. */
    @Test
    void aDiagnosticInsideTheLocalSubtypeNamesTheEnclosingSchemaAsItsScope() {
        List<Diagnostic> got = problems("""
                {"o": {"$type": "mine", "ref": "r", "lines": [], "at": "noon", "memo": {"note": "n", "other": 1}}}""");
        assertEquals(1, got.size(), shown(got).toString());
        Diagnostic diagnostic = got.getFirst();
        assertEquals(Diagnostic.Code.UNRECOGNIZED_FIELD, diagnostic.code());
        assertEquals("example.test/local.tn", diagnostic.schemaId());
        assertEquals("/o/memo/other", diagnostic.path().orElseThrow());
        assertTrue(diagnostic.message().endsWith("(read in the scope of example.test/local.tn, through the extern "
                + "'o2' of example.test/local.tn; [TSON-SCHEMA] §7.9)"), diagnostic.message());
    }

    @Test
    void theLocalSubtypeBindsToItsOwnClass() {
        List<Diagnostic> problems = new ArrayList<>();
        Holder read = JSON.objectReader().withSchema(LOCAL).withDiagnostics(problems::add)
                .readAs(MINE, "holder", Holder.class);
        assertEquals(List.of(), shown(problems));
        assertEquals(new Holder(BOUND), read);
        assertEquals(new Holder(new Order("r", List.of())), JSON.objectReader().withSchema(LOCAL)
                .readAs("{\"o\": {\"$type\": \"o2\", \"ref\": \"r\", \"lines\": []}}", "holder", Holder.class));
    }

    // ── a compile with no registry ───────────────────────────────────────

    private static Object read(JsonCompiledSchema compiled, String json, List<Diagnostic> problems) {
        DiagnosticsReceiver receiver = problems::add;
        try (ByteSource bytes = ByteSource.of(json)) {
            JsonReadContext ctx = JsonReadContext.of(new JsonStream(bytes, ProcessorPolicy.defaults(), receiver),
                    receiver);
            ctx = compiled.rootDeclaration("holder").map(ctx::underDeclaration).orElse(ctx);
            return compiled.get("holder").read(ctx);
        }
    }

    @Test
    void aTreeCompileWithNoRegistryReadsTheLocalSubtype() {
        TsonSchema linked = TSON.loader().resolveLinked(LOCAL);
        List<Diagnostic> problems = new ArrayList<>();
        JsonValue read = (JsonValue) read(JsonSchemaCompiler.compile(linked), MINE, problems);
        assertEquals(List.of(), shown(problems));
        assertEquals("{\"o\":{\"ref\":\"r\",\"lines\":[{\"sku\":\"s\"}],\"at\":\"noon\",\"memo\":{\"note\":\"n\"}}}",
                read.toString());
    }

    @Test
    void aBindCompileWithNoRegistryBindsTheLocalSubtype() {
        TsonSchema linked = TSON.loader().resolveLinked(LOCAL);
        List<Diagnostic> problems = new ArrayList<>();
        Object read = read(JsonSchemaCompiler.compile(linked, ValueReaderFactoryRegistry.bind(BINDING)), MINE,
                problems);
        assertEquals(List.of(), shown(problems));
        assertEquals(new Holder(BOUND), read);
    }
}
