package io.ltr8.tson;

import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.policy.*;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.unicode.identifier.RestrictionLevel;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link ProcessorConfig#withProcessorPolicy} -- the whole of what a deployment constrains this processor with,
 * stated as the one value {@link Tson#processorPolicy()} reports and {@code Json.withProcessorPolicy} takes.
 *
 * <p>The three component setters fold into it rather than standing beside it, so what is pinned here is
 * that folding: each reaches the built instance, none clobbers another, and the composed form and the
 * component forms are the same statement.
 *
 * <p>Mixed-script spellings are built from code points rather than typed -- the subject is spellings that
 * look alike, so a literal would be unreviewable.
 */
class ProcessorPolicyConfigTest {

    /** Cyrillic а (U+0430). */
    private static final String CYR_A = new String(Character.toChars(0x0430));

    private static final ProcessorPolicy TIGHTENED = ProcessorPolicy.of(
            IdentifierPolicy.of(RestrictionLevel.ASCII_ONLY), TokenPolicy.asciiOnly(),
            LimitsPolicy.defaults().withMaxDepth(8));

    @Test
    void theWholePolicyRoundTripsThroughTheInstance() {
        assertEquals(TIGHTENED, BundledTson.of(ProcessorConfig.defaults().withProcessorPolicy(TIGHTENED)).processorPolicy());
    }

    /**
     * The schema registry states the config its schemas are linked under: the policy and access as configured, and
     * the context they are bound with, which is the configured one with the kernel's names composed under it.
     */
    @Test
    void theSchemaRegistryStatesTheConfigItsSchemasAreLinkedUnder() {
        SchemaAccess access = SchemaAccess.of(SchemaSource.registeredOnly());
        ProcessorConfig config = ProcessorConfig.defaults().withProcessorPolicy(TIGHTENED).withSchemaAccess(access);
        Tson tson = BundledTson.of(config);
        ProcessorConfig stated = tson.schemaRegistry().config();

        assertEquals(TIGHTENED, stated.processorPolicy());
        assertSame(access, stated.schemaAccess());
        assertSame(tson.dataBindContext(), stated.dataBindContext());
        assertNotSame(config.dataBindContext(), stated.dataBindContext());
    }

    /**
     * <b>The composed form and the three component setters are one statement.</b> That is what makes the
     * components sugar rather than a second configuration surface -- a deployment handed a policy by a
     * platform library and one assembling it setting by setting reach the same processor.
     */
    @Test
    void theComponentSettersReachTheSameValue() {
        Tson piecewise = BundledTson.of(ProcessorConfig.defaults()
                .withIdentifierPolicy(TIGHTENED.identifierPolicy())
                .withTokenPolicy(TIGHTENED.tokenPolicy())
                .withLimits(TIGHTENED.limits()));

        assertEquals(TIGHTENED, piecewise.processorPolicy());
    }

    /**
     * <b>Each component setter changes exactly its own component.</b> The three used to be independent
     * fields, so this could not fail; folding them into one value is what makes it worth pinning, since a
     * setter written to replace the policy rather than derive from it would silently discard whatever was
     * stated before it.
     */
    @Test
    void statingOneComponentLeavesTheOthersAlone() {
        ProcessorPolicy stated = BundledTson.of(ProcessorConfig.defaults()
                        .withLimits(LimitsPolicy.defaults().withMaxDepth(8))
                        .withIdentifierPolicy(IdentifierPolicy.of(RestrictionLevel.ASCII_ONLY)))
                .processorPolicy();

        assertEquals(8, stated.limits().maxDepth(), "the limit stated first survives the policy stated after it");
        assertEquals(RestrictionLevel.ASCII_ONLY, stated.identifierPolicy().level());
        assertEquals(ProcessorPolicy.defaults().tokenPolicy(), stated.tokenPolicy(),
                "the component nothing stated keeps its default");
    }

    /** A component stated after the whole policy refines it; the policy is not a floor the components clear. */
    @Test
    void aComponentStatedAfterTheWholePolicyRefinesIt() {
        ProcessorPolicy stated = BundledTson.of(ProcessorConfig.defaults()
                        .withProcessorPolicy(TIGHTENED)
                        .withLimits(LimitsPolicy.defaults()))
                .processorPolicy();

        assertEquals(TIGHTENED.withLimits(LimitsPolicy.defaults()), stated);
    }

    /**
     * <b>The identifier half of a whole policy reaches the linker</b>, which is the one component
     * {@code build()} has to hand somewhere other than the {@link Tson} itself -- the schema registry is
     * constructed with it, since the linker judges declared names. A policy that were only reported would
     * make {@link Tson#processorPolicy()} state a rule nothing applied.
     */
    @Test
    void theIdentifierHalfOfAWholePolicyReachesTheLinker() {
        List<Diagnostic> refused = BundledTson.of(ProcessorConfig.defaults().withProcessorPolicy(TIGHTENED))
                .validateSchema("""
                !!id:"https://example.test/whole-policy.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema { p%sy => text }
                """.formatted(CYR_A));

        assertEquals(List.of(Diagnostic.Code.RESTRICTED_SCRIPT),
                refused.stream().map(Diagnostic::code).toList(), refused::toString);
    }

    /** And the limits half reaches a read, the other component that has to travel past the report. */
    @Test
    void theLimitsHalfOfAWholePolicyReachesARead() {
        Tson tson = BundledTson.of(ProcessorConfig.defaults()
                .withProcessorPolicy(ProcessorPolicy.defaults().withLimits(LimitsPolicy.defaults().withMaxDepth(3))));

        assertEquals(LimitsPolicy.defaults().withMaxDepth(3), tson.limitsPolicy());
        assertEquals(List.of(Diagnostic.Code.LIMIT_EXCEEDED),
                tson.validate("[[[[1]]]]").stream().map(Diagnostic::code).toList());
    }

    @Test
    void aSchemaDocumentPastTheDepthLimitIsDeclinedNotAFault() {
        int levels = LimitsPolicy.defaults().maxDepth() + 6;
        String schema = """
                !!id:"https://example.test/deep.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema {
                  t => %stext%s
                }
                """.formatted("{ a: ".repeat(levels), " }".repeat(levels));

        assertEquals(List.of(Diagnostic.Code.LIMIT_EXCEEDED),
                BundledTson.of().validateSchema(schema).stream().map(Diagnostic::code).toList());
    }
}
