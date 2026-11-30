package io.ltr8.tson.compiler.resolver;

import io.ltr8.tson.compiler.TsonCompiledVocabularyRegistry;
import io.ltr8.tson.compiler.TsonSchemaParser;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeChain;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Forward-reference resolution (§3.4.1): a declaration may compose/refine one declared later in the same
 * schema (resolution now follows dependencies, not source order). Recursion through <i>field</i> references
 * — which carry a bare name, verified later by the linker — resolves fine; a circular <i>composition</i>
 * chain, each operand waiting on the other being ready ([TSON-SCHEMA] §3.4.1's wait order), is rejected, naming
 * the cycle in wait order.
 */
class ForwardReferenceResolutionTest {

    private static TsonResolvedSchema resolve(String body) {
        String document = """
                !!id:"https://example.test/fwd.tn"
                !!import:"https://tson.io/2026/40/m/meta.tn"
                !schema {
                """ + body + "\n}\n";
        SchemaResolver resolver =
                new SchemaResolver(new TsonCompiledVocabularyRegistry(SchemaModelNameBinder.defaultContext()));
        return resolver.resolveSchema(new TsonSchemaParser(document).parseSchemaDocument());
    }

    @Test
    void composesASupertypeDeclaredLaterInTheSameSchema() {
        // employee is declared *before* person, the supertype it composes -- fails under strict source order.
        TsonResolvedSchema resolved = resolve("  employee => person & { }\n  person => { }");

        Top employee = resolved.entries().get("employee");
        assertNotNull(employee);
        assertTrue(TypeChain.supertypesOf(employee).contains("person"),
                () -> "employee should compose person; supertypes=" + TypeChain.supertypesOf(employee));
    }

    @Test
    void mutuallyRecursiveRecordsViaFieldReferencesResolve() {
        // x and y reference each other by field type (a bare name) -- valid recursion, not a resolution cycle.
        TsonResolvedSchema resolved = resolve("  x => { y: y }\n  y => { x: x }");

        assertNotNull(resolved.entries().get("x"));
        assertNotNull(resolved.entries().get("y"));
    }

    @Test
    void aSelfRecursiveRecordResolvesWithoutFalseTrippingCycleDetection() {
        // item references itself by field type -- a bare name, so it never enters the resolving set the way a
        // self-composition would. Resolves fine. (Unsatisfiable with a REQUIRED field -- no finite value --
        // which resolution deliberately doesn't police -- §5.10.1's productivity rule is the linker's.)
        TsonResolvedSchema resolved = resolve("  item => { inner: item }");

        assertNotNull(resolved.entries().get("item"));
    }

    @Test
    void aCircularCompositionChainIsRejected() {
        // a composes b composes a -- resolution needs each other's resolved form, so neither can complete.
        SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                () -> resolve("  a => b & { }\n  b => a & { }"));

        assertTrue(thrown.getMessage().startsWith("'a' waits on 'b' waits on 'a'"), thrown::getMessage);
    }

    @Test
    void aCircularCompositionChainWithFieldBodiesIsAlsoRejected() {
        // Same cycle, now with tightening-body fields -- the cycle is in the composition (resolved before
        // the fields), so a field body provides no escape and it's caught the same way.
        SchemaValidationException thrown = assertThrows(SchemaValidationException.class,
                () -> resolve("  a => b & { p: text }\n  b => a & { q: text }"));

        assertTrue(thrown.getMessage().startsWith("'a' waits on 'b' waits on 'a'"), thrown::getMessage);
    }
}
