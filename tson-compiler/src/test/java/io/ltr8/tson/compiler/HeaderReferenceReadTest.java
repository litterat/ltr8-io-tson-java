package io.ltr8.tson.compiler;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.DiagnosticsCollector;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.bind.DataBindContext;
import io.ltr8.tson.compiler.config.ResolverBindContext;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.bundled.BundledLibraries;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A data document's {@code !!id} and {@code !!import}s are schema references ([TSON-DATA] §2.2.1), judged alike on
 * every read through both facades, schemaless included, each refusal at its own argument.
 */
class HeaderReferenceReadTest {

    public record Point(long x) {
    }

    private static final String SCHEMA_ID = "https://example.test/header.tn";
    private static final String SCHEMA = """
            !!id:"https://example.test/header.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              point => { x: int64 }
            }
            """;

    private static final String NO_IRI = "not a uri";
    private static final String NO_PIN = "https://example.test/header.tn?v=1";

    private static final DataBindContext POINT = ResolverBindContext.registerAbsent(DataBindContext.builder()
            .nameBinder(name -> "point".equals(name) ? Point.class : BundledLibraries.MODEL_BINDER.resolve(name)),
            BundledLibraries.LIBRARIES)
            .build();

    private static TsonCompiledVocabularyRegistry core() {
        return core(BundledLibraries.schemaModelContext());
    }

    private static TsonCompiledVocabularyRegistry core(DataBindContext context) {
        SchemaSource source = uri -> {
            if (SchemaReference.parse(uri).sameDocument(SchemaReference.parse(SCHEMA_ID))) {
                return SCHEMA;
            }
            throw new IllegalStateException("unexpected fetch: " + uri);
        };
        return BundledLibraries.registry(context, source);
    }

    private static Diagnostic refusal(Diagnostic d, String reference, Position at) {
        assertEquals(Diagnostic.Code.SCHEMA_ERROR, d.code());
        assertEquals(reference, d.actual());
        assertEquals(Optional.of(at), d.dataPosition());
        assertTrue(d.message().startsWith("'" + reference + "' "), d.message());
        assertTrue(d.message().endsWith("-- it is no schema reference ([TSON-DATA] §2.2.1)"), d.message());
        return d;
    }

    private static Diagnostic only(DiagnosticsCollector problems) {
        assertEquals(1, problems.diagnostics().size(), problems.diagnostics()::toString);
        return problems.diagnostics().getFirst();
    }

    @Test
    void aSchemalessTreeReadRefusesAnIdThatIsNoReference() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();

