package io.ltr8.tson.cli;

import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.tson.base.policy.IdentifierPolicy;
import io.ltr8.tson.base.policy.TokenPolicy;
import io.ltr8.tson.compiler.TsonDiagnostics;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.unicode.identifier.RestrictionLevel;
import org.junit.jupiter.api.Test;

import java.lang.Character.UnicodeScript;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutputFormatTest {

    /**
     * The default policy pair -- Highly Restrictive over whole names, Unrestricted over tokens, which is
     * what {@code ProcessorConfig}'s own {@code identifierPolicy}/{@code tokenPolicy} give a run that has
     * configured nothing. Every envelope in this file carries
     * one, because every envelope the CLI emits does: [TSON-DATA] §8.2's rules are the deployment's own
     * configuration, so a report that did not state them could not be interpreted anywhere but here.
     */
    private static final CliPolicy POLICY = CliPolicy.from(ProcessorPolicy.of(
            IdentifierPolicy.defaults(), TokenPolicy.unrestricted(),
            LimitsPolicy.defaults()));

    /** {@link #POLICY} as {@code --output json} writes it -- built from the accessor, not pinned to a version. */
    private static final String POLICY_JSON =
            "{\"identifier_policy\":{\"level\":\"HIGHLY_RESTRICTIVE\",\"per_segment\":false,"
                    + "\"skeleton_distinctness\":true,\"permitting\":[]},"
                    + "\"token_policy\":{\"level\":\"UNRESTRICTED\",\"permitting\":[]},"
                    + "\"unicode_data_version\":\"" + ProcessorPolicy.defaults().unicodeDataVersion() + "\","
                    + "\"limits\":{\"max_depth\":64,\"max_token_length\":1048576,\"max_text_length\":1048576,"
                    + "\"max_numeric_literal_length\":4096,\"max_binary_size\":16777216,"
                    + "\"max_document_size\":16777216,\"max_elements\":1048576,\"max_entries\":1048576,"
                    + "\"max_fields\":65536,\"max_annotations\":64,\"max_values\":16777216,"
                    + "\"max_import_closure\":64,\"max_schema_entries\":65536,"
                    + "\"max_alias_chain\":64,\"max_supertype_chain\":64,"
                    + "\"max_wait_depth\":64}}";

    @Test
    void parseAcceptsTheThreeKnownFormatsCaseInsensitively() {
        assertEquals(OutputFormat.TEXT, OutputFormat.parse("text"));
        assertEquals(OutputFormat.JSON, OutputFormat.parse("JSON"));
        assertEquals(OutputFormat.TSON, OutputFormat.parse("Tson"));
    }

    @Test
    void parseRejectsAnUnknownFormat() {
        assertThrows(UsageException.class, () -> OutputFormat.parse("yaml"));
    }

    @Test
    void textRendersOkForAValidReport() {
        assertEquals("OK", OutputFormat.TEXT.render(ValidationReport.ok(POLICY)));
    }

    @Test
    void textRendersTheCodeAndMessageForAFailedReport() {
        String rendered = OutputFormat.TEXT.render(
                ValidationReport.failed(POLICY, Diagnostic.Code.VALIDATION_ERROR, "boom"));
        assertEquals("[VALIDATION_ERROR] boom", rendered);
    }

    @Test
    void textIncludesThePathWhenPresent() {
        CliDiagnostic diagnostic = new CliDiagnostic(Optional.of("/value"), Optional.empty(), Optional.empty(),
                Diagnostic.Code.FIELD_REQUIRED, "missing",
                Optional.of("a value"), Optional.of("(missing)"), Optional.empty(), Optional.empty());
        String rendered = OutputFormat.TEXT.render(new ValidationReport(Outcome.REJECTED, POLICY, List.of(diagnostic)));
        assertEquals("[FIELD_REQUIRED] /value: missing", rendered);
    }

    /**
     * [TSON-DATA] §8.1 requires source position in *all* error reports, and a pointer on its own does not
     * tell a human which line to open. The JSON output has carried both ends all along; this is the text
     * renderer catching up.
     */
    @Test
    void textIncludesThePositionAlongsideThePath() {
        CliDiagnostic diagnostic = new CliDiagnostic(Optional.of("/address/city"), Optional.empty(), Optional.empty(),
                Diagnostic.Code.TYPE_MISMATCH,
                "expected text", Optional.of("text"), Optional.of("42"), Optional.of("3:12:47"), Optional.empty());

        assertEquals("[TYPE_MISMATCH] /address/city (3:12:47): expected text",
                OutputFormat.TEXT.render(new ValidationReport(Outcome.REJECTED, POLICY, List.of(diagnostic))));
    }

    /**
     * A base-syntax error has no path into a document that would not parse, but it does know where it gave
     * up -- and the byte offset appears nowhere else, the exception's own message carrying line and column
     * only. Printing the position with no pointer is what keeps every diagnostic locatable by the same rule.
     */
    @Test
    void textIncludesAPositionThatHasNoPointerToHangOn() {
        CliDiagnostic diagnostic = new CliDiagnostic(Optional.of(""), Optional.empty(), Optional.empty(),
                Diagnostic.Code.VALIDATION_ERROR,
                "unterminated record", Optional.of("well-formed TSON"), Optional.of("a base-syntax error"),
                Optional.of("2:1:7"), Optional.empty());

        assertEquals("[VALIDATION_ERROR] (2:1:7): unterminated record",
                OutputFormat.TEXT.render(new ValidationReport(Outcome.REJECTED, POLICY, List.of(diagnostic))));
    }

    /**
     * Everything with nothing to say renders {@code null}, not {@code ""} -- {@link CliDiagnostic#minimal}
     * has no location at either end, so both RFC 6901 pointers are absences here rather than roots.
     */
    @Test
    void jsonRendersAWellShapedObject() {
        String rendered = OutputFormat.JSON.render(
                ValidationReport.failed(POLICY, Diagnostic.Code.VALIDATION_ERROR, "bad \"quote\""));
        assertEquals("{\"outcome\":\"REJECTED\",\"policy\":" + POLICY_JSON
                + ",\"errors\":[{\"code\":\"VALIDATION_ERROR\","
                + "\"message\":\"bad \\\"quote\\\"\"}]}", rendered);
    }

    /** An empty string from {@link Diagnostic} is an absence, and crosses over as one. */
    @Test
    void anEmptyDiagnosticFieldBecomesAnAbsentOne() {
        CliDiagnostic converted = CliDiagnostic.from(new Diagnostic(Optional.of(""), Optional.empty(), "",
                Diagnostic.Code.TYPE_MISMATCH, "nope", "", "", Optional.empty(), Optional.empty()));

        assertEquals(Optional.empty(), converted.schemaId());
        assertEquals(Optional.empty(), converted.expected());
        assertEquals(Optional.empty(), converted.actual());
        assertEquals(Optional.empty(), converted.schemaPointer());
    }

    /**
     * The two pointers cross over untouched, and {@code ""} stays a value. A read diagnostic locates itself
     * at the data root and has no schema end at all; the renderers have to be able to tell those apart, and
     * folding both into {@code null} is what made them indistinguishable before.
     */
    @Test
    void aRootPointerIsAValueAndAnAbsentOneIsNot() {
        CliDiagnostic read = CliDiagnostic.from(new Diagnostic(Optional.of(""), Optional.empty(), "",
                Diagnostic.Code.VALIDATION_ERROR, "nope", "", "", Optional.empty(), Optional.empty()));
        CliDiagnostic schema = CliDiagnostic.from(
                TsonDiagnostics.ofSchemaError("example.test/s.tn", "", "cannot load !!import", Optional.empty()));

        assertEquals(Optional.of(""), read.path(), "the data root, not an absence");
        assertEquals(Optional.empty(), read.schemaPointer(), "a read diagnostic has no schema end");
        assertEquals(Optional.empty(), schema.path(), "a schema diagnostic has no data end");
        assertEquals(Optional.of(""), schema.schemaPointer(), "the schema root, not an absence");
    }

    @Test
    void jsonRendersAnEmptyErrorsArrayForAValidReport() {
        assertEquals("{\"outcome\":\"ACCEPTED\",\"policy\":" + POLICY_JSON + ",\"errors\":[]}",
                OutputFormat.JSON.render(ValidationReport.ok(POLICY)));
    }

    @Test
    void jsonRendersPositionsWhenPresent() {
        CliDiagnostic diagnostic = new CliDiagnostic(Optional.of("/value"), Optional.empty(), Optional.empty(),
                Diagnostic.Code.FIELD_REQUIRED, "missing",
                Optional.of("a value"), Optional.of("(missing)"), Optional.of("1:1:0"), Optional.of("6:3:42"));
        String rendered = OutputFormat.JSON.render(new ValidationReport(Outcome.REJECTED, POLICY, List.of(diagnostic)));
        assertTrue(rendered.contains("\"data_position\":\"1:1:0\""), rendered);
        assertTrue(rendered.contains("\"schema_position\":\"6:3:42\""), rendered);
    }

    /**
     * The actual point of {@code --output tson}: the emitted text isn't just TSON-shaped, it's
     * genuinely readable back through {@code diagnostics.tn}'s own compiled {@code
     * validation_report} reader -- the dogfooding claim, proven, not just asserted in a comment.
     */
    @Test
    void tsonOutputGenuinelyRoundTripsThroughTheDiagnosticsSchema() {
        ValidationReport original = ValidationReport.failed(POLICY, Diagnostic.Code.VALIDATION_ERROR, "value out of range");

        String rendered = OutputFormat.TSON.render(original);

        Object reread = DiagnosticsSchema.compiled().get("validation_report")
                .read(TestDocuments.document(rendered));

        assertEquals(original, reread);
    }

    /**
     * <b>A fetch reason survives the round trip as the enum it is</b>, which is what makes carrying it
     * structurally worth anything: a consumer of {@code --output tson} reads back {@code NOT_PERMITTED}
     * and routes on it, where a rendered string would leave it matching on text. This is also the check
     * that the fetch codes are really declared and really bound -- an unbound enum name would read
     * back as something else or not at all.
     */
    @Test
    void tsonOutputRoundTripsAFetchReason() {
        ValidationReport original = new ValidationReport(Outcome.REJECTED, POLICY, List.of(
                new CliDiagnostic(Optional.empty(), Optional.of(""), Optional.empty(),
                        Diagnostic.Code.SCHEMA_NOT_PERMITTED, "cannot fetch schema 'https://nope.test/s.tn'",
                        Optional.of("a schema that can be obtained"), Optional.of("https://nope.test/s.tn"),
                        Optional.empty(), Optional.empty())));

        String rendered = OutputFormat.TSON.render(original);
        Object reread = DiagnosticsSchema.compiled().get("validation_report")
                .read(TestDocuments.document(rendered));

        assertEquals(original, reread);
        assertTrue(rendered.contains("NOT_PERMITTED"), rendered);
    }

    /**
     * <b>A [TSON-DATA] §8.2 refusal round-trips as an ordinary diagnostic</b> -- which rule refused is its
     * {@code code} and nothing else rides on it -- <b>while the version §8.2 requires a refusal to name
     * round-trips once, on the envelope.</b> That is what keeps a stored or forwarded report interpretable:
     * §8.3 marks all three rules unstable across Unicode releases, so a consumer reading this back later
     * still learns which tables and which level produced the verdict, without every refusal restating one
     * constant.
     */
    @Test
    void tsonOutputRoundTripsARefusalAndTheRunsPolicy() {
        ValidationReport original = new ValidationReport(Outcome.REJECTED, POLICY, List.of(
                new CliDiagnostic(Optional.empty(), Optional.of("/admin"), Optional.empty(),
                        Diagnostic.Code.RESTRICTED_SCRIPT, "declared name mixes scripts",
                        Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty())));

        String rendered = OutputFormat.TSON.render(original);
        Object reread = DiagnosticsSchema.compiled().get("validation_report")
                .read(TestDocuments.document(rendered));

        assertEquals(original, reread);
        assertTrue(rendered.contains("RESTRICTED_SCRIPT"), rendered);
        assertTrue(rendered.contains(ProcessorPolicy.defaults().unicodeDataVersion()), rendered);
    }

    /**
     * <b>A relaxation round-trips too</b>, and it is the half most likely to explain a disagreement: a level
     * is usually the default, where {@code permitting(LATIN, CYRILLIC)} is by definition a local decision.
     * The nested list is the shape {@code diagnostics.tn} declares as {@code [[text]]}, so this is also what
     * proves that declaration binds.
     */
    @Test
    void tsonOutputRoundTripsARelaxedPolicy() {
        CliPolicy relaxed = CliPolicy.from(ProcessorPolicy.of(
                IdentifierPolicy.of(RestrictionLevel.MODERATELY_RESTRICTIVE)
                        .permitting(UnicodeScript.LATIN, UnicodeScript.CYRILLIC).perSegment()
                        .withSkeletonDistinctness(false),
                TokenPolicy.unrestricted(), LimitsPolicy.defaults()));
        ValidationReport original = ValidationReport.ok(relaxed);

        String rendered = OutputFormat.TSON.render(original);
        Object reread = DiagnosticsSchema.compiled().get("validation_report")
                .read(TestDocuments.document(rendered));

        assertEquals(original, reread);
        assertEquals(List.of(List.of("Cyrillic", "Latin")), relaxed.identifierPolicy().permitting());
        assertTrue(relaxed.identifierPolicy().perSegment());
        assertFalse(relaxed.identifierPolicy().skeletonDistinctness());
    }

    /**
     * A script is written as its UAX #24 property value alias, the name {@code policy.tn} states it by --
     * never the JDK's upper-cased constant -- and every alias is one {@code --identifier-permit} accepts back.
     */
    @Test
    void aScriptIsWrittenAsItsUnicodeAlias() {
        assertEquals("Latin", CliPolicy.alias(UnicodeScript.LATIN));
        assertEquals("Old_Italic", CliPolicy.alias(UnicodeScript.OLD_ITALIC));
        assertEquals("SignWriting", CliPolicy.alias(UnicodeScript.SIGNWRITING));
        for (UnicodeScript script : UnicodeScript.values()) {
            assertEquals(script, UnicodeScript.forName(CliPolicy.alias(script)), script::name);
        }
    }

    /**
     * <b>The policy is stated once per envelope, and no diagnostic carries a copy.</b> The fact is constant
     * for the run -- twenty refusals cannot disagree about which tables refused them -- so a per-diagnostic
     * copy would be N copies of one string, free to drift and impossible to reconcile if it did.
     */
    @Test
    void jsonStatesThePolicyOnceAndNotOnEachDiagnostic() {
        CliDiagnostic refused = new CliDiagnostic(Optional.empty(), Optional.empty(), Optional.empty(),
                Diagnostic.Code.CONFUSABLE_NAMES, "reads alike", Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty());

        String rendered = OutputFormat.JSON.render(new ValidationReport(Outcome.REJECTED, POLICY, List.of(refused)));

        assertEquals(1, count(rendered, ProcessorPolicy.defaults().unicodeDataVersion()), rendered);
        assertTrue(rendered.contains("\"policy\":" + POLICY_JSON), rendered);
        assertTrue(rendered.contains("\"code\":\"CONFUSABLE_NAMES\""), rendered);
    }

    private static int count(String haystack, String needle) {
        int found = 0;
        for (int i = haystack.indexOf(needle); i >= 0; i = haystack.indexOf(needle, i + needle.length())) {
            found++;
        }
        return found;
    }

    /**
     * <b>{@link OutputFormat#TEXT} prints the policy only when something was actually refused</b>, where the
     * machine formats always carry it. A person reading a terminal does not want a configuration dump on
     * every clean run; what they do want, at the moment a name is refused, is to be told the verdict came
     * from this deployment's settings rather than from the file they are looking at -- which is the one
     * question whose answer is not in that file.
     */
    @Test
    void textPrintsThePolicyOnlyWhenSomethingWasRefused() {
        String refused = OutputFormat.TEXT.render(new ValidationReport(Outcome.REJECTED, POLICY, List.of(
                CliDiagnostic.minimal(Diagnostic.Code.RESTRICTED_SCRIPT, "mixes scripts"))));
        assertTrue(refused.contains("[RESTRICTED_SCRIPT] mixes scripts"), refused);
        assertTrue(refused.contains("note: refused under identifier policy HIGHLY_RESTRICTIVE,"
                + " token policy UNRESTRICTED, Unicode " + ProcessorPolicy.defaults().unicodeDataVersion()), refused);

        String ordinary = OutputFormat.TEXT.render(
                ValidationReport.failed(POLICY, Diagnostic.Code.TYPE_MISMATCH, "nope"));
        assertEquals("[TYPE_MISMATCH] nope", ordinary);
        assertEquals("OK", OutputFormat.TEXT.render(ValidationReport.ok(POLICY)));
    }

    /**
     * <b>And on a clean run whose policy was configured</b>, which is the case [TSON-DATA] §8.2's
     * non-silence rule is actually about: a run given {@code --identifier-policy unrestricted} that printed
     * {@code OK} and nothing else would have relaxed a security rule invisibly. The default stays quiet --
     * a person does not want a configuration dump on every green run, and nothing was relaxed.
     */
    @Test
    void textPrintsANonDefaultPolicyEvenWhenNothingWasRefused() {
        CliPolicy relaxed = CliPolicy.from(ProcessorPolicy.of(
                IdentifierPolicy.of(RestrictionLevel.MINIMALLY_RESTRICTIVE), TokenPolicy.unrestricted(),
                LimitsPolicy.defaults()));

        String rendered = OutputFormat.TEXT.render(ValidationReport.ok(relaxed));

        assertTrue(rendered.startsWith("OK"), rendered);
        assertTrue(rendered.contains("note: judged under identifier policy MINIMALLY_RESTRICTIVE"), rendered);
        assertFalse(rendered.contains("refused"), rendered);
    }

    /**
     * <b>{@code tson policy} prints the same record the envelopes carry</b>, with no document in hand -- the
     * surface a generator reads before it writes, which is where a one-shot repair actually comes from. The
     * TSON form reads back through {@code diagnostics.tn}'s own {@code policy} reader, so what it prints is
     * genuinely the wire shape rather than something merely similar to it.
     */
    @Test
    void policyRendersOnItsOwnInEveryFormat() {
        assertEquals(POLICY_JSON, OutputFormat.JSON.render(POLICY));

        String text = OutputFormat.TEXT.render(POLICY);
        assertEquals(String.join(System.lineSeparator(),
                "identifier policy:          HIGHLY_RESTRICTIVE",
                "token policy:               UNRESTRICTED",
                "unicode data:               " + ProcessorPolicy.defaults().unicodeDataVersion(),
                "max depth:                  64",
                "max token length:           1048576",
                "max text length:            1048576",
                "max numeric literal length: 4096",
                "max binary size:            16777216",
                "max document size:          16777216",
                "max elements:               1048576",
                "max entries:                1048576",
                "max fields:                 65536",
                "max annotations:            64",
                "max values:                 16777216",
                "max import closure:         64",
                "max schema entries:         65536",
                "max alias chain:            64",
                "max supertype chain:        64",
                "max wait depth:             64"), text);

        Object reread = DiagnosticsSchema.compiled().get("policy.processor")
                .read(TestDocuments.document(OutputFormat.TSON.render(POLICY)));
        assertEquals(POLICY, reread);
    }

    /**
     * A report states the limits its producer ran under, each a {@code policy.limit}, an {@code int64}: a limit past
     * {@code int} binds, and renders back as written.
     */
    @Test
    void aPolicyStatingALimitPastIntBinds() {
        String rendered = OutputFormat.TSON.render(POLICY);
        String wide = rendered.replaceFirst("max_depth: *64", "max_depth: 3000000000")
                .replaceFirst("max_wait_depth: *64", "max_wait_depth: 9223372036854775807");
        assertTrue(wide.contains("3000000000") && wide.contains("9223372036854775807"), wide);

        CliPolicy reread = (CliPolicy) DiagnosticsSchema.compiled().get("policy.processor")
                .read(TestDocuments.document(wide));
        assertEquals(3_000_000_000L, reread.limits().maxDepth());
        assertEquals(Long.MAX_VALUE, reread.limits().maxWaitDepth());
        assertTrue(OutputFormat.JSON.render(new ValidationReport(Outcome.ACCEPTED, reread, List.of()))
                .contains("\"max_depth\":3000000000"));
    }

    /** The same distinction in {@code --output json}, where it is the code a consumer reads. */
    @Test
    void jsonRendersWhichWayAFetchFailed() {
        CliDiagnostic timedOut = new CliDiagnostic(Optional.empty(), Optional.of(""), Optional.empty(),
                Diagnostic.Code.SCHEMA_TIMEOUT, "cannot fetch", Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty());

        assertTrue(OutputFormat.JSON.render(new ValidationReport(Outcome.UNDETERMINED, POLICY, List.of(timedOut)))
                .contains("\"code\":\"SCHEMA_TIMEOUT\""));
        assertFalse(OutputFormat.JSON.render(ValidationReport.failed(POLICY, Diagnostic.Code.TYPE_MISMATCH, "nope"))
                .contains("SCHEMA_"), "a problem that is not a fetch failure names no fetch code");
    }

    @Test
    void tsonOutputRoundTripsAValidReportToo() {
        ValidationReport original = ValidationReport.ok(POLICY);

        String rendered = OutputFormat.TSON.render(original);

        Object reread = DiagnosticsSchema.compiled().get("validation_report")
                .read(TestDocuments.document(rendered));

        assertEquals(original, reread);
    }

    @Test
    void tsonOutputRoundTripsMultipleErrors() {
        ValidationReport original = new ValidationReport(Outcome.REJECTED, POLICY, List.of(
                new CliDiagnostic(Optional.of("/a"), Optional.empty(), Optional.empty(),
                        Diagnostic.Code.VALIDATION_ERROR, "first problem",
                        Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()),
                new CliDiagnostic(Optional.of("/b"), Optional.empty(), Optional.empty(),
                        Diagnostic.Code.VALIDATION_ERROR, "second problem",
                        Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty())));

        String rendered = OutputFormat.TSON.render(original);

        Object reread = DiagnosticsSchema.compiled().get("validation_report")
                .read(TestDocuments.document(rendered));

        assertEquals(original, reread);
        assertTrue(rendered.contains("first problem"));
        assertTrue(rendered.contains("second problem"));
    }

    // --- the run envelope (what `validate` emits, whatever the file count) ---

    @Test
    void jsonRendersTheEnvelopeForASingleFileToo() {
        ValidationRun run = ValidationRun.of(POLICY, List.of(FileReport.of("a.tn", List.of())));

        assertEquals("{\"outcome\":\"ACCEPTED\",\"policy\":" + POLICY_JSON
                        + ",\"files\":[{\"file\":\"a.tn\",\"outcome\":\"ACCEPTED\",\"errors\":[]}],\"errors\":[]}",
                OutputFormat.JSON.render(run));
    }

    @Test
    void jsonNamesEachFileAndCarriesItsOwnVerdict() {
        ValidationRun run = ValidationRun.of(POLICY, List.of(
                FileReport.of("good.tn", List.of()),
                FileReport.of("bad.tn", List.of(CliDiagnostic.minimal(Diagnostic.Code.TYPE_MISMATCH, "nope")))));

        String rendered = OutputFormat.JSON.render(run);

        assertEquals("{\"outcome\":\"REJECTED\",\"policy\":" + POLICY_JSON + ",\"files\":["
                + "{\"file\":\"good.tn\",\"outcome\":\"ACCEPTED\",\"errors\":[]},"
                + "{\"file\":\"bad.tn\",\"outcome\":\"REJECTED\",\"errors\":[{"
                + "\"code\":\"TYPE_MISMATCH\",\"message\":\"nope\"}]}"
                + "],\"errors\":[]}", rendered);
    }

    /**
     * A run-level failure -- one that stopped the invocation before any document was read -- keeps the
     * same envelope, with no files in it. That is the shape a consumer meets on exit 2, and meeting a
     * second shape there is exactly what this envelope exists to prevent.
     */
    @Test
    void jsonRendersARunThatNeverReachedADocument() {
        ValidationRun run = ValidationRun.failed(POLICY, Diagnostic.Code.VALIDATION_ERROR, "no data files");

        String rendered = OutputFormat.JSON.render(run);

        assertTrue(rendered.startsWith("{\"outcome\":\"UNDETERMINED\",\"policy\":" + POLICY_JSON
                + ",\"files\":[],\"errors\":[{"), rendered);
        assertTrue(rendered.contains("\"message\":\"no data files\""), rendered);
    }

    /** The {@code # <file>} label is text-only, and only when there is more than one file to tell apart. */
    @Test
    void textLabelsEachFileOnlyWhenThereIsMoreThanOne() {
        FileReport bad = FileReport.of("bad.tn", List.of(
                CliDiagnostic.minimal(Diagnostic.Code.TYPE_MISMATCH, "nope")));

        assertEquals("[TYPE_MISMATCH] nope", OutputFormat.TEXT.render(ValidationRun.of(POLICY, List.of(bad))));
        assertEquals("# good.tn" + System.lineSeparator() + "OK" + System.lineSeparator()
                        + "# bad.tn" + System.lineSeparator() + "[TYPE_MISMATCH] nope",
                OutputFormat.TEXT.render(ValidationRun.of(POLICY, List.of(FileReport.of("good.tn", List.of()), bad))));
    }

    @Test
    void tsonOutputRoundTripsARunThroughTheDiagnosticsSchema() {
        ValidationRun original = ValidationRun.of(POLICY, List.of(
                FileReport.of("good.tn", List.of()),
                FileReport.of("bad.tn", List.of(new CliDiagnostic(Optional.of("/a"), Optional.empty(), Optional.empty(),
                        Diagnostic.Code.FIELD_REQUIRED,
                        "missing required field 'a'", Optional.of("a value"), Optional.of("(missing)"),
                        Optional.of("1:1:0"), Optional.of("6:3:42"))))));

        String rendered = OutputFormat.TSON.render(original);

        Object reread = DiagnosticsSchema.compiled().get("validation_run")
                .read(TestDocuments.document(rendered));

        assertEquals(original, reread);
    }

    @Test
    void tsonOutputRoundTripsARunThatNeverReachedADocument() {
        ValidationRun original = ValidationRun.failed(POLICY, Diagnostic.Code.VALIDATION_ERROR, "no data files");

        String rendered = OutputFormat.TSON.render(original);

        Object reread = DiagnosticsSchema.compiled().get("validation_run")
                .read(TestDocuments.document(rendered));

        assertEquals(original, reread);
    }

    @Test
    void tsonOutputRoundTripsRealPositions() {
        ValidationReport original = new ValidationReport(Outcome.REJECTED, POLICY, List.of(
                new CliDiagnostic(Optional.of("/value"), Optional.empty(), Optional.empty(), Diagnostic.Code.FIELD_REQUIRED,
                        "missing required field 'value'", Optional.of("a value"), Optional.of("(missing)"),
                        Optional.of("1:1:0"), Optional.of("6:3:42"))));

        String rendered = OutputFormat.TSON.render(original);

        Object reread = DiagnosticsSchema.compiled().get("validation_report")
                .read(TestDocuments.document(rendered));

        assertEquals(original, reread);
    }
}
