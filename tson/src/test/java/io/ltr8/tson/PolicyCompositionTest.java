package io.ltr8.tson;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.ReadException;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.base.policy.ProcessorPolicy;
import io.ltr8.tson.bundled.PolicyTson;
import io.ltr8.tson.policy.TsonPolicy;
import io.ltr8.tson.policy.schema.IdentifierPolicy;
import io.ltr8.tson.policy.schema.Limits;
import io.ltr8.tson.policy.schema.Processor;
import io.ltr8.tson.policy.schema.TokenPolicy;
import io.ltr8.tson.suite.SuiteCheckout;
import io.ltr8.tson.tree.TsonAtom;
import io.ltr8.unicode.identifier.RestrictionLevel;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * policy.tn is a library a processor is composed with, not one of the standard libraries: {@link Tson#of} serves
 * neither its document nor its records, and a {@code Tson} built with {@link TsonPolicy#LIBRARY} reads a policy
 * document into the library's records with no binding of the consumer's.
 */
class PolicyCompositionTest {

    private static final String DOCUMENT = """
            !!import:"https://tson.io/2027/41/m/policy.tn"
            !policy.processor {
              identifier_policy: { level: HIGHLY_RESTRICTIVE  per_segment: false
                                   skeleton_distinctness: true  permitting: [[Latin Han]] }
              token_policy: { level: UNRESTRICTED  permitting: [] }
              limits: { max_depth: 128  max_document_size: 9223372036854775807 }
            }
            """;

    private static final String SCHEMA = """
            !!id:"https://example.test/deployment.tn"
            !!import:"https://tson.io/2027/41/m/policy.tn"
            !schema { deployment => { name: text  policy: policy.processor } }
            """;

    public record Deployment(String name, Processor policy) {
    }

    @Test
    void aTsonOfTheStandardLibrariesRefusesASchemaImportingPolicyTn() {
        List<Diagnostic> problems = Tson.of(ProcessorConfig.defaults()).validateSchema(SCHEMA);

        assertEquals(1, problems.size(), problems.toString());
        assertEquals(Diagnostic.Code.SCHEMA_NOT_PERMITTED, problems.getFirst().code());
        assertEquals(TsonPolicy.ID, problems.getFirst().actual());
    }

    @Test
    void aPolicyDocumentsImportIsNotObtainedWithoutTheLibrary() {
        Tson standard = Tson.standard();
        List<Diagnostic> problems = standard.validate(DOCUMENT);

        assertEquals(1, problems.size(), problems.toString());
        assertEquals(Diagnostic.Code.SCHEMA_NOT_PERMITTED, problems.getFirst().code());
        assertEquals(TsonPolicy.ID, problems.getFirst().actual());
        assertThrows(ReadException.class, () -> standard.treeReader().read(DOCUMENT));
        assertThrows(ReadException.class, () -> standard.objectReader().read(DOCUMENT, Processor.class));
    }

    @Test
    void aTsonBuiltWithTheLibraryReadsAPolicyDocumentIntoItsRecords() {
        Limits limits = new Limits(128, 1_048_576, 1_048_576, 4_096, 16_777_216, Long.MAX_VALUE, 1_048_576, 1_048_576,
                65_536, 64, 16_777_216, 64, 65_536, 64, 64, 64);
        Processor expected = new Processor(
                new IdentifierPolicy(RestrictionLevel.HIGHLY_RESTRICTIVE, false, true, List.of(List.of("Latin", "Han"))),
                new TokenPolicy(RestrictionLevel.UNRESTRICTED, List.of()), null, limits);

        assertEquals(expected, PolicyTson.standard().objectReader().read(DOCUMENT, Object.class));
    }

    /**
     * The corpus's policy document leaves the numeric literal length at policy.tn's 4,096, past what this processor
     * reads, so the policy it configures holds the ceiling.
     */
    @Test
    void theCorpussPolicyDocumentConfiguresAProcessor() throws IOException {
        SuiteCheckout.assumeAvailable();
        String document = Files.readString(SuiteCheckout.testsRoot().orElseThrow()
                .resolve("class2/validate/valid/a-deployments-policy-document-is-a-policy-processor.tn"));

        ProcessorPolicy policy = PolicyTson.standard().objectReader().read(document, Processor.class).toPolicy();

        assertEquals(ProcessorPolicy.defaults().withLimits(LimitsPolicy.defaults().withMaxDepth(128)
                .withMaxDocumentSize(Long.MAX_VALUE)
                .withMaxNumericLiteralLength(LimitsPolicy.MOST_NUMERIC_LITERAL_LENGTH)), policy);
    }

    @Test
    void aConsumerRecordHoldsTheLibrarysProcessor() {
        Tson tson = Tson.builder().standard().library(TsonPolicy.LIBRARY).config(ProcessorConfig.defaults()
                .withDataBindContext(DataBindContext.builder()
                        .nameBinder(DataNameBinder.ofMap(Map.of("deployment", Deployment.class))).build())).build();
        tson.resolve(SCHEMA);

        Deployment read = tson.objectReader().read("""
                !!import:"https://example.test/deployment.tn"
                !deployment { name: "edge"  policy: {
                  identifier_policy: { level: ASCII_ONLY  per_segment: true  skeleton_distinctness: true  permitting: [] }
                  token_policy: { level: UNRESTRICTED  permitting: [] }
                  limits: {}
                } }
                """, Deployment.class);

        assertEquals(RestrictionLevel.ASCII_ONLY, read.policy().identifierPolicy().level());
        assertEquals(64, read.policy().limits().maxDepth());
    }

    @Test
    void aConsumerBindingAnotherClassForAPolicyRecordIsRefusedAtBuild() {
        ProcessorConfig config = ProcessorConfig.defaults().withDataBindContext(DataBindContext.builder()
                .nameBinder(DataNameBinder.ofMap(Map.of("policy.processor", Deployment.class))).build());

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> Tson.builder().standard().library(TsonPolicy.LIBRARY).config(config).build());

        assertTrue(refused.getMessage().contains("'policy.processor' is bound by the library '" + TsonPolicy.ID
                + "' to " + Processor.class.getName() + ", and the consumer's binder answers "
                + Deployment.class.getName()), refused.getMessage());
        // The standard libraries fix no policy name, so the same binding is the consumer's to make there.
        Tson.of(config);
    }

    /**
     * {@code policy.limit} is declared at a path and binds no class: a limit reads to its {@code int64} in both modes,
     * its minimum judged, and the compiled schema binds nothing for it.
     */
    @Test
    void aLimitBindsNoClassAndReadsToItsInt64() {
        Tson tson = PolicyTson.standard();

        assertEquals(5L, ((Number) assertInstanceOf(TsonAtom.class,
                tson.treeReader().withSchema(TsonPolicy.ID).readAs("5", "policy.limit")).value()).longValue());
        assertEquals(5L, tson.objectReader().withSchema(TsonPolicy.ID).readAs("5", "policy.limit", Long.class));
        assertThrows(ReadException.class,
                () -> tson.objectReader().withSchema(TsonPolicy.ID).readAs("0", "policy.limit", Long.class));
        assertTrue(tson.bindRegistry().get(TsonPolicy.ID).binding("policy.limit").isEmpty());
    }
}
