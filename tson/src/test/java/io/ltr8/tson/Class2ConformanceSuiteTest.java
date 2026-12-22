package io.ltr8.tson;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.policy.TsonPolicy;
import io.ltr8.tson.temporal.TsonTemporal;

import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.SchemaFetchException;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.ParseException;
import io.ltr8.tson.compiler.TsonDataParser;
import io.ltr8.tson.compiler.TsonDocumentPeek;
import io.ltr8.tson.compiler.ast.RecordValue;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.meta.ChoiceBody;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.tson.suite.SuiteBindings;
import io.ltr8.tson.suite.SuiteCheckout;
import io.ltr8.tson.suite.Sidecar;
import io.ltr8.tson.suite.Vectors;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Stream;
import static io.ltr8.tson.suite.Sidecar.fieldText;
import static io.ltr8.tson.suite.Sidecar.fieldTextArray;
import static io.ltr8.tson.suite.Sidecar.hasField;
import static io.ltr8.tson.suite.Sidecar.outcomeOf;
import static io.ltr8.tson.suite.Sidecar.outcomePayload;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Runs the shared corpus's {@code class2/} vectors -- the Class 2 half of {@code ltr8-io-tson-test-suite},
 * against the {@link Tson} front door.
 *
 * <p><b>{@code RUNNER.md} in that repo is normative for this class</b>, exactly as it is for the Class 1
 * runner ({@code ConformanceSuiteTest}), and the two share what the rules are about: {@link Sidecar} reads a
 * sidecar and splices a subject's header, {@link Vectors} walks the tree.
 *
 * <p><b>Why the front door rather than the pipeline stages.</b> A Class 2 vector is about a phase boundary
 * -- did this schema resolve, did it link, does this document validate against it -- and those boundaries
 * are {@link Tson#validateSchema} and {@link Tson#validate}'s to own, not a test's to reassemble. Driving
 * the resolver and linker directly would measure a pipeline no consumer runs, and would quietly answer
 * "does it report?" differently from the library.
 *
 * <p><b>The three layers, and what each one's expected side is.</b>
 * <ul>
 *   <li>{@code schema/} -- [TSON-SCHEMA] §1.3 makes producing a resolved schema value a MUST and §8 fixes
 *       its serialization, so a valid vector states the resolved output in the spec's own form and this
 *       compares entry for entry, through {@link ResolvedForm}'s normalisations.</li>
 *   <li>{@code link/} -- individual facts about the linked namespace: §2.2.3's import closure, §5.4's
 *       derived disjointness, §8.2's {@code subtypes} index, and a kind's {@code members} index
 *       (§4.2).</li>
 *   <li>{@code validate/} -- a data document against a schema that loaded, where the expected side of a
 *       failure is §8.1's category and the RFC 6901 pointer into the data, and nothing else.</li>
 * </ul>
 *
 * <p><b>A fresh {@link Tson} per vector.</b> Each holds its own schema registry, and a vector registering a
 * schema must not be able to satisfy the next one's reference to it -- a corpus whose vectors depend on
 * their own running order measures the order.
 */
class Class2ConformanceSuiteTest {

    @TestFactory
    Stream<DynamicTest> schemaVectors() {
        return Vectors.in("class2", "schema", Class2ConformanceSuiteTest::checkSchemaVector);
    }

    @TestFactory
    Stream<DynamicTest> linkVectors() {
        return Vectors.in("class2", "link", Class2ConformanceSuiteTest::checkLinkVector);
    }

    @TestFactory
    Stream<DynamicTest> validateVectors() {
        return Vectors.in("class2", "validate", Class2ConformanceSuiteTest::checkValidateVector);
    }

    /** A fork of one processor, so every vector binds through its one context and a class is described once. */
    static Tson newTson() {
        return Processor.BASE.fork();
    }

    private static final class Processor {

        static final Tson BASE = build();

        private static Tson build() {
            // The schema.meta-resolving context, because a `schema/` vector binds a resolved-form document back
            // into the value model to compare it. It changes nothing for the other two layers. Both it and the meta
            // name binder add a host class for each record a corpus fixture's namespace types hold (SuiteBindings): a
            // value of one reads only into a class, when the resolver binds it and when its resolved output is
            // read back.
            //
            // Composed with temporal.tn's and policy.tn's libraries beside the standard ones: the corpus exercises every
            // bundled document.
            //
            // The source serves the corpus's own schemas beside the bundled ones, which is what lets a subject
            // `!!import` a fixture: the link layer's §2.2.3 vectors need a second schema document, and the
            // corpus publishes those under its own identity prefix rather than inventing a file convention.
            return Tson.builder().standard().library(TsonTemporal.LIBRARY).library(TsonPolicy.LIBRARY)
                    .config(ProcessorConfig.defaults().withDataBindContext(SuiteBindings.context())
                            .withSchemaAccess(SchemaAccess.of(Class2ConformanceSuiteTest::fetchSuiteSchema))).build();
        }
    }

    /** The corpus's own schemas, by the path under {@code schemas/} their identity ends in. */
    private static String fetchSuiteSchema(String uri) {
        String prefix = "tson.io/test-suite/schemas/";
        String identity = SchemaReference.parse(uri).identity();
        if (identity.startsWith(prefix)) {
            Path file = SuiteCheckout.schemasRoot().orElseThrow().resolve(identity.substring(prefix.length()));
            try {
                return Files.readString(file, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new SchemaFetchException(uri, SchemaFetchException.Reason.NOT_FOUND,
                        "no such corpus schema: " + file, e);
            }
        }
        return TsonBundledSchemas.fetch(uri);
    }

    // ── Schema-layer vectors: §8's resolved output ───────────────────────

    /** {@code imports}' first, then each bundled document among the rest, as a bundled document binds no class by name. */
    private static List<String> readingImports(List<String> imports) {
        List<String> under = new ArrayList<>();
        for (int i = 0; i < imports.size(); i++) {
            if (i == 0 || isBundled(imports.get(i))) {
                under.add(imports.get(i));
            }
        }
        return under;
    }

    private static boolean isBundled(String reference) {
        String kernel = SchemaReference.parse(TsonBundledSchemas.META_ID).identity();
        return SchemaReference.parse(reference).identity().startsWith(kernel.substring(0, kernel.lastIndexOf('/') + 1));
    }

    /**
     * A schema document, and what §8 says it resolves to.
     *
     * <p>The expected side is read with this implementation's own reader of meta.tn's model, so a vector that
     * writes something meta.tn does not admit fails here rather than being compared as-is -- which is what
     * makes the corpus's expected side validated data rather than a transcript.
     */
    private static void checkSchemaVector(String bucket, java.nio.file.Path subject, RecordValue sidecar)
            throws IOException {
        Tson tson = newTson();
        String source = Sidecar.subjectSource(subject);
        List<Diagnostic> problems = tson.validateSchema(source);

        switch (outcomeOf(sidecar)) {
            case "valid" -> {
                assertEquals(List.of(), problems, "a valid schema vector must load cleanly");
                Map<String, Top> ours = ResolvedForm.ownEntries(tson, identityOf(source));
                // Under the subject's own imports, which an instance of its namespace type needs (RUNNER.md) -- its
                // first, and every bundled document beside it, a library declaring constructors of its own
                // (numeric.tn's `numeric.integer_type`). Reading under every fixture binds every record of their
                // closure, and SuiteBindings binds by name, one class per name across the whole corpus: a second
                // fixture's `order` would meet a class written for another's.
                Map<String, Object> expected = ResolvedForm.readResolved(tson,
                        fieldText(outcomePayload(sidecar), "resolved"),
                        readingImports(TsonDocumentPeek.of(source).header().imports()));
                assertEquals(new TreeSet<>(expected.keySet()), new TreeSet<>(ours.keySet()),
                        "the resolved schema does not declare the entries the vector states");
                expected.forEach((name, definition) -> assertEquals(
                        ResolvedForm.rendered(definition), ResolvedForm.rendered(ours.get(name)),
                        name + " does not resolve to what the vector states"));
                // §8.2's key annotation: each declared application states, on its key, the application it is.
                assertEquals(ResolvedForm.markedApplications(fieldText(outcomePayload(sidecar), "resolved")),
                        ResolvedForm.ourApplications(tson, identityOf(source)),
                        "the entries' @meta.application are not the ones the vector states");
                // §8.1's other key annotation: each declared completion states the incomplete entries it closed.
                assertEquals(ResolvedForm.markedCompletions(fieldText(outcomePayload(sidecar), "resolved")),
                        ResolvedForm.ourCompletions(tson, identityOf(source)),
                        "the entries' @meta.completion are not the ones the vector states");
            }
            case "error" -> assertSchemaLoadFailed(sidecar, problems);
            case "refused" -> assertRefused(sidecar, problems, "schema");
            default -> fail("unknown schema-layer outcome: " + outcomeOf(sidecar));
        }
    }

    /**
     * §8.1's fifth outcome at the schema and validate layers: the {@code subject} is <b>refused by this
     * processor</b> under one of §8.2's name-hygiene rules, over the scopes [TSON-SCHEMA] §11.4 supplies --
     * a schema's names, or a value that is a name and the keys of a map keyed by one.
     *
     * <p>{@code checkRefusedVector}'s peer, asserting the same two halves for the same reason: something was
     * refused, and nothing was reported as a verdict on the document's correctness. A processor that reported
     * a confusable declaration the way it reports an unresolved reference has not passed the vector -- §8.2
     * keeps these out of validity because they read data the UCD does not freeze, and being able to tell them
     * apart is the whole of it.
     */
    private static void assertRefused(RecordValue sidecar, List<Diagnostic> problems, String subject) {
        RecordValue refusal = outcomePayload(sidecar);
        String stated = fieldText(refusal, "unicode");
        // The version of the default policy, which the vectors are read under.
        String inForce = ProcessorPolicy.defaults().unicodeDataVersion();
        Assumptions.assumeTrue(inForce.equals(stated),
                "vector computed against UTS #39 data for Unicode " + stated + "; this implementation "
                        + "answers from " + inForce);

        assertFalse(problems.isEmpty(), "the " + subject + " is refused, but it was read without a diagnostic");
        assertTrue(problems.stream().anyMatch(diagnostic -> diagnostic.code().isNameRefusal()),
                "expected a §8.2 refusal (" + fieldText(refusal, "mechanism") + "); got " + problems);
        problems.forEach(diagnostic -> assertTrue(diagnostic.code().isNameRefusal(),
                "a refused " + subject + " must not also be reported invalid: " + diagnostic));
        assertRefusalMatches(refusal, problems);
    }

    /**
     * The code a refusal by the rule the vector names reports.
     *
     * <p><b>An explicit table, not a string transformation.</b> The corpus spells §8.2's own headings
     * ({@code sidecar-common.tn}'s {@code hygiene_mechanism}: {@code skeleton-distinctness},
     * {@code identifier-status}, {@code restriction-level}), where this implementation names each code for
     * what it <em>found</em> -- §8.2's vocabulary is exact and is jargon a consumer reading an error body
     * cannot decode. The two vocabularies are deliberately different, so the mapping is written down.
     */
    private static Diagnostic.Code statedRule(RecordValue refusal) {
        String stated = fieldText(refusal, "mechanism");
        return switch (stated) {
            case "skeleton-distinctness" -> Diagnostic.Code.CONFUSABLE_NAMES;
            case "identifier-status" -> Diagnostic.Code.RESTRICTED_CHARACTER;
            case "restriction-level" -> Diagnostic.Code.RESTRICTED_SCRIPT;
            default -> throw new AssertionError("unknown §8.2 name-hygiene rule in a vector: " + stated);
        };
    }

    /**
     * <b>The vector names the rule it exercises, so the refusal must report the matching code</b> -- one
     * code per rule, since the three want three different remedies and a runner checking only "some refusal
     * happened" would pass a processor that refused for the wrong reason.
     *
     * <p><b>The data version §8.2 requires a refusal to name is the processor's, not the diagnostic's</b>
     * ({@link ProcessorPolicy#unicodeDataVersion()}, which the caller has already matched against the vector's
     * own {@code unicode} field before running it -- a version this implementation does not carry is a
     * legitimate skip). It is constant for every refusal in a run, so it is stated once beside the
     * diagnostics rather than stamped onto each of them.
     */
    private static void assertRefusalMatches(RecordValue refusal, List<Diagnostic> reported) {
        assertTrue(reported.stream().anyMatch(d -> d.code() == statedRule(refusal)),
                () -> "vector names " + fieldText(refusal, "mechanism") + "; got " + reported);
    }


    // ── Link-layer vectors: §2.2.3, §5.4, §5.10.1, §8.2 ──────────────────

    /** What linking makes of a schema that has already resolved. */
    private static void checkLinkVector(String bucket, java.nio.file.Path subject, RecordValue sidecar)
            throws IOException {
        Tson tson = newTson();
        String source = Sidecar.subjectSource(subject);
        List<Diagnostic> problems = tson.validateSchema(source);

        switch (outcomeOf(sidecar)) {
            case "valid" -> {
                assertEquals(List.of(), problems, "a valid link vector must load cleanly");
                assertLinkedNamespaceMatches(outcomePayload(sidecar),
                        tson.bindRegistry().core().resolveLinked(identityOf(source)));
            }
            case "error" -> assertSchemaLoadFailed(sidecar, problems);
            default -> fail("unknown link-layer outcome: " + outcomeOf(sidecar));
        }
    }

    private static void assertLinkedNamespaceMatches(RecordValue expected, TsonSchema linked) {
        var entries = linked.entries();

        if (hasField(expected, "binds")) {
            var bound = new TreeSet<>(entries.keySet());
            for (String name : fieldTextArray(expected, "binds")) {
                assertTrue(bound.contains(name), "the linked namespace does not bind '" + name + "'; it binds " + bound);
            }
        }
        if (hasField(expected, "disjoint")) {
            for (RecordValue claim : Sidecar.fieldRecordArray(expected, "disjoint")) {
                String name = fieldText(claim, "name");
                Top definition = definitionOf(entries, name);
                assertEquals(Boolean.parseBoolean(fieldText(claim, "value")),
                        ((ChoiceBody) definition).disjoint().orElseThrow(() ->
                                new AssertionError(name + " has no derived disjointness at all")),
                        "§5.4 disjointness of " + name);
            }
        }
        if (hasField(expected, "subtypes")) {
            for (RecordValue claim : Sidecar.fieldRecordArray(expected, "subtypes")) {
                String name = fieldText(claim, "name");
                Top definition = definitionOf(entries, name);
                assertEquals(new TreeSet<>(fieldTextArray(claim, "subtypes")),
                        new TreeSet<>(TypeChain.subtypesOf(definition)), "§8.2 subtypes index of " + name);
            }
        }
        if (hasField(expected, "members")) {
            for (RecordValue claim : Sidecar.fieldRecordArray(expected, "members")) {
                String name = fieldText(claim, "name");
                // The names a reference over a constructor admits, derived at link and compared as a set.
                if (!(definitionOf(entries, name) instanceof RefBody kind) || !kind.namesTypes()) {
                    throw new AssertionError(name + " is no reference over a constructor, so it admits no members");
                }
                assertEquals(new TreeSet<>(fieldTextArray(claim, "members")), new TreeSet<>(kind.memberNames()),
                        "the members index of " + name);
            }
        }
    }

    private static Top definitionOf(Namespace<Top> entries, String name) {
        Top definition = entries.get(name);
        if (definition == null) {
            throw new AssertionError("the linked namespace binds no entry '" + name + "'");
        }
        return definition;
    }

    // ── Validate-layer vectors: data against a schema that loaded ────────

    /**
     * A data document read against the schema its sidecar names -- the layer where [TSON-DATA] §8.1's
     * {@code validation} category is finally reachable, being "reserved for data checked against a
     * successfully loaded schema".
     *
     * <p>Read through a collecting receiver, so a document with two problems reports both and a vector
     * naming one of them is not claiming it is the only one.
     */
    private static void checkValidateVector(String bucket, java.nio.file.Path subject, RecordValue sidecar)
            throws IOException {
        byte[] raw = Sidecar.subjectBytes(subject);
        List<Diagnostic> reported = new ArrayList<>();
        newTson().treeReader().withDiagnostics(reported::add).read(new ByteArrayInputStream(raw));

        switch (outcomeOf(sidecar)) {
            case "valid" -> assertEquals(List.of(), reported, "a valid document must read without a diagnostic");
            case "error" -> {
                assertFalse(reported.isEmpty(), "the document is invalid, but nothing was reported");
                RecordValue expected = outcomePayload(sidecar);
                String category = fieldText(expected, "category");
                if (category.equals("parser")) {
                    // A Class 2 read reports a base-syntax failure under no category of its own, so the data
                    // grammar's verdict is taken where it is made: the document fails the Class 1 parse.
                    assertThrows(ParseException.class,
                            () -> new TsonDataParser(new ByteArrayInputStream(raw)).parseDocument());
                    return;
                }
                String path = hasField(expected, "path") ? fieldText(expected, "path") : null;
                assertTrue(reported.stream().anyMatch(diagnostic -> matches(diagnostic, category, path)),
                        "no diagnostic is a " + category + " error"
                                + (path == null ? "" : " at path '" + path + "'") + "; got " + reported);
            }
            case "refused" -> assertRefused(sidecar, reported, "document");
            default -> fail("unknown validate-layer outcome: " + outcomeOf(sidecar));
        }
    }

    private static boolean matches(Diagnostic diagnostic, String category, String path) {
        return categoryOf(diagnostic).equals(category)
                && (path == null || diagnostic.path().map(path::equals).orElse(false));
    }

    // ── §8.1 categories (RUNNER.md rule 3) ───────────────────────────────

    /**
     * A schema-layer or link-layer {@code error} vector: the schema did not load, which is what
     * [TSON-DATA] §8.1 calls a resolver error whatever rule it broke.
     *
     * <p><b>The category is the phase's here, not the diagnostic code's</b>, and §8.1 says so outright:
     * "every error that makes a schema fail to load or ingest -- incoherent constraint values, invalid
     * defaults, refuted assertions, failed ingest checks -- is a resolver error, however value-like the
     * violated rule, because it is detected while resolving the schema. Validation errors are reserved for
     * data checked against a successfully loaded schema." A schema-authoring mistake that this library
     * happens to catch through the kernel's own compiled reader arrives carrying a record-shaped code,
     * and it is still a resolver error: the code says which rule, the phase says which category.
     *
     * <p>What is still checked per diagnostic is that each one is a <em>verdict</em>. A gap, a binding
     * mismatch or an unobtainable schema says the vector could not be judged, and letting one stand for a
     * refusal is how a corpus comes to pass on the strength of not having been run.
     */
    private static void assertSchemaLoadFailed(RecordValue sidecar, List<Diagnostic> problems) {
        assertEquals("resolver", fieldText(outcomePayload(sidecar), "category"),
                "every Class 2 schema- and link-layer error is a resolver error (§8.1)");
        assertFalse(problems.isEmpty(), "the schema is invalid, but it loaded without a diagnostic");
        problems.forEach(Class2ConformanceSuiteTest::assertIsAVerdict);
    }

    /**
     * §8.1's four categories, from a {@link Diagnostic} reported over data. Three of this library's codes
     * are deliberately not a verdict on the document and so belong to no category at all, and two more are
     * §8.2 policy refusals, which §8.1 says MUST NOT be reported in any of the four -- a vector that lands
     * on one of those five is not a vector that passed.
     */
    private static String categoryOf(Diagnostic diagnostic) {
        assertIsAVerdict(diagnostic);
        return switch (diagnostic.code()) {
            case FIELD_REQUIRED, FIELD_FIXED, FIELD_GROUP, TYPE_MISMATCH, WRONG_ARITY, UNRECOGNIZED_FIELD,
                 ATOM_CONSTRAINT_VIOLATION, VALIDATION_ERROR -> "validation";
            // ATOM_FORM_INVALID is here and not above because §8.1 puts it here: "a token that a built-in
            // atom's parsing contract rejects (§5.2) -- the structural parser has already accepted the
            // document before an atom contract is consulted, so contract failures resolve, they do not
            // parse." Only the range violation beside it is a validation error.
            case UNKNOWN_TYPE_REF, SCOPE_NOT_ADMITTED, UNKNOWN_TYPE, DUPLICATE_FIELD, DUPLICATE_MAP_KEY,
                 SCHEMA_ERROR, ATOM_FORM_INVALID -> "resolver";
            case RESTRICTED_CHARACTER, RESTRICTED_SCRIPT, CONFUSABLE_NAMES -> fail(
                    "§8.2 name hygiene is a policy refusal, which §8.1 says MUST NOT be reported in any of "
                            + "the four categories: " + diagnostic);
            default -> fail("unclassified diagnostic code: " + diagnostic);
        };
    }

    private static void assertIsAVerdict(Diagnostic diagnostic) {
        switch (diagnostic.code()) {
            case NOT_IMPLEMENTED, BIND_MISMATCH, SCHEMA_NOT_PERMITTED, SCHEMA_NOT_FOUND,
                    SCHEMA_UNREACHABLE, SCHEMA_TIMEOUT, SCHEMA_TOO_LARGE -> fail(
                    "this is not a verdict on the document -- it says the vector could not be checked: "
                            + diagnostic);
            default -> {
            }
        }
    }

    /** The identity a subject claims for itself, which is what its resolved form is registered under. */
    private static String identityOf(String source) {
        return TsonDocumentPeek.of(source).header().id().orElseThrow(() ->
                new AssertionError("a class2/ subject must carry its own !!id"));
    }
}
