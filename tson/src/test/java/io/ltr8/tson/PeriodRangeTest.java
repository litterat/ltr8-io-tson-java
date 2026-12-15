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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A period outside -2147483648 to 2147483647 months is a validation error, as a duration past its magnitude is
 * ([TSON-DATA] §5.4): the range is fixed, so every processor rejects the same document (SPEC-FEEDBACK.md #11).
 */
class PeriodRangeTest {

    private static final String ID = "https://example.test/period-range.tn";

    private static final String SCHEMA = """
            !!id:"https://example.test/period-range.tn"
            !!import:"https://tson.io/2026/40/m/meta.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema { box => { p: period } }
            """;

    private static final String REFUSAL = " is a period of a number of months outside -2147483648 to 2147483647, the "
            + "range a period carries -- a span this long is a quantity in a unit a schema names (§5.4)";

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

    private static void rejectedOnce(List<Diagnostic> reported, String text, String path, int line, int column) {
        assertEquals(1, reported.size(), reported.toString());
        Diagnostic rejected = reported.getFirst();
        assertEquals(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, rejected.code());
        assertTrue(rejected.code().verdict());
        assertTrue(rejected.message().endsWith("\"" + text + "\"" + REFUSAL), rejected.message());
        assertEquals(RANGE, rejected.expected());
        assertEquals(text, rejected.actual());
        assertEquals(path, rejected.path().orElseThrow());
        SourcePosition at = rejected.dataPosition().orElseThrow();
        assertEquals(line + ":" + column, at.line() + ":" + at.column());
    }

    @Test
    void aSchemalessDocumentIsRejected() {
        for (String text : new String[] {"P2147483648M", "P178956971Y"}) {
            rejectedOnce(TSON.validate("!period " + text), text, "", 1, 9);
        }
    }

    @Test
    void aSchemaDirectedTreeReadIsRejected() {
        for (String text : new String[] {"P2147483648M", "P178956971Y"}) {
            List<Diagnostic> reported = TSON.validate(boxed(text));
            rejectedOnce(reported, text, "/p", 2, 11);
            assertEquals("/box/p", reported.getFirst().schemaPointer().orElseThrow());
        }
    }

    @Test
    void aSchemaDirectedBindReadIsRejected() {
        for (String text : new String[] {"P2147483648M", "P178956971Y"}) {
            DiagnosticsCollector problems = DiagnosticsReceiver.collecting();
            TSON.objectReader().withDiagnostics(problems).read(boxed(text), Box.class);
            rejectedOnce(problems.diagnostics(), text, "/p", 2, 11);
        }
    }

    /** The range is two's complement, so it is lopsided by one: the most negative period is read. */
    @Test
    void theRangeIsLopsidedByOne() {
        assertEquals(List.of(), TSON.validate(boxed("-P2147483648M")));
        assertEquals(List.of(), TSON.validate(boxed("P2147483647M")));
        assertEquals(new Box(Period.ofMonths(Integer.MIN_VALUE).normalized()),
                TSON.objectReader().read(boxed("-P2147483648M"), Box.class));
        rejectedOnce(TSON.validate(boxed("P2147483648M")), "P2147483648M", "/p", 2, 11);
        rejectedOnce(TSON.validate(boxed("-P2147483649M")), "-P2147483649M", "/p", 2, 11);
    }

    /** A schema stating such a period is the author's error, as one stating a duration past its magnitude is. */
    @Test
    void aSchemaStatingSuchAPeriodIsASchemaError() {
        for (String declaration : new String[] {"t => !period ^ { max: P9999999999M }",
                "t => { p?: period ~ P9999999999M }"}) {
            List<Diagnostic> reported = Tson.standard().validateSchema("""
                    !!id:"https://example.test/period-range-schema.tn"
                    !!import:"https://tson.io/2026/40/m/meta.tn"
                    !!import:"https://tson.io/2026/40/m/core.tn"
                    !schema { %s }
                    """.formatted(declaration));
            assertEquals(1, reported.size(), reported.toString());
            assertEquals(Diagnostic.Code.SCHEMA_ERROR, reported.getFirst().code(), declaration);
            assertEquals("/t", reported.getFirst().schemaPointer().orElseThrow());
            assertTrue(reported.getFirst().message().contains("\"P9999999999M\"" + REFUSAL),
                    reported.getFirst().message());
        }
    }
}
