package io.ltr8.tson.compiler;

import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.DiagnosticsCollector;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.bundled.BundledLibraries;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [TSON-DATA] §9.1's nesting-depth limit -- {@link LimitsPolicy}, the bound, and what a document past it
 * is told.
 *
 * <p><b>What this is really guarding is that the failure is a diagnostic at all.</b> The token stream is
 * iterative, but every reader over it descends by recursion ({@code SchemalessTreeReader.readNode} calling
 * {@code readArray} calling {@code readNode}), so before the limit existed a document a few thousand
 * containers deep exhausted the Java stack. A {@link StackOverflowError} is an {@link Error}: it passes
 * through every {@code catch (RuntimeException)} in the reader stack and in the CLI alike, so the one
 * outcome that case must never get -- a verdict on the document -- was the one it got.
 */
class LimitsPolicyTest {

    /** {@code n} nested arrays around a single value, the cheapest shape that nests at all. */
    private static String nested(int depth) {
        return "[".repeat(depth) + "1" + "]".repeat(depth);
    }

    private static List<Diagnostic> problems(TsonTreeReader reader, String document) {
        DiagnosticsCollector collected = new DiagnosticsCollector();
        reader.withDiagnostics(collected).read(document);
        return collected.diagnostics();
    }

    /**
     * The depth that used to reach a {@link StackOverflowError}, from a document of about 10 KB -- small
     * enough to arrive as an ordinary request body, which is what made this reachable rather than exotic.
     * Well past {@link LimitsPolicy#DEFAULT_MAX_DEPTH}, so it is refused by the default alone.
     */
    private static final int PAST_THE_STACK = 6000;

    @Test
    void aDocumentDeepEnoughToExhaustTheStackIsReportedRatherThanThrown() {
        List<Diagnostic> problems = problems(BundledLibraries.treeReader(), nested(PAST_THE_STACK));

        assertEquals(1, problems.size(), problems::toString);
        assertEquals(Diagnostic.Code.LIMIT_EXCEEDED, problems.getFirst().code());
    }

    /**
     * The bind path recurses the same way and through the same stream, so it gets the same answer -- the one
     * asymmetry between the modes ({@code ConstructionGuard}'s all-or-nothing) is about what a read that
     * reported keeps, not about whether it reports.
     */
    @Test
    void theObjectReaderIsBoundedTheSameWay() {
        DiagnosticsCollector collected = new DiagnosticsCollector();
        Object bound = BundledLibraries.objectReader().withDiagnostics(collected)
                .read(nested(PAST_THE_STACK), Object.class);

        assertNull(bound);
        // Among rather than equal to: binding a bare nested array to Object reports its own mismatch first,
        // which is about the target class and not about the bound this is asking after.
        assertTrue(collected.diagnostics().stream().anyMatch(d -> d.code() == Diagnostic.Code.LIMIT_EXCEEDED),
                collected.diagnostics()::toString);
    }

    /** A schema document is untrusted input too, and reaches the bound through the same shared stream. */
    @Test
    void aSchemaDocumentIsBoundedTheSameWay() {
        String schema = "!!import:\"https://tson.io/2027/41/m/meta.tn\"\n!schema { deep => " + nested(PAST_THE_STACK) + " }";

        assertThrows(LimitExceededException.class,
                () -> new TsonSchemaParser(schema).parseSchemaDocument());
    }

    /** Exactly at the bound reads; one past it does not. The document either side differs by one bracket. */
    @Test
    void theBoundIsTheDeepestDepthThatStillReads() {
        TsonTreeReader reader = BundledLibraries.treeReader(ProcessorPolicy.defaults()
                .withLimits(LimitsPolicy.defaults().withMaxDepth(8)));

        assertNotNull(reader.read(nested(8)));
        assertEquals(List.of(Diagnostic.Code.LIMIT_EXCEEDED),
                problems(reader, nested(9)).stream().map(Diagnostic::code).toList());
    }

    /**
     * A refusal names the bound at both ends of {@code expected}/{@code actual} and carries a position, so a
     * sender is told what to change without reading the message. The position is the token that opened the
     * container that did not fit.
     */
    @Test
    void aRefusalCarriesTheBoundAndWhereItWasCrossed() {
        Diagnostic refusal = problems(BundledLibraries.treeReader(ProcessorPolicy.defaults()
                .withLimits(LimitsPolicy.defaults().withMaxDepth(4))), nested(5)).getFirst();

        assertEquals("at most 4 levels of nesting", refusal.expected());
        assertEquals("more than 4", refusal.actual());
        assertTrue(refusal.dataPosition().isPresent(), refusal::toString);
    }

    /**
     * <b>The point of the whole exercise.</b> The document may be well-formed and valid; what happened is
     * that this deployment declined to spend the resources, so nothing about the document is being asserted.
     * Every consumer that routes on "was this checked" -- the CLI's {@code Outcome}, an HTTP surface's status
     * -- reads this and not the message.
     */
    @Test
    void aLimitRefusalIsNotAVerdictOnTheDocument() {
        assertFalse(Diagnostic.Code.LIMIT_EXCEEDED.verdict());
    }

    /** Fail-fast is the other half of the same routing: a receiver that throws still throws for this. */
    @Test
    void aFailFastReadThrowsRatherThanReturningNothing() {
        assertThrows(RuntimeException.class, () -> BundledLibraries.treeReader().read(nested(PAST_THE_STACK)));
    }

