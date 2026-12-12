package io.ltr8.tson.json;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.bind.annotation.Tuple;
import io.ltr8.tson.Tson;
import io.ltr8.tson.base.BindMismatchException;
import io.ltr8.tson.base.ContentHashMismatchException;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.MissingBindingException;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.bind.AtomContext;
import io.ltr8.tson.base.io.ByteSource;
import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.tson.base.policy.TokenPolicy;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.compiler.TsonCompiledSchema;
import io.ltr8.tson.compiler.TsonContentHash;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.json.stream.JsonStream;
import io.ltr8.tson.json.tree.JsonNull;
import io.ltr8.tson.json.tree.JsonObject;
import io.ltr8.tson.json.tree.JsonValue;
import io.ltr8.tson.tree.TsonVoid;
import io.ltr8.tson.tree.TsonRecord;
import io.ltr8.bind.annotation.AnnotatedMap;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.Normalization;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * One schema, one document in two encodings, one verdict.
 *
 * <p><b>This is a drift guard, and it exists because the schema-directed readers are two implementations.</b>
 * {@code tson-json} has its own compiled reader stack rather than sharing {@code tson-compiler}'s -- see
 * {@code design/json-encoding.md} for why that is the right trade -- and the cost of the trade is that the
 * field rules ([TSON-SCHEMA] §5.2's marks read through a field's facts, injection, the FIXED check, closure,
 * duplicate members) are written twice and can drift apart silently.
 *
 * <p>[TSON-JSON] §9.4 makes that a <b>specification obligation</b> rather than a tidiness: this encoding
 * reports in [TSON-DATA] §8.1's four categories and adds none of its own, so one document that is wrong in
 * one encoding is wrong in the other, for the same stated reason, at the same place. What is compared is
 * therefore the {@link Diagnostic.Code} and the RFC 6901 pointer into the data -- the two components a
 * consumer routes on -- and never the message, which is each reader's own prose.
 *
 * <p>What is deliberately <em>not</em> asserted is the schema pointer. Both ends name the path the read took,
 * but the two front doors enter through different roots (a TSON document names its own root type; a JSON one
 * is bound out of band), so the pointers legitimately differ in their first step.
 */
class CrossEncodingParityTest {

    private static final String ID = "https://example.test/parity-1.tn";

    private static final String SCHEMA = """
            !!id:"https://example.test/parity-1.tn"
            !!import:"https://tson.io/2026/40/m/meta.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema {
              person => {
                name:   text
                tries?: int32 ~ 0
                kind?:  text = "person"
                labels: [text]
              }
              sized  => [text; 2..3]
              unique => set<text>
              label  => text
              stamps => set<datetime>
              after_y2k   => !date ^ { exclusive_min: 2000-01-01 }
              before_noon => !time ^ { exclusive_max: "12:00:00Z" }
              before_2026 => !datetime ^ { exclusive_max: "2026-01-01T00:00:00Z" }
              window      => { d?: after_y2k  t?: before_noon  dt?: before_2026 }
              span        => { p: period }
              exact       => { n: number }
              pair   => [text, int32]
              capped => {
                value: int32
                ( min: int32 | max: int32 )
              }
              counts    => { text => int32 }
              by_number => { number => text }
              by_date   => { date => number }
              point     => { x: int32  y: int32 }
              by_point  => { point => text }
              employee  => person & { department: text }
              robot     => { serial: text }
              holder    => { who: person  labels: [text] }
              in_place  => { grid: [[text]]  prices: {text => [int32]}  pair: [text, int32]  id: ( int32 | text ) }
              ip_page   => <T> { items: [T]  size?: int32 ~ 10 }
              ip_holder => { p: ip_page<text>  ps?: [ip_page<int32>] }
              pair_of   => !meta.array ^ { min_items: 1  max_items: 2 }
              refined   => { few: pair_of<int32>  many: [int32; 1..2] }
              setting   => { kind: meta.type_expr  v?: kind! }
              scalars   => ( text | int32 | boolean )
              circle    => { radius: float64 }
              square    => { side: float64 }
              shape     => ( circle | square )
              picked    => { pick: scalars }
              shaped    => { outline: shape }
              port_label  => !unicode.text_type { members: ["80" "443"] }
              port_slot   => ( port_label | int32 )
              ported      => { p: port_slot }
              answer      => !unicode.text_type { members: ["true" "false"] }
              answer_slot => ( answer | boolean )
              answered    => { a: answer_slot }
              port_text   => ( port_label | text )
              labelled    => { l: port_text }
              loose_slot  => ( float64 | text )
              loosened    => { f: loose_slot }
              pet       => abstract { pet_type: text =?  name: text }
              dog       => pet & { pet_type?: = "dog"  breed: text }
              cat       => pet & { pet_type?: = "cat"  indoor: boolean }
              figure    => abstract { area: int32 }
              disc      => figure & { side: int32 }
              kennel    => { p: pet }
              verdict   => abstract { v_kind: text =? }
              passed    => verdict & { v_kind?: = "pass" }
              pending   => <T> verdict & { v_kind?: = "wait"  detail: T }
              ruling    => { v: verdict }
              dog_of    => dog
              pet_of    => pet
              gallery   => { f: figure }
              drawn     => { o: ( text | figure ) }
              garage    => { r: robot }
              outcome    => abstract <T> { code: T }
              won        => <T> outcome<T> & { prize: text }
              outcome_of => outcome<text>
              won_of     => won<text>
              ledger     => { o: outcome_of }
              boxed      => abstract { }
              box        => <T> boxed & { v: T }
              int_box    => box<int32>
              text_box   => box<text>
              crate      => { b: boxed }
              pbase      => abstract { pk: text =?  name: text }
              pbase_of   => <T> pbase & { pet: T }
              pdog       => pbase_of<text> & { pk?: = "dog" }
              pcat       => pbase_of<int32> & { pk?: = "cat" }
              pen        => { p: pbase }
              tpet       => abstract <B> { tk: text =?  extra?: B }
              tdog       => tpet<text> & { tk?: = "dog"  breed: text }
              tcat       => tpet<text> & { tk?: = "cat"  indoor: boolean }
              tpet_of    => tpet<text>
              tpen       => { t: tpet_of }
              local_box  => { v: meta.declared }
              fragment   => { ( include: text | name?: text  type?: text ) }
              endpoint   => { ( host: text  port: int32 | socket: text )? }
              contact    => { ( email: text | phone: text )+ }
              header_name => !unicode.identifier_type { start: NONE  continue: NONE
                start_add: "abcdefghijklmnopqrstuvwxyz"  continue_add: "abcdefghijklmnopqrstuvwxyz0123456789-"
                normalization: NFKC_CASEFOLD }
              headers     => { header_name => text }
              folded_name  => !unicode.identifier_type { start: NONE  continue: NONE
                start_add: "abcdefghijklmnopqrstuvwxyz"  continue_add: "abcdefghijklmnopqrstuvwxyz0123456789-"
                normalization: ASCII_CASEFOLD }
              fields      => { folded_name => text }
              pinned      => { h: header_name = Idempotency-Key }
              charset     => !unicode.text_type { members: [UTF-8 us-ascii]  normalization: NFKC_CASEFOLD }
              encoded     => { c: charset }
              safe_header => !meta.enum_type { name_type: header_name  members: [Accept content-type] }
              screened    => { h: safe_header }
              stock_id    => !net.uuid_type {}
              customer_id => !net.uuid_type {}
              ided        => { id: meta.ref<net.uuid_type> }
              typed       => { t: meta.type_ref }
              cell        => { kind: meta.type_ref  v?: kind! }
              int_cell    => cell & { kind?: = int32 }
              defaulted   => { kind?: meta.type_ref ~ int32  v?: kind! }
              grouped     => { ( kind: meta.type_ref | name: text )  v?: kind! }
              tmpl        => <T> { item: T }
              order       => { id: text }
              customer    => { name: text }
              o1          => !order { id: A-1 }
              c1          => !customer { name: Ada }
              order_ref   => meta.ref<order>
              order_pick  => { which: order_ref  also?: meta.ref<order> ~ o1 }
              order_index => { m: { order_ref => int32 } }
              reach_word  => !unicode.identifier_type { medial: " " }
              reach_api   => !meta.namespace { key_type: meta.identifier  value_type: text }
              reach_base  => !meta.record { name_type: reach_word  fields: {}  extension: ABSTRACT }
              reach_site  => reach_base & { "public api": reach_api }
              reach_main  => !reach_site { "public api": !reach_api { ping => "x" } }
              reach_few   => !reach_api ^ { max_items: 1 }
              few_main    => !reach_few { pong => "y" }
              few_holder  => { calls: reach_few }
              reach_named => !reach_api ^ { key_type: meta.type_name  max_items: 1 }
              named_hold  => { calls: reach_named }
              text_pick   => { which: meta.ref<text> }
              marks      => {
                nickname?: text
                from:      int32?
                timeout?:  int32? ~ 30
                version:   text = "2.0"
              }
            }
            """;

    private static final Tson TSON = Tson.of(ProcessorConfig.defaults()
            .withSchemaAccess(SchemaAccess.of((SchemaSource) uri -> SCHEMA)));

    private static final JsonCompiledSchema COMPILED = JsonSchemaCompiler.compile(TSON.resolve(SCHEMA));

    /** A diagnostic reduced to what a consumer routes on: which rule fired, and where in the data. */
    private record Verdict(Diagnostic.Code code, String path) {

        static List<Verdict> of(List<Diagnostic> problems) {
            return problems.stream().map(d -> new Verdict(d.code(), d.path().orElse("?"))).toList();
        }
    }

    private static List<Verdict> tson(String rootType, String body) {
        return Verdict.of(TSON.validate("!!import:\"%s\"\n!%s %s".formatted(ID, rootType, body)));
    }

    private static List<Verdict> json(String rootType, String body) {
        return Verdict.of(jsonDiagnostics(rootType, body));
    }

    private static List<Diagnostic> jsonDiagnostics(String rootType, String body) {
        List<Diagnostic> problems = new ArrayList<>();
        DiagnosticsReceiver receiver = problems::add;
        try (ByteSource bytes = ByteSource.of(body)) {
            JsonReadContext ctx = JsonReadContext.of(new JsonStream(bytes, ProcessorPolicy.defaults(), receiver),
                    receiver);
            ctx = COMPILED.rootDeclaration(rootType).map(ctx::underDeclaration).orElse(ctx);
            COMPILED.get(rootType).read(ctx);
        }
        return List.copyOf(problems);
    }

    /**
     * Asserts the two encodings agree, and that they agreed on <em>something</em> -- an assertion that both
     * sides reported nothing would pass for a reader that had not run at all, which is how a parity guard
     * comes to hold vacuously.
     */
    private static void sameVerdict(String rootType, String tsonBody, String jsonBody) {
        List<Verdict> fromTson = tson(rootType, tsonBody);
        assertFalse(fromTson.isEmpty(), "the TSON side reported nothing, so this compares nothing");
        assertEquals(fromTson, json(rootType, jsonBody), "the two encodings disagree about this document");
    }

    /**
     * As {@link #sameVerdict}, comparing the codes alone.
     *
     * <p>For a case where the two documents genuinely have different <em>shapes</em>, the data pointer is not
     * a fact the two can agree on: §6.4's pairs form makes a compound-keyed map a JSON array of pairs, so a
     * pointer into it names an entry index where the TSON map has a key. What still must agree is which rule
     * fired.
     */
    private static void sameCodes(String rootType, String tsonBody, String jsonBody) {
        List<Diagnostic.Code> fromTson = tson(rootType, tsonBody).stream().map(Verdict::code).toList();
        assertFalse(fromTson.isEmpty(), "the TSON side reported nothing, so this compares nothing");
        assertEquals(fromTson, json(rootType, jsonBody).stream().map(Verdict::code).toList(),
                "the two encodings disagree about this document");
    }

    /**
     * The strongest comparison, for a rule both encodings state from one place
     * ({@code base.diagnostics}): the code, the data pointer, the machine-readable {@code expected}, <b>and
     * the prose</b>.
     *
     * <p>Comparing the message is what makes the shared rule load-bearing rather than decorative — without
     * it the two readers could hold the same class and still phrase a refusal two ways. {@code actual} is
     * deliberately excluded: it echoes what the document literally held, so {@code _} there and {@code null}
     * here is right, that component being data rather than prose.
     */
    private static void sameRule(String rootType, String tsonBody, String jsonBody) {
        List<Diagnostic> fromTson = TSON.validate("!!import:\"%s\"\n!%s %s".formatted(ID, rootType, tsonBody));
        assertFalse(fromTson.isEmpty(), "the TSON side reported nothing, so this compares nothing");
        List<Diagnostic> fromJson = jsonDiagnostics(rootType, jsonBody);
        assertEquals(fromTson.stream().map(Rule::of).toList(), fromJson.stream().map(Rule::of).toList(),
                "the two encodings state this rule differently");
    }

