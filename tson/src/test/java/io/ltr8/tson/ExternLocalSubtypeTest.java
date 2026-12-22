package io.ltr8.tson;

import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.BindByEntryIdentityTest.CardTwo;
import io.ltr8.tson.BindByEntryIdentityTest.Line;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.tree.TsonDocument;
import io.ltr8.tson.tree.TsonValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import static io.ltr8.tson.ExternWorld.ORDER_2;
import static io.ltr8.tson.ExternWorld.extern;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A subtype of an extern's target that the schema holding the extern declares itself, by the target's imported name
 * ([TSON-SCHEMA] §7.9): a tag naming it at the extern's position is admitted, and the value is read under the schema
 * declaring it, which is the one being compiled, so its names resolve in the enclosing namespace.
 */
public class ExternLocalSubtypeTest {

    static final String LOCAL = "https://example.test/local.tn";
    static final String PLAIN = "https://example.test/plain.tn";
    static final String OUTER = "https://example.test/outer.tn";

    static final String BODY = extern("o2", ORDER_2, "order") + """
            memo   => { note: text }
            mine   => order & { at: text  memo?: memo }
            holder => { o: o2 }
            """;

    static final String MINE = "!holder { o: !mine { ref: r  lines: [!line { sku: s  qty: 1 }]  payment: { pan: p }  "
            + "at: noon  memo: !memo { note: n } } }";

    final ExternWorld world = new ExternWorld()
            .schema(LOCAL, BODY, ORDER_2)
            .schema(PLAIN, extern("o2", ORDER_2, "order") + "holder => { o: o2 }\n", ORDER_2)
            .schema(OUTER, extern("holder_x", LOCAL, "holder") + "outer => { h: holder_x }\n");

    private List<Diagnostic> problems(String data) {
        List<Diagnostic> reported = new ArrayList<>();
        world.tson().treeReader().withDiagnostics(reported::add).read("!!import:\"" + LOCAL + "\"\n" + data);
        return reported;
    }

    private void assertReadsBack(String data) {
        assertReadsBack(LOCAL, data);
    }

    private void assertReadsBack(String schema, String data) {
        String text = "!!import:\"" + schema + "\"\n" + data;
        List<Diagnostic> reported = new ArrayList<>();
        TsonDocument read = world.tson().treeReader().withDiagnostics(reported::add).readDocument(text);
        assertEquals(List.of(), reported.stream().map(ExternWorld::shown).toList(), data);
        String written = world.tson().treeWriter().toTson(read);
        List<Diagnostic> again = new ArrayList<>();
        TsonDocument reread = world.tson().treeReader().withDiagnostics(again::add).readDocument(written);
        assertEquals(List.of(), again.stream().map(ExternWorld::shown).toList(), written);
        assertEquals(read.root(), reread.root(), written);
    }

    @Test
    void theSchemaCompilesInBothModes() {
        Tson tson = world.tson();
        tson.resolve(world.documents.get(LOCAL));
        assertNotNull(tson.treeRegistry().get(LOCAL));
        assertNotNull(bound().bindRegistry().get(LOCAL));
    }

    @Test
    void theSchemaValidates() {
        assertEquals(List.of(), world.validateText(world.documents.get(LOCAL)));
    }

    @Test
    void theLocalSubtypeReadsWithItsOwnFieldsAndWritesBack() {
        assertReadsBack(MINE);
        TsonValue root = world.tson().treeReader().read("!!import:\"" + LOCAL + "\"\n" + MINE);
        assertEquals(Optional.of("mine"), root.get("o").typeRef());
        assertEquals(Optional.of("noon"), root.at("/o/at").asString());
        assertEquals(Optional.of("memo"), root.at("/o/memo").typeRef());
    }

    @Test
    void anUntaggedValueAndTheExternsNameReadAsTheTarget() {
        assertReadsBack("!holder { o: { ref: r  lines: []  payment: { pan: p } } }");
        assertReadsBack("!holder { o: !o2 { ref: r  lines: []  payment: { pan: p } } }");
        List<Diagnostic> untagged = problems("!holder { o: { ref: r  lines: []  payment: { pan: p }  at: noon } }");
        assertEquals(List.of(Diagnostic.Code.UNRECOGNIZED_FIELD), untagged.stream().map(Diagnostic::code).toList(),
                untagged.toString());
    }

