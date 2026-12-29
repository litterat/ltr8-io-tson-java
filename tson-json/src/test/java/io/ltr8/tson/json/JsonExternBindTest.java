package io.ltr8.tson.json;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.Tson;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.SchemaFetchException;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.schema.EntryKey;
import io.ltr8.tson.bundled.BundledTson;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A JSON value bound through an extern ([TSON-JSON] §8.6, [TSON-SCHEMA] §7.9): its body bound by the foreign schema's
 * readers, each class asked of the binder by its entry's identity, so {@code card} of two foreign schemas binds two
 * classes; and a bound value written back and read again.
 */
class JsonExternBindTest {

    static final String LIBRARIES = "https://tson.io/2027/41/io/ltr8/test/libraries.tn";
    static final String ORDER_1 = "https://example.test/order-1.tn";
    static final String ORDER_2 = "https://example.test/order-2.tn";
    static final String NUMS = "https://example.test/nums.tn";
    static final String SHIP = "https://example.test/ship.tn";
    static final String PETS = "https://example.test/pets.tn";
    static final String HOME = "https://example.test/home.tn";

    static final Map<String, String> DOCUMENTS = new LinkedHashMap<>();

    static {
        schema(ORDER_1, "order => { id: text  payment: card }\ncard => { number: text }\n");
        schema(ORDER_2, "order => { ref: text  lines: [line]  payment: card }\nline => { sku: text  qty: int32 }\n"
                + "card => { pan: text }\n");
        schema(NUMS, "count => !integer ^ { min: 0 }\n");
        schema(SHIP, extern("order_v1", ORDER_1, "order") + extern("order_v2", ORDER_2, "order")
                + extern("count_x", NUMS, "count") + "envelope => { id: text  a: order_v1  b: order_v2  n: count_x }\n");
        schema(PETS, "pet => abstract { name: text }\ndog => pet & { barks: boolean }\ncat => pet & { purrs: boolean }\n");
        schema(HOME, extern("pet_x", PETS, "pet") + extern("dog_x", PETS, "dog") + extern("cat_x", PETS, "cat")
                + "home => { owner: text  pet: pet_x  pets: [pet_x] }\n");
    }

    static void schema(String id, String body) {
        DOCUMENTS.put(id, "!!id:\"" + id + "\"\n!!import:\"" + LIBRARIES + "\"\n!schema {\n" + body.indent(2) + "}\n");
    }

    static String extern(String entry, String schema, String type) {
        return entry + " => !meta.extern { schema: \"" + schema + "\"  type: " + type + " }\n";
    }

    public record CardOne(String number) {
    }

    public record OrderOne(String id, CardOne payment) {
    }

    public record CardTwo(String pan) {
    }

    public record Line(String sku, int qty) {
    }

    public record OrderTwo(String ref, List<Line> lines, CardTwo payment) {
    }

    public record Envelope(String id, OrderOne a, OrderTwo b, BigInteger n) {
    }

    public sealed interface Pet permits Dog, Cat {
    }

    public record Dog(String name, boolean barks) implements Pet {
    }

    public record Cat(String name, boolean purrs) implements Pet {
    }

    public record Home(String owner, Pet pet, List<Pet> pets) {
    }

    private static String identity(String uri) {
        return SchemaReference.parse(uri).identity();
    }

    private static final DataNameBinder BINDER = DataNameBinder.byNamespace(Map.of(
            identity(SHIP), DataNameBinder.ofMap(Map.of("envelope", Envelope.class)),
            identity(ORDER_1), DataNameBinder.ofMap(Map.of("order", OrderOne.class, "card", CardOne.class)),
            identity(ORDER_2), DataNameBinder.ofMap(Map.of("order", OrderTwo.class, "card", CardTwo.class,
                    "line", Line.class)),
            identity(HOME), DataNameBinder.ofMap(Map.of("home", Home.class)),
            identity(PETS), DataNameBinder.ofMap(Map.of("pet", Pet.class, "dog", Dog.class, "cat", Cat.class))),
            DataNameBinder.ofMap(Map.of()));

