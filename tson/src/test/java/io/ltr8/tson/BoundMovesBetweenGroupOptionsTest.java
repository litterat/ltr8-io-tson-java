package io.ltr8.tson;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.bundled.BundledTson;
import io.ltr8.tson.schema.meta.Top;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.lang.reflect.RecordComponent;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A refinement may move a bound from one option of its field group to the other ([TSON-SCHEMA] §5.7, §5.11): the
 * refinement's option replaces its source's, and the family's tightening check judges the move, refusing an outward
 * one. Every numeric family, both ends, each direction; the refined body holds the surviving option alone, and a read
 * through it admits and refuses the boundary as that option says.
 */
class BoundMovesBetweenGroupOptionsTest {

    private static final String ID = "https://example.test/moves-1.tn";

    /** A numeric family's instance, and how it spells an integer as one of its values. */
    enum Family {
        INTEGER("integer", Integer::toString),
        DECIMAL("number", Integer::toString),
        FLOAT("float64", Integer::toString),
        RATIONAL("rational", n -> "\"" + n + "/1\"");

        final String instance;
        final IntFunction<String> spelled;

        Family(String instance, IntFunction<String> spelled) {
            this.instance = instance;
            this.spelled = spelled;
        }
    }

    private static String schema(Family family, String source, String refinement) {
        return """
                !!id:"%s"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema {
                  a => !%s ^ { %s }
                  b => a
                  t => !b ^ { %s }
                }
                """.formatted(ID, family.instance, bounds(family, source), bounds(family, refinement));
    }

    /** {@code min: 0}-style text with each integer spelled as {@code family} spells it. */
    private static String bounds(Family family, String text) {
        StringBuilder out = new StringBuilder();
        for (String part : text.split(" ")) {
            out.append(part.endsWith(":") ? part : family.spelled.apply(Integer.parseInt(part))).append(' ');
        }
        return out.toString().trim();
    }

