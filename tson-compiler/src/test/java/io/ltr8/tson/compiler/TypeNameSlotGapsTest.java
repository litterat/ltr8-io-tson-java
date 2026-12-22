package io.ltr8.tson.compiler;

import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.compiler.consumer.GapOp;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.ValueEntry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Names in a namespace value at the slots tson-java-http's vocabulary schema ({@code meta-http.tn}) uses, each judged
 * by its slot's declared type.
 *
 * <ol>
 *   <li>An application at a type-name slot of a value body is refused, naming the declaration to write: the slot
 *       holds a name, and an application is none.
 *   <li>A slot that only the subtype the value's tag selected declares, below a record family base, is judged by
 *       its declared type ({@code SubtypeBehindFieldTest} has the same one record field further down).
 *   <li>A slot's pointer writes the key for a map key that carries annotations.
 * </ol>
 */
class TypeNameSlotGapsTest {

    private static final String META = "https://example.test/gap-meta.tn";

    private static final Map<String, String> DOCUMENTS = new LinkedHashMap<>();

    static {
        DOCUMENTS.put(META, """
                !!id:"https://example.test/gap-meta.tn"
                !!import:"https://tson.io/2027/41/m/numeric.tn"
                !schema {
                  gap_status        => !numeric.integer_type { min: 100  max: 599 }
                  gap_reply         => { status: gap_status  body: meta.type_ref }
                  gap_operation     => { request: meta.type_ref  replies?: [gap_reply] }
                  gap_operations    => !meta.namespace { key_type: meta.identifier  value_type: gap_operation }
                  gap_endpoint      => { status?: gap_status ~ 200 }
                  gap_op            => gap_endpoint & { request: meta.type_ref }
                  gap_api           => !meta.namespace { key_type: meta.identifier  value_type: gap_endpoint }
                  gap_replies       => !meta.namespace { key_type: meta.identifier  value_type: gap_reply }
                }
                """);
    }

    private static final SchemaSource SOURCE = uri -> {
        for (Map.Entry<String, String> document : DOCUMENTS.entrySet()) {
            if (SchemaReference.parse(uri).sameDocument(SchemaReference.parse(document.getKey()))) {
                return document.getValue();
            }
        }
        throw new IllegalStateException("unexpected fetch: " + uri);
    };

    private static final DataNameBinder HOSTS =
            new DataNameBinder.DefaultDataNameBinder(Set.of("io.ltr8.tson.compiler.consumer"), Map.of());

    private static TsonCompiledVocabularyRegistry registry() {
        return TsonCompiledVocabularyRegistry.withStandardLibrary(SchemaModelNameBinder.contextExtendedWith(HOSTS), SOURCE);
    }

    /** A schema under the meta above declaring {@code order}, the parametric record {@code box}, and {@code more}. */
    private static String schema(String label, String more) {
        String id = "https://example.test/gap-" + label + ".tn";
        DOCUMENTS.put(id, """
                !!id:"%s"
                !!import:"https://example.test/gap-meta.tn"
                !!import:"https://tson.io/2027/41/m/core.tn"
                !schema {
                  order => { sku: text }
                  box   => <T> { v: T }
                  other => !gap_operations { o => { request: order } }
                  %s
                }
                """.formatted(id, more));
        return id;
    }

    private static List<Diagnostic> problems(String id) {
        List<Diagnostic> problems = new ArrayList<>();
        registry().resolveLinked(id, problems::add);
        return problems;
    }

    private static void refused(String id, String... expected) {
        List<Diagnostic> problems = problems(id);
        assertEquals(1, problems.size(), problems.toString());
        Diagnostic only = problems.getFirst();
        assertEquals(Diagnostic.Code.SCHEMA_ERROR, only.code(), only.toString());
        for (String fragment : expected) {
            assertTrue(only.message().contains(fragment), "expected '" + fragment + "' in: " + only.message());
        }
    }

    // ── 1. An application at a kind-typed slot ──────────────────────────────────────────────────────────

    /** The bare form is judged: an undeclared name is refused at the slot, as no type declared. */
    @Test
    void baselineABareNameAtAKindSlotIsJudged() {
        refused(schema("bare", "op => !gap_operations { o => { request: no_such } }"), "/o/request", "'no_such'",
                "no type declared");
    }

    /**
     * A kind-typed slot holds the name of a type, and a value carries no argument list ([TSON-DATA] §7.2.5): an
     * application is a syntax error, sound or not.
     */
    @Test
    void anApplicationAtAKindSlotDoesNotParse() {
        for (String application : List.of("box<order>", "box<no_such>", "no_box<order>", "box<order order>",
                "box< other >")) {
            doesNotParse(schema("applied-" + application.hashCode(),
                    "op => !gap_operations { o => { request: " + application + " } }"));
        }
    }

    /** The same one level down, in a record value inside the body. */
    @Test
    void anApplicationInANestedRecordDoesNotParse() {
        doesNotParse(schema("nested", """
                op => !gap_operations { o => {
                  request: order
                  replies: [ { status: 200  body: box<no_such> } ]
                } }"""));
    }

    private static void doesNotParse(String id) {
        List<Diagnostic> problems = problems(id);
        assertEquals(1, problems.size(), problems.toString());
        assertEquals(Diagnostic.Code.VALIDATION_ERROR, problems.getFirst().code(), problems.toString());
    }

    /** The alias gives the application an entry, and the bare name then names it and is judged. */
    @Test
    void anAliasNamesTheApplicationAtAKindSlot() {
        assertEquals(List.of(), problems(schema("alias", """
                order_box => box<order>
                op => !gap_operations { o => { request: order_box } }""")));
        refused(schema("alias-bad", """
                bad_box => box<no_such>
                op => !gap_operations { o => { request: bad_box } }"""), "'no_such'");
    }

    // ── 2. A slot a tagged subtype declares ──────────────────────────────────────────────────────────────

    /**
     * The namespace's value type is the base; the value is the subtype its tag names, which declares {@code request}.
     */
    @Test
    void aSlotOnATaggedSubtypeResolves() {
        String id = schema("family", "api => !gap_api { GET => !gap_op { request: order } }");
        assertEquals(List.of(), problems(id));
        Namespace<?> api = assertInstanceOf(Namespace.class,
                valueOf(registry().resolveLinked(id).entries().get("api")));
        assertEquals("order", assertInstanceOf(GapOp.class, api.get("GET")).request().name());
    }

    @Test
    void anUndeclaredNameOnATaggedSubtypeIsRefused() {
        refused(schema("family-bad", "api => !gap_api { GET => !gap_op { request: no_such } }"),
                "/GET/request", "'no_such'");
    }

    // ── 3. The pointer through an annotated key ──────────────────────────────────────────────────────────

    @Test
    void baselineAPlainKeyIsWrittenInThePointer() {
        refused(schema("key", "r => !gap_replies { ok => { status: 200  body: no_such } }"), "/ok/body");
    }

    @Test
    void anAnnotatedKeyIsWrittenInThePointer() {
        refused(schema("annotated-key",
                "r => !gap_replies { @doc:\"the success reply\" ok => { status: 200  body: no_such } }"), "/ok/body");
    }

    /** A value entry's value. */
    private static Object valueOf(Object entry) {
        return ((ValueEntry) entry).value();
    }
}