        assertNull(BundledLibraries.treeReader().withDiagnostics(problems).read("!!id:\"" + NO_IRI + "\"\n{ x: 1 }"));
        refusal(only(problems), NO_IRI, new Position(1, 6, 5));
    }

    @Test
    void aSchemalessTreeReadRefusesAnIdWithAQueryThatIsNoPin() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();

        assertNull(BundledLibraries.treeReader().withDiagnostics(problems)
                .readDocument("!!id:\"" + NO_PIN + "\"\n{ x: 1 }"));
        refusal(only(problems), NO_PIN, new Position(1, 6, 5));
    }

    @Test
    void aReadWithoutTheSchemaStillRefusesAnImportThatIsNoReference() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        TsonTreeReader reader = new TsonTreeReader(TsonCompiledSchemaRegistry.tree(core())).withDiagnostics(problems);

        assertNull(reader.readWithoutSchema("!!import:\"" + NO_IRI + "\"\n!point { x: 1 }"));
        refusal(only(problems), NO_IRI, new Position(1, 10, 9));
    }

    @Test
    void eachRefusedReferenceIsReportedAtItsOwnDirective() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        TsonTreeReader reader = new TsonTreeReader(TsonCompiledSchemaRegistry.tree(core())).withDiagnostics(problems);

        assertNull(reader.read("!!id:\"" + NO_IRI + "\"\n!!import:\"" + NO_PIN + "\"\n!point { x: 1 }"));
        assertEquals(2, problems.diagnostics().size(), problems.diagnostics()::toString);
        refusal(problems.diagnostics().get(0), NO_IRI, new Position(1, 6, 5));
        refusal(problems.diagnostics().get(1), NO_PIN, new Position(2, 10, 26));
    }

    @Test
    void aSchemaDrivenTreeReadRefusesAnIdThatIsNoReference() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        TsonTreeReader reader = new TsonTreeReader(TsonCompiledSchemaRegistry.tree(core())).withDiagnostics(problems);

        assertNull(reader.read("!!id:\"" + NO_IRI + "\"\n!!import:\"" + SCHEMA_ID + "\"\n!point { x: 1 }"));
        refusal(only(problems), NO_IRI, new Position(1, 6, 5));
    }

    @Test
    void anIdInAnySpellingOfItsIdentityReads() {
        TsonTreeReader reader = new TsonTreeReader(TsonCompiledSchemaRegistry.tree(core()));

        TsonValue value = reader.read("!!id:\"https://Example.COM/x.tn\"\n!!import:\"" + SCHEMA_ID + "\"\n!point { x: 1 }");
        assertEquals(1, value.get("x").asInt().orElseThrow());
    }

    @Test
    void readAsJudgesTheHeaderItOverrides() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        TsonTreeReader reader = new TsonTreeReader(TsonCompiledSchemaRegistry.tree(core()))
                .withSchema(SCHEMA_ID).withDiagnostics(problems);

        assertNull(reader.readAs("!!import:\"" + NO_PIN + "\"\n{ x: 1 }", "point"));
        refusal(only(problems), NO_PIN, new Position(1, 10, 9));
    }

    @Test
    void aPeekedTreeReadRefusesAnIdThatIsNoReference() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();

        assertNull(BundledLibraries.treeReader().withDiagnostics(problems)
                .read(TsonDocumentPeek.of("!!id:\"" + NO_IRI + "\"\n{ x: 1 }")));
        refusal(only(problems), NO_IRI, new Position(1, 6, 5));
    }

    @Test
    void aReferenceLongerThanThisProcessorReadsIsALimitRefusalAtItsDirective() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        String longest = "https://example.test/" + "a".repeat(8_192) + ".tn";

        assertNull(BundledLibraries.treeReader().withDiagnostics(problems).read("!!id:\"" + longest + "\"\n{ x: 1 }"));
        Diagnostic limit = only(problems);
        assertEquals(Diagnostic.Code.LIMIT_EXCEEDED, limit.code());
        assertEquals(Optional.of(new Position(1, 6, 5)), limit.dataPosition());
    }

    @Test
    void aSchemalessObjectReadRefusesAnIdThatIsNoReference() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();

        assertNull(BundledLibraries.objectReader().withDiagnostics(problems)
                .read("!!id:\"" + NO_IRI + "\"\n{ x: 1 }", Point.class));
        refusal(only(problems), NO_IRI, new Position(1, 6, 5));
    }

    @Test
    void aSchemaDrivenObjectReadRefusesAnImportThatIsNoReferenceBeforeLookingTheSchemaUp() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        TsonObjectReader reader = new TsonObjectReader(TsonCompiledSchemaRegistry.bind(core(POINT)))
                .withDiagnostics(problems);

        assertNull(reader.readDocument("!!import:\"" + NO_PIN + "\"\n!point { x: 1 }", Point.class));
        refusal(only(problems), NO_PIN, new Position(1, 10, 9));
    }

    @Test
    void anObjectReadAsJudgesTheHeaderItOverrides() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        TsonObjectReader reader = new TsonObjectReader(TsonCompiledSchemaRegistry.bind(core(POINT)))
                .withSchema(SCHEMA_ID).withDiagnostics(problems);

        assertEquals(new Point(1), reader.readAs(TsonDocumentPeek.of("{ x: 1 }"), "point", Point.class));
        assertNull(reader.readAs(TsonDocumentPeek.of("!!id:\"" + NO_IRI + "\"\n{ x: 1 }"), "point", Point.class));
        refusal(only(problems), NO_IRI, new Position(1, 6, 5));
    }

    @Test
    void aSchemalessObjectReadOfAWellNamedDocumentReads() {
        assertEquals(new Point(1),
                BundledLibraries.objectReader().read("!!id:\"https://example.test/p.tn\"\n{ x: 1 }", Point.class));
    }
}