    private static final DataBindContext BINDING = DataBindContext.builder().nameBinder(BINDER).build();

    private static ProcessorConfig config() {
        SchemaSource source = uri -> DOCUMENTS.entrySet().stream()
                .filter(document -> SchemaReference.parse(uri).sameDocument(SchemaReference.parse(document.getKey())))
                .map(Map.Entry::getValue).findFirst()
                .orElseThrow(() -> new SchemaFetchException(uri, SchemaFetchException.Reason.NOT_FOUND,
                        "no document is served under '" + uri + "'", null));
        return ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(source)).withDataBindContext(BINDING);
    }

    private static final Tson TSON = BundledTson.of(config());
    private static final Json JSON = Json.of(TSON.schemaRegistry());

    static {
        DOCUMENTS.values().forEach(TSON::resolve);
    }

    private static final String ENVELOPE = """
            {"id": "e", "a": {"id": "x", "payment": {"number": "n"}},
             "b": {"$type": "order_v2", "ref": "r", "lines": [{"$type": "line", "sku": "s", "qty": 2}],
                   "payment": {"pan": "p"}}, "n": 7}""";

    private static <T> T bind(String schema, String root, String json, Class<T> type) {
        List<Diagnostic> problems = new ArrayList<>();
        T read = JSON.objectReader().withSchema(schema).withDiagnostics(problems::add).readAs(json, root, type);
        assertEquals(List.of(), problems.stream().map(Diagnostic::message).toList(), json);
        return read;
    }

    @Test
    void cardOfTwoForeignSchemasBindsToTwoClasses() {
        assertEquals(new Envelope("e", new OrderOne("x", new CardOne("n")),
                new OrderTwo("r", List.of(new Line("s", 2)), new CardTwo("p")), BigInteger.valueOf(7)),
                bind(SHIP, "envelope", ENVELOPE, Envelope.class));
    }

    /**
     * The schema a {@code Json} instance reads a body against answers, ahead of any read, the class that read binds
     * each type to: a name through an extern is the entry it lands on, in the schema declaring it.
     */
    @Test
    void theInstanceReadingABodyAnswersWhatItsSchemaBinds() {
        Envelope read = bind(SHIP, "envelope", ENVELOPE, Envelope.class);
        JsonCompiledSchema ship = JSON.bindRegistry().get(SHIP).orElseThrow();
        EntryKey order = new EntryKey(identity(ORDER_2), "order");

        assertEquals(Envelope.class, ship.binding("envelope").orElseThrow().dataClass().typeClass());
        assertEquals(order, ship.binding("order_v2").orElseThrow().key());
        assertEquals(read.b().getClass(), ship.binding(order).orElseThrow().dataClass().typeClass());
        assertTrue(ship.binding(new EntryKey(identity(SHIP), "absent")).isEmpty());
    }

    @Test
    void aSubtypeNamedAtTheBoundaryBindsToItsOwnClass() {
        Home read = bind(HOME, "home", """
                {"owner": "o", "pet": {"$type": "dog_x", "name": "rex", "barks": true},
                 "pets": [{"$type": "cat_x", "$value": {"name": "tom", "purrs": false}}]}""", Home.class);
        assertEquals(new Home("o", new Dog("rex", true), List.of(new Cat("tom", false))), read);
    }

    @Test
    void aBoundForeignValueWritesBackAndReadsAgainAndTheOutputValidates() {
        Envelope value = bind(SHIP, "envelope", ENVELOPE, Envelope.class);
        String written = JSON.objectWriter().toJson(value);
        assertEquals(value, bind(SHIP, "envelope", written, Envelope.class));
        assertEquals(List.of(), JSON.validate(written, SHIP, "envelope"));
    }
}
