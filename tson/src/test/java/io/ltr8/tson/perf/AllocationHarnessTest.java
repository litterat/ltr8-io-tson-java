package io.ltr8.tson.perf;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.policy.IdentifierPolicy;
import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.tson.base.io.ByteSource;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.base.policy.TokenPolicy;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.Tson;
import io.ltr8.tson.compiler.TsonDataEmitter;
import io.ltr8.tson.compiler.TsonDataStream;
import io.ltr8.tson.compiler.TsonObjectReader;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.compiler.TsonTreeReader;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.lang.ref.WeakReference;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * What the <b>bind</b> read path allocates, and what of it survives -- the harness this repo had no answer
 * from, and the reason a per-character {@code Matcher} sat in the write path unnoticed.
 *
 * <p>The shape under test is a server's: one {@link Tson}, one schema resolved and compiled at startup, then
 * the same document read thousands of times. Two questions, deliberately separate:
 *
 * <ul>
 *   <li><b>Does anything survive?</b> A read is transient by design -- the compiled schema, the reader graph
 *       and the bind descriptors are built once and meant to live for the process, and nothing a read
 *       <em>produces</em> should join them. {@link #manyReadsOfOneSchemaRetainNothing} measures settled heap
 *       across thousands of reads, and {@link #everyReadResultBecomesCollectable} asks the same question
 *       with weak references, where no measurement noise can soften the answer. A cache keyed per document
 *       -- the classic accidental leak -- fails both.
 *   <li><b>How much garbage?</b> {@link #transientAllocationPerReadIsBounded} reports bytes per read and
 *       fails only on a gross regression. It is a ratchet against a 50x mistake, not a budget: a tight
 *       number here would break on a JDK upgrade and teach everyone to raise it.
 * </ul>
 *
 * <p>Thresholds are loose on purpose in both directions -- see {@link AllocationProbe} for what each number
 * can and cannot tell you, and for the Flight Recorder flags when a number here says "something changed" and
 * the next question is "where".
 *
 * <p>Run it alone, with the report on stdout:
 * <pre>{@code ./gradlew :tson:allocationReport}</pre>
 */
class AllocationHarnessTest {

    private static final String ID = "https://example.test/orders-1.tn";

    private static final String SCHEMA = """
            !!id:"https://example.test/orders-1.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !!import:"https://tson.io/2027/41/m/temporal.tn"
            !schema {
              order => { id: uuid  customer: text  placed: datetime  lines: [line]  note: text }
              line => { sku: text  quantity: int32  price: float64 }
              slug => !unicode.identifier_type { continue_add: "-" }
              named => { names: { slug => text } }
              labelled => { names: { text => text } }
            }
            """;

    /** The same entries keyed by name and by text, so the difference is the two hygiene rules and nothing else. */
    private static final String ENTRIES = "{ create => a  read => b  update-all => c  delete => d  list => e }";
    private static final String NAMED = "!!import:\"" + ID + "\"\n!named { names: " + ENTRIES + " }";
    private static final String LABELLED = "!!import:\"" + ID + "\"\n!labelled { names: " + ENTRIES + " }";

    /** The root value on its own, which is what a schemaless read is given -- it names no schema. */
    private static final String ROOT = """
            !order {
              id: "9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09"
              customer: "Ada Lovelace"
              placed: "2026-08-24T10:00:00Z"
              lines: [
                { sku: "A-1"  quantity: 2  price: 9.99 }
                { sku: "B-7"  quantity: 1  price: 129.5 }
                { sku: "C-3"  quantity: 12  price: 0.75 }
              ]
              note: "leave with the neighbour"
            }""";

    private static final String DOCUMENT = "!!import:\"" + ID + "\"\n" + ROOT;

    public record Line(String sku, int quantity, double price) {
    }

    public record Order(UUID id, String customer, OffsetDateTime placed, List<Line> lines, String note) {
    }

    public record Names(Map<String, String> names) {
    }

    private static Tson tson;
    private static TsonObjectReader reader;
    private static TsonObjectReader schemalessReader;

    /** A reader over the same schema and classes, through a {@code Tson} whose token policy is raised. */
    private static TsonObjectReader restrictedReader;

    private static ProcessorConfig config() {
        SchemaSource source = uri -> SCHEMA;
        return ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(source))
                .withDataBindContext(DataBindContext.builder()
                        .nameBinder(DataNameBinder.ofMap(Map.of("order", Order.class, "line", Line.class,
                                        "named", Names.class, "labelled", Names.class))
                                .orElse(BundledLibraries.MODEL_BINDER)).build());
    }

    @BeforeAll
    static void startUp() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");

        tson = BundledTson.of(config());
        reader = tson.objectReader();
        restrictedReader = BundledTson.of(config().withTokenPolicy(TokenPolicy.highlyRestrictive())).objectReader();
        // The same processor, so what separates this from `reader` is the schema and nothing else -- the
        // classes stand in for it, which is what lets the root's `!order` link to Order. The root names no schema,
        // so the read is schemaless, in the atoms of the libraries the processor is composed with.
        schemalessReader = tson.objectReader().withHostTypes();

        // Everything a first read builds -- the compiled schema, the reader graph, the bind descriptors --
        // is startup state under this design, so it is built here rather than measured as a read's cost.
        for (int i = 0; i < 2_000; i++) {
            AllocationProbe.sink = reader.read(DOCUMENT, Order.class);
            AllocationProbe.sink = restrictedReader.read(DOCUMENT, Order.class);
            AllocationProbe.sink = schemalessReader.read(ROOT, Order.class);
            AllocationProbe.sink = reader.read(NAMED, Names.class);
            AllocationProbe.sink = reader.read(LABELLED, Names.class);
        }
        AllocationProbe.sink = null;
    }

    @Test
    void theDocumentBindsAsExpected() {
        Order order = reader.read(DOCUMENT, Order.class);

        assertEquals("Ada Lovelace", order.customer());
        assertEquals(3, order.lines().size());
        assertEquals(12, order.lines().get(2).quantity());
    }

    /**
     * The retention question, measured: thousands of reads of one schema through one long-lived reader must
     * leave the heap where they found it. A per-read leak of even 100 bytes is 2 MB across this loop and
     * fails; the collector's own noise is well inside the allowance.
     */
    @Test
    void manyReadsOfOneSchemaRetainNothing() {
        int reads = 20_000;

        double retained = AllocationProbe.retainedPerOperation(reads, () ->
                AllocationProbe.sink = reader.read(DOCUMENT, Order.class));

        report("retained per read (one long-lived reader)", retained, "bytes");
        assertTrue(retained < 64, "each read left " + retained + " bytes of live heap behind -- a cache "
                + "keyed per document or per read would look exactly like this");
    }

    /**
     * The same question in the shape a server actually writes: a reader derived per request. Derivation is
     * cheap and the derived reader shares the compiled-schema registry -- what it must not do is register
     * something per request.
     */
    @Test
    void aReaderDerivedPerReadRetainsNothing() {
        int reads = 10_000;

        double retained = AllocationProbe.retainedPerOperation(reads, () ->
                AllocationProbe.sink = tson.objectReader().withSchema(ID).readAs(DOCUMENT, "order", Order.class));

        report("retained per read (reader derived per read)", retained, "bytes");
        assertTrue(retained < 64, "deriving a reader per read left " + retained + " bytes behind per read");
    }

    /**
     * Weak references make the same point without a measurement: hold one to every object a batch of reads
     * produced, drop the strong references, settle the collector. Anything still reachable is held by the
     * library, and for a read's own output there is no legitimate holder.
     */
    @Test
    void everyReadResultBecomesCollectable() {
        List<WeakReference<Order>> results = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            results.add(new WeakReference<>(reader.read(DOCUMENT, Order.class)));
        }

        assertTrue(AllocationProbe.allCollected(results),
                "a read result was still reachable after the collector ran -- something retains it");
    }

    /**
     * Transient garbage per read, reported and loosely bounded. The ceiling is a ratchet against a gross
     * regression (a per-character {@code Matcher}, a document buffered twice), not a budget to tune against
     * -- it sits at about twice what this measures, which is far inside a real regression and far
     * outside the measurement's own variance. Most of what it allows is fixed cost rather than the
     * document's: see {@link #whereAReadsBytesGo}.
     */
    @Test
    void transientAllocationPerReadIsBounded() {
        double perRead = AllocationProbe.allocatedPerOperation(20_000, () ->
                AllocationProbe.sink = reader.read(DOCUMENT, Order.class));

        report("allocated per read (" + DOCUMENT.length() + "-char document)", perRead, "bytes");
        assertTrue(perRead < 125_000, "a read of a " + DOCUMENT.length() + "-char document allocated "
                + perRead + " bytes");
    }

    /**
     * What a per-request fork costs: the copy of the registry, then a first read that compiles its schema again,
     * since a fork's compiled registries start empty. Reported, not bounded.
     */
    @Test
    void aForkCostsItsCopyAndItsFirstReadACompile() {
        double fork = AllocationProbe.allocatedPerOperation(1_000, () -> AllocationProbe.sink = tson.fork());
        double firstRead = AllocationProbe.allocatedPerOperation(200, () ->
                AllocationProbe.sink = tson.fork().objectReader().read(DOCUMENT, Order.class));

        report("allocated per fork", fork, "bytes");
        report("  fork, then its first read", firstRead, "bytes");
    }

    /**
     * <b>A raised {@code tokenPolicy} is not a per-token allocation.</b> UTS #39 §5.2 runs on every token a
     * read pulls, so a policy that materialised anything per token would put the cost of the whole document
     * on the one feature a deployment turns on for safety -- and would make the honest advice "leave it off".
     *
     * <p>The conforming path therefore scans and returns {@code Optional.empty()}: no split array, no script
     * set, no stream, and no capturing lambda at the call. Only a genuinely mixed-script token builds
     * anything, and that one is a diagnostic.
     *
     * <p>The ceiling is loose enough to survive a JDK upgrade and tight enough to catch the shape this
     * guards: materialising per token costs ~2.3 KB per read of this document at {@code asciiOnly}, two
     * orders of magnitude over the conforming path.
     *
     * <p><b>The call site counts as much as the scan.</b> {@code ifPresent} with a lambda capturing the
     * token and the receiver allocates whether or not the {@code Optional} holds anything -- ~670 bytes per
     * read of this document. A ceiling of 1,000 cannot see that, so it is 300: the figure is under 100, and
     * a return to per-token allocation fails here rather than passing quietly.
     */
    @Test
    void aRaisedTokenPolicyCostsAlmostNothingPerRead() {
        double unrestricted = AllocationProbe.allocatedPerOperation(20_000, () ->
                AllocationProbe.sink = reader.read(DOCUMENT, Order.class));
        double restricted = AllocationProbe.allocatedPerOperation(20_000, () -> AllocationProbe.sink =
                restrictedReader.read(DOCUMENT, Order.class));
        double overhead = restricted - unrestricted;

        report("allocated per read, tokenPolicy raised to highlyRestrictive", restricted, "bytes");
        report("  overhead over the unrestricted default", overhead, "bytes");
        assertTrue(overhead < 300, "a raised token policy added " + overhead + " bytes per read, which is "
                + "per-token allocation rather than the one decorator a read should cost");
    }

    /**
     * <b>Keys that are names cost their scope and nothing per name.</b> An identifier-typed key meets §8.2's two
     * per-name rules, which scan and return {@code Optional.empty()} for a name that passes, so they allocate
     * nothing; the keys of an identifier-keyed map are one look-alike scope, a {@code HashMap} of skeletons for
     * the map being read. The same five entries keyed by {@code text} are the baseline, so the difference is the
     * identifier grammar's own cost over text's (~550 bytes here) and the scope (~270) -- the per-name rules
     * measure at nothing. A capturing lambda or a materialised script set per name would add over 100 bytes a
     * key, which the ceiling catches.
     */
    @Test
    void keysThatAreNamesCostTheirScopeAndNothingPerName() {
        double named = AllocationProbe.allocatedPerOperation(20_000, () ->
                AllocationProbe.sink = reader.read(NAMED, Names.class));
        double labelled = AllocationProbe.allocatedPerOperation(20_000, () ->
                AllocationProbe.sink = reader.read(LABELLED, Names.class));
        double overhead = named - labelled;

        report("allocated per read, five identifier keys", named, "bytes");
        report("  overhead over five text keys", overhead, "bytes");
        assertTrue(overhead < 1_200, "five identifier keys cost " + overhead + " bytes more than five text keys");
    }

    /**
     * <b>The look-alike check over a schemaless read's records costs its scopes, not a skeleton per name per
     * record.</b> A schemaless record is a look-alike scope of its own field names ([TSON-DATA] §8.2), and the
     * harness document's three {@code line} records repeat one set of names. The same read with skeleton
     * distinctness switched off is the baseline, so the difference is the whole check: ~420 bytes over four
     * records, an array of names and skeletons and a key-set iterator per record, and one skeleton for the one
     * name that maps ({@code customer}, whose {@code m} reads as {@code rn}). A map built per record cost ~1,140,
     * which the ceiling catches.
     */
    @Test
    void theLookAlikeCheckOverASchemalessReadCostsItsScopes() {
        TsonTreeReader checked = BundledLibraries.treeReader().preservingUnknownTypeRefs();
        TsonTreeReader unchecked = BundledLibraries.treeReader(ProcessorPolicy.defaults().withIdentifierPolicy(
                IdentifierPolicy.defaults().withSkeletonDistinctness(false))).preservingUnknownTypeRefs();
        for (int i = 0; i < 2_000; i++) {
            AllocationProbe.sink = checked.read(ROOT);
            AllocationProbe.sink = unchecked.read(ROOT);
        }
        double with = AllocationProbe.allocatedPerOperation(20_000, () -> AllocationProbe.sink = checked.read(ROOT));
        double without = AllocationProbe.allocatedPerOperation(20_000, () ->
                AllocationProbe.sink = unchecked.read(ROOT));
        double overhead = with - without;

        report("schemaless tree read, look-alike check over 4 records", overhead, "bytes");
        assertTrue(overhead < 800, "the look-alike check cost " + overhead + " bytes per read");
    }

    /**
     * Where a read's bytes go, reported and asserted on only as a shape: each stage of the stack over the
     * same document, so a number that moves says <em>which</em> stage moved it. Lexing and parsing dominate
     * -- a read of a {@code String} encodes it to UTF-8 once and builds a fresh {@code Lexer} and
     * {@code TsonDataStream} over the resulting resident {@code ByteSource}, which the lexer indexes in
     * place with no block of its own, so what is left is per token and per event -- and the schema-driven
     * stages add their validation on top of that floor.
     */
    @Test
    void whereAReadsBytesGo() {
        double events = AllocationProbe.allocatedPerOperation(20_000, () -> {
            TsonDataStream stream = new TsonDataStream(ByteSource.of(DOCUMENT));
            while (stream.hasNext()) {
                AllocationProbe.sink = stream.next();
            }
        });
        TsonTreeReader schemaless = tson.treeReader().preservingUnknownTypeRefs();
        double schemalessTree = AllocationProbe.allocatedPerOperation(20_000, () ->
                AllocationProbe.sink = schemaless.readWithoutSchema(DOCUMENT));
        double schemaTree = AllocationProbe.allocatedPerOperation(20_000, () ->
                AllocationProbe.sink = tson.treeReader().read(DOCUMENT));
        double schemalessBind = AllocationProbe.allocatedPerOperation(20_000, () ->
                AllocationProbe.sink = schemalessReader.read(ROOT, Order.class));
        double bind = AllocationProbe.allocatedPerOperation(20_000, () ->
                AllocationProbe.sink = reader.read(DOCUMENT, Order.class));

        report("  event stream only (lex + parse)", events, "bytes");
        report("  schemaless tree read", schemalessTree, "bytes");
        report("  schema-driven tree read", schemaTree, "bytes");
        report("  schemaless bind read", schemalessBind, "bytes");
        report("  schema-driven bind read", bind, "bytes");

        assertTrue(events > 0 && bind >= events * 0.5,
                "the stack's own stages should not undercut the token stream they all run on");
    }

    /**
     * What one bound record costs on each of the two bind paths, reported per record so that per-record work
     * shows up as itself. A whole-read figure cannot: the two land within a fraction of a percent of each
     * other, and which one comes out ahead flips between runs.
     *
     * <p>The schemaless path has no compile in which to settle a written name against a constructor slot, so
     * it looks the name up as it reads -- but the <em>map</em> it looks it up in is a function of the
     * {@code DataClassRecord} alone and lives there ({@code DataClassRecord.fieldIndex}), and §2.5's repeat
     * is answered for every declared field by the slot it already filled. With both off the read, a
     * schemaless record costs what a schema-driven one does, though it reaches its slots by name where the
     * other was told them.
     *
     * <p>{@code DataClassRecordFieldIndexTest} in {@code ltr8-bind} pins that the index is built once, and
     * {@code TsonObjectReaderTest} the repeat that still needs remembering; this reports what a record costs
     * and catches a regression by a multiple rather than by a fraction.
     */
    @Test
    void bindingARecordCostsItsOwnValuesAndLittleElse() {
        double compiled = perLine(order(4, true), order(64, true), d -> reader.read(d, Order.class));
        double schemaless = perLine(order(4, false), order(64, false), d -> schemalessReader.read(d, Order.class));

        report("allocated per record bound, schema-driven", compiled, "bytes");
        report("  schemaless", schemaless, "bytes");
        assertTrue(schemaless < compiled * 1.5, "a schemaless bind cost " + schemaless + " bytes per record "
                + "against the compiled read's " + compiled + ", which validates every value this one does "
                + "not -- half again is the ratchet on what it does per record instead");
    }

    /** Bytes per line of the order, the flat per-read cost cancelling out. */
    private static double perLine(String few, String many, Function<String, Object> read) {
        double atMany = AllocationProbe.allocatedPerOperation(2_000, () ->
                AllocationProbe.sink = read.apply(many));
        double atFew = AllocationProbe.allocatedPerOperation(2_000, () ->
                AllocationProbe.sink = read.apply(few));
        return (atMany - atFew) / 60;
    }

    /** The order carrying {@code lines} lines -- each one a record for a reader to bind. */
    private static String order(int lines, boolean describing) {
        StringBuilder document = new StringBuilder();
        if (describing) {
            document.append("!!import:\"").append(ID).append("\"\n");
        }
        document.append("!order { id: \"9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09\"  customer: \"Ada Lovelace\"")
                .append("  placed: \"2026-08-24T10:00:00Z\"  lines: [");
        for (int i = 0; i < lines; i++) {
            document.append(" { sku: \"A-1\"  quantity: 2  price: 9.99 }");
        }
        return document.append(" ]  note: \"leave with the neighbour\" }").toString();
    }

    /**
     * The read path's per-character question, and the guard for the fix that came out of profiling this
     * harness: {@code Lexer} pulled its input one character at a time, and {@code Reader.read()} allocates a
     * {@code char[]} and wraps it in a {@code CharBuffer} on every call -- about 40 bytes of garbage per
     * character of input, 47% of everything a read allocated, and proportional to the document rather than
     * fixed. Reading in blocks leaves the per-character cost as the token text itself.
     */
    @Test
    void lexingDoesNotAllocatePerCharacterOfInput() {
        String document = "{ note: \"" + "x".repeat(20_000) + "\" }";

        double perLex = AllocationProbe.allocatedPerOperation(2_000, () -> {
            TsonDataStream stream = new TsonDataStream(ByteSource.of(document));
            while (stream.hasNext()) {
                AllocationProbe.sink = stream.next();
            }
        });
        double perChar = perLex / document.length();

        report("allocated per character of input (lexed)", perChar, "bytes/char");
        assertTrue(perChar < 8, "lexing cost " + perChar + " bytes per character of input -- the token's own "
                + "text is 2 of that and the builder it accumulates in most of the rest. This ceiling is "
                + "tighter than the others here (about 40% over what it measures) because the regression it "
                + "guards is only 1.8x: decoding a token that holds no escape copies its text a second time. "
                + "Reading the input a character at a time, the other regression, is far above it");
    }

    /**
     * A diagnostic's RFC 6901 pointer is built when a diagnostic is built, not while descending -- so the
     * cost of nesting is flat per level rather than growing with depth.
     *
     * <p>Concatenating each step onto the last is <b>quadratic in depth</b>: every level copies the whole
     * prefix again. A level's own structural cost (events, tokens, a node, a context) is flat and large
     * enough to hide that, so this measures the cost of a level in a shallow part of the document and in a
     * deep one and compares the two. Flat is the answer laziness gives; eager building makes the deeper
     * level cost hundreds of bytes more, and more still at greater depth. Every read of a valid document
     * throws the pointer away unbuilt, which is nearly all of them, and a port descends the same way.
     */
    @Test
    void nestingCostsTheSameAtEveryDepth() {
        double shallowLevel = perLevelBetween(4, 32);
        double deepLevel = perLevelBetween(32, 60);

        report("allocated per level of nesting (shallow)", shallowLevel, "bytes");
        report("allocated per level of nesting (deep)", deepLevel, "bytes");
        assertTrue(deepLevel - shallowLevel < 150, "a level 32 deep cost " + (deepLevel - shallowLevel)
                + " bytes more than a level 4 deep -- a pointer built while descending copies the whole "
                + "prefix at every level, so the cost of a level grows with how deep it is");
    }

    /** Bytes per level of nesting between two depths, the flat per-read cost cancelling out. */
    private static double perLevelBetween(int shallow, int deep) {
        double atDeep = AllocationProbe.allocatedPerOperation(2_000, () ->
                AllocationProbe.sink = BundledLibraries.treeReader().read(nested(deep)));
        double atShallow = AllocationProbe.allocatedPerOperation(2_000, () ->
                AllocationProbe.sink = BundledLibraries.treeReader().read(nested(shallow)));
        return (atDeep - atShallow) / (deep - shallow);
    }

    /** {@code { deeply: { deeply: ... { leaf: 1 } } }} at the given depth. */
    private static String nested(int depth) {
        StringBuilder document = new StringBuilder();
        for (int i = 0; i < depth; i++) {
            document.append("{ deeply: ");
        }
        document.append("{ leaf: 1 }");
        for (int i = 0; i < depth; i++) {
            document.append(" }");
        }
        return document.toString();
    }

    /**
     * The write path's own per-character question: asking "is this a control character?" with a
     * {@code Pattern} costs a {@code String}, a {@code Matcher} and the matcher's internals for every
     * character of every string written -- 56 bytes per character against 0 for a comparison. A quoted string must
     * cost the characters it writes and nothing per character beyond them.
     */
    @Test
    void writingAQuotedStringDoesNotAllocatePerCharacter() {
        String text = "the quick brown fox jumps over the lazy dog, ".repeat(80);   // 3600 chars, nothing to escape

        double perWrite = AllocationProbe.allocatedPerOperation(2_000, () ->
                AllocationProbe.sink = new TsonDataEmitter().quotedString(text).toString());
        double perChar = perWrite / text.length();

        report("allocated per character written (quoted string)", perChar, "bytes/char");
        assertTrue(perChar < 8, "writing a quoted string cost " + perChar + " bytes per character -- the "
                + "characters themselves are 2, so anything approaching the regex's 56 is per-character work "
                + "that should not be there");
    }

    private static void report(String what, double value, String unit) {
        System.out.printf("  %-46s %10.2f %s%n", what, value, unit);
    }
}
