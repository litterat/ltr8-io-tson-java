package io.ltr8.tson;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.DiagnosticsCollector;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.SourcePosition;
import java.time.Period;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A period of more months than this processor holds is a limit refusal ([TSON-DATA] §8.1, §9.1), never a verdict and
 * never an escaping exception: the spec states no range for a period (SPEC-FEEDBACK.md #11), so the range is the
 * host's, -2147483648 to 2147483647 months, and a processor holding more reads the same document.
 */
class PeriodMonthsLimitTest {

    private static final String ID = "https://example.test/period-limit.tn";

    private static final String SCHEMA = """
            !!id:"https://example.test/period-limit.tn"
            !!import:"https://tson.io/2026/40/m/meta.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema { box => { p: period } }
            """;

    private static final String REFUSAL = " is a period of a number of months outside -2147483648 to 2147483647, the "
            + "months this processor holds a period to -- a limit of this processor's and no verdict on the document: "
            + "one that holds more reads it (§9.1)";

    private static final String RANGE = ">= -P2147483648M and <= P2147483647M";

    public record Box(Period p) {
    }

    private static final Tson TSON = governing();

    private static Tson governing() {
        Tson tson = Tson.of(ProcessorConfig.defaults().withDataBindContext(DataBindContext.builder()
                .nameBinder(DataNameBinder.ofMap(Map.of("box", Box.class))).build()));
        tson.resolve(SCHEMA);
        return tson;
    }

    private static String boxed(String period) {
        return "!!import:\"" + ID + "\"\n!box { p: " + period + " }";
    }

    private static void refusedOnce(List<Diagnostic> reported, String text, String path, int line, int column) {
        assertEquals(1, reported.size(), reported.toString());
        Diagnostic refused = reported.getFirst();
        assertEquals(Diagnostic.Code.LIMIT_EXCEEDED, refused.code());
        assertFalse(refused.code().verdict());
        assertTrue(refused.message().endsWith("'" + text + "'" + REFUSAL), refused.message());
        assertEquals(RANGE, refused.expected());
        assertEquals(text, refused.actual());
        assertEquals(path, refused.path().orElseThrow());
        SourcePosition at = refused.dataPosition().orElseThrow();
        assertEquals(line + ":" + column, at.line() + ":" + at.column());
    }

    @Test
    void aSchemalessDocumentIsRefused() {
        for (String text : new String[] {"P2147483648M", "P178956971Y"}) {
            refusedOnce(TSON.validate("!period " + text), text, "", 1, 9);
        }
    }

    @Test
    void aSchemaDirectedTreeReadIsRefused() {
        for (String text : new String[] {"P2147483648M", "P178956971Y"}) {
            List<Diagnostic> reported = TSON.validate(boxed(text));
            refusedOnce(reported, text, "/p", 2, 11);
            assertEquals("/box/p", reported.getFirst().schemaPointer().orElseThrow());
        }
    }

    @Test
    void aSchemaDirectedBindReadIsRefused() {
        for (String text : new String[] {"P2147483648M", "P178956971Y"}) {
            DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
            TSON.objectReader().withDiagnostics(problems).read(boxed(text), Box.class);
            refusedOnce(problems.diagnostics(), text, "/p", 2, 11);
        }
    }

    /** The range is two's complement, so it is lopsided by one: the most negative period is read. */
    @Test
    void theRangeIsAnIntsLopsidedByOne() {
        assertEquals(List.of(), TSON.validate(boxed("-P2147483648M")));
        assertEquals(List.of(), TSON.validate(boxed("P2147483647M")));
        assertEquals(new Box(Period.ofMonths(Integer.MIN_VALUE).normalized()),
                TSON.objectReader().read(boxed("-P2147483648M"), Box.class));
        refusedOnce(TSON.validate(boxed("P2147483648M")), "P2147483648M", "/p", 2, 11);
        refusedOnce(TSON.validate(boxed("-P2147483649M")), "-P2147483649M", "/p", 2, 11);
    }

    /**
     * A schema stating such a period is refused in the same terms: not the author's error, since the spec admits
     * the value, and no gap of this library's, since the limit is its chosen range.
     */
    @Test
    void aSchemaStatingSuchAPeriodIsRefusedAndNotThrown() {
        for (String declaration : new String[] {"t => !period ^ { max: P9999999999M }",
                "t => { p?: period ~ P9999999999M }"}) {
            List<Diagnostic> reported = Tson.standard().validateSchema("""
                    !!id:"https://example.test/period-limit-schema.tn"
                    !!import:"https://tson.io/2026/40/m/meta.tn"
                    !!import:"https://tson.io/2026/40/m/core.tn"
                    !schema { %s }
                    """.formatted(declaration));
            assertEquals(1, reported.size(), reported.toString());
            assertEquals(Diagnostic.Code.LIMIT_EXCEEDED, reported.getFirst().code(), declaration);
            assertEquals("/t", reported.getFirst().schemaPointer().orElseThrow());
            assertTrue(reported.getFirst().message().contains("'P9999999999M'" + REFUSAL),
                    reported.getFirst().message());
        }
    }
}
