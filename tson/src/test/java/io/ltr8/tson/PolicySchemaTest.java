package io.ltr8.tson;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.unicode.identifier.RestrictionLevel;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.bundled.PolicyTson;
import io.ltr8.tson.policy.TsonPolicy;
import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.tson.base.policy.LimitsPolicy;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import io.ltr8.tson.tree.TsonAtom;
import io.ltr8.tson.tree.TsonRecord;
import org.junit.jupiter.api.Test;

/**
 * {@code policy.tn}, the processor policy's vocabulary ([TSON-DATA] §8.2, §9.1), against the code that applies it:
 * {@code policy.restriction_level} is UTS #39 §5.2's six levels, which {@link RestrictionLevel} also states, and the
 * two must list the same members in the same order, so a report and the configuration that produced it agree.
 */
class PolicySchemaTest {

    @Test
    void restrictionLevelMirrorsTokenPolicyLevel() {
        EnumBody declared = assertInstanceOf(EnumBody.class, PolicyTson.standard().bindRegistry().core()
                .resolveLinked(TsonPolicy.ID).entries().get("policy.restriction_level"));

        assertEquals(Arrays.stream(RestrictionLevel.values()).map(Enum::name).toList(), declared.members());
    }

    /** [TSON-DATA] §8.2 names the token policy so that two reports agree on what it is called. */
    @Test
    void theTokenPolicyRecordCarriesThePolicysName() {
        var entries = PolicyTson.standard().bindRegistry().core().resolveLinked(TsonPolicy.ID)
                .entries();

        assertTrue(entries.containsKey("policy.token_policy"), entries::toString);
        assertFalse(entries.containsKey("policy.script_policy"), entries::toString);
    }

    /**
     * {@code policy.limits} declares the whole of [TSON-DATA] §9.1's table and [TSON-SCHEMA] §11.5's, each field optional
     * with the spec's default, so a deployment's document states only what it raises and reads back complete.
     */
    @Test
    void theLimitsTableIsCompleteAndDefaultsToTheSpecsValues() {
        var limits = (TsonRecord) PolicyTson.standard().treeReader().withSchema(TsonPolicy.ID)
                .readAs("{ max_document_size: 33554432 }", "policy.limits");
        Map<String, Long> expected = new LinkedHashMap<>();
        expected.put("max_depth", 64L);
        expected.put("max_token_length", 1_048_576L);
        expected.put("max_text_length", 1_048_576L);
        expected.put("max_numeric_literal_length", 4_096L);
        expected.put("max_binary_size", 16_777_216L);
        expected.put("max_document_size", 33_554_432L);
        expected.put("max_elements", 1_048_576L);
        expected.put("max_entries", 1_048_576L);
        expected.put("max_fields", 65_536L);
        expected.put("max_annotations", 64L);
        expected.put("max_values", 16_777_216L);
        expected.put("max_import_closure", 64L);
        expected.put("max_schema_entries", 65_536L);
        expected.put("max_alias_chain", 64L);
        expected.put("max_supertype_chain", 64L);
        expected.put("max_wait_depth", 64L);
        Map<String, Long> actual = new LinkedHashMap<>();
        limits.fields().forEach((name, value) -> actual.put(name, ((Number) ((TsonAtom) value).value()).longValue()));
        assertEquals(expected, actual);
    }

    /**
     * {@link LimitsPolicy} carries the same table as {@code policy.limits}, component for field in the same order and
     * each default the schema's but one, so the policy a processor reports reads back as the record it states. The one
     * is the numeric literal length, whose default here is {@code ltr8-number}'s, a lower figure §9.1 admits a
     * processor to document.
     */
    @Test
    void limitsPolicyMirrorsTheLimitsRecord() throws ReflectiveOperationException {
        var declared = (TsonRecord) PolicyTson.standard().treeReader().withSchema(TsonPolicy.ID)
                .readAs("{}", "policy.limits");
        Map<String, Long> schema = new LinkedHashMap<>();
        declared.fields().forEach((name, value) -> schema.put(name, ((Number) ((TsonAtom) value).value()).longValue()));
        Map<String, Long> policy = new LinkedHashMap<>();
        for (RecordComponent component : LimitsPolicy.class.getRecordComponents()) {
            String name = component.getName().replaceAll("([A-Z])", "_$1").toLowerCase(Locale.ROOT);
            policy.put(name, ((Number) component.getAccessor().invoke(LimitsPolicy.defaults())).longValue());
        }
        assertEquals(4_096L,
                schema.put("max_numeric_literal_length", (long) LimitsPolicy.DEFAULT_MAX_NUMERIC_LITERAL_LENGTH));
        assertEquals(List.copyOf(schema.entrySet()), List.copyOf(policy.entrySet()));
    }

    /** A deployment's policy document states no data version: the tables are the processor's, not its choice. */
    @Test
    void aDeploymentsPolicyDocumentValidates() {
        assertEquals(List.of(), limitProblems("64"));
    }

    /**
     * A limit is a positive count, {@code !meta.count ^ { min: 1 }}: {@code 0x40} is outside a count's grammar (an
     * atom form a resolver refuses, [TSON-DATA] §8.1), and 0 admits no document and is below the minimum.
     */
    @Test
    void aLimitIsAPositiveCountJudgedAtItsField() {
        for (var expected : Map.of("0x40", Diagnostic.Code.ATOM_FORM_INVALID,
                "0", Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION).entrySet()) {
            List<Diagnostic> problems = limitProblems(expected.getKey());
            assertEquals(List.of(expected.getValue()), problems.stream().map(Diagnostic::code).toList(),
                    problems::toString);
            assertEquals(Optional.of("/limits/max_depth"), problems.getFirst().path());
        }
    }

    private static List<Diagnostic> limitProblems(String maxDepth) {
        return PolicyTson.standard().validate("""
                !!import:"https://tson.io/2027/41/m/policy.tn"
                !policy.processor {
                  identifier_policy: { level: HIGHLY_RESTRICTIVE  per_segment: false
                                       skeleton_distinctness: true  permitting: [] }
                  token_policy: { level: UNRESTRICTED  permitting: [] }
                  limits: { max_depth: %s }
                }
                """.formatted(maxDepth));
    }
}