    private static Tson tson(String schema) {
        return BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of((SchemaSource) uri -> schema)));
    }

    private static List<String> schemaErrors(String schema) {
        return tson(schema).validateSchema(schema).stream().map(Diagnostic::message).toList();
    }

    /** Whether {@code value} is a {@code t}. */
    private static boolean admits(Tson tson, Family family, int value) {
        return tson.validate("!!import:\"%s\"\n!t %s".formatted(ID, family.spelled.apply(value))).isEmpty();
    }

    private static Optional<?> facet(Top body, String component) {
        for (RecordComponent each : body.getClass().getRecordComponents()) {
            if (each.getName().equals(component)) {
                try {
                    return (Optional<?>) each.getAccessor().invoke(body);
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(e);
                }
            }
        }
        throw new AssertionError(body.getClass() + " has no " + component);
    }

    /** {@code source} then {@code refinement} resolves, {@code t} holds only {@code kept} of the pair, and reads so. */
    private static void moves(Family family, String source, String refinement, String kept, String dropped,
                              Map<Integer, Boolean> reads) {
        String schema = schema(family, source, refinement);
        assertEquals(List.of(), schemaErrors(schema), schema);
        Tson tson = tson(schema);
        Top body = tson.resolve(schema).entries().get("t");
        assertTrue(facet(body, kept).isPresent(), () -> kept + " is gone from " + body);
        assertFalse(facet(body, dropped).isPresent(), () -> dropped + " survives in " + body);
        reads.forEach((value, admitted) ->
                assertEquals(admitted, admits(tson, family, value), () -> family + " " + value + " under " + body));
    }

    private static void refused(Family family, String source, String refinement) {
        String schema = schema(family, source, refinement);
        List<String> errors = schemaErrors(schema);
        assertEquals(1, errors.size(), schema + errors);
        assertTrue(errors.getFirst().contains("not a valid refinement"), errors::toString);
    }

    @ParameterizedTest
    @EnumSource(Family.class)
    void anExclusiveFloorAboveAnInclusiveOneIsAllowed(Family family) {
        moves(family, "min: 0", "exclusive_min: 1", "exclusiveMin", "min", Map.of(1, false, 2, true, 0, false));
    }

    @ParameterizedTest
    @EnumSource(Family.class)
    void anExclusiveFloorBelowAnInclusiveOneIsRefused(Family family) {
        refused(family, "min: 0", "exclusive_min: -1");
    }

    @ParameterizedTest
    @EnumSource(Family.class)
    void anInclusiveFloorMadeExclusiveDropsTheBoundItself(Family family) {
        moves(family, "min: 0", "exclusive_min: 0", "exclusiveMin", "min", Map.of(0, false, 1, true));
    }

    @ParameterizedTest
    @EnumSource(Family.class)
    void anExclusiveFloorMadeInclusiveAtItsValueIsRefused(Family family) {
        refused(family, "exclusive_min: 0", "min: 0");
    }

    @ParameterizedTest
    @EnumSource(Family.class)
    void anInclusiveFloorAboveAnExclusiveOneIsAllowed(Family family) {
        moves(family, "exclusive_min: 0", "min: 1", "min", "exclusiveMin", Map.of(1, true, 0, false));
    }

    @ParameterizedTest
    @EnumSource(Family.class)
    void anExclusiveCeilingBelowAnInclusiveOneIsAllowed(Family family) {
        moves(family, "max: 0", "exclusive_max: -1", "exclusiveMax", "max", Map.of(-1, false, -2, true, 0, false));
    }

    @ParameterizedTest
    @EnumSource(Family.class)
    void anExclusiveCeilingAboveAnInclusiveOneIsRefused(Family family) {
        refused(family, "max: 0", "exclusive_max: 1");
    }

    @ParameterizedTest
    @EnumSource(Family.class)
    void anInclusiveCeilingMadeExclusiveDropsTheBoundItself(Family family) {
        moves(family, "max: 0", "exclusive_max: 0", "exclusiveMax", "max", Map.of(0, false, -1, true));
    }

    @ParameterizedTest
    @EnumSource(Family.class)
    void anExclusiveCeilingMadeInclusiveAtItsValueIsRefused(Family family) {
        refused(family, "exclusive_max: 0", "max: 0");
    }

    @ParameterizedTest
    @EnumSource(Family.class)
    void anInclusiveCeilingBelowAnExclusiveOneIsAllowed(Family family) {
        moves(family, "exclusive_max: 0", "max: -1", "max", "exclusiveMax", Map.of(-1, true, 0, false));
    }

    /** A refinement of a type another schema declares moves its bound as one of this schema's own does. */
    @org.junit.jupiter.api.Test
    void aRefinementOfAnImportedTypeMovesItsBound() {
        String base = """
                !!id:"https://example.test/moves-base-1.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema {
                  a => !integer ^ { min: 0 }
                }
                """;
        String schema = """
                !!id:"%s"
                !!import:"https://example.test/moves-base-1.tn"
                !schema {
                  t => !a ^ { exclusive_min: 1 }
                  u => !a ^ { exclusive_min: -1 }
                }
                """.formatted(ID);
        Tson tson = BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(
                (SchemaSource) uri -> uri.contains("moves-base") ? base : schema)));
        List<String> errors = tson.validateSchema(schema).stream().map(Diagnostic::message).toList();
        assertEquals(1, errors.size(), errors::toString);
        assertTrue(errors.getFirst().startsWith("'u': not a valid refinement"), errors::toString);
    }

    /** A temporal family's bound pair is a group the move crosses too, judged on its own order. */
    @org.junit.jupiter.api.Test
    void aDateBoundMovesBetweenItsOptions() {
        String schema = """
                !!id:"%s"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema {
                  a => !date ^ { min: 2026-01-01 }
                  t => !a ^ { exclusive_min: 2026-01-01 }
                  u => !a ^ { exclusive_min: 2025-12-31 }
                }
                """.formatted(ID);
        List<String> errors = schemaErrors(schema);
        assertEquals(1, errors.size(), errors::toString);
        assertTrue(errors.getFirst().startsWith("'u': not a valid refinement"), errors::toString);
    }

    /** A constructor's application states one body, so two options in it are two chosen. */
    @org.junit.jupiter.api.Test
    void anApplicationWritingBothOptionsIsTheGroupsError() {
        String schema = """
                !!id:"%s"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema {
                  t => !numeric.integer_type { min: 0  exclusive_min: 1 }
                }
                """.formatted(ID);
        List<String> errors = schemaErrors(schema);
        assertEquals(1, errors.size(), errors::toString);
        assertTrue(errors.getFirst().contains("at most one option of (min | exclusive_min)"), errors::toString);
    }

    /** One body naming both options of a group chooses two, which no source makes a move. */
    @ParameterizedTest
    @EnumSource(Family.class)
    void oneRefinementWritingBothOptionsIsTheGroupsError(Family family) {
        List<String> errors = schemaErrors(schema(family, "max: 9", "min: 0 exclusive_min: 1"));
        assertEquals(1, errors.size(), errors::toString);
        assertTrue(errors.getFirst().contains("at most one option of (min | exclusive_min)"), errors::toString);
    }
}