    /** {@code memo} is no name of the foreign schema: inside {@code mine} a name resolves in the enclosing one. */
    @Test
    void aDiagnosticInsideTheLocalSubtypeNamesTheEnclosingSchemaAsItsScope() {
        List<Diagnostic> got = problems("!holder { o: !mine { ref: r  lines: []  payment: { pan: p }  at: noon  "
                + "memo: { note: n  other: 1 } } }");
        assertEquals(1, got.size(), got.toString());
        Diagnostic diagnostic = got.getFirst();
        assertEquals(Diagnostic.Code.UNRECOGNIZED_FIELD, diagnostic.code());
        assertEquals("example.test/local.tn", diagnostic.schemaId());
        assertEquals(Optional.of("/o/memo/other"), diagnostic.path());
        assertEquals(Optional.of("/mine/memo"), diagnostic.schemaPointer());
        assertTrue(diagnostic.message().endsWith("(read in the scope of example.test/local.tn, through the extern "
                + "'o2' of example.test/local.tn; [TSON-SCHEMA] §7.9)"), diagnostic.message());
    }

    /** The schema compiled as an extern's foreign schema reads the subtype in its own scope, nested in the outer one. */
    @Test
    void theLocalSubtypeReadsWhereItsSchemaIsAnExternsForeignSchema() {
        assertReadsBack(OUTER, "!outer { h: { o: !mine { ref: r  lines: []  payment: { pan: p }  at: noon  "
                + "memo: !memo { note: n } } } }");
    }

    /** A checkpoint of the schema's own resolution reads its value entry through the extern ({@code compileReady}). */
    @Test
    void aValueEntryOfTheSchemaReadsTheLocalSubtypeThroughTheExtern() {
        assertEquals(List.of(), world.validate(BODY + "sample => " + MINE + "\n", ORDER_2));
    }

    /** A dependent value is judged by a compile of the linked schema with no registry ({@code HeldValues}). */
    @Test
    void aDependentValueReadsTheLocalSubtypeThroughTheExtern() {
        assertEquals(List.of(), world.validate(BODY + "setting => { kind: meta.type_ref  v?: kind! }\n"
                + "s1 => !setting { kind: holder  v: " + MINE.substring("!holder ".length()) + " }\n", ORDER_2));
    }

    @Test
    void composingTheExternsOwnNameStaysRefused() {
        List<String> got = world.validate(extern("o2", ORDER_2, "order") + "mine => o2 & { at: text }\n", ORDER_2);
        assertEquals(1, got.size(), ExternWorld.joined(got));
        assertTrue(got.getFirst().contains("an extern is sealed"), got.getFirst());
    }

    @Test
    void withoutALocalSubtypeTheSchemaCompiles() {
        Tson tson = world.tson();
        tson.resolve(world.documents.get(PLAIN));
        assertNotNull(tson.treeRegistry().get(PLAIN));
    }

    // ── bind mode ────────────────────────────────────────────────────────

    public sealed interface Ordered permits Order, Mine {
    }

    public record Order(String ref, List<Line> lines, CardTwo payment) implements Ordered {
    }

    public record Memo(String note) {
    }

    public record Mine(String ref, List<Line> lines, CardTwo payment, String at, Memo memo) implements Ordered {
    }

    public record Holder(Ordered o) {
    }

    private Tson bound() {
        return world.tson(DataNameBinder.byNamespace(Map.of(
                SchemaReference.parse(LOCAL).identity(), DataNameBinder.ofMap(Map.of("holder", Holder.class,
                        "mine", Mine.class, "memo", Memo.class)),
                SchemaReference.parse(ORDER_2).identity(), DataNameBinder.ofMap(Map.of("order", Order.class,
                        "card", CardTwo.class, "line", Line.class))), DataNameBinder.ofMap(Map.of())));
    }

    @Test
    void theLocalSubtypeBindsToItsOwnClassAndWritesBackTaggedWithItsName() {
        Tson tson = bound();
        Holder read = tson.objectReader().read("!!import:\"" + LOCAL + "\"\n" + MINE, Holder.class);
        Holder expected = new Holder(new Mine("r", List.of(new Line("s", 1)), new CardTwo("p"), "noon",
                new Memo("n")));
        assertEquals(expected, read);
        String written = tson.objectWriter().describing(tson.loader().resolveLinked(LOCAL), "holder").toTson(read);
        assertTrue(written.contains("o: !mine"), written);
        assertEquals(List.of(), tson.validate(written), written);
        assertEquals(read, tson.objectReader().read(written, Holder.class), written);
    }

    @Test
    void anUntaggedValueAndTheExternsNameBindToTheTargetsClass() {
        Tson tson = bound();
        Holder expected = new Holder(new Order("r", List.of(), new CardTwo("p")));
        assertEquals(expected, tson.objectReader().read("!!import:\"" + LOCAL + "\"\n"
                + "!holder { o: { ref: r  lines: []  payment: { pan: p } } }", Holder.class));
        assertEquals(expected, tson.objectReader().read("!!import:\"" + LOCAL + "\"\n"
                + "!holder { o: !o2 { ref: r  lines: []  payment: { pan: p } } }", Holder.class));
    }
}