    /** A bound raised past the default reads deeper, and the reader that judged reports the bound it applied. */
    @Test
    void aRaisedBoundReadsDeeperAndIsReportedByTheReader() {
        TsonTreeReader deeper = BundledLibraries.treeReader(ProcessorPolicy.defaults()
                .withLimits(LimitsPolicy.defaults().withMaxDepth(500)));

        assertEquals(LimitsPolicy.DEFAULT_MAX_DEPTH, BundledLibraries.treeReader().limitsPolicy().maxDepth());
        assertEquals(500, deeper.limitsPolicy().maxDepth());
        assertNotNull(deeper.read(nested(500)));
    }

    /**
     * A depth below one admits no document at all, so it is refused where it is stated rather than at the
     * first document it silently rejects.
     */
    @Test
    void aDepthBelowOneIsRefusedAtTheConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> LimitsPolicy.defaults().withMaxDepth(0));
    }

    /** Every other limit is refused below one on the same terms, whether or not it is counted yet. */
    @Test
    void everyLimitBelowOneIsRefusedAtTheConfiguration() {
        LimitsPolicy limits = LimitsPolicy.defaults();
        List<Function<LimitsPolicy, LimitsPolicy>> zeroed = List.of(
                l -> l.withMaxTokenLength(0), l -> l.withMaxTextLength(0), l -> l.withMaxNumericLiteralLength(0),
                l -> l.withMaxBinarySize(0), l -> l.withMaxDocumentSize(0), l -> l.withMaxElements(0),
                l -> l.withMaxEntries(0), l -> l.withMaxFields(0), l -> l.withMaxAnnotations(0),
                l -> l.withMaxValues(0), l -> l.withMaxImportClosure(0),
                l -> l.withMaxSchemaEntries(0), l -> l.withMaxAliasChain(0), l -> l.withMaxSupertypeChain(0),
                l -> l.withMaxWaitDepth(0));
        for (var wither : zeroed) {
            assertThrows(IllegalArgumentException.class, () -> wither.apply(limits));
        }
    }

    /**
     * A numeric literal length or binary size past what the library reading it can is refused where it is stated,
     * not at the first document it would fail to keep.
     */
    @Test
    void aLimitPastWhatTheLibraryReadsIsRefusedAtTheConfiguration() {
        LimitsPolicy limits = LimitsPolicy.defaults();
        assertEquals(1_024, limits.withMaxNumericLiteralLength(1_024).maxNumericLiteralLength());
        assertThrows(IllegalArgumentException.class, () -> limits.withMaxNumericLiteralLength(1_025));
        assertEquals(134_217_728L, limits.withMaxBinarySize(134_217_728L).maxBinarySize());
        assertThrows(IllegalArgumentException.class, () -> limits.withMaxBinarySize(134_217_729L));
    }

    /** A number past the configured length is refused for it, with the bound and the token's position. */
    @Test
    void aNumberPastTheConfiguredLengthIsALimitRefusal() {
        TsonTreeReader reader = BundledLibraries.treeReader(ProcessorPolicy.defaults()
                .withLimits(LimitsPolicy.defaults().withMaxNumericLiteralLength(8)));

        assertNotNull(reader.read("[12345678]"));
        List<Diagnostic> problems = problems(reader, "[123456789]");
        assertEquals(List.of(Diagnostic.Code.LIMIT_EXCEEDED), problems.stream().map(Diagnostic::code).toList());
        assertEquals("at most 8 code points", problems.getFirst().expected());
        assertTrue(problems.getFirst().dataPosition().isPresent(), problems::toString);
        // A token that is no number is a string at any length.
        assertNotNull(reader.read("[a123456789]"));
    }

    /** By default a number is held to the library's own default, 128 code points, and keeps its type past it. */
    @Test
    void aNumberPastTheDefaultLengthIsALimitRefusalAndNeverAString() {
        assertNotNull(BundledLibraries.treeReader().read("1".repeat(128)));
        assertEquals(List.of(Diagnostic.Code.LIMIT_EXCEEDED), problems(BundledLibraries.treeReader(), "1".repeat(129))
                .stream().map(Diagnostic::code).toList());
    }

    /**
     * A media type past the length its library reads by default is refused as a limit, before its form is judged:
     * this one's subtype is also too long for RFC 6838.
     */
    @Test
    void aMediaTypePastItsLibrarysLengthIsALimitRefusal() {
        List<Diagnostic> problems = problems(BundledLibraries.treeReader(),
                "!media_type \"text/" + "a".repeat(1_020) + "\"");

        assertEquals(List.of(Diagnostic.Code.LIMIT_EXCEEDED), problems.stream().map(Diagnostic::code).toList());
        assertEquals("at most 1024 code points", problems.getFirst().expected());
        assertTrue(problems.getFirst().dataPosition().isPresent(), problems::toString);
        assertEquals(List.of(Diagnostic.Code.ATOM_FORM_INVALID), problems(BundledLibraries.treeReader(),
                "!media_type \"text/" + "a".repeat(1_019) + "\"").stream().map(Diagnostic::code).toList());
    }

    /** The rendering leads with depth and names only the limits that differ from the spec's defaults. */
    @Test
    void toStringNamesDepthAndWhatDiffers() {
        assertEquals("max depth 64", LimitsPolicy.defaults().toString());
        assertEquals("max depth 8, max fields 100",
                LimitsPolicy.defaults().withMaxDepth(8).withMaxFields(100).toString());
    }

    /** A document nowhere near the bound is unaffected, which is every real document. */
    @Test
    void anOrdinaryDocumentIsUntouched() {
        TsonValue value = BundledLibraries.treeReader().read("{ person: { name: \"Ada\"  tags: [ a b c ] } }");

        assertEquals("Ada", value.at("/person/name").asString().orElseThrow());
    }
}
