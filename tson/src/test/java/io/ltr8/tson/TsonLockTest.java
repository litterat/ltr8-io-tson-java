package io.ltr8.tson;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.base.BindMismatchException;
import io.ltr8.tson.base.CanonicalIdentity;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.MissingBindingException;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.ReadException;
import io.ltr8.tson.base.bind.AtomContext;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.TsonSchema;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Tson#lock()}: a closed library ([TSON-SCHEMA] §10.1) loads nothing more, refuses a reference outside it as
 * {@code SCHEMA_NOT_PERMITTED} without fetching, and meets every compile failure at the lock.
 */
class TsonLockTest {

    private static final String A = "https://example.test/lock-a.tn";
    private static final String B = "https://example.test/lock-b.tn";
    private static final String C = "https://example.test/lock-c.tn";
    private static final String HELD = "https://example.test/lock-held.tn";
    private static final String OTHER = "https://example.test/lock-other.tn";

    private static final Map<String, String> SERVED = Map.of(
            A, ExternWorld.text(A, "a => { x: text }"),
            B, ExternWorld.text(B, "b => { y: a }", A),
            C, ExternWorld.text(C, ExternWorld.extern("o", A, "a") + "c => { z: o }"));

    private static final String HINT = "a schema loaded before the registry was locked (Tson.resolve before Tson.lock())";

    /** The identities the source was asked for, in order. */
    private final List<String> fetched = new ArrayList<>();
    /** Run on each fetch before the source answers, with the identity asked for. */
    private Consumer<String> onFetch = identity -> { };

