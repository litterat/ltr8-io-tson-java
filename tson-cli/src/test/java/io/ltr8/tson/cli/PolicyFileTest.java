package io.ltr8.tson.cli;

import io.ltr8.tson.base.policy.LimitsPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code --policy FILE}: a deployment's policy document, named at the call site, configures the run. */
class PolicyFileTest {

    private static final String IMPORT = "!!import:\"https://tson.io/2027/41/m/policy.tn\"\n";

    /** The corpus's deployment policy: everything at policy.tn's defaults but two limits. */
    private static final String DEPLOYMENT = IMPORT + """
            !policy.processor {
              identifier_policy: { level: HIGHLY_RESTRICTIVE  per_segment: false  skeleton_distinctness: true
                                   permitting: [] }
              token_policy: { level: UNRESTRICTED  permitting: [] }
              limits: { max_depth: 128  max_document_size: 9223372036854775807 }
            }
            """;

    private static final String RELAXED = IMPORT + """
            !policy.processor {
              identifier_policy: { level: MODERATELY_RESTRICTIVE  per_segment: true  skeleton_distinctness: true
                                   permitting: [[Latin Greek]] }
              token_policy: { level: SINGLE_SCRIPT  permitting: [[Latin Cyrillic]] }
              unicode_data_version: "17.0"
              limits: { max_depth: 2 }
            }
            """;

    private static final String DEEP = "[[[[[1]]]]]\n";

    /**
     * policy.tn's numeric literal length, 4,096 when the file leaves it out, is past what this processor reads, so
     * the policy printed is the one applied: the ceiling.
     */
    @Test
    void tsonPolicyPrintsThePolicyTheFileGivesWithEachLimitAsHeld(@TempDir Path dir) throws IOException {
        Path policy = write(dir, "policy.tn", DEPLOYMENT);

        String out = captureStdout(() -> assertEquals(0, run("policy", "--policy", policy.toString())));

        assertTrue(out.contains("max depth:                  128"), out);
        assertTrue(out.contains("max numeric literal length: " + LimitsPolicy.MOST_NUMERIC_LITERAL_LENGTH), out);
        assertTrue(out.contains("max document size:          9223372036854775807"), out);
        assertTrue(out.contains("identifier policy:          HIGHLY_RESTRICTIVE"), out);
    }

    @Test
    void theFilesSwitchesScriptsAndDataVersionAreApplied(@TempDir Path dir) throws IOException {
        Path policy = write(dir, "policy.tn", RELAXED);

        String out = captureStdout(() -> assertEquals(0, run("policy", "--policy", policy.toString())));

        assertTrue(out.contains("identifier policy:          MODERATELY_RESTRICTIVE per segment permitting"
                + " [Greek+Latin]"), out);
        assertTrue(out.contains("token policy:               SINGLE_SCRIPT permitting [Cyrillic+Latin]"), out);
        assertTrue(out.contains("unicode data:               17.0"), out);
        assertTrue(out.contains("max depth:                  2"), out);
    }

    @Test
    void aFlagBesideTheFileReplacesTheOneSettingItNames(@TempDir Path dir) throws IOException {
        Path policy = write(dir, "policy.tn", RELAXED);

        String out = captureStdout(() -> assertEquals(0, run("policy", "--policy", policy.toString(),
                "--identifier-policy", "single-script", "--identifier-allow-look-alikes", "--max-depth", "9",
                "--max-wait-depth", "5", "--token-policy", "highly-restrictive")));

        assertTrue(out.contains("identifier policy:          SINGLE_SCRIPT per segment permitting [Greek+Latin]"
                + " without skeleton distinctness"), out);
        assertTrue(out.contains("token policy:               HIGHLY_RESTRICTIVE permitting [Cyrillic+Latin]"), out);
        assertTrue(out.contains("unicode data:               17.0"), out);
        assertTrue(out.contains("max depth:                  9"), out);
        assertTrue(out.contains("max wait depth:             5"), out);
    }

    @Test
    void validateAndCompileAreJudgedUnderTheFile(@TempDir Path dir) throws IOException {
        Path relaxed = write(dir, "relaxed.tn", RELAXED);
        Path ascii = write(dir, "ascii.tn", DEPLOYMENT.replace("level: HIGHLY_RESTRICTIVE", "level: ASCII_ONLY"));
        Path deep = write(dir, "deep.tn", DEEP);
        Path schema = write(dir, "schema.tn", """
                !!id:"https://example.test/s.tn"
                !!import:"https://tson.io/2027/41/m/core.tn"
                !schema { caf\u00e9 => { b: text } }
                """);

        String validated = captureStdout(() -> assertEquals(1,
                run("validate", "--output", "json", "--policy", relaxed.toString(), deep.toString())));
        assertTrue(validated.contains("LIMIT_EXCEEDED"), validated);
        assertTrue(validated.contains("\"max_depth\":2,"), validated);
        assertTrue(validated.contains("\"unicode_data_version\":\"17.0\""), validated);

        captureStdout(() -> assertEquals(0, run("compile", schema.toString())));
        String compiled = captureStdout(() -> assertEquals(1,
                run("compile", "--output", "json", "--policy", ascii.toString(), schema.toString())));
        assertTrue(compiled.contains("RESTRICTED_SCRIPT"), compiled);
        assertTrue(compiled.contains("\"level\":\"ASCII_ONLY\""), compiled);
    }