    /** Both encodings refuse on the same codes at the same pointers; the JSON diagnostics, for what is left. */
    private static List<Diagnostic> sameCodeAndPath(String rootType, String tsonBody, String jsonBody) {
        List<Diagnostic> fromTson = TSON.validate("!!import:\"%s\"\n!%s %s".formatted(ID, rootType, tsonBody));
        assertFalse(fromTson.isEmpty(), "the TSON side reported nothing, so this compares nothing");
        List<Diagnostic> fromJson = jsonDiagnostics(rootType, jsonBody);
        assertEquals(fromTson.stream().map(d -> d.code() + " " + d.path()).toList(),
                fromJson.stream().map(d -> d.code() + " " + d.path()).toList(), "the two encodings differ");
        return fromJson;
    }

    /** A rule as both encodings must state it: which rule, where in the data, the constraint, and the prose. */
    private record Rule(Diagnostic.Code code, String path, String expected, String message) {

        static Rule of(Diagnostic d) {
            return new Rule(d.code(), d.path().orElse("?"), d.expected(), d.message());
        }
    }

    // ── [TSON-DATA] §2.2.1 a pinned reference ────────────────────────────

    /**
     * A reference pinning a hash the schema does not have is refused by both encodings, and the right pin resolves in
     * both: the pin is checked against the schema the reference resolves to, wherever it is read ([TSON-SCHEMA] §10.2).
     */
    @Test
    void aWrongPinIsRefusedAndTheRightOneResolvesInBothEncodings() {
        String right = ID + "?sha256=" + TsonContentHash.sha256(SCHEMA.getBytes(StandardCharsets.UTF_8));
        String wrong = ID + "?sha256=" + "a".repeat(64);
        JsonCompiledSchemaRegistry json = JsonCompiledSchemaRegistry.tree(TSON.schemaRegistry());

        assertThrows(ContentHashMismatchException.class, () -> TSON.treeRegistry().get(wrong));
        assertThrows(ContentHashMismatchException.class, () -> json.get(wrong));
        assertEquals(ID, TSON.treeRegistry().get(right).schema().id());
        assertEquals(ID, json.get(right).orElseThrow().schema().id());
        // A cached schema is no shortcut past the pin.
        assertThrows(ContentHashMismatchException.class, () -> json.get(wrong));
    }

    /** A read under a reference whose pin does not match reports it, as one verdict on the reference, in both. */
    @Test
    void aReadUnderAWrongPinIsASchemaErrorInBothEncodings() {
        String wrong = ID + "?sha256=" + "a".repeat(64);
        Json json = Json.of(TSON.schemaRegistry());
        List<Diagnostic> text = new ArrayList<>();
        List<Diagnostic> tree = new ArrayList<>();
        List<Diagnostic> bound = new ArrayList<>();

        TSON.treeReader().withDiagnostics(text::add)
                .read("!!import:\"%s\"\n!marks { from: 1  version: \"2.0\" }".formatted(wrong));
        json.treeReader().withSchema(wrong).withDiagnostics(tree::add)
                .readAs("{\"from\": 1, \"version\": \"2.0\"}", "marks");
        json.objectReader().withSchema(wrong).withDiagnostics(bound::add)
                .readAs("{\"from\": 1, \"version\": \"2.0\"}", "marks", Object.class);

        for (List<Diagnostic> problems : List.of(text, tree, bound)) {
            assertEquals(List.of(Diagnostic.Code.SCHEMA_ERROR), problems.stream().map(Diagnostic::code).toList());
            assertTrue(problems.getFirst().message().contains("content hash mismatch"), problems.toString());
        }
    }

