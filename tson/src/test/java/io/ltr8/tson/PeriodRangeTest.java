package io.ltr8.tson;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.DiagnosticsCollector;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.SourcePosition;
import io.ltr8.tson.bundled.BundledTson;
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
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !!import:"https://tson.io/2027/41/m/temporal.tn"
            !schema { box => { p: period } }
            """;

    private static final String REFUSAL = ", the end of the range a period carries -- a span this long is a quantity in "
            + "a unit a schema names (§5.4)";

    public record Box(Period p) {
    }

    private static final Tson TSON = governing();

    private static Tson governing() {
        Tson tson = BundledTson.of(ProcessorConfig.defaults().withDataBindContext(DataBindContext.builder()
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
        boolean negative = text.startsWith("-");
        assertTrue(rejected.message().endsWith("\"" + text + "\" is a period of a number of months past "
                + (negative ? "-2147483648" : "2147483647") + REFUSAL), rejected.message());
        assertEquals(negative ? ">= -P2147483648M" : "<= P2147483647M", rejected.expected());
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
            List<Diagnostic> reported = BundledTson.of().validateSchema("""
                    !!id:"https://example.test/period-range-schema.tn"
                    !!import:"https://tson.io/2027/41/m/meta.tn"
                    !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                    !!import:"https://tson.io/2027/41/m/temporal.tn"
                    !schema { %s }
                    """.formatted(declaration));
            assertEquals(1, reported.size(), reported.toString());
            assertEquals(Diagnostic.Code.SCHEMA_ERROR, reported.getFirst().code(), declaration);
            assertEquals("/t", reported.getFirst().schemaPointer().orElseThrow());
            assertTrue(reported.getFirst().message().contains("\"P9999999999M\" is a period of a number of months past "
                    + "2147483647" + REFUSAL),
                    reported.getFirst().message());
        }
    }
}
