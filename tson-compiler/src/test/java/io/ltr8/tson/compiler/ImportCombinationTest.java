package io.ltr8.tson.compiler;

import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.tson.tree.TsonValue;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A data document's several imports ([TSON-DATA] §2.2, [TSON-SCHEMA] §7.1): one set is one compilation whatever its
 * order (§2.2.3, "order carries nothing"), and a read registry holds {@link TsonCompiledSchemaRegistry#COMBINATIONS}
 * of them, since the sender of a document chooses which.
 */
class ImportCombinationTest {

    private static final String CORE = "https://tson.io/2027/41/m/core.tn";
    private static final String ANIMALS = "https://example.test/animals.tn";
    private static final String CATS = "https://example.test/cats.tn";
    private static final String DOGS = "https://example.test/dogs.tn";
    private static final String BIRDS = "https://example.test/birds.tn";

    /**
     * Overlap the merge must settle: a family {@code animal} the three members grow, the schema declaring it reached
     * through each, and the names {@code bat}, {@code bag} and {@code bar}, equally near a misspelled {@code bax}.
     */
    private static final Map<String, String> SERVED = Map.of(
            ANIMALS, text(ANIMALS, "animal => { name: text }\npen => { a: animal }\n"),
            CATS, text(CATS, "cat => animal & { meows: text }\nbat => { w: text }\n", ANIMALS),
            DOGS, text(DOGS, "dog => animal & { barks: text }\nbag => { w: text }\n", ANIMALS),
            BIRDS, text(BIRDS, "owl => animal & { hoots: text }\nbar => { w: text }\n", ANIMALS));

    /** Documents whose reads show what a combination holds, each verdict and each diagnostic's content. */
    private static final List<String> BODIES = List.of(
            "!pen { a: !dog { name: n  barks: y } }",
            "!pen { a: !cow { name: n } }",
            "!bax { w: x }",
            "!pen { a: !owl { name: n  meows: y } }",
            "!pen { a: { name: n  hoots: y } }");

    private static String text(String id, String body, String... imports) {
        StringBuilder text = new StringBuilder("!!id:\"" + id + "\"\n!!import:\"" + CORE + "\"\n");
        for (String each : imports) {
            text.append("!!import:\"").append(each).append("\"\n");
        }
        return text.append("!schema {\n").append(body.indent(2)).append("}\n").toString();
    }

    private static TsonCompiledSchemaRegistry tree(Map<String, String> served) {
        SchemaSource source = uri -> served.entrySet().stream()
                .filter(document -> SchemaReference.parse(uri).sameDocument(SchemaReference.parse(document.getKey())))
                .map(Map.Entry::getValue).findFirst().orElseThrow();
        return TsonCompiledSchemaRegistry.tree(
                TsonCompiledVocabularyRegistry.withStandardLibrary(SchemaModelNameBinder.defaultContext(), source));
    }

    private static TsonCompiledSchema combination(TsonCompiledSchemaRegistry registry, List<String> imports) {
        TsonCompiledSchema compiled = registry.get(imports, problem -> {
            throw new AssertionError(problem.toString());
        });
        assertNotNull(compiled, imports::toString);
        return compiled;
    }

    private static String document(List<String> imports, String body) {
        StringBuilder text = new StringBuilder();
        imports.forEach(each -> text.append("!!import:\"").append(each).append("\"\n"));
        return text.append(body).toString();
    }

    /** What a read of {@code body} under {@code imports} returns and reports. */
    private static List<Object> read(TsonCompiledSchemaRegistry registry, List<String> imports, String body) {
        List<Diagnostic> problems = new ArrayList<>();
        TsonValue value = new TsonTreeReader(registry).withDiagnostics(problems::add).read(document(imports, body));
        return List.of(String.valueOf(value), problems);
    }

    private static List<List<String>> permutations(List<String> items) {
        if (items.isEmpty()) {
            return List.of(List.of());
        }
        List<List<String>> all = new ArrayList<>();
        for (String first : items) {
            List<String> rest = new ArrayList<>(items);
            rest.remove(first);
            for (List<String> tail : permutations(rest)) {
                List<String> each = new ArrayList<>(List.of(first));
                each.addAll(tail);
                all.add(each);
            }
        }
        return all;
    }

    @Test
    void oneSetIsOneCompilationWhateverOrderAndSpellingsNameIt() throws Exception {
        TsonCompiledSchemaRegistry registry = tree(SERVED);
        String pinned = DOGS + "?sha256=" + registry.core().resolveLinked(DOGS).contentHash().orElseThrow();
        TsonCompiledSchema first = combination(registry, List.of(CATS, DOGS, BIRDS));

        for (List<String> order : permutations(List.of(CATS, DOGS, BIRDS))) {
            assertSame(first, combination(registry, order), order::toString);
        }
        assertSame(first, combination(registry, List.of(BIRDS, pinned, CATS.replace("https:", "http:"), CATS)));
        assertEquals(1, registry.combinationsHeld());
    }

    /**
     * Each order compiled first, in a registry of its own, reads alike: the family's members, the closest name to a
     * misspelling, every list a diagnostic spells out, and the combination's identity and imports.
     */
    @Test
    void eachOrderBuildsTheSameCombination() {
        List<Object> expected = null;
        for (List<String> order : permutations(List.of(CATS, DOGS, BIRDS))) {
            TsonCompiledSchemaRegistry registry = tree(SERVED);
            TsonCompiledSchema compiled = combination(registry, order);
            TsonSchema linked = compiled.schema();
            List<Object> observed = new ArrayList<>(List.of(linked.id(), linked.imports(), linked.entries().keySet(),
                    linked.entries().get("animal"), compiled.declaredTypeNames(), compiled.unknownTypeMessage("bax")));
            for (String body : BODIES) {
                observed.add(read(registry, order, body));
            }
            if (expected == null) {
                expected = observed;
            }
            assertEquals(expected, observed, order::toString);
        }
    }

    private static final String SHAPES = "https://example.test/shapes.tn";
    private static final String CIRCLES = "https://example.test/circles.tn";
    private static final String SQUARES = "https://example.test/squares.tn";
    private static final String TRIANGLES = "https://example.test/triangles.tn";
    private static final String TRIANGLES_RL = "https://example.test/triangles-rl.tn";

    /**
     * The diamond with a growing family: an abstract {@code shape} and a position typed by it declared together, two
     * schemas each adding a member, and a third importing both and adding one more, its imports written in each order.
     */
    private static final Map<String, String> DIAMOND = Map.of(
            SHAPES, text(SHAPES, "shape => abstract { name: text }\ndrawing => { shapes: [shape] }\n"),
            CIRCLES, text(CIRCLES, "circle => shape & { r: int32 }\n", SHAPES),
            SQUARES, text(SQUARES, "square => shape & { side: int32 }\n", SHAPES),
            TRIANGLES, text(TRIANGLES, "triangle => shape & { base: int32 }\n", CIRCLES, SQUARES),
            TRIANGLES_RL, text(TRIANGLES_RL, "triangle => shape & { base: int32 }\n", SQUARES, CIRCLES));

    private static final String CIRCLE = "!circle { name: a  r: 1 }";
    private static final String SQUARE = "!square { name: b  side: 2 }";
    private static final String TRIANGLE = "!triangle { name: c  base: 3 }";

    /** A drawing of each member alone, of all three, of an untagged shape, and of a name no schema declares. */
    private static final List<String> DRAWINGS = List.of(
            "!drawing { shapes: [" + CIRCLE + "] }",
            "!drawing { shapes: [" + SQUARE + "] }",
            "!drawing { shapes: [" + TRIANGLE + "] }",
            "!drawing { shapes: [" + CIRCLE + " " + SQUARE + " " + TRIANGLE + "] }",
            "!drawing { shapes: [{ name: d }] }",
            "!drawing { shapes: [!hexagon { name: e }] }",
            "!shape { name: f }");

    public sealed interface Shape permits Circle, Square, Triangle {
    }

    public record Circle(String name, int r) implements Shape {
    }

    public record Square(String name, int side) implements Shape {
    }

    public record Triangle(String name, int base) implements Shape {
    }

    public record Drawing(List<Shape> shapes) {
    }

    /** Both read modes over one core, binding the diamond's records. */
    private record Modes(TsonCompiledSchemaRegistry tree, TsonCompiledSchemaRegistry bind) {

        static Modes over(Map<String, String> served) {
            SchemaSource source = uri -> served.entrySet().stream()
                    .filter(document -> SchemaReference.parse(uri).sameDocument(SchemaReference.parse(document.getKey())))
                    .map(Map.Entry::getValue).findFirst().orElseThrow();
            TsonCompiledVocabularyRegistry core = TsonCompiledVocabularyRegistry.withStandardLibrary(
                    SchemaModelNameBinder.contextExtendedWith(DataNameBinder.ofMap(Map.of("drawing", Drawing.class,
                            "shape", Shape.class, "circle", Circle.class, "square", Square.class,
                            "triangle", Triangle.class))), source);
            return new Modes(TsonCompiledSchemaRegistry.tree(core), TsonCompiledSchemaRegistry.bind(core));
        }

        TsonCompiledSchema compiled(List<String> imports) {
            return imports.size() == 1 ? tree.get(imports.getFirst()) : combination(tree, imports);
        }

        /** Every drawing read under {@code imports} in each mode: what came back, and what was reported. */
        List<Object> reads(List<String> imports) {
            List<Object> reads = new ArrayList<>();
            for (String body : DRAWINGS) {
                List<Diagnostic> problems = new ArrayList<>();
                TsonValue tree = new TsonTreeReader(this.tree).withDiagnostics(problems::add)
                        .read(document(imports, body));
                reads.add(List.of(String.valueOf(tree), inBody(problems, imports)));
                problems.clear();
                Object bound = new TsonObjectReader(bind).withDiagnostics(problems::add)
                        .read(document(imports, body), Object.class);
                reads.add(List.of(String.valueOf(bound), inBody(problems, imports)));
            }
            return reads;
        }

        /**
         * {@code problems} as the body alone places them: a header of another length moves every data position, and
         * a failure no schema position holds quotes the header as written.
         */
        private static List<Diagnostic> inBody(List<Diagnostic> problems, List<String> imports) {
            return problems.stream().map(problem -> new Diagnostic(problem.path(), problem.schemaPointer(),
                    problem.schemaId(), problem.code(), problem.message(), problem.expected(),
                    problem.actual().equals(String.join(" ", imports)) ? "(the header)" : problem.actual(),
                    Optional.empty(), problem.schemaPosition())).toList();
        }
    }

    private static List<String> family(TsonCompiledSchema compiled) {
        return TypeChain.subtypesOf(compiled.schema().entries().get("shape"));
    }

    /**
     * {@code shape}'s family is a function of the closure alone ([TSON-SCHEMA] §2.2.3): every combination and every
     * schema reaching one set of members holds the same family, stored in the same order, and reads every drawing
     * alike in both modes; and no combination changes what a held schema answers.
     */
    @Test
    void aFamilyGrownAcrossADiamondIsAFunctionOfTheClosure() {
        Modes modes = Modes.over(DIAMOND);
        Map<List<String>, List<Object>> alone = new LinkedHashMap<>();
        for (String each : List.of(SHAPES, CIRCLES, SQUARES)) {
            alone.put(List.of(each), modes.reads(List.of(each)));
        }
        Map<String, Object> held = new LinkedHashMap<>();
        for (String each : List.of(SHAPES, CIRCLES, SQUARES)) {
            held.put(each, modes.compiled(List.of(each)).schema().entries().get("shape"));
        }

        // Each group reaches one family; the second through the schema adding `triangle`, its imports in either order.
        List<List<List<String>>> sameClosure = List.of(
                List.of(List.of(CIRCLES, SQUARES), List.of(SQUARES, CIRCLES)),
                List.of(List.of(TRIANGLES), List.of(TRIANGLES, CIRCLES), List.of(CIRCLES, TRIANGLES),
                        List.of(TRIANGLES, CIRCLES, SQUARES), List.of(SQUARES, TRIANGLES, CIRCLES),
                        List.of(TRIANGLES_RL), List.of(TRIANGLES_RL, SQUARES), List.of(CIRCLES, TRIANGLES_RL)));
        List<List<String>> families = List.of(List.of("circle", "square"), List.of("circle", "square", "triangle"));
        for (int i = 0; i < sameClosure.size(); i++) {
            List<String> family = families.get(i);
            List<Object> expected = null;
            for (List<String> imports : sameClosure.get(i)) {
                // In a registry of its own too, so no order is served another's memo.
                for (Modes each : List.of(modes, Modes.over(DIAMOND))) {
                    TsonCompiledSchema compiled = each.compiled(imports);
                    assertEquals(Set.copyOf(family), Set.copyOf(family(compiled)), imports::toString);
                    assertEquals(family, family(compiled), () -> imports + ": the family as stored");
                    List<Object> reads = each.reads(imports);
                    if (expected == null) {
                        expected = reads;
                    }
                    assertEquals(expected, reads, imports::toString);
                }
            }
        }

        for (String each : List.of(SHAPES, CIRCLES, SQUARES)) {
            assertSame(held.get(each), modes.compiled(List.of(each)).schema().entries().get("shape"), each);
            assertSame(held.get(each), modes.tree.core().schemaRegistry().get(each).orElseThrow().entries()
                    .get("shape"), each);
        }
        alone.forEach((imports, reads) -> assertEquals(reads, modes.reads(imports), imports::toString));
        assertEquals(List.of(), family(modes.compiled(List.of(SHAPES))));
        assertEquals(List.of("circle"), family(modes.compiled(List.of(CIRCLES))));
        assertEquals(List.of(false, false), admits(modes, SHAPES, CIRCLE, SQUARE));
        assertEquals(List.of(true, false), admits(modes, CIRCLES, CIRCLE, SQUARE));
    }

    /** Whether a drawing of each shape reads clean under {@code schema} alone. */
    private static List<Boolean> admits(Modes modes, String schema, String... shapes) {
        List<Boolean> admitted = new ArrayList<>();
        for (String shape : shapes) {
            List<Diagnostic> problems = new ArrayList<>();
            new TsonTreeReader(modes.tree).withDiagnostics(problems::add)
                    .read(document(List.of(schema), "!drawing { shapes: [" + shape + "] }"));
            admitted.add(problems.isEmpty());
        }
        return admitted;
    }

    /** Two distinct pins for one identity are refused whichever comes first (§2.2.3), one import or several. */
    @Test
    void twoPinsForOneIdentityAreRefusedInEitherOrder() {
        TsonCompiledSchemaRegistry registry = tree(SERVED);
        String right = CATS + "?sha256=" + registry.core().resolveLinked(CATS).contentHash().orElseThrow();
        String wrong = CATS + "?sha256=" + "0".repeat(64);

        for (List<String> pins : permutations(List.of(right, wrong))) {
            for (List<String> imports : List.of(pins, List.of(pins.get(0), DOGS, pins.get(1)))) {
                List<Object> read = read(registry, imports, "!cat { name: n  meows: y }");
                List<?> problems = (List<?>) read.get(1);
                assertEquals(1, problems.size(), () -> imports + " " + read);
                assertTrue(((Diagnostic) problems.getFirst()).message().contains(wrong), () -> imports + " " + read);
            }
        }
    }

    private static final String STREETS ="https://example.test/streets.tn";
    private static final String POINTS = "https://example.test/points.tn";

    /**
     * A schema map two members declare, each annotating its own entry (§2.2.3: one open map, "the annotations written
     * on a map's entry are its declaring document's"): each order reads one map of both members' entries, and the
     * map's entry carries neither document's annotations.
     */
    @Test
    void aSchemaMapTwoMembersDeclareIsOneMapWhateverTheOrder() {
        Map<String, String> served = Map.of(
                STREETS, text(STREETS, "@doc:\"streets\" geo => !schema { address => { street: text } }\n"),
                POINTS, text(POINTS, "@doc:\"points\" geo => !schema { point => { x: int32 } }\n"));
        List<Object> expected = null;
        for (List<String> order : permutations(List.of(STREETS, POINTS))) {
            TsonCompiledSchemaRegistry registry = tree(served);
            TsonSchema linked = combination(registry, order).schema();
            assertFalse(registry.get(STREETS).schema().entries().getAnnotations("geo").isEmpty());
            assertTrue(linked.entries().getAnnotations("geo").isEmpty(), order::toString);
            List<Object> observed = new ArrayList<>(List.of(linked.entries().get("geo"),
                    linked.entries().keySet()));
            for (String body : List.of("!geo.address { street: s }", "!geo.point { x: 1 }", "!geo.adress { x: 1 }")) {
                observed.add(read(registry, order, body));
            }
            if (expected == null) {
                expected = observed;
            }
            assertEquals(expected, observed, order::toString);
        }
    }

    private static Map<String, String> many(int count) {
        Map<String, String> served = new LinkedHashMap<>(SERVED);
        for (int i = 0; i < count; i++) {
            String id = "https://example.test/s" + i + ".tn";
            served.put(id, text(id, "t" + i + " => { v: text }"));
        }
        return served;
    }

    /** Every pair of the {@code count} extra schemas, in an order unlike their sorted one. */
    private static List<List<String>> pairs(int count) {
        List<List<String>> pairs = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            for (int j = 0; j < i; j++) {
                pairs.add(List.of("https://example.test/s" + i + ".tn", "https://example.test/s" + j + ".tn"));
            }
        }
        return pairs;
    }

    @Test
    void theRegistryNeverHoldsMoreCombinationsThanItsBound() {
        TsonCompiledSchemaRegistry registry = tree(many(14));
        List<List<String>> pairs = pairs(14);
        assertTrue(pairs.size() > TsonCompiledSchemaRegistry.COMBINATIONS);

        for (List<String> pair : pairs) {
            combination(registry, pair);
            assertTrue(registry.combinationsHeld() <= TsonCompiledSchemaRegistry.COMBINATIONS,
                    () -> registry.combinationsHeld() + " held");
        }
        assertEquals(TsonCompiledSchemaRegistry.COMBINATIONS, registry.combinationsHeld());
    }

    @Test
    void aCombinationEvictedReadsAsItDidBefore() {
        TsonCompiledSchemaRegistry registry = tree(many(14));
        List<String> imports = List.of(DOGS, CATS, BIRDS);
        TsonCompiledSchema before = combination(registry, imports);
        List<List<Object>> readBefore = BODIES.stream().map(body -> read(registry, imports, body)).toList();

        pairs(14).forEach(pair -> combination(registry, pair));

        TsonCompiledSchema after = combination(registry, imports);
        assertNotSame(before, after, "evicted, so linked and compiled again");
        assertEquals(before.declaredTypeNames(), after.declaredTypeNames());
        assertEquals(readBefore, BODIES.stream().map(body -> read(registry, imports, body)).toList());
    }

    @Test
    void aCombinationRegistersNothing() {
        TsonCompiledSchemaRegistry registry = tree(many(14));
        for (String each : List.of(ANIMALS, CATS, DOGS, BIRDS)) {
            registry.get(each);
        }
        pairs(14).stream().flatMap(List::stream).distinct().forEach(registry::get);
        List<TsonSchema> held = registry.core().schemaRegistry().schemas();

        combination(registry, List.of(CATS, DOGS));
        pairs(14).forEach(pair -> combination(registry, pair));

        assertEquals(held, registry.core().schemaRegistry().schemas());
    }

    private static final int THREADS = 8;

    /**
     * Many threads reading distinct combinations in shuffled orders, over and over through evictions: every read
     * correct, and once they finish the registry holds no more than its bound.
     */
    @Test
    void concurrentReadsOfManyCombinationsStayCorrectAndBounded() throws Exception {
        TsonCompiledSchemaRegistry registry = tree(many(14));
        List<List<String>> pairs = pairs(14);
        CyclicBarrier gate = new CyclicBarrier(THREADS);
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            List<Callable<Integer>> tasks = new ArrayList<>();
            for (int t = 0; t < THREADS; t++) {
                Random random = new Random(t);
                tasks.add(() -> {
                    gate.await();
                    List<List<String>> mine = new ArrayList<>(pairs);
                    Collections.shuffle(mine, random);
                    for (List<String> pair : mine) {
                        List<String> order = new ArrayList<>(pair);
                        Collections.shuffle(order, random);
                        String name = "t" + order.getFirst().replaceAll("\\D", "");
                        List<Object> read = read(registry, order, "!" + name + " { v: x }");
                        assertEquals(List.of(), read.get(1), order::toString);
                        assertTrue(read.getFirst().toString().contains("typeRef=Optional[" + name + "]"),
                                () -> order + " " + read);
                    }
                    return mine.size();
                });
            }
            for (Future<Integer> each : pool.invokeAll(tasks)) {
                assertEquals(pairs.size(), each.get());
            }
        } finally {
            pool.shutdown();
        }
        assertTrue(registry.combinationsHeld() <= TsonCompiledSchemaRegistry.COMBINATIONS,
                () -> registry.combinationsHeld() + " held");
    }
}
