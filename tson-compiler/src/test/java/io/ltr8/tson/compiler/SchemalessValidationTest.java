package io.ltr8.tson.compiler;

import io.ltr8.tson.base.*;
import io.ltr8.tson.base.ReadException;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.bundled.BundledLibraries;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Class 1 (schemaless) validation: base syntax plus the built-in type vocabulary, with a type-ref naming
 * nothing built-in reported as unknown (no schema in scope to define it).
 *
 * <p>Validating is a {@link TsonTreeReader} read with a collecting receiver and the tree discarded -- {@link
 * #validate} below is {@code Tson.validate}'s whole body. This test is that promise: the codes, paths and
 * positions a caller renders come out of the reader, not out of a second implementation kept in step by hand.
 */
class SchemalessValidationTest {

    private static final TsonTreeReader READER = BundledLibraries.treeReader();

    /** {@code Tson.validate}'s body: collect, and convert the one class of failure that can't be collected. */
    private static List<Diagnostic> validate(String source) {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
        try {
            READER.withDiagnostics(problems).read(source);
        } catch (RuntimeException e) {
            return List.of(TsonDiagnostics.ofBaseSyntaxError(e));
        }
        return problems.diagnostics();
    }

    @Test
    void aWellFormedDocumentWithGoodBuiltinAtomsHasNoDiagnostics() {
        List<Diagnostic> diagnostics = validate("""
                {
                    id: !uuid 9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09
                    count: !int32 5
                    tags: [a b "c"]
                    host: !ipv4 192.0.2.1
                }""");
        assertEquals(List.of(), diagnostics);
    }

    @Test
    void anUntypedDocumentIsAlwaysValid() {
        // Every untyped token resolves under §4 (null/boolean/number/string), so base resolution alone
        // can never fail.
        assertEquals(List.of(), validate("{ a: 1  b: hello  c: [x y z]  d: 3.14 }"));
    }

    /**
     * [TSON-SCHEMA] §7.2 closes a record under its type and then says, in the same paragraph, "Schemaless
     * records have no closure rule" -- there is no type to be closed under. So no field name is ever
     * unrecognized here, however unlikely it looks, and the exemption costs nothing to honour: closure lives
     * in {@code RecordAbstractReader}, which only a compiled, schema-driven read reaches. Pinned so the rule
     * is not later "completed" by extending it to this path.
     */
    @Test
    void aSchemalessRecordIsNeverClosedUnderAnything() {
        assertEquals(List.of(), validate("{ name: \"a\"  hallucinated_field: \"nope\" }"));
    }

    /**
     * A document naming a schema has field names of that schema's types ([TSON-DATA] §2.5), which a Class 1
     * read cannot know, so it holds them to no name rule -- where a schemaless document's field names are
     * identifiers, and {@code "@id"} there is a resolver error at its own pointer.
     */
    @Test
    void aClass1ReadLeavesASchemaBoundDocumentsFieldNamesToTheSchema() {
        DiagnosticsCollector bound = DiagnosticsReceiver.collecting();
        READER.withDiagnostics(bound).readWithoutSchema("""
                !!import:"https://example.test/names.tn"
                { "@id": "x"  "first name": "y"  inner: { "$ref": "z" } }""");
        assertEquals(List.of(), bound.diagnostics());
        List<Diagnostic> schemaless = validate("{ \"@id\": \"x\" }");
        assertEquals(List.of(Diagnostic.Code.ATOM_FORM_INVALID), schemaless.stream().map(Diagnostic::code).toList());
        assertEquals("/@id", schemaless.getFirst().path().orElseThrow());
    }

    @Test
    void aBadBuiltinAtomIsRefusedByItsOwnFamilyWithAPath() {
        List<Diagnostic> diagnostics = validate("{ id: !uuid nope  count: !int32 twelve }");
        assertEquals(2, diagnostics.size(), diagnostics.toString());
        assertTrue(diagnostics.stream().allMatch(d -> d.code() == Diagnostic.Code.ATOM_FORM_INVALID), diagnostics.toString());
        assertTrue(diagnostics.stream().anyMatch(d -> d.path().equals(Optional.of("/id"))), diagnostics.toString());
        assertTrue(diagnostics.stream().anyMatch(d -> d.path().equals(Optional.of("/count"))), diagnostics.toString());
        assertTrue(diagnostics.stream().allMatch(d -> d.dataPosition().isPresent()), diagnostics.toString());
    }

    @Test
    void anOutOfRangeIntegerIsReported() {
        List<Diagnostic> diagnostics = validate("{ big: !int32 99999999999999 }");
        assertEquals(1, diagnostics.size(), diagnostics.toString());
        assertEquals(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, diagnostics.getFirst().code());
        assertEquals(Optional.of("/big"), diagnostics.getFirst().path());
    }

    @Test
    void anUnknownTypeRefIsReportedSinceNoSchemaDefinesIt() {
        List<Diagnostic> diagnostics = validate("!widget { x: 1 }");
        assertEquals(1, diagnostics.size(), diagnostics.toString());
        assertEquals(Diagnostic.Code.UNKNOWN_TYPE_REF, diagnostics.getFirst().code());
    }

    /** A built-in name is scalar-only, so one on a container is a mismatch rather than an unknown name. */
    @Test
    void theVoidSentinelInMapKeyPositionIsReported() {
        // §2.9 forbids the sentinel in key position and calls it a resolver-layer constraint rather
        // than a grammar one: the map-entry production takes any data-value there, so the reader is
        // the first layer that can refuse it -- and Class 1 data is exactly what the rule governs.
        List<Diagnostic> diagnostics = validate("{ _ => 1 }");
        assertEquals(1, diagnostics.size(), diagnostics.toString());
        assertTrue(diagnostics.get(0).message().contains("must not appear as a map key"),
                diagnostics.get(0).message());
    }

    @Test
    void aBuiltinTypeRefOnAContainerIsReported() {
        List<Diagnostic> diagnostics = validate("!uuid { x: 1 }");
        assertEquals(1, diagnostics.size(), diagnostics.toString());
        assertEquals(Diagnostic.Code.TYPE_MISMATCH, diagnostics.getFirst().code());
    }

    @Test
    void nestedBadAtomsInArraysAndMapsAreReportedWithTheirPaths() {
        List<Diagnostic> diagnostics = validate("{ ids: [ !uuid ok-nope  !uuid also-bad ] }");
        assertEquals(2, diagnostics.size(), diagnostics.toString());
        assertTrue(diagnostics.stream().anyMatch(d -> d.path().equals(Optional.of("/ids/0"))), diagnostics.toString());
        assertTrue(diagnostics.stream().anyMatch(d -> d.path().equals(Optional.of("/ids/1"))), diagnostics.toString());
    }

    /** New coverage the AST walk never had: an annotation's value is a data-value (§3.1), so it is checked too. */
    @Test
    void aBadAtomInsideAnAnnotationValueIsReported() {
        List<Diagnostic> diagnostics = validate("{ a: @since:!uuid nope 1 }");
        assertEquals(1, diagnostics.size(), diagnostics.toString());
        assertEquals(Diagnostic.Code.ATOM_FORM_INVALID, diagnostics.getFirst().code());
    }

    @Test
    void aBaseSyntaxErrorIsASingleDiagnostic() {
        List<Diagnostic> diagnostics = validate("{ a: 1 ");   // unclosed record
        assertEquals(1, diagnostics.size(), diagnostics.toString());
        assertEquals(Diagnostic.Code.VALIDATION_ERROR, diagnostics.getFirst().code());
    }

    /**
     * And states its location once. The message used to end {@code at line 2, column 3} while {@code
     * dataPosition} carried the same place structurally, so every renderer printed it twice, in two
     * formats, and a consumer parsing the message got a second copy with no byte offset. The exception
     * says what went wrong; the diagnostic says where.
     */
    @Test
    void aBaseSyntaxErrorStatesItsPositionOnlyStructurally() {
        Diagnostic diagnostic = validate("{ a: 1  b: ] }").getFirst();

        assertTrue(diagnostic.dataPosition().isPresent(), diagnostic.toString());
        assertFalse(diagnostic.message().contains("at line"), diagnostic.message());
        assertFalse(diagnostic.message().contains("column"), diagnostic.message());
    }

    /**
     * A stack trace still says where, so nothing is lost for the fail-fast caller.
     *
     * <p>The exception is {@link ReadException}, not {@link ParseException}: a base-syntax failure
     * goes through the read's receiver like every other problem now, and for a fail-fast read the receiver
     * is what throws. The position survives the trip -- on the diagnostic, and appended by {@code toString}
     * for the trace -- which is the property this fixture is actually about.
     */
    @Test
    void theExceptionItselfStillCarriesItsPositionIntoAStackTrace() {
        ReadException thrown = assertThrows(ReadException.class,
                () -> BundledLibraries.treeReader().read("{ a: 1  b: ] }"));

        SourcePosition position = thrown.diagnostic().dataPosition().orElseThrow();
        assertFalse(thrown.getMessage().contains("at line"), thrown.getMessage());
        assertTrue(thrown.toString().endsWith("at line " + position.line()
                + ", column " + position.column()), thrown.toString());
    }

    /**
     * The rule a receiver is for: a collecting read does not throw for a bad <b>document</b> either. It used
     * to, which meant the caller who asked for problems got an exception instead of the one problem that
     * matters most, and had to reimplement {@code Tson.validate}'s own catch to see it.
     */
    @Test
    void aCollectingReadDoesNotThrowForADocumentThatWillNotParse() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();

        TsonValue tree = BundledLibraries.treeReader().withDiagnostics(problems).read("{ a: 1  b: ] }");

        assertNull(tree, "no tree: nothing continues past a document that will not parse");
        assertEquals(1, problems.diagnostics().size(), problems.diagnostics().toString());
        assertEquals(Diagnostic.Code.VALIDATION_ERROR, problems.diagnostics().getFirst().code());
    }

    /**
     * And it arrives <b>after</b> what the read had already found, in one list. The stream is lazy, so a
     * base-syntax failure surfaces mid-read -- which used to leave a collector populated and an exception
     * thrown, with nothing saying the two belonged to one document. {@code Tson.validate} discarded the
     * collector outright in that case and returned the syntax error alone.
     */
    @Test
    void aBaseSyntaxFailureJoinsWhatTheReadHadAlreadyReported() {
        DiagnosticsCollector problems = DiagnosticsReceiver.collecting();

        BundledLibraries.treeReader().withDiagnostics(problems).read("{ a: !nope 1  b: ,, }");

        assertEquals(List.of(Diagnostic.Code.UNKNOWN_TYPE_REF, Diagnostic.Code.VALIDATION_ERROR),
                problems.diagnostics().stream().map(Diagnostic::code).toList(),
                problems.diagnostics().toString());
    }

    /**
     * A fault that isn't a base-syntax failure rethrows rather than becoming a diagnostic -- validating
     * promises not to throw for a bad <em>document</em>, and reporting a library bug as "your document is
     * invalid" would bury the real failure behind a false verdict.
     */
    @Test
    void anExceptionThatIsNotABaseSyntaxFailureIsRethrown() {
        IllegalStateException fault = new IllegalStateException("a bug, not a bad document");
        assertSame(fault, assertThrows(IllegalStateException.class, () -> TsonDiagnostics.ofBaseSyntaxError(fault)));
    }

    /** §8.1 wants a schema document handed in where data was expected to be a categorized diagnostic, not "malformed". */
    @Test
    void aSchemaDocumentWhereDataWasExpectedIsADiagnostic() {
        List<Diagnostic> diagnostics = validate("""
                !!id:"https://example.test/s-1.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !schema { point => { x: int32 } }""");
        assertEquals(1, diagnostics.size(), diagnostics.toString());
        assertEquals(Diagnostic.Code.VALIDATION_ERROR, diagnostics.getFirst().code());
    }
}