    /**
     * A locked registry loads nothing, so a schema it does not hold is refused, not fetched, in both encodings
     * ([TSON-SCHEMA] §10.1), though its source would serve it.
     */
    @Test
    void aLockedRegistryRefusesASchemaItDoesNotHoldInBothEncodings() {
        List<String> fetched = new ArrayList<>();
        Tson locked = Tson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of((SchemaSource) uri -> {
            fetched.add(uri);
            return SCHEMA;
        })));
        locked.lock();
        Json json = Json.of(locked.schemaRegistry());
        List<Diagnostic> text = new ArrayList<>();
        List<Diagnostic> tree = new ArrayList<>();
        List<Diagnostic> bound = new ArrayList<>();

        locked.treeReader().withDiagnostics(text::add)
                .read("!!import:\"%s\"\n!marks { from: 1  version: \"2.0\" }".formatted(ID));
        json.treeReader().withSchema(ID).withDiagnostics(tree::add)
                .readAs("{\"from\": 1, \"version\": \"2.0\"}", "marks");
        json.objectReader().withSchema(ID).withDiagnostics(bound::add)
                .readAs("{\"from\": 1, \"version\": \"2.0\"}", "marks", Object.class);

        for (List<Diagnostic> problems : List.of(text, tree, bound)) {
            assertEquals(List.of(Diagnostic.Code.SCHEMA_NOT_PERMITTED),
                    problems.stream().map(Diagnostic::code).toList(), problems::toString);
        }
        assertEquals(List.of(), fetched);
        assertTrue(locked.schemaRegistry().get(ID).isEmpty());
    }

    /**
     * A schema-directed read is judged under its registry's processor policy, the one its schemas were linked under,
     * in both encodings and both modes: no reader is handed one of its own. A Cyrillic {@code а} in a value is
     * refused under an ASCII-only token policy and read under the default.
     */
    @Test
    void theRegistrysPolicyGovernsASchemaDirectedReadInBothEncodings() {
        String id = "https://example.test/parity-policy.tn";
        String schema = "!!id:\"" + id + "\"\n!!import:\"https://tson.io/2026/40/m/core.tn\"\n"
                + "!schema {\n  label => text\n}\n";
        String value = "p\u0430y";
        for (boolean strict : List.of(true, false)) {
            ProcessorConfig config = ProcessorConfig.defaults()
                    .withSchemaAccess(SchemaAccess.of((SchemaSource) uri -> schema));
            Tson tson = Tson.of(strict ? config.withTokenPolicy(TokenPolicy.asciiOnly()) : config);
            tson.resolve(schema);
            Json json = Json.of(tson.schemaRegistry());
            List<Diagnostic> text = new ArrayList<>();
            List<Diagnostic> bound = new ArrayList<>();
            List<Diagnostic> tree = new ArrayList<>();
            List<Diagnostic> object = new ArrayList<>();

            tson.treeReader().withDiagnostics(text::add).read("!!import:\"%s\"\n!label \"%s\"".formatted(id, value));
            tson.objectReader().withDiagnostics(bound::add)
                    .read("!!import:\"%s\"\n!label \"%s\"".formatted(id, value), String.class);
            json.treeReader().withSchema(id).withDiagnostics(tree::add).readAs("\"" + value + "\"", "label");
            json.objectReader().withSchema(id).withDiagnostics(object::add)
                    .readAs("\"" + value + "\"", "label", String.class);

            for (List<Diagnostic> problems : List.of(text, bound, tree, object)) {
                assertEquals(strict ? List.of(Diagnostic.Code.RESTRICTED_SCRIPT) : List.of(),
                        problems.stream().map(Diagnostic::code).toList(), problems::toString);
            }
            assertEquals(tson.processorPolicy(), json.treeReader().processorPolicy());
            assertEquals(tson.processorPolicy(), json.objectReader().processorPolicy());
        }
    }

    // ── §5.2 one mark per question ────────────────────────────────────────

    /** {@code nickname?: text} may be omitted and refuses {@code _}: one rule, stated once, in both encodings. */
    @Test
    void anOptionalFieldRefusesTheVoidSentinelInBothEncodings() {
        sameRule("marks", """
                { nickname: _  from: 1  version: "2.0" }""", """
                {"nickname": null, "from": 1, "version": "2.0"}""");
    }

    /** {@code from: int32?} admits {@code _} and must be written; {@code version: text = "2.0"} must be too. */
    @Test
    void anUnmarkedNameMustBeWrittenInBothEncodings() {
        bothAccept("marks", """
                { from: _  version: "2.0" }""", """
                {"from": null, "version": "2.0"}""");
        sameRule("marks", """
                { version: "2.0" }""", """
                {"version": "2.0"}""");
        sameRule("marks", """
                { from: 1 }""", """
                {"from": 1}""");
    }

    /**
     * Both trees keep the spelling of a void value (§7.2): a field written {@code _} or null stands as the void
     * node, and one never written is not there -- the text tree's {@code TsonVoid} and the JSON tree's
     * {@code JsonNull} at the same fields, in both directions.
     */
    @Test
    void bothTreesKeepWhichSpellingOfAVoidValueArrived() {
        TsonRecord text = (TsonRecord) TSON.treeReader().read("""
                !!import:"%s"
                !marks { from: _  timeout: _  version: "2.0" }""".formatted(ID));
        JsonObject json = (JsonObject) jsonTree("marks", """
                {"from": null, "timeout": null, "version": "2.0"}""");
        for (String field : List.of("from", "timeout")) {
            assertInstanceOf(TsonVoid.class, text.get(field), field);
            assertInstanceOf(JsonNull.class, json.get(field), field);
        }
        assertFalse(text.fields().containsKey("nickname"));
        assertTrue(json.tryGet("nickname").isEmpty());
    }

    private static JsonValue jsonTree(String rootType, String body) {
        List<Diagnostic> problems = new ArrayList<>();
        DiagnosticsReceiver receiver = problems::add;
        try (ByteSource bytes = ByteSource.of(body)) {
            JsonReadContext ctx = JsonReadContext.of(new JsonStream(bytes, ProcessorPolicy.defaults(), receiver),
                    receiver);
            ctx = COMPILED.rootDeclaration(rootType).map(ctx::underDeclaration).orElse(ctx);
            JsonValue value = (JsonValue) COMPILED.get(rootType).read(ctx);
            assertEquals(List.of(), problems);
            return value;
        }
    }

    // ── §7.2 subsumption ─────────────────────────────────────────────────

    /**
     * A tag naming a type the position does not admit is one rule with one code, {@code TYPE_MISMATCH}: the
     * name resolves and is merely inadmissible where it stands, where {@code UNKNOWN_TYPE_REF} means a name
     * denoting nothing. The code decides §8.1's category too -- {@code validation} against {@code resolver}
     * -- so two stacks picking differently would misfile one verdict, which is what this case guards.
     */
    @Test
    void aTagNamingAnInadmissibleTypeIsOneRuleInBoth() {
        sameRule("holder", """
                { who: !robot { serial: "x" }  labels: [] }""", """
                {"who":{"$type":"robot","serial":"x"},"labels":[]}""");
    }

    /** The same rule where the position's type has no subtypes at all, whose remedy differs. */
    @Test
    void aTagAtAPositionWithNoSubtypesIsOneRuleInBoth() {
        sameRule("garage", """
                { r: !person { name: "Ada"  labels: [] } }""", """
                {"r":{"$type":"person","name":"Ada","labels":[]}}""");
    }

    // ── Subtype families ([TSON-SCHEMA] §5.2, [TSON-JSON] §6.1.5) ────────

    /**
     * <b>The headline, and the reason the design exists.</b> A sealed family's value is placed by the members
     * it already carries, so neither encoding needs a tag -- the TSON is the TSON anyone would write and the
     * JSON is the JSON anyone would write, and they are the same value.
     *
     * <p>Read at a <em>field</em> position deliberately. TSON names a document's root type with its own
     * type-ref, so a sealed root necessarily carries {@code !pet} where JSON's root type arrives out of band
     * (§3.4) and carries nothing -- comparing those would be comparing the two encodings' root conventions
     * rather than their reading of a family.
     */
    @Test
    void aSealedFamilyIsTagFreeInBothEncodings() {
        bothAccept("kennel", "{ p: { pet_type: dog  name: Rex  breed: corgi } }",
                """
                        {"p": {"pet_type": "dog", "name": "Rex", "breed": "corgi"}}""");
    }

    /**
     * [TSON-JSON] §5.2: an enum position matches on content, not on kind, and {@code boolean} is the general rule
     * applied -- so the string spelling of a member reads in JSON exactly as the quoted token does in TSON text,
     * where form is not meaning at a typed position ([TSON-DATA] §2.4).
     */
    @Test
    void aBooleanReadsItsStringSpellingInBothEncodings() {
        bothAccept("kennel", "{ p: { pet_type: cat  name: Tom  indoor: \"true\" } }",
                """
                        {"p": {"pet_type": "cat", "name": "Tom", "indoor": "true"}}""");
    }

    /** And the selection is a selection: the other pin reaches the other member's fields. */
    @Test
    void theOtherPinSelectsTheOtherMemberInBoth() {
        bothAccept("kennel", "{ p: { pet_type: cat  name: Tom  indoor: true } }",
                """
                        {"p": {"pet_type": "cat", "name": "Tom", "indoor": true}}""");
    }

    /**
     * Set identity is over the element's value space ([TSON-SCHEMA] §5.5): an instant's offset is a spelling, so
     * two spellings of one instant are one element, and the second is refused in both encodings.
     */
    @Test
    void twoSpellingsOfOneInstantAreOneSetElementInBoth() {
        sameRule("stamps", "[ \"2026-01-01T00:00:30Z\" \"2026-01-01T01:00:30+01:00\" ]", """
                ["2026-01-01T00:00:30Z", "2026-01-01T01:00:30+01:00"]""");
    }

    /** An exclusive bound refuses its own value ([TSON-SCHEMA] §5.7), through the one parser both encodings ask. */
    @Test
    void anExclusiveTemporalBoundRefusesItsOwnValueInBoth() {
        sameRule("window", "{ d: 2000-01-01 }", """
                {"d": "2000-01-01"}""");
        sameRule("window", "{ t: \"12:00:00Z\" }", """
                {"t": "12:00:00Z"}""");
        sameRule("window", "{ dt: \"2026-01-01T00:00:00Z\" }", """
                {"dt": "2026-01-01T00:00:00Z"}""");
        bothAccept("window", "{ d: 2000-01-02  t: \"11:59:59Z\"  dt: \"2025-12-31T23:59:59Z\" }", """
                {"d": "2000-01-02", "t": "11:59:59Z", "dt": "2025-12-31T23:59:59Z"}""");
    }

    /**
     * A period outside its range is one validation error in both, at its field, in the same words ([TSON-DATA] §5.4,
     * SPEC-FEEDBACK.md #11); the range is a signed 32-bit number of months, so the most negative period is read.
     */
    @Test
    void aPeriodOutsideItsRangeIsRejectedInBoth() {
        sameRule("span", "{ p: P2147483648M }", """
                {"p": "P2147483648M"}""");
        sameRule("span", "{ p: P178956971Y }", """
                {"p": "P178956971Y"}""");
        assertEquals(List.of(new Verdict(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "/p")), json("span", """
                {"p": "P2147483648M"}"""));
        bothAccept("span", "{ p: -P2147483648M }", """
                {"p": "-P2147483648M"}""");
        bothAccept("span", "{ p: P2147483647M }", """
                {"p": "P2147483647M"}""");
    }

    /** A field bound to the exact value of a number. */
    public record Exact(BigDecimal n) {
    }

    /**
     * A number whose exact value this processor cannot hold, its decimal scale past an {@code int}, is refused as a
     * value its host class cannot hold is, in both and in the same words, whether a schema or a class types it.
     */
    @Test
    void aNumberThisProcessorCannotHoldIsRejectedInBoth() {
        for (String number : List.of("1e9007199254740993", "1e2147483649", "1.5e-2147483648")) {
            sameRule("exact", "{ n: %s }".formatted(number), "{\"n\": %s}".formatted(number));
            assertEquals(List.of(new Verdict(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "/n")),
                    json("exact", "{\"n\": %s}".formatted(number)));

            List<Diagnostic> text = new ArrayList<>();
            List<Diagnostic> bound = new ArrayList<>();
            TSON.objectReader().withDiagnostics(text::add).readWithoutSchema("{ n: %s }".formatted(number), Exact.class);
            JsonObjectReader.standard().withDiagnostics(bound::add)
                    .read("{\"n\": %s}".formatted(number), Exact.class);
            assertEquals(List.of(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION), text.stream().map(Diagnostic::code).toList());
            assertEquals(text.stream().map(Rule::of).toList(), bound.stream().map(Rule::of).toList());
        }
        bothAccept("exact", "{ n: 1e2147483647 }", """
                {"n": 1e2147483647}""");
    }

    /**
     * One rule, one code, one pointer -- and JSON's prose says one thing more. [TSON-JSON] §6.1.5 puts a sealed
     * position's discriminators first, so the JSON refusal says where the member has to be; TSON text has no
     * member order and nothing to add.
     */
    @Test
    void aMissingDiscriminatorIsOneRuleInBothAndJsonSaysWhereItGoes() {
        List<Diagnostic> json = sameCodeAndPath("kennel", "{ p: { name: Rex  breed: corgi } }",
                """
                        {"p": {"name": "Rex", "breed": "corgi"}}""");
        assertTrue(json.getFirst().message().contains("lead the object"), json.getFirst().message());
    }

    @Test
    void aDiscriminatorNoMemberPinsIsOneRuleInBoth() {
        sameRule("kennel", "{ p: { pet_type: dgo  name: Rex } }",
                """
                        {"p": {"pet_type": "dgo", "name": "Rex"}}""");
    }

    /**
     * <b>A divergence, pinned until the TSON reader catches up.</b> The JSON sealed dispatcher sends a tagged
     * value where its tag names, and the selected member's reader refuses the pin the document contradicts --
     * a FIXED contradiction at the discriminator. The TSON reader still compares the tag against the
     * dispatched member itself and refuses at the value. Both refuse the document; they say so differently.
     */
    @Test
    void aTagContradictingTheDiscriminatorIsRefusedInBothAndStatedDifferently() {
        List<Diagnostic> fromTson = TSON.validate("!!import:\"%s\"\n!kennel %s".formatted(ID,
                "{ p: !cat { pet_type: dog  name: Rex  breed: corgi } }"));
        assertEquals(List.of(new Rule(Diagnostic.Code.TYPE_MISMATCH, "/p", "dog", fromTson.getFirst().message())),
                fromTson.stream().map(Rule::of).toList());
        List<Diagnostic> fromJson = jsonDiagnostics("kennel", """
                {"p": {"$type": "cat", "pet_type": "dog", "name": "Rex", "breed": "corgi"}}""");
        assertTrue(fromJson.stream().anyMatch(d -> d.code() == Diagnostic.Code.FIELD_FIXED
                && d.path().orElse("").equals("/p/pet_type")), fromJson.toString());
    }

    @Test
    void anAbstractPositionRequiresItsTagInBoth() {
        sameRule("gallery", "{ f: { area: 4 } }", """
                {"f": {"area": 4}}""");
    }

    /** The base has no direct instances, so naming it is an error in both -- not a redundant restatement. */
    @Test
    void aTagNamingTheAbstractBaseIsOneRuleInBoth() {
        sameRule("gallery", "{ f: !figure { area: 4 } }", """
                {"f": {"$type": "figure", "area": 4}}""");
    }

    @Test
    void anAbstractPositionTakesTheTaggedSubtypeInBoth() {
        bothAccept("gallery", "{ f: !disc { area: 4  side: 2 } }", """
                {"f": {"$type": "disc", "area": 4, "side": 2}}""");
    }

    /**
     * A tag at a sealed position may only agree with what the members already decided (§5.2), and "agree" is
     * a comparison of names -- so it flattens at both ends like every other §7.2 comparison. An alias of the
     * selected member agrees; an alias of the base selects nothing, exactly as the base's own name does.
     */
    @Test
    void anAliasOfASealedMemberAgreesInBoth() {
        bothAccept("kennel", "{ p: !dog_of { pet_type: \"dog\"  name: \"Rex\"  breed: \"lab\" } }", """
                {"p": {"$type": "dog_of", "pet_type": "dog", "name": "Rex", "breed": "lab"}}""");
    }

    @Test
    void anAliasOfASealedBaseSelectsNothingInBoth() {
        sameRule("kennel", "{ p: !pet_of { pet_type: \"dog\"  name: \"Rex\"  breed: \"lab\" } }", """
                {"p": {"$type": "pet_of", "pet_type": "dog", "name": "Rex", "breed": "lab"}}""");
    }

    /**
     * A parametric record composing a sealed base is no member of it, though it pins the selector: a parametric record is no
     * type (§5.10), and only a declaration composing one of its applications is a member. So {@code pending}'s {@code
     * "wait"} selects nothing, and the refusal offers only the pins a document could write.
     */
    @Test
    void aParametricRecordUnderASealedBaseIsNoMemberInBoth() {
        sameRule("ruling", "{ v: { v_kind: \"wait\"  detail: 1 } }", """
                {"v": {"v_kind": "wait", "detail": 1}}""");
        assertEquals(List.of("pass"), jsonDiagnostics("ruling", """
                {"v": {"v_kind": "wait", "detail": 1}}""").stream().map(Diagnostic::expected).toList());
    }

    /**
     * A family whose base is an <b>abstract parametric record's application</b>: {@code abstract} on {@code outcome} is
     * each application's, so {@code outcome<text>} is abstract and {@code won<text>}, which composes it, is its
     * one member. Both are named by declarations, and a tag naming a declaration is compared past its alias hops in
     * both encodings (§7.2's "after alias flattening of both").
     */
    @Test
    void anAliasOfAParametricRecordFamilyMemberSelectsItInBoth() {
        bothAccept("ledger", "{ o: !won_of { code: \"c\"  prize: \"p\" } }", """
                {"o": {"$type": "won_of", "code": "c", "prize": "p"}}""");
    }

    /** And an alias of the <em>base</em> selects nothing in both, which is the other end of the same set. */
    @Test
    void anAliasOfAParametricRecordFamilyBaseSelectsNothingInBoth() {
        sameRule("ledger", "{ o: !outcome_of { code: \"c\" } }", """
                {"o": {"$type": "outcome_of", "code": "c"}}""");
    }

    /**
     * The untagged case over a parametric record family, which compares the two {@code expected} lists as well as the
     * prose -- so a stack flattening aliases on one side of the comparison and not the other is caught by
     * what it offers the author, not only by what it admits.
     */
    @Test
    void anAbstractParametricRecordPositionRequiresItsTagInBoth() {
        sameRule("ledger", "{ o: { code: \"c\"  prize: \"p\" } }", """
                {"o": {"code": "c", "prize": "p"}}""");
    }

    // ── A family declared through a parametric record ──────────────────────────────
    //    No position names a parametric record bare (§5.10), so `crate => { b: boxed }` names the abstract record `box`
    // composes, and each declared application of `box` is a member through that written parent. The base states no
    //    selector, so the tag is the selector in both encodings.

    /** A declared application reads at the base's position, in both encodings. */
    @Test
    void aMemberThroughAParametricRecordsParentReadsInBoth() {
        bothAccept("crate", "{ b: !int_box { v: 1 } }", """
                {"b": {"$type": "int_box", "v": 1}}""");
    }

    /** And the other member, which is what makes the dispatch a dispatch rather than a single admission. */
    @Test
    void theOtherMemberThroughAParametricRecordsParentReadsInBoth() {
        bothAccept("crate", "{ b: !text_box { v: \"x\" } }", """
                {"b": {"$type": "text_box", "v": "x"}}""");
    }

    /** Untagged selects nothing: the base has no direct instances, so both encodings require the tag. */
    @Test
    void aBaseOfAParametricRecordsApplicationsRequiresItsTagInBoth() {
        sameRule("crate", "{ b: { v: 1 } }", """
                {"b": {"v": 1}}""");
    }

    /** A tag naming the base itself selects nothing either, which is the other end of the same set. */
    @Test
    void aTagNamingTheBaseOfAParametricRecordsApplicationsSelectsNothingInBoth() {
        sameRule("crate", "{ b: !boxed { v: 1 } }", """
                {"b": {"$type": "boxed", "v": 1}}""");
    }

    /**
     * A member composing a parametric record's application and pinning the selector there reaches the base through the
     * parametric record's written parent (§5.8, §5.10), and is selected by its pin in both encodings.
     */
    @Test
    void aMemberComposingAnApplicationIsSelectedByItsPinInBoth() {
        bothAccept("pen", "{ p: { pk: cat  name: Tom  pet: 3 } }", """
                {"p": {"pk": "cat", "name": "Tom", "pet": 3}}""");
        sameRule("pen", "{ p: { pk: bird  name: Tom  pet: 3 } }", """
                {"p": {"pk": "bird", "name": "Tom", "pet": 3}}""");
    }

    /**
     * An abstract parametric record's application is an abstract record carrying the parametric record's selector (§5.10),
     * so a position typed {@code tpet_of}, the declaration of {@code tpet<text>}, dispatches over the declarations composing
     * it, in both encodings.
     */
    @Test
    void anAbstractParametricRecordsApplicationDispatchesOverItsMembersInBoth() {
        bothAccept("tpen", "{ t: { tk: cat  indoor: true } }", """
                {"t": {"tk": "cat", "indoor": true}}""");
        sameRule("tpen", "{ t: { tk: bird  indoor: true } }", """
                {"t": {"tk": "bird", "indoor": true}}""");
    }

    // ── §8.5 declared positions: the value names its own type ────────────────

    @Test
    void aDeclaredValueNamingAGoverningTypeIsAcceptedByBoth() {
        bothAccept("local_box", "{ v: !robot { serial: R2 } }", """
                {"v": {"$type": "robot", "serial": "R2"}}""");
    }

    /** A value naming no type has nothing to be read as, in either encoding. */
    @Test
    void anUntypedValueAtADeclaredPositionIsRefusedInBoth() {
        sameVerdict("local_box", "{ v: { serial: R2 } }", """
                {"v": {"serial": "R2"}}""");
    }

    @Test
    void aNameTheGoverningSchemaDoesNotHoldIsRefusedInBoth() {
        sameVerdict("local_box", "{ v: !nowhere { serial: R2 } }", """
                {"v": {"$type": "nowhere", "serial": "R2"}}""");
    }

    // ── Kind positions ([TSON-SCHEMA] §4.2): an atom whose values are member names ───────────────────

    @Test
    void aMemberNameAtAKindIsAcceptedByBoth() {
        bothAccept("ided", "{ id: stock_id }", """
                {"id": "stock_id"}""");
    }

    /** One rule with one code: a type built with another constructor is no member, in either encoding. */
    @Test
    void aNonMemberNameAtAKindIsRefusedByBoth() {
        sameVerdict("ided", "{ id: text }", """
                {"id": "text"}""");
    }

    /** A kind holds a name, so a value of one of its members is refused as no name, the same way in both. */
    @Test
    void aValueOfAMemberAtAKindIsRefusedByBoth() {
        sameVerdict("ided", "{ id: \"7d3e5f8a-1b2c-4d5e-8f90-a1b2c3d4e5f6\" }", """
                {"id": "7d3e5f8a-1b2c-4d5e-8f90-a1b2c3d4e5f6"}""");
    }

    /**
     * A kind names a declared application by its entry, and a reference is a name, so an application is refused
     * whether or not the schema closes it ([TSON-SCHEMA] §4.2): {@code unique => set<text>} is named {@code unique}.
     * In TSON an argument list is no data grammar, so {@code set<text>} does not parse ([TSON-DATA] §7.2.5); JSON has
     * no unquoted form, so the string reaches the kind and spells no name, refused as any string outside the kind's
     * grammar is ([TSON-JSON] §5.6).
     */
    @Test
    void anApplicationIsNoReferenceInEitherEncoding() {
        bothAccept("typed", "{ t: unique }", """
                {"t": "unique"}""");
        for (String application : List.of("set< text >", "set<label>", "set<int32>")) {
            assertEquals(List.of(new Verdict(Diagnostic.Code.ATOM_FORM_INVALID, "/t")), json("typed", """
                    {"t": "%s"}""".formatted(application)), application);
            assertTrue(tson("typed", "{ t: " + application + " }")
                    .contains(new Verdict(Diagnostic.Code.VALIDATION_ERROR, "")), application);
        }
        assertEquals(List.of(new Verdict(Diagnostic.Code.ATOM_FORM_INVALID, "/id")), json("ided", """
                {"id": "set<text>"}"""));
        assertTrue(tson("ided", "{ id: set<text> }").contains(new Verdict(Diagnostic.Code.VALIDATION_ERROR, "")));
    }

    /**
     * A reference over a type that is no constructor names a value of the governing schema, judged by what the name
     * reaches ([TSON-SCHEMA] §4.2, §5.12): TSON writes the name unquoted, JSON the same text as a string. A name
     * reaching nothing, a value of another type or a type is refused by both, on the same code at the same pointer,
     * and a default written inline is the value both hold where the field is omitted.
     */
    @Test
    void aValueByNameIsJudgedByWhatItReachesInBoth() {
        bothAccept("order_pick", "{ which: o1 }", """
                {"which": "o1"}""");
        bothAccept("order_pick", "{ which: o1  also: o1 }", """
                {"which": "o1", "also": "o1"}""");
        for (String refused : List.of("nope", "c1", "order")) {
            sameVerdict("order_pick", "{ which: " + refused + " }", """
                    {"which": "%s"}""".formatted(refused));
            assertEquals(List.of(new Verdict(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "/which")),
                    tson("order_pick", "{ which: " + refused + " }"), refused);
        }
        sameVerdict("order_pick", "{ which: o1  also: c1 }", """
                {"which": "o1", "also": "c1"}""");
    }

    /**
     * A reference naming values is an atom, so a map keyed by one takes the object form ([TSON-JSON] §6.4) and each
     * member name is judged as the same string at a field is: a key reaching a value of the type is admitted, and one
     * reaching nothing, a value of another type or a type is refused by both, on the same code at the same pointer.
     */
    @Test
    void aMapKeyedByAValueReferenceIsJudgedByWhatEachKeyReachesInBoth() {
        bothAccept("order_index", "{ m: { o1 => 1 } }", """
                {"m": {"o1": 1}}""");
        for (String refused : List.of("nope", "c1", "order")) {
            sameVerdict("order_index", "{ m: { " + refused + " => 1 } }", """
                    {"m": {"%s": 1}}""".formatted(refused));
            assertEquals(List.of(new Verdict(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "/m/" + refused)),
                    tson("order_index", "{ m: { " + refused + " => 1 } }"), refused);
        }
    }

    /**
     * A reference is a token's text in TSON, whatever its form, and a string's in JSON, split at {@code .} before any
     * family is consulted and each segment judged by the family of what it enters ([TSON-SCHEMA] §5.12): a field
     * named with a space is reached by both, and a name splitting into nothing or a segment its family refuses is
     * refused by both alike.
     */
    @Test
    void aReferencesSegmentsAreJudgedByWhatTheyEnterInBoth() {
        bothAccept("text_pick", "{ which: \"reach_main.public api.ping\" }", """
                {"which": "reach_main.public api.ping"}""");
        for (String refused : List.of("reach_main..ping", "reach_main.public  api.ping", "reach_main.public api.pong",
                "reach_main.public api.p ng")) {
            sameVerdict("text_pick", "{ which: \"" + refused + "\" }", """
                    {"which": "%s"}""".formatted(refused));
        }
    }

    /**
     * A namespace type refined by {@code ^} is a namespace type ([TSON-SCHEMA] §5.7): both encodings read a value at
     * it under the narrowed bounds, and a qualified name enters a value of it in both (§5.12).
     */
    @Test
    void aRefinedNamespaceTypeIsReadAndEnteredAlikeInBoth() {
        bothAccept("few_holder", "{ calls: { ping => \"x\" } }", """
                {"calls": {"ping": "x"}}""");
        sameVerdict("few_holder", "{ calls: { ping => \"x\"  pong => \"y\" } }", """
                {"calls": {"ping": "x", "pong": "y"}}""");
        bothAccept("text_pick", "{ which: few_main.pong }", """
                {"which": "few_main.pong"}""");
        sameVerdict("text_pick", "{ which: few_main.ping }", """
                {"which": "few_main.ping"}""");
    }

    /** A key type restated through an alias is the source's ([TSON-SCHEMA] §5.7), and both encodings read it so. */
    @Test
    void aSlotRestatedThroughAnAliasIsReadAlikeInBoth() {
        bothAccept("named_hold", "{ calls: { ping => \"x\" } }", """
                {"calls": {"ping": "x"}}""");
        sameVerdict("named_hold", "{ calls: { ping => \"x\"  pong => \"y\" } }", """
                {"calls": {"ping": "x", "pong": "y"}}""");
    }

    /**
     * {@code kind!} is schema-grammar sugar and no data form in either encoding: in TSON it is the data grammar's syntax
     * error, and in JSON a string holding it spells no reference, refused as one spelling no name.
     */
    @Test
    void aMarkedNameIsNoReferenceInEitherEncoding() {
        assertEquals(List.of(new Verdict(Diagnostic.Code.ATOM_FORM_INVALID, "/t")), json("typed", """
                {"t": "kind!"}"""));
        assertTrue(tson("typed", "{ t: kind! }").contains(new Verdict(Diagnostic.Code.VALIDATION_ERROR, "")));
    }

    /**
     * A dependent field ([TSON-SCHEMA] §5.2) is read in both encodings against the type its sibling names in the same
     * record -- the sibling as written, its default, or its pin -- and refused alike: a value of another type, a free
     * sibling written after it, and a sibling naming a parametric record, which is refused at the sibling.
     */
    @Test
    void aDependentFieldIsReadAgainstItsSiblingByBoth() {
        bothAccept("cell", "{ kind: int32  v: 5 }", """
                {"kind": "int32", "v": 5}""");
        bothAccept("defaulted", "{ v: 7 }", """
                {"v": 7}""");
        bothAccept("int_cell", "{ v: 7  kind: int32 }", """
                {"v": 7, "kind": "int32"}""");
        sameVerdict("cell", "{ kind: point  v: 5 }", """
                {"kind": "point", "v": 5}""");
        sameVerdict("cell", "{ v: 5  kind: int32 }", """
                {"v": 5, "kind": "int32"}""");
        sameVerdict("defaulted", "{ v: 5  kind: int32 }", """
                {"v": 5, "kind": "int32"}""");
        sameVerdict("cell", "{ kind: tmpl  v: { item: 5 } }", """
                {"kind": "tmpl", "v": {"item": 5}}""");
        assertEquals(List.of(new Verdict(Diagnostic.Code.VALIDATION_ERROR, "/v")),
                tson("cell", "{ v: 5  kind: int32 }"));
        // No reference names a parametric record bare (§5.10), so the reference over types refuses it before the dependent
        // field is read.
        assertEquals(List.of(new Verdict(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "/kind")),
                tson("cell", "{ kind: tmpl  v: { item: 5 } }"));
    }

    /**
     * A sibling that is a field group's member is absent when another option is chosen: a dependent field written
     * beside that option has no type, refused alike and at the same pointer, and in words that say it is absent. A
     * required sibling that never arrives is the missing-field error alone.
     */
    @Test
    void aDependentFieldWithoutItsSiblingIsRefusedByBoth() {
        bothAccept("grouped", "{ kind: int32  v: 5 }", """
                {"kind": "int32", "v": 5}""");
        bothAccept("grouped", "{ name: x }", """
                {"name": "x"}""");
        sameVerdict("grouped", "{ name: x  v: 5 }", """
                {"name": "x", "v": 5}""");
        sameVerdict("grouped", "{ v: 5  kind: int32 }", """
                {"v": 5, "kind": "int32"}""");
        sameVerdict("cell", "{ v: 5 }", """
                {"v": 5}""");
        assertEquals(List.of(new Verdict(Diagnostic.Code.VALIDATION_ERROR, "/v")),
                json("grouped", """
                        {"name": "x", "v": 5}"""));
        assertEquals(List.of(new Verdict(Diagnostic.Code.FIELD_REQUIRED, "/kind")),
                json("cell", """
                        {"v": 5}"""));
        String message = jsonDiagnostics("grouped", """
                {"name": "x", "v": 5}""").getFirst().message();
        assertTrue(message.contains("is written without 'kind'"), message);
    }

    private static void bothAccept(String rootType, String tsonBody, String jsonBody) {
        assertEquals(List.of(), tson(rootType, tsonBody));
        assertEquals(List.of(), json(rootType, jsonBody));
    }

    @Test
    void aConformingDocumentIsAcceptedByBoth() {
        bothAccept("person", """
                { name: "Ada"  tries: 1  kind: "person"  labels: [ "x" ] }""", """
                {"name": "Ada", "tries": 1, "kind": "person", "labels": ["x"]}""");
    }

    @Test
    void aCompositeWhereAScalarIsDue() {
        sameVerdict("person", """
                { name: { a: 1 }  labels: [] }""", """
                {"name": {"a": 1}, "labels": []}""");
    }

    /**
     * <b>The one place the two encodings legitimately differ, asserted as a difference so it cannot drift
     * into one by accident.</b> JSON has six value <em>kinds</em> and TSON text has tokens: {@code 42} at a
     * {@code text} position is the unquoted token {@code 42}, whose content {@code text}'s contract accepts
     * ([TSON-DATA] §5.2), while JSON's {@code 42} is of the number kind and §5.6 admits only strings at
     * {@code text}. Neither reader is wrong and neither is the other's bug.
     *
     * <p>That difference is confined to <em>which kinds reach a family's parser</em>, which is each
     * encoding's own by §5.1. It is not a difference about the parser, the acceptance set, or the constraint
     * vocabulary -- those are one implementation ({@code tson-atom}) and cannot drift. So the parity this
     * class guards is over the rules that <em>are</em> written twice: closure, duplicates, the field facts,
     * void values, group multiplicity, and container size and arity.
     */
    @Test
    void anUnquotedTokenAndAJsonNumberAreNotTheSameThingAtATextField() {
        assertEquals(List.of(), tson("person", """
                { name: 42  labels: [] }"""), "an unquoted token is text's content in TSON");
        assertEquals(List.of(new Verdict(Diagnostic.Code.TYPE_MISMATCH, "/name")), json("person", """
                {"name": 42, "labels": []}"""), "a JSON number is not of the string kind");
    }

    @Test
    void aMissingRequiredField() {
        sameRule("person", """
                { labels: [] }""", """
                {"labels": []}""");
    }

    @Test
    void aFieldTheTypeDoesNotDeclare() {
        sameRule("person", """
                { name: "Ada"  labels: []  shoe_size: 9 }""", """
                {"name": "Ada", "labels": [], "shoe_size": 9}""");
    }

    @Test
    void aFieldStatedTwice() {
        sameRule("person", """
                { name: "Ada"  name: "Grace"  labels: [] }""", """
                {"name": "Ada", "name": "Grace", "labels": []}""");
    }

    @Test
    void aContradictedFixedValue() {
        sameRule("person", """
                { name: "Ada"  kind: "robot"  labels: [] }""", """
                {"name": "Ada", "kind": "robot", "labels": []}""");
    }

    /** The void sentinel at a field that admits none: `_` in text, null in JSON, one verdict. */
    @Test
    void theVoidSentinelAtARequiredField() {
        sameRule("person", """
                { name: _  labels: [] }""", """
                {"name": null, "labels": []}""");
    }

    /** §6.1.2: at REQUIRED_DEFAULT the fix is omission, and stating a void value is refused in both encodings. */
    @Test
    void theVoidSentinelAtADefaultedField() {
        sameRule("person", """
                { name: "Ada"  tries: _  labels: [] }""", """
                {"name": "Ada", "tries": null, "labels": []}""");
    }

    @Test
    void aCompositeElementWhereAScalarIsDue() {
        sameVerdict("person", """
                { name: "Ada"  labels: [ "x", [ 2 ] ] }""", """
                {"name": "Ada", "labels": ["x", [2]]}""");
    }

    /** A void element where the array admits none: `_` in text, null in JSON, one verdict at one index. */
    @Test
    void aVoidElementInANonVoidableArray() {
        sameRule("person", """
                { name: "Ada"  labels: [ "x", _ ] }""", """
                {"name": "Ada", "labels": ["x", null]}""");
    }

    @Test
    void anArrayOutsideItsSizeBounds() {
        sameRule("sized", """
                [ "a" ]""", """
                ["a"]""");
    }

    @Test
    void aRepeatedSetElement() {
        sameRule("unique", """
                [ "a", "a" ]""", """
                ["a", "a"]""");
    }

    @Test
    void aTupleOfTheWrongLength() {
        sameRule("pair", """
                [ "a" ]""", """
                ["a"]""");
    }

    @Test
    void aRequiredGroupWithNoMemberPresent() {
        sameRule("capped", """
                { value: 1 }""", """
                {"value": 1}""");
    }

    // ── §8.2 discrimination: the derived `disjoint` fact, dispatched twice ──

    // A choice is exercised at a *nested* position, not as a root type, and the reason is a genuine
    // asymmetry rather than an oversight. In text the root type-ref is both the binding and, at a choice
    // position, the variant tag -- so `!scalars "hi"` is refused ("'scalars' is not a declared variant of
    // 'scalars'") and the document names `text` instead, leaving "the root is a scalars" with no carrier.
    // JSON binds out of band (§3.4), so a root type and a tag are separate statements and `readAs(json,
    // "scalars")` is ordinary. The *values* still agree; only the way the root type is stated differs, which
    // is §3.4's business and differs there by design. A field position has a position in both, so that is
    // where the predicate itself can be compared.

    /**
     * A disjoint choice dispatches untagged in both encodings -- on [TSON-SCHEMA] §5.4's
     * discrimination class in text, on the JSON value kind here. The class derivation is written twice (the
     * TSON one lives in an unexported package), so this is the case where that duplication would show.
     */
    @Test
    void aDisjointChoiceDispatchesUntaggedInBoth() {
        bothAccept("picked", """
                { pick: "hi" }""", """
                {"pick": "hi"}""");
        bothAccept("picked", """
                { pick: 42 }""", """
                {"pick": 42}""");
        bothAccept("picked", """
                { pick: true }""", """
                {"pick": true}""");
    }

    /**
     * A closed set of text values is string-class whatever its members spell ([TSON-SCHEMA] §5.4): {@code
     * !text_type { members: ["80" "443"] }} beside {@code int32}, and {@code !text_type { members: ["true" "false"]
     * }} beside {@code boolean}, are disjoint, and each value goes to the variant of its own class.
     */
    @Test
    void aTextValueSetIsStringClassInBoth() {
        bothAccept("ported", """
                { p: "80" }""", """
                {"p": "80"}""");
        bothAccept("ported", """
                { p: 8080 }""", """
                {"p": 8080}""");
        bothAccept("answered", """
                { a: "true" }""", """
                {"a": "true"}""");
        bothAccept("answered", """
                { a: true }""", """
                {"a": true}""");
    }

    /** Beside {@code text} it shares the string class, so the choice is not disjoint and needs the tag in both. */
    @Test
    void aTextValueSetBesideTextNeedsTheTagInBoth() {
        sameVerdict("labelled", """
                { l: 80 }""", """
                {"l": 80}""");
        sameVerdict("labelled", """
                { l: "80" }""", """
                {"l": "80"}""");
    }

    /**
     * Core's {@code float64} admits NaN and the infinities, which straddle classes across the encodings, so
     * [TSON-SCHEMA] §5.4 gives it no class and {@code ( float64 | text )} is not disjoint: an untagged value is
     * refused in both, a finite number and a string alike.
     */
    @Test
    void aFloatAdmittingSpecialsNeedsTheTagInBoth() {
        sameVerdict("loosened", """
                { f: 1.5 }""", """
                {"f": 1.5}""");
        sameVerdict("loosened", """
                { f: "hi" }""", """
                {"f": "hi"}""");
    }

    /** The variant is selected, then validated as itself -- so an out-of-range value is refused in both. */
    @Test
    void theSelectedVariantIsValidatedInBoth() {
        sameVerdict("picked", """
                { pick: 99999999999 }""", """
                {"pick": 99999999999}""");
    }

    /**
     * Two record variants share the brace class, so the choice is not disjoint and neither encoding may
     * recover the variant from the form: §8.2 forbids member-shape matching as explicitly as [TSON-SCHEMA]
     * §5.4 does. `{"side": 1.0}` names only `square`'s field and is refused all the same.
     */
    @Test
    void aNonDisjointChoiceIsRefusedUntaggedInBoth() {
        sameCodes("shaped", """
                { outline: { side: 1.0 } }""", """
                {"outline": {"side": 1.0}}""");
    }

    /**
     * A tag naming something that is no variant: checked rather than assumed to agree, and the codes do.
     *
     * <p>The pointers legitimately differ, which is why this compares codes alone: in JSON the tag <b>is a
     * member</b> and has a location of its own, so the refusal lands at {@code /outline/$type}; in text it is
     * an annotation beside the value, and the value's own pointer is the nearest thing there is. JSON's is
     * the more useful of the two and names exactly what a sender would change.
     */
    @Test
    void aTagNamingANonVariantIsRefusedByBoth() {
        sameCodes("shaped", """
                { outline: !person { name: "Ada"  labels: [] } }""", """
                {"outline": {"$type": "person", "name": "Ada", "labels": []}}""");
    }

    /** And the tag makes it read: `!circle` in text, `$type` in JSON. */
    @Test
    void aTaggedVariantReadsInBoth() {
        bothAccept("shaped", """
                { outline: !circle { radius: 1.0 } }""", """
                {"outline": {"$type": "circle", "radius": 1.0}}""");
    }

    /**
     * A tag at a choice selects the one variant its type IS-A, and the value is read there as at a position typed by
     * it ([TSON-SCHEMA] §5.4): the abstract variant's member reads, and the abstract variant itself is refused.
     */
    @Test
    void aTagNamingASubtypeOfOneVariantSelectsItInBoth() {
        bothAccept("drawn", """
                { o: !disc { area: 4  side: 2 } }""", """
                {"o": {"$type": "disc", "area": 4, "side": 2}}""");
        sameVerdict("drawn", """
                { o: !figure { area: 4 } }""", """
                {"o": {"$type": "figure", "area": 4}}""");
    }

    // ── Types written in place: each read by a reader built from its construction ────────

    /** Container sugar at a field is the construction in place, nested and in a choice, read alike in both. */
    @Test
    void typesWrittenInPlaceReadAlike() {
        bothAccept("in_place", """
                { grid: [[a] []]  prices: { eur => [1 2] }  pair: [x 3]  id: name }""", """
                {"grid": [["a"], []], "prices": {"eur": [1, 2]}, "pair": ["x", 3], "id": "name"}""");
        sameRule("in_place", """
                { grid: []  prices: {}  pair: [x]  id: 1 }""", """
                {"grid": [], "prices": {}, "pair": ["x"], "id": 1}""");
    }

    /**
     * An application of a parametric record at a slot closes in place to a record with no name, read alike in both: its
     * fields, its default, an element of a list holding one, and a field it does not declare, at one pointer.
     */
    @Test
    void aRecordInPlaceReadsAlike() {
        bothAccept("ip_holder", """
                { p: { items: [a b] }  ps: [ { items: [1]  size: 2 } ] }""", """
                {"p": {"items": ["a", "b"]}, "ps": [{"items": [1], "size": 2}]}""");
        sameCodeAndPath("ip_holder", """
                { p: { size: 1 }  ps: [ { items: []  colour: red } ] }""", """
                {"p": {"size": 1}, "ps": [{"items": [], "colour": "red"}]}""");
    }

    /**
     * A dependent value whose sibling holds a type written in place: a tree read in either encoding holds the sibling
     * as the record it is written as, and says it does not yet read a value against one rather than dropping it.
     */
    @Test
    void aDependentValueOverASiblingWrittenInPlaceIsNotYetReadInATree() {
        sameCodes("setting", "{ kind: { of: !meta.array { element_type: int32 } }  v: [1 2] }", """
                {"kind": {"of": {"$type": "meta.array", "element_type": "int32"}}, "v": [1, 2]}""");
        assertEquals(List.of(Diagnostic.Code.NOT_IMPLEMENTED), json("setting", """
                {"kind": {"of": {"$type": "meta.array", "element_type": "int32"}}, "v": [1, 2]}""").stream()
                .map(Verdict::code).toList());
    }

    /**
     * A completion in place is the construction it completes to, named alike in both encodings and alike with the
     * sugar that writes the same construction (§5.5).
     */
    @Test
    void aCompletionInPlaceIsNamedByTheConstructionItIs() {
        sameRule("refined", "{ few: [1 2 3]  many: [1 2 3] }", """
                {"few": [1, 2, 3], "many": [1, 2, 3]}""");
        List<String> messages = jsonDiagnostics("refined", """
                {"few": [1, 2, 3], "many": [1, 2, 3]}""").stream().map(Diagnostic::message).toList();
        assertEquals(2, messages.size(), messages::toString);
        assertTrue(messages.get(0).startsWith("'[int32; 1..2]'"), messages.get(0));
        assertTrue(messages.get(1).startsWith("'[int32; 1..2]'"), messages.get(1));
    }

    // ── §6.1.5 subsumption: `!employee` in text, `$type` in JSON ────────

    @Test
    void aSubtypeSelectedAtAFieldPosition() {
        bothAccept("holder", """
                { who: !employee { name: "Ada"  department: "Engines"  labels: [] }  labels: [] }""", """
                {"who": {"$type": "employee", "name": "Ada", "department": "Engines", "labels": []},\
 "labels": []}""");
    }

    /** Without a tag the value is exactly the position's type -- no structural recovery, in either encoding. */
    @Test
    void anUntaggedSubtypeShapeIsRefusedByBoth() {
        sameRule("holder", """
                { who: { name: "Ada"  department: "Engines"  labels: [] }  labels: [] }""", """
                {"who": {"name": "Ada", "department": "Engines", "labels": []}, "labels": []}""");
    }

    /** The selected type validates in full, so a field it adds and the document omits is still missing. */
    @Test
    void aTaggedSubtypeIsValidatedInFull() {
        sameVerdict("holder", """
                { who: !employee { name: "Ada"  labels: [] }  labels: [] }""", """
                {"who": {"$type": "employee", "name": "Ada", "labels": []}, "labels": []}""");
    }

    // ── §6.4 maps ────────────────────────────────────────────────────────

    @Test
    void aMapEntryValueOfTheWrongShape() {
        sameVerdict("counts", """
                { "a" => { b: 1 } }""", """
                {"a": {"b": 1}}""");
    }

    /** A void entry value where the map admits none: `_` in text, null in JSON, one verdict at one key. */
    @Test
    void aVoidEntryValueWhereValuesAreNotVoidable() {
        sameRule("counts", """
                { "a" => _ }""", """
                {"a": null}""");
    }

    /** A member name the key type's own contract rejects -- §5.1's boundary applied to a key token. */
    @Test
    void aKeyTheContractRejects() {
        sameVerdict("by_date", """
                { "not-a-date" => 12.5 }""", """
                {"not-a-date": 12.5}""");
    }

    /**
     * §6.4: identity is over the key type's value space, so {@code 1} and {@code 1.0} under a {@code number}
     * key are one key in both encodings.
     *
     * <p>What this pins is that the exact tier compares by value and not by scale in both stacks: {@code
     * BigDecimal.equals} tells {@code 1} from {@code 1.0}, so a reader comparing decoded keys with it admits
     * the pair as two keys. It is a parity case rather than a divergence because §6.4 leaves neither encoding
     * room to answer differently.
     */
    @Test
    void twoSpellingsOfOneKey() {
        sameRule("by_number", """
                { 1 => "a"  1.0 => "b" }""", """
                {"1": "a", "1.0": "b"}""");
    }


    /**
     * A compound key takes §6.4's pairs form in JSON and the ordinary map form in text -- genuinely different
     * document shapes -- so the codes must agree and the pointers cannot.
     */
    @Test
    void twoSpellingsOfOneCompoundKey() {
        sameCodes("by_point", """
                { { x: 1  y: 2 } => "a"  { y: 2  x: 1 } => "b" }""", """
                [[{"x": 1, "y": 2}, "a"], [{"y": 2, "x": 1}, "b"]]""");
    }

    @Test
    void aRequiredGroupWithTwoMembersPresent() {
        sameRule("capped", """
                { value: 1  min: 0  max: 9 }""", """
                {"value": 1, "min": 0, "max": 9}""");
    }

    // ── Field groups whose options hold several fields ([TSON-SCHEMA] §5.11) ──

    /** Documents both encodings admit: each option chosen alone, its marked members left out or not. */
    @Test
    void groupOptionsBothEncodingsAdmit() {
        bothAdmit("fragment", "{ include: \"a\" }", "{\"include\": \"a\"}");
        bothAdmit("fragment", "{ type: \"t\" }", "{\"type\": \"t\"}");
        bothAdmit("fragment", "{ name: \"n\"  type: \"t\" }", "{\"name\": \"n\", \"type\": \"t\"}");
        bothAdmit("endpoint", "{}", "{}");
        bothAdmit("endpoint", "{ host: \"h\"  port: 80 }", "{\"host\": \"h\", \"port\": 80}");
        bothAdmit("contact", "{ email: \"e\"  phone: \"p\" }", "{\"email\": \"e\", \"phone\": \"p\"}");
    }

    @Test
    void twoOptionsChosen() {
        sameRule("fragment", """
                { include: "a"  name: "n" }""", """
                {"include": "a", "name": "n"}""");
    }

    @Test
    void noOptionChosenInARequiredGroup() {
        sameRule("fragment", "{}", "{}");
    }

    @Test
    void aChosenOptionMissingAMember() {
        sameRule("endpoint", """
                { port: 80 }""", """
                {"port": 80}""");
    }

    /** Both refusals, the missing member first: each chosen option is judged, then the count. */
    @Test
    void anIncompleteOptionBesideAnother() {
        sameRule("endpoint", """
                { port: 80  socket: "s" }""", """
                {"port": 80, "socket": "s"}""");
    }

    @Test
    void noMemberOfAnAtLeastOneGroup() {
        sameRule("contact", "{}", "{}");
    }

    /**
     * The shared rules' words and code, pinned once here since {@link #sameRule} only compares the two encodings:
     * every group verdict is {@code FIELD_GROUP}, and the count states the group's own rule.
     */
    @Test
    void theGroupRulesSayWhatWasChosenAndWhatIsMissing() {
        assertGroupRule("endpoint", "{\"port\": 80, \"socket\": \"s\"}",
                "'port' chose (host port) on 'endpoint', which needs 'host'",
                "at most one option of (host port | socket) may be chosen for 'endpoint', found 2");
        assertGroupRule("contact", "{}", "at least one of (email | phone) must be present for 'contact'");
        assertGroupRule("fragment", "{}",
                "exactly one option of (include | name? type?) must be chosen for 'fragment', found none");
        assertGroupRule("fragment", "{\"include\": \"a\", \"type\": \"t\"}",
                "exactly one option of (include | name? type?) must be chosen for 'fragment', found 2");
    }

    private static void assertGroupRule(String rootType, String json, String... messages) {
        List<Diagnostic> problems = jsonDiagnostics(rootType, json);
        assertEquals(List.of(messages), problems.stream().map(Diagnostic::message).toList());
        assertTrue(problems.stream().allMatch(d -> d.code() == Diagnostic.Code.FIELD_GROUP), problems::toString);
    }

    private static void bothAdmit(String rootType, String tsonBody, String jsonBody) {
        assertEquals(List.of(), tson(rootType, tsonBody), "TSON refused " + tsonBody);
        assertEquals(List.of(), json(rootType, jsonBody), "JSON refused " + jsonBody);
    }

    // ── A text family's normalization ([TSON-SCHEMA] §5.5) ──

    /** The value is the text in the type's form, so a member, a pin and a key each match it however it is cased. */
    @Test
    void normalizedValuesBothEncodingsAdmit() {
        bothAdmit("encoded", "{ c: Us-Ascii }", "{\"c\": \"Us-Ascii\"}");
        bothAdmit("pinned", "{ h: IDEMPOTENCY-KEY }", "{\"h\": \"IDEMPOTENCY-KEY\"}");
        bothAdmit("headers", "{ Content-Type => \"a\"  Accept => \"b\" }",
                "{\"Content-Type\": \"a\", \"Accept\": \"b\"}");
    }

    @Test
    void twoCasingsOfOneName() {
        sameRule("headers", """
                { Content-Type => "a"  content-type => "b" }""", """
                {"Content-Type": "a", "content-type": "b"}""");
    }

    @Test
    void aPinNoCasingMatches() {
        sameRule("pinned", "{ h: request-id }", "{\"h\": \"request-id\"}");
    }

    /**
     * A JSON tree's node keeps the spelling that arrived, a value's normalized text being what the facets, the
     * keys and the pins judge rather than what the node holds -- as a tree keeps an instant's offset.
     */
    @Test
    void theJsonTreeKeepsTheSpelling() {
        JsonObject json = (JsonObject) jsonTree("encoded", "{\"c\": \"UTF-8\"}");
        assertEquals("\"UTF-8\"", json.get("c").toString());
    }

    /** An enum over a case-folding name type matches a member however it is cased, in both encodings. */
    @Test
    void anEnumMatchesInItsLabelTypesForm() {
        bothAdmit("screened", "{ h: Content-Type }", "{\"h\": \"Content-Type\"}");
        sameRule("screened", "{ h: x-trace }", "{\"h\": \"x-trace\"}");
    }

    /** An ASCII fold admits any casing of an ASCII name and refuses a full-width one, in both encodings. */
    @Test
    void anAsciiFoldInBothEncodings() {
        bothAdmit("fields", "{ Content-Type => \"a\" }", "{\"Content-Type\": \"a\"}");
        sameRule("fields", "{ Content-Type => \"a\"  content-type => \"b\" }",
                "{\"Content-Type\": \"a\", \"content-type\": \"b\"}");
        List<Verdict> fullWidth = tson("fields", "{ \"\uff23ontent-Type\" => \"a\" }");
        assertEquals(List.of(new Verdict(Diagnostic.Code.ATOM_FORM_INVALID, "/\uff23ontent-Type")), fullWidth);
        assertEquals(fullWidth, json("fields", "{\"\uff23ontent-Type\": \"a\"}"));
    }

    // ── A host class of the wrong shape ─────────────────────────────────────────

    public sealed interface Fragment permits Include, Named {
    }

    public record Include(String include) implements Fragment {
    }

    public record Named(String name) implements Fragment {
    }

    private static final String BIND_ID = "https://example.test/parity-bind-1.tn";

    private static final String BIND_SCHEMA = """
            !!id:"https://example.test/parity-bind-1.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema {
              person   => { name: text }
              fragment => { ( include: text | name?: text  type?: text ) }
              small    => { n: int32 }
              pct      => small
              duo      => [text, int32]
              duo_box  => { d: duo }
            }
            """;

    /** Both encodings refuse {@code bound} for {@code entry} when the schema compiles, in one sentence. */
    private static void bothRefuseTheClass(String entry, Class<?> bound, String reason) {
        DataBindContext context = DataBindContext.builder().nameBinder(DataNameBinder.ofMap(Map.of(entry, bound)))
                .registerAtoms(AtomContext.hostTypes()).build();
        ProcessorConfig config = ProcessorConfig.defaults()
                .withSchemaAccess(SchemaAccess.of((SchemaSource) uri -> BIND_SCHEMA));
        Tson tson = Tson.of(config.withDataBindContext(context));
        BindMismatchException fromTson = assertThrows(BindMismatchException.class,
                () -> tson.bindRegistry().get(BIND_ID));
        BindMismatchException fromJson = assertThrows(BindMismatchException.class,
                () -> Json.of(tson.schemaRegistry()).bindRegistry().get(BIND_ID));
        assertEquals(BindMismatchException.class, fromTson.getClass(), fromTson::getMessage);
        assertEquals(fromTson.getMessage(), fromJson.getMessage());
        assertTrue(fromTson.getMessage().contains(reason), fromTson::getMessage);
    }

    public record Small(int n) {
    }

    public record Other(int n) {
    }

    private static DataBindContext binding(String entry, Class<?> bound) {
        return DataBindContext.builder().nameBinder(DataNameBinder.ofMap(Map.of(entry, bound)))
                .registerAtoms(AtomContext.hostTypes()).build();
    }

    private static ProcessorConfig bindConfig() {
        return ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of((SchemaSource) uri -> BIND_SCHEMA));
    }

    /** A {@code Json} over a registry holding {@code BIND_SCHEMA}, linked under {@code context}. */
    private static Json bindJson(DataBindContext context) {
        Tson tson = Tson.of(bindConfig().withDataBindContext(context));
        tson.resolve(BIND_SCHEMA);
        return Json.of(tson.schemaRegistry());
    }

    /** {@code pct}, read in TSON as {@code type} under {@code context}, reporting into {@code problems}. */
    private static Object tsonPct(DataBindContext context, Class<?> type, List<Diagnostic> problems) {
        return Tson.of(bindConfig().withDataBindContext(context)).objectReader().withDiagnostics(problems::add)
                .read("!!import:\"%s\"\n!pct { n: 1 }".formatted(BIND_ID), type);
    }

    /** {@code pct}, read in JSON as {@code type} under {@code context}, reporting into {@code problems}. */
    private static Object jsonPct(DataBindContext context, Class<?> type, List<Diagnostic> problems) {
        return bindJson(context).objectReader().withDiagnostics(problems::add).withSchema(BIND_ID)
                .readAs("{\"n\": 1}", "pct", type);
    }

    /** {@code type} read in TSON as {@code root} under {@code context}, from {@code body}. */
    private static Object tsonRead(DataBindContext context, String root, String body, Class<?> type) {
        return Tson.of(bindConfig().withDataBindContext(context)).objectReader()
                .read("!!import:\"%s\"\n!%s %s".formatted(BIND_ID, root, body), type);
    }

    /** {@code type} read in JSON as {@code root} under {@code context}, from {@code body}. */
    private static Object jsonRead(DataBindContext context, String root, String body, Class<?> type) {
        return bindJson(context).objectReader().withSchema(BIND_ID).readAs(body, root, type);
    }

    @Tuple
    public record Duo(String label, int count) {
    }

    @Tuple
    public record WideDuo(String label, long count) {
    }

    public record DuoBox(WideDuo d) {
    }

    /** A named tuple's name is what a binding map keys on ([TSON-SCHEMA] §8.2), so both read it into that class. */
    @Test
    void aNamedTupleBindsToTheClassItsNameIsBoundToInBoth() {
        DataBindContext context = binding("duo", Duo.class);
        assertEquals(new Duo("a", 3), tsonRead(context, "duo", "[a, 3]", Object.class));
        assertEquals(new Duo("a", 3), jsonRead(context, "duo", "[\"a\", 3]", Object.class));
    }

    /**
     * A tuple's host form is a declared class, as a record's is: read directly with none bound, neither reads a List,
     * and both say so in one sentence, the binding's.
     */
    @Test
    void aNamedTupleReadDirectlyWithNothingBoundRaisesMissingBindingInBoth() {
        DataBindContext context = binding("small", Small.class);
        MissingBindingException fromTson = assertThrows(MissingBindingException.class,
                () -> tsonRead(context, "duo", "[a, 3]", Object.class));
        MissingBindingException fromJson = assertThrows(MissingBindingException.class,
                () -> jsonRead(context, "duo", "[\"a\", 3]", Object.class));
        assertEquals("no bound Java class for 'duo': nothing in this bind context resolves that schema type name. "
                + "Map it (ProcessorConfig.withDataBindContext) or give the context a DataNameBinder that can find it "
                + "-- 'duo' is not bound: the binding map holds [small]", fromTson.getMessage());
        assertEquals(fromTson.getMessage(), fromJson.getMessage());
    }

    /** A component declaring a tuple class binds the tuple to it, whichever class the tuple's name is bound to. */
    @Test
    void aNamedTupleAtAComponentBindsTheComponentsClassInBoth() {
        DataBindContext context = DataBindContext.builder()
                .nameBinder(DataNameBinder.ofMap(Map.of("duo", Duo.class, "duo_box", DuoBox.class)))
                .registerAtoms(AtomContext.hostTypes()).build();
        DuoBox box = new DuoBox(new WideDuo("a", 3L));
        assertEquals(box, tsonRead(context, "duo_box", "{ d: [a, 3] }", DuoBox.class));
        assertEquals(box, jsonRead(context, "duo_box", "{\"d\": [\"a\", 3]}", DuoBox.class));
    }

    /**
     * {@code small} has a source position, so it binds under its own name only: an alias naming it never redirects
     * its binding, and a binding map naming only the alias binds nothing, in either encoding.
     */
    @Test
    void anAliasOfADeclaredEntryRedirectsNoBindingInBoth() {
        DataBindContext context = binding("pct", Small.class);
        assertThrows(MissingBindingException.class, () -> tsonPct(context, Object.class, new ArrayList<>()));
        assertThrows(MissingBindingException.class, () -> jsonPct(context, Object.class, new ArrayList<>()));
    }

    /**
     * A root written as an alias asks the binder for the entry it denotes, as its reader does, so a class the caller
     * cannot hold is refused before the value is read, in both encodings.
     */
    @Test
    void aRootWrittenAsAnAliasIsAskedForTheClassItsEntryBindsInBoth() {
        DataBindContext context = binding("small", Small.class);
        List<Diagnostic> fromTson = new ArrayList<>();
        List<Diagnostic> fromJson = new ArrayList<>();
        assertEquals(new Small(1), tsonPct(context, Small.class, new ArrayList<>()));
        assertEquals(new Small(1), jsonPct(context, Small.class, new ArrayList<>()));
        tsonPct(context, Other.class, fromTson);
        jsonPct(context, Other.class, fromJson);
        for (List<Diagnostic> problems : List.of(fromTson, fromJson)) {
            assertEquals(1, problems.size(), problems::toString);
            assertEquals(Diagnostic.Code.TYPE_MISMATCH, problems.getFirst().code(), problems::toString);
            assertTrue(problems.getFirst().message().contains("binds to " + Small.class.getName()), problems::toString);
        }
    }

    /**
     * Each encoding's bind compile answers the binding its readers were built from, and the two answer alike; a tree
     * compile binds nothing, and says so rather than answering that nothing is bound.
     */
    @Test
    void bothCompiledSchemasAnswerTheBindingTheirReadsBindBy() {
        DataBindContext context = binding("small", Small.class);
        Tson tson = Tson.of(bindConfig().withDataBindContext(context));
        TsonCompiledSchema compiled = tson.bindRegistry().get(BIND_ID);
        JsonCompiledSchema json = JsonCompiledSchemaRegistry.bind(tson.schemaRegistry()).get(BIND_ID).orElseThrow();

        assertEquals(Small.class, compiled.binding("pct").orElseThrow().dataClass().typeClass());
        assertEquals(Small.class, json.binding("pct").orElseThrow().dataClass().typeClass());
        assertTrue(compiled.binding("person").isEmpty());
        assertTrue(json.binding("person").isEmpty());
        IllegalStateException tsonTree = assertThrows(IllegalStateException.class,
                () -> tson.treeRegistry().get(BIND_ID).binding("pct"));
        IllegalStateException jsonTree = assertThrows(IllegalStateException.class,
                () -> JsonCompiledSchemaRegistry.tree(tson.schemaRegistry()).get(BIND_ID).orElseThrow().binding("pct"));
        assertEquals("the schema " + BIND_ID + " was compiled for trees, so it binds no class: ask a schema a bind "
                + "registry compiled", tsonTree.getMessage());
        assertEquals(tsonTree.getMessage(), jsonTree.getMessage());
    }

    @Test
    void aRecordBoundToAClassThatIsNoRecordFailsTheCompileInBoth() {
        bothRefuseTheClass("person", String.class, "is not record-shaped");
    }

    @Test
    void aLabelledChoiceNearMissFailsTheCompileInBoth() {
        bothRefuseTheClass("fragment", Fragment.class, "an option of its group holds several fields");
    }

    // ── One registry, one config: what a schema is linked under is what both encodings bind under ──

    private static final String KERNEL_ID = "https://example.test/parity-kernel-1.tn";

    private static final String KERNEL_SCHEMA = """
            !!id:"https://example.test/parity-kernel-1.tn"
            !!import:"https://tson.io/2026/40/m/meta.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema {
              holder      => { t: meta.type_ref  tt: unicode.text_type }
              header_name => !unicode.identifier_type { continue_add: "-" }
              headers     => !meta.namespace { key_type: header_name  value_type: text }
              request     => { headers: headers }
            }
            """;

    public record Holder(TypeRef t, TextType tt) {
    }

    public record Request(Namespace<String> headers) {
    }

    /** {@code KERNEL_SCHEMA}, linked under a context binding {@code holder} and {@code request} to this test's records. */
    private static Tson kernelTson() {
        Tson tson = Tson.of(ProcessorConfig.defaults().withDataBindContext(DataBindContext.builder()
                .nameBinder(DataNameBinder.ofMap(Map.of("holder", Holder.class, "request", Request.class)))
                .registerAtoms(AtomContext.hostTypes()).build()));
        tson.resolve(KERNEL_SCHEMA);
        return tson;
    }

    /**
     * A schema importing the kernel compiles to bind under the registry's context, the schema model's names composed
     * over the consumer's, in both encodings: a kernel-typed field binds the schema model's class, and a field typed
     * by a namespace type binds a {@code Namespace} naming it.
     */
    @Test
    void aKernelNameBindsToTheSchemaModelInBoth() {
        Tson tson = kernelTson();
        Json json = Json.of(tson.schemaRegistry());
        Holder holder = new Holder(TypeRef.of("int32"), new TextType(Optional.of(1L), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Normalization.NONE));

        assertEquals(holder, tson.objectReader().read("!!import:\"%s\"\n!holder { t: int32  tt: { min_length: 1 } }"
                .formatted(KERNEL_ID), Holder.class));
        assertEquals(holder, json.objectReader().withSchema(KERNEL_ID).readAs("""
                {"t": "int32", "tt": {"min_length": 1}}""", "holder", Holder.class));
        Request request = tson.objectReader().read("!!import:\"%s\"\n!request { headers: { accept => \"text/plain\" } }"
                .formatted(KERNEL_ID), Request.class);
        assertEquals(new Namespace<>("headers", AnnotatedMap.of(Map.of("accept", "text/plain"))), request.headers());
        assertEquals(request, json.objectReader().withSchema(KERNEL_ID).readAs("""
                {"headers": {"accept": "text/plain"}}""", "request", Request.class));
    }

    private static final String HELD_ID = "https://example.test/parity-held-1.tn";

    private static final String HELD_SCHEMA = """
            !!id:"https://example.test/parity-held-1.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema {
              order => { id: text }
              o1    => !order { id: A-1 }
              small => { n: int32 }
            }
            """;

    /**
     * {@code o1} is a value of {@code order}, which no class binds, so the registry holds it as a tree: the schema
     * validates and reads to a tree in both encodings, and both bind compiles refuse it, in one sentence at the entry.
     */
    @Test
    void aTreeHeldValueEntryIsRefusedByBothBindCompiles() {
        Tson tson = Tson.of(ProcessorConfig.defaults().withDataBindContext(binding("small", Small.class)));
        tson.resolve(HELD_SCHEMA);
        Json json = Json.of(tson.schemaRegistry());
        List<Diagnostic> fromTson = new ArrayList<>();
        List<Diagnostic> fromJson = new ArrayList<>();

        assertEquals(List.of(), json.validate("{\"n\": 1}", HELD_ID, "small"));
        MissingBindingException thrown = assertThrows(MissingBindingException.class,
                () -> tson.bindRegistry().get(HELD_ID));
        assertEquals(thrown.getMessage(), assertThrows(MissingBindingException.class,
                () -> json.bindRegistry().get(HELD_ID)).getMessage());
        tson.objectReader().withDiagnostics(fromTson::add).read("!!import:\"%s\"\n!small { n: 1 }".formatted(HELD_ID),
                Small.class);
        json.objectReader().withDiagnostics(fromJson::add).withSchema(HELD_ID).readAs("{\"n\": 1}", "small",
                Small.class);

        assertEquals(1, fromTson.size(), fromTson::toString);
        assertEquals(Diagnostic.Code.BIND_MISMATCH, fromTson.getFirst().code());
        assertEquals(Optional.of("/o1"), fromTson.getFirst().schemaPointer());
        assertEquals(fromTson, fromJson);
    }

    // ── Agreement: one verdict by schema type, at one moment, in both encodings ──

    private static final String AGREE_ID = "https://example.test/parity-agree-1.tn";

    private static final String AGREE_SCHEMA = """
            !!id:"https://example.test/parity-agree-1.tn"
            !!import:"https://tson.io/2026/40/m/meta.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema {
              point    => { x: int32  y: int32 }
              pt       => point
              order    => { id: text }
              ranked   => !meta.map { key_type: text  value_type: int32  ordered: true }
              duo      => [text, int32]
              page     => <T> { items: [T] }
              node     => { v: int32  next?: node }
              a_int    => { f: int32 }
              a_text   => { f: text }
              a_vint   => { f: int32? }
              a_void   => { f?: void }
              r_int    => { f: [int32] }
              r_vint   => { f: [int32?] }
              r_nest   => { f: [[text]] }
              m_int    => { f: { text => int32 } }
              m_ord    => { f: ranked }
              t_in     => { f: [text, int32] }
              t_vin    => { f: [text, int32?] }
              c_fixed  => { n: int32  k?: text = "x" }
              c_rec    => { f: pt }
              c_inpl   => { f: page<text> }
              k_tref   => { f: meta.type_ref }
              k_ref    => { f: meta.ref<order> }
              d_dep    => { kind: meta.type_ref  v?: kind! }
            }
            """;

    public record AgreeInt(int f) {
    }

    public record AgreeLong(long f) {
    }

    public record AgreeUuid(java.util.UUID f) {
    }

    public record AgreeList(List<Integer> f) {
    }

    public record AgreeAnnotated(io.ltr8.annotation.Annotated<Integer> f) {
    }

    public record AgreeAnnotatedList(List<io.ltr8.annotation.Annotated<Integer>> f) {
    }

    public record AgreeAnnotatedValues(Map<String, io.ltr8.annotation.Annotated<Integer>> f) {
    }

    public record AgreeTypeRef(TypeRef f) {
    }

    public record AgreeValueRef(io.ltr8.tson.schema.meta.ValueRef<?> f) {
    }

    public record AgreeTypeExpr(io.ltr8.tson.schema.meta.TypeExpr f) {
    }

    public record AgreeInts(int[] f) {
    }

    public record AgreeUuids(List<java.util.UUID> f) {
    }

    public record AgreeFlat(List<String> f) {
    }

    public record AgreeMap(Map<String, Integer> f) {
    }

    public record AgreeIntKeys(Map<Integer, Integer> f) {
    }

    public record AgreeNamespace(Namespace<String> f) {
    }

    @io.ltr8.annotation.Tuple
    public record AgreeTrio(String a, int b, int c) {
    }

    @io.ltr8.annotation.Tuple
    public record AgreeDuo(String a, int b) {
    }

    @io.ltr8.annotation.Tuple
    public record AgreeUuidDuo(String a, java.util.UUID b) {
    }

    public record AgreeTrioAt(AgreeTrio f) {
    }

    public record AgreeDuoAt(AgreeDuo f) {
    }

    public record AgreeUuidDuoAt(AgreeUuidDuo f) {
    }

    public record AgreePoint(int x, int y) {
    }

    public record AgreeOrder(String id) {
    }

    public record AgreeOrderAt(AgreeOrder f) {
    }

    public record AgreeRenamed(int m) {
    }

    public record AgreePage(List<Integer> items) {
    }

    public record AgreePageAt(AgreePage f) {
    }

    public record AgreeStringAt(String f) {
    }

    public record AgreeNode(int v, AgreePoint next) {
    }

    public record AgreeDependent(TypeRef kind, String v) {
    }

    /**
     * Where an encoding gives its verdict on {@code entry} bound to a class: the compile's refusal, or what a read of
     * a document builds, where one is given.
     */
    private record Agreed(String refusal, Object read) {
    }

    private static DataBindContext agreeBinding(String entry, Class<?> type, Map<String, Class<?>> extra) {
        Map<String, Class<?>> bound = new java.util.HashMap<>(extra);
        bound.put(entry, type);
        return DataBindContext.builder().nameBinder(DataNameBinder.ofMap(bound))
                .registerAtoms(AtomContext.hostTypes()).build();
    }

    private static Agreed tsonAgreed(String entry, Class<?> type, Map<String, Class<?>> extra, String body) {
        Tson tson = Tson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of((SchemaSource) uri ->
                AGREE_SCHEMA)).withDataBindContext(agreeBinding(entry, type, extra)));
        try {
            tson.bindRegistry().get(AGREE_ID);
        } catch (BindMismatchException e) {
            return new Agreed(e.getMessage(), null);
        }
        return new Agreed(null, body == null ? null : tson.objectReader().read("!!import:\"%s\"\n!%s %s"
                .formatted(AGREE_ID, entry, body), Object.class));
    }

    private static Agreed jsonAgreed(String entry, Class<?> type, Map<String, Class<?>> extra, String body) {
        Tson tson = Tson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of((SchemaSource) uri ->
                AGREE_SCHEMA)).withDataBindContext(agreeBinding(entry, type, extra)));
        tson.resolve(AGREE_SCHEMA);
        Json json = Json.of(tson.schemaRegistry());
        try {
            json.bindRegistry().get(AGREE_ID);
        } catch (BindMismatchException e) {
            return new Agreed(e.getMessage(), null);
        }
        return new Agreed(null, body == null ? null
                : json.objectReader().withSchema(AGREE_ID).readAs(body, entry, Object.class));
    }

    /**
     * Both encodings give one verdict for {@code entry} bound to {@code type}, at one moment: the compile refuses the
     * class in one sentence, or both compile and read the document to one value.
     */
    private static Agreed sameAgreement(String entry, Class<?> type, Map<String, Class<?>> extra, String tsonBody,
                                        String jsonBody) {
        Agreed fromTson = tsonAgreed(entry, type, extra, tsonBody);
        assertEquals(fromTson, jsonAgreed(entry, type, extra, jsonBody));
        return fromTson;
    }

    private static void sameRefusal(String entry, Class<?> type, Map<String, Class<?>> extra, String reason) {
        Agreed agreed = sameAgreement(entry, type, extra, null, null);
        assertTrue(agreed.refusal() != null && agreed.refusal().contains(reason), agreed::toString);
    }

    private static void sameRefusal(String entry, Class<?> type, String reason) {
        sameRefusal(entry, type, Map.of(), reason);
    }

    @Test
    void anAtomIsOneVerdictInBoth() {
        assertEquals(new AgreeLong(1), sameAgreement("a_int", AgreeLong.class, Map.of(), "{ f: 1 }", "{\"f\": 1}")
                .read());
        sameRefusal("a_int", AgreeUuid.class, "field 'f' cannot produce java.util.UUID, which is what component 'f' "
                + "binds");
        sameRefusal("a_int", AgreeList.class, "field 'f' is an atom, and component 'f' binds java.util.List "
                + "structurally -- register it as an atom");
        sameRefusal("a_vint", AgreeInt.class, "field 'f' is voidable, and component 'f' binds int, which has no null "
                + "to hold it");
    }

    /**
     * An annotated box binds in both, filled empty where the encoding has no annotation channel ([TSON-JSON] §4.3):
     * at a field, an element and a map's value.
     */
    @Test
    void anAnnotatedBoxBindsInBoth() {
        io.ltr8.annotation.Annotated<Integer> one = io.ltr8.annotation.Annotated.of(1);
        assertEquals(new AgreeAnnotated(one), sameAgreement("a_int", AgreeAnnotated.class, Map.of(), "{ f: 1 }",
                "{\"f\": 1}").read());
        assertEquals(new AgreeAnnotatedList(List.of(one)), sameAgreement("r_int", AgreeAnnotatedList.class, Map.of(),
                "{ f: [1] }", "{\"f\": [1]}").read());
        assertEquals(new AgreeAnnotatedValues(Map.of("a", one)), sameAgreement("m_int", AgreeAnnotatedValues.class,
                Map.of(), "{ f: { a => 1 } }", "{\"f\": {\"a\": 1}}").read());
    }

    @Test
    void anArrayIsOneVerdictInBoth() {
        sameRefusal("r_vint", AgreeInts.class, "field 'f' admits void elements, and component 'f' binds int[], which "
                + "has no null to hold one");
        sameRefusal("r_int", AgreeUuids.class, "field 'f''s element cannot produce java.util.UUID, which is what "
                + "List's element binds");
        sameRefusal("r_nest", AgreeFlat.class, "field 'f''s element is an array, and List's element binds "
                + "java.lang.String");
    }

    @Test
    void aMapIsOneVerdictInBoth() {
        sameRefusal("m_ord", AgreeMap.class, "field 'f' is an ordered map, and component 'f' binds java.util.Map, "
                + "which does not keep insertion order -- declare a SequencedMap");
        sameRefusal("m_int", AgreeIntKeys.class, "field 'f''s key cannot produce java.lang.Integer, which is what "
                + "Map's key binds");
        sameRefusal("m_int", AgreeNamespace.class, "field 'f' is a map that is no namespace");
    }

    @Test
    void aTupleIsOneVerdictInBoth() {
        sameRefusal("t_in", AgreeTrioAt.class, "field 'f' is a tuple, and component 'f' binds " + AgreeTrio.class
                .getName() + ": it has 2 positions, and AgreeTrio has 3");
        sameRefusal("t_vin", AgreeDuoAt.class, "position 1 is voidable, and int has no null to hold a void value");
        sameRefusal("t_in", AgreeUuidDuoAt.class, "field 'f''s position 1 cannot produce java.util.UUID");
        sameRefusal("duo", AgreeTrio.class, "'duo' and " + AgreeTrio.class.getName() + " do not agree: it has 2 "
                + "positions, and AgreeTrio has 3");
    }

    @Test
    void aRecordIsOneVerdictInBoth() {
        sameRefusal("c_fixed", AgreeRenamed.class, "do not agree: no component for field 'n'; component 'm' is filled "
                + "by no field, so it reaches the constructor as null on every document -- annotate it @Unbound if "
                + "the class means to own it. Bind the class the schema describes");
        sameRefusal("c_rec", AgreeOrderAt.class, Map.of("point", AgreePoint.class), "field 'f' binds "
                + AgreePoint.class.getName() + ", which component 'f' (" + AgreeOrder.class.getName() + ") cannot hold");
    }

    @Test
    void aRecordWrittenInPlaceIsOneVerdictInBoth() {
        sameRefusal("c_inpl", AgreeStringAt.class, "field 'f' is a record written in place, and component 'f' binds "
                + "java.lang.String, which is not a record class");
        sameRefusal("c_inpl", AgreePageAt.class, "'page<text>' and " + AgreePage.class.getName() + " do not agree: "
                + "field 'items''s element cannot produce java.lang.Integer");
    }

    @Test
    void aReferenceOrKindSlotIsOneVerdictInBoth() {
        sameRefusal("k_tref", AgreeValueRef.class, "field 'f' holds a type's name, and component 'f' binds a ValueRef "
                + "-- declare it TypeRef");
        sameRefusal("k_ref", AgreeTypeRef.class, "field 'f' holds a value by name (meta.ref<order>), and component "
                + "'f' holds a TypeRef -- a value is no type");
        sameRefusal("c_rec", AgreeTypeRef.class, Map.of("point", AgreePoint.class), "field 'f' is not a reference, "
                + "and component 'f' holds a TypeRef");
        assertEquals(new AgreeTypeRef(TypeRef.of("int32")), sameAgreement("k_tref", AgreeTypeRef.class, Map.of(),
                "{ f: int32 }", "{\"f\": \"int32\"}").read());
    }

    @Test
    void aDependentFieldIsOneVerdictInBoth() {
        sameRefusal("d_dep", AgreeDependent.class, "field 'v' is a dependent field, whose type its sibling's value "
                + "names per instance, and component 'v' holds a String -- declare it Object");
    }

    /** A field of a record's own type is judged at compile like any record position, in both. */
    @Test
    void aRecursivePositionIsOneVerdictInBoth() {
        sameRefusal("node", AgreeNode.class, Map.of("point", AgreePoint.class), "field 'next' binds "
                + AgreeNode.class.getName() + ", which component 'next' (" + AgreePoint.class.getName()
                + ") cannot hold");
    }

    /**
     * Where the encodings answer differently and no rule says which is right, the verdict makes no claim and each keeps
     * its own answer -- pinned here so a ruling has a test to turn into a parity case.
     */
    @Test
    void theDivergencesNoRuleSettlesAreEachEncodingsOwn() {
        String refused = "is not a reference, and component 'f' holds a TypeRef";
        assertTrue(tsonAgreed("a_void", AgreeTypeRef.class, Map.of(), "{ }").refusal().contains(refused));
        assertEquals(new Agreed(null, new AgreeTypeRef(null)), jsonAgreed("a_void", AgreeTypeRef.class, Map.of(),
                "{}"));

        assertTrue(tsonAgreed("a_text", AgreeTypeRef.class, Map.of(), "{ f: abc }").refusal().contains(refused));
        assertEquals(new Agreed(null, new AgreeTypeRef(TypeRef.of("abc"))), jsonAgreed("a_text", AgreeTypeRef.class,
                Map.of(), "{\"f\": \"abc\"}"));

        assertTrue(tsonAgreed("c_rec", AgreeTypeRef.class, Map.of(), null).refusal().contains(refused));
        assertEquals(new Agreed(null, null), jsonAgreed("c_rec", AgreeTypeRef.class, Map.of(), null));

        assertEquals(new Agreed(null, new AgreeTypeExpr(TypeRef.of("int32"))), tsonAgreed("k_tref",
                AgreeTypeExpr.class, Map.of(), "{ f: int32 }"));
        assertTrue(jsonAgreed("k_tref", AgreeTypeExpr.class, Map.of(), null).refusal().contains("field 'f' is an "
                + "atom, and component 'f' binds io.ltr8.tson.schema.meta.TypeExpr structurally"));

        assertEquals(new Agreed(null, null), tsonAgreed("duo", AgreeUuidDuo.class, Map.of(), null));
        assertTrue(jsonAgreed("duo", AgreeUuidDuo.class, Map.of(), null).refusal().contains("'duo''s position 1 "
                + "cannot produce java.util.UUID"));
    }
}