    private Tson tson(DataBindContext context) {
        SchemaSource served = SchemaSource.ofMap(SERVED);
        SchemaSource counting = uri -> {
            String identity = CanonicalIdentity.canonicalize(uri);
            fetched.add(identity);
            onFetch.accept(identity);
            return served.fetch(uri);
        };
        ProcessorConfig config = ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(counting));
        Tson tson = Tson.of(context == null ? config : config.withDataBindContext(context));
        tson.resolve(ExternWorld.text(HELD, "held => { h: text }"));
        tson.resolve(ExternWorld.text(OTHER, "other => { o: int32 }"));
        return tson;
    }

    private Tson locked() {
        Tson tson = tson(null);
        tson.lock();
        return tson;
    }

    private static String data(String root, String... imports) {
        StringBuilder text = new StringBuilder();
        for (String each : imports) {
            text.append("!!import:\"").append(each).append("\"\n");
        }
        return text.append(root).toString();
    }

    private static void assertRefused(List<Diagnostic> problems, String uri) {
        assertEquals(1, problems.size(), problems::toString);
        Diagnostic refusal = problems.getFirst();
        assertEquals(Diagnostic.Code.SCHEMA_NOT_PERMITTED, refusal.code(), problems::toString);
        assertTrue(refusal.message().contains(uri), refusal.message());
        assertFalse(refusal.message().contains("Tson."), "the message is the sender's: " + refusal.message());
        assertEquals(HINT, refusal.expected());
    }

    /** Each way a read reaches a schema, collecting: the tree and the bind reader, one import and several. */
    @Test
    void aLockedTsonRefusesAnUnheldSchemaWithoutFetchingInEveryModeAndUnderSeveralImports() {
        Tson tson = locked();
        List<Function<String, List<Diagnostic>>> reads = List.of(
                tson::validate,
                document -> {
                    List<Diagnostic> problems = new ArrayList<>();
                    tson.objectReader().withDiagnostics(problems::add).read(document, Object.class);
                    return problems;
                });

        for (Function<String, List<Diagnostic>> read : reads) {
            assertRefused(read.apply(data("!a { x: q }", A)), A);
            assertRefused(read.apply(data("!a { x: q }", HELD, A)), A);
        }
        assertEquals(List.of(), fetched);
        assertTrue(tson.schemaRegistry().get(A).isEmpty());
    }

    @Test
    void aLockedTsonRefusesAnUnheldSchemaWithoutFetchingOnAThrowingRead() {
        Tson tson = locked();

        for (Runnable read : List.<Runnable>of(
                () -> tson.treeReader().read(data("!a { x: q }", A)),
                () -> tson.objectReader().read(data("!a { x: q }", A), Object.class))) {
            ReadException thrown = assertThrows(ReadException.class, read::run);
            assertEquals(Diagnostic.Code.SCHEMA_NOT_PERMITTED, thrown.diagnostic().code());
            assertEquals(HINT, thrown.diagnostic().expected());
        }
        assertEquals(List.of(), fetched);
    }

    /**
     * A schema's {@code !!import} and an extern's target are refused as a data document's import is: the registry
     * locks while the schema naming them is fetched, and they are what it does not hold.
     */
    @Test
    void aSchemasImportAndAnExternsTargetAreRefusedOnceTheRegistryIsLocked() {
        for (String uri : List.of(B, C)) {
            fetched.clear();
            Tson tson = tson(null);
            onFetch = identity -> tson.schemaRegistry().lock();

            List<Diagnostic> problems = tson.validate(data("!" + (uri.equals(B) ? "b" : "c") + " {}", uri));

            assertEquals(List.of(CanonicalIdentity.canonicalize(uri)), fetched, uri);
            assertEquals(1, problems.size(), problems::toString);
            assertEquals(Diagnostic.Code.SCHEMA_NOT_PERMITTED, problems.getFirst().code(), problems::toString);
            assertTrue(problems.getFirst().message().contains(A), problems.getFirst().message());
            assertEquals(HINT, problems.getFirst().expected());
            assertTrue(tson.schemaRegistry().get(uri).isEmpty());
            assertTrue(tson.schemaRegistry().get(A).isEmpty());
        }
    }

    /** A resolution in flight when the registry locks registers nothing, and is a refusal rather than a fault. */
    @Test
    void aResolutionThatTheLockOvertakesIsRefused() {
        Tson tson = tson(null);
        onFetch = identity -> tson.schemaRegistry().lock();

        assertRefused(tson.validate(data("!a { x: q }", A)), A);
        assertTrue(tson.schemaRegistry().get(A).isEmpty());
    }

    /**
     * Two resolutions of one identity, the other registering before the lock: this one is handed the schema the
     * registry holds, as a race settles unlocked.
     */
    @Test
    void aResolutionRacingOneThatRegisteredBeforeTheLockReadsTheHeldSchema() {
        Tson tson = tson(null);
        AtomicReference<Boolean> first = new AtomicReference<>(true);
        onFetch = identity -> {
            if (first.getAndSet(false)) {
                CompletableFuture.runAsync(() -> tson.treeRegistry().get(A)).join();
                tson.schemaRegistry().lock();
            }
        };

        assertEquals(List.of(), tson.validate(data("!a { x: q }", A)));
        assertEquals(2, fetched.size());
        assertTrue(tson.schemaRegistry().get(A).isPresent());
    }

    /** The memo of a combination is the read registry's: linked from held schemas and never registered. */
    @Test
    void aCombinationOfHeldImportsIsLinkedAndCompiledUnderTheLockAndNeverRegistered() {
        Tson tson = locked();
        List<TsonSchema> held = tson.schemaRegistry().schemas();

        assertEquals(List.of(), tson.validate(data("!held { h: x }", HELD, OTHER)));
        assertEquals(List.of(), tson.validate(data("!other { o: 1 }", OTHER, HELD)));
        assertSame(tson.treeRegistry().get(List.of(HELD, OTHER), problem -> { throw new AssertionError(problem); }),
                tson.treeRegistry().get(List.of(OTHER, HELD), problem -> { throw new AssertionError(problem); }));
        assertEquals(held, tson.schemaRegistry().schemas());
        assertEquals(List.of(), fetched);
    }

    @Test
    void resolveAndValidateSchemaRefuseOnALockedTsonBeforeFetchingAnything() {
        Tson tson = locked();
        String importing = ExternWorld.text("https://example.test/lock-new.tn", "n => a", A);

        assertThrows(IllegalStateException.class, () -> tson.resolve(importing));
        assertThrows(IllegalStateException.class, () -> tson.validateSchema(importing));
        assertEquals(List.of(), fetched);
    }

    @Test
    void aForkOfALockedTsonIsUnlockedAndLoadsWhileItsBaseStaysLocked() {
        Tson base = locked();
        Tson fork = base.fork();

        assertFalse(fork.schemaRegistry().isLocked());
        assertEquals(List.of(), fork.validate(data("!a { x: q }", A)));
        assertTrue(base.schemaRegistry().isLocked());
        assertTrue(base.schemaRegistry().get(A).isEmpty());
    }

    @Test
    void lockingTwiceIsHarmless() {
        Tson tson = locked();
        tson.lock();
        tson.lock(problem -> { throw new AssertionError(problem.toString()); });

        assertTrue(tson.schemaRegistry().isLocked());
        assertEquals(List.of(), tson.validate(data("!held { h: x }", HELD)));
    }

    /** A class bound to {@code point} whose components the schema's fields do not match. */
    public record Point(String label) {
    }

    /** {@link Point}'s counterpart for {@code pair}. */
    public record Pair(String label) {
    }

    private static DataBindContext binding(Map<String, Class<?>> classes) {
        return DataBindContext.builder().nameBinder(DataNameBinder.ofMap(classes).orElse(SchemaModelNameBinder.INSTANCE))
                .registerAtoms(AtomContext.hostTypes()).build();
    }

    private Tson mismatched() {
        Tson tson = tson(binding(Map.of("point", Point.class, "pair", Pair.class)));
        tson.resolve(ExternWorld.text("https://example.test/lock-point.tn", "point => { x: int32  y: int32 }"));
        tson.resolve(ExternWorld.text("https://example.test/lock-pair.tn", "pair => { l: int32  r: int32 }"));
        return tson;
    }

    /** What would fail on the first read naming the schema fails at the lock, and the registry stays locked. */
    @Test
    void lockCompilesEveryHeldSchemaInBothModesAndThrowsTheFirstFailure() {
        Tson tson = mismatched();

        assertThrows(BindMismatchException.class, tson::lock);
        assertTrue(tson.schemaRegistry().isLocked());
        assertEquals(List.of(), tson.validate(data("!point { x: 1  y: 2 }", "https://example.test/lock-point.tn")));
    }

    @Test
    void lockWithAReceiverReportsEveryFailureAtItsSchema() {
        Tson tson = mismatched();
        List<Diagnostic> problems = new ArrayList<>();

        tson.lock(problems::add);

        assertEquals(List.of("example.test/lock-pair.tn", "example.test/lock-point.tn"),
                problems.stream().map(Diagnostic::schemaId).toList(), problems::toString);
        for (Diagnostic problem : problems) {
            assertEquals(Diagnostic.Code.BIND_MISMATCH, problem.code());
            assertEquals(java.util.Optional.of(""), problem.schemaPointer());
        }
        assertTrue(tson.schemaRegistry().isLocked());
    }

    /**
     * A value entry no class binds is held as a tree, which a tree read takes and the bind registry refuses: so a
     * deployment that reads only trees fails the lock, at the bind-mode compile of a mode it never uses.
     */
    @Test
    void aSchemaHoldingAValueEntryNoClassBindsFailsTheLockThoughOnlyTreesAreRead() {
        Tson tson = tson(DataBindContext.builder().build());
        String api = "https://example.test/lock-api.tn";
        tson.resolve(ExternWorld.text(api, """
                operation    => { path: text }
                create_order => !operation { path: "/orders" }
                """));
        assertNotNull(tson.treeRegistry().get(api));
        assertEquals(List.of(), tson.validate(data("!operation { path: x }", api)));

        MissingBindingException thrown = assertThrows(MissingBindingException.class, tson::lock);
        assertTrue(thrown.getMessage().contains("create_order"), thrown.getMessage());

        List<Diagnostic> problems = new ArrayList<>();
        tson.fork().lock(problems::add);
        assertEquals(List.of(Diagnostic.Code.BIND_MISMATCH), problems.stream().map(Diagnostic::code).toList());
    }
}