    /**
     * [TSON-DATA] §8.2: no document selects the policy it is judged under. A policy document given to {@code
     * validate} is a document like any other, judged under the run's policy, and configures nothing.
     */
    @Test
    void aValidatedPolicyDocumentConfiguresNothing(@TempDir Path dir) throws IOException {
        Path strict = write(dir, "strict.tn", DEPLOYMENT.replace("max_depth: 128", "max_depth: 1"));
        Path deep = write(dir, "deep.tn", DEEP);
        Path applied = write(dir, "applied.tn", DEPLOYMENT);

        String unconfigured = captureStdout(() -> assertEquals(0,
                run("validate", "--output", "json", strict.toString(), deep.toString())));
        assertTrue(unconfigured.contains("\"max_depth\":" + LimitsPolicy.DEFAULT_MAX_DEPTH + ","), unconfigured);

        String configured = captureStdout(() -> assertEquals(0, run("validate", "--output", "json",
                "--policy", applied.toString(), strict.toString(), deep.toString())));
        assertTrue(configured.contains("\"max_depth\":128,"), configured);
    }

    /** A bad policy file is a bad flag value: exit 2 and the reason on stderr, never 70 and never a verdict. */
    @Test
    void aFileThatCannotBeAppliedIsAUsageError(@TempDir Path dir) throws IOException {
        refused(dir.resolve("absent.tn").toString(), "cannot read it: no such file");
        refused(write(dir, "broken.tn", IMPORT + "!policy.processor {").toString(), "is not a valid policy document");
        refused(write(dir, "invalid.tn", DEPLOYMENT.replace("max_depth: 128", "max_depth: 0")).toString(),
                "is not a valid policy document");
        refused(write(dir, "limits.tn", IMPORT + "!policy.limits { max_depth: 3 }\n").toString(),
                "its root is no !policy.processor");
        refused(write(dir, "plain.tn", "{ max_depth: 3 }\n").toString(), "its root is no !policy.processor");
        refused(write(dir, "unimported.tn", DEPLOYMENT.replace(IMPORT, "")).toString(),
                "is not a valid policy document");
        refused(write(dir, "schema.tn", "!!id:\"https://example.test/p.tn\"\n!schema {}\n").toString(),
                "is not a valid policy document");
        refused(write(dir, "klingon.tn", RELAXED.replace("[[Latin Cyrillic]]", "[[Klingon]]")).toString(),
                "token_policy.permitting names the script 'Klingon'");
        refused(write(dir, "version.tn", RELAXED.replace("\"17.0\"", "\"9.0\"")).toString(),
                "unicode_data_version is '9.0'");
    }

    @Test
    void oneFileIsTheBase(@TempDir Path dir) throws IOException {
        Path policy = write(dir, "policy.tn", DEPLOYMENT);

        usage("--policy names one policy file", "policy", "--policy", policy.toString(), "--policy",
                policy.toString());
        usage("--policy requires a value", "policy", "--policy");
    }

    /**
     * Whether a script combination given beside the file replaces the file's combinations or adds to them is not
     * settled, so neither is guessed.
     */
    @Test
    void aScriptCombinationIsNotTakenBesideTheFile(@TempDir Path dir) throws IOException {
        Path policy = write(dir, "policy.tn", DEPLOYMENT);

        usage("--token-scripts is not taken with --policy", "policy", "--policy", policy.toString(),
                "--token-scripts", "Latin+Greek");
        usage("--identifier-scripts is not taken with --policy", "policy", "--policy", policy.toString(),
                "--identifier-scripts", "Latin+Greek");
    }

    /**
     * The file's level is one it states, policy.tn requiring it, so a relaxation flag does not lift it as it lifts a
     * default; and a level flag that scans nothing voids the file's relaxations. Either is refused, as the flags
     * alone refuse a relaxation under a level that scans nothing.
     */
    @Test
    void aRelaxationUnderALevelThatScansNothingIsRefusedWhicheverSideStatesIt(@TempDir Path dir) throws IOException {
        Path unrestricted = write(dir, "unrestricted.tn",
                DEPLOYMENT.replace("level: HIGHLY_RESTRICTIVE", "level: UNRESTRICTED"));
        Path relaxed = write(dir, "relaxed.tn", RELAXED);

        usage("the policy file's identifier level unrestricted scans no scripts", "policy", "--policy",
                unrestricted.toString(), "--identifier-per-segment");
        usage("--token-policy unrestricted scans no scripts, so the relaxation the policy file states", "policy",
                "--policy", relaxed.toString(), "--token-policy", "unrestricted");
    }

    private static void refused(String file, String reason) throws IOException {
        usage("--policy " + file, "policy", "--policy", file);
        usage(reason, "policy", "--policy", file);
    }

    private static void usage(String message, String... args) throws IOException {
        String[] out = new String[1];
        String err = captureStderr(() -> out[0] = captureStdout(() -> assertEquals(2, run(args))));
        assertTrue(err.contains(message), err);
        assertTrue(err.contains("usage:"), err);
        assertEquals("", out[0]);
    }

    private static int run(String... args) {
        return TsonCli.run(args);
    }

    private static Path write(Path dir, String name, String content) throws IOException {
        return Files.writeString(dir.resolve(name), content);
    }

    private interface ThrowingRunnable {
        void run() throws IOException;
    }

    private static String captureStderr(ThrowingRunnable body) throws IOException {
        PrintStream original = System.err;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        System.setErr(new PrintStream(buffer, true, StandardCharsets.UTF_8));
        try {
            body.run();
        } finally {
            System.setErr(original);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }

    private static String captureStdout(ThrowingRunnable body) throws IOException {
        PrintStream original = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
        try {
            body.run();
        } finally {
            System.setOut(original);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }
}
