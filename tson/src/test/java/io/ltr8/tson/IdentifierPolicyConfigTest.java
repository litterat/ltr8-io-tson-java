package io.ltr8.tson;

import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.policy.IdentifierPolicy;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.unicode.identifier.RestrictionLevel;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import static java.lang.Character.UnicodeScript.CYRILLIC;
import static java.lang.Character.UnicodeScript.LATIN;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ProcessorConfig#withIdentifierPolicy} end to end: the level reaches the linker, and each rung of the ladder
 * changes what a schema may declare ([TSON-DATA] §8.2's restricted-script rule, [TSON-SCHEMA] §11.4's scopes).
 *
 * <p>Mixed-script names are built from code points rather than typed — the subject is spellings that look
 * alike, so a literal would be unreviewable.
 */
class IdentifierPolicyConfigTest {

    private static final String CYR_P = new String(Character.toChars(0x043F));   // п
    private static final String CYR_A = new String(Character.toChars(0x0430));   // а

    /** A schema whose one field name is an ordinary compound: a Latin abbreviation beside a Cyrillic word. */
    private static final String COMPOUND = schema("id_" + CYR_P);

    /** The same shape, but mixing scripts *inside* one word — how a homograph reads as another name. */
    private static final String HOMOGRAPH = schema(CYR_A + "dmin");

    private static String schema(String fieldName) {
        return """
                !!id:"https://example.test/policy.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema { rec => { %s: text } }
                """.formatted(fieldName);
    }

    private static void accepts(IdentifierPolicy policy, String schema) {
        SchemaSource source = uri -> schema;
        Tson tson = BundledTson.of((policy == null ? ProcessorConfig.defaults() : ProcessorConfig.defaults()
                .withIdentifierPolicy(policy))
                .withSchemaAccess(SchemaAccess.of(source)));
        assertNotNull(tson.resolve(schema));
    }

    private static String refuses(IdentifierPolicy policy, String schema) {
        SchemaSource source = uri -> schema;
        Tson tson = BundledTson.of((policy == null ? ProcessorConfig.defaults() : ProcessorConfig.defaults()
                .withIdentifierPolicy(policy))
                .withSchemaAccess(SchemaAccess.of(source)));
        return assertThrows(SchemaValidationException.class, () -> tson.resolve(schema)).getMessage();
    }

    /**
     * The default is Highly Restrictive over a whole name, and it refuses an ordinary compound. That is the
     * cost of the default, pinned here rather than left to be discovered: the relaxation is the unit.
     */
    @Test
    void theDefaultRefusesAMixedScriptCompound() {
        assertTrue(refuses(null, COMPOUND).contains("mixes the scripts"));
    }

    /** The first relaxation to reach for: same level, applied per segment. */
    @Test
    void perSegmentAdmitsTheCompoundAndStillRefusesTheHomograph() {
        accepts(IdentifierPolicy.of(RestrictionLevel.HIGHLY_RESTRICTIVE).perSegment(), COMPOUND);
        assertTrue(refuses(IdentifierPolicy.of(RestrictionLevel.HIGHLY_RESTRICTIVE).perSegment(), HOMOGRAPH)
                .contains("mixes the scripts"));
    }

    /** Narrower still: name the combination rather than change the shape of the rule. */
    @Test
    void anExplicitlyPermittedCombinationAdmitsOnlyThat() {
        accepts(IdentifierPolicy.of(RestrictionLevel.HIGHLY_RESTRICTIVE).permitting(LATIN, CYRILLIC), COMPOUND);
    }

    /** And the off positions reach the linker like any other rung. */
    @Test
    void scriptsUncheckedTurnsTheRuleOff() {
        accepts(IdentifierPolicy.of(RestrictionLevel.MINIMALLY_RESTRICTIVE), COMPOUND);
        accepts(IdentifierPolicy.of(RestrictionLevel.MINIMALLY_RESTRICTIVE), HOMOGRAPH);
    }

    /** An all-Latin schema is unaffected at every rung, which is what keeps the default deployable. */
    @Test
    void anOrdinarySchemaIsUnaffected() {
        for (IdentifierPolicy policy : new IdentifierPolicy[] {null, IdentifierPolicy.defaults(),
                IdentifierPolicy.defaults().perSegment(), IdentifierPolicy.of(RestrictionLevel.ASCII_ONLY)}) {
            accepts(policy, schema("order_id"));
        }
    }
}
