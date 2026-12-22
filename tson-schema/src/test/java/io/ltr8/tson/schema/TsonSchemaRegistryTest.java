package io.ltr8.tson.schema;

import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.RecordField;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.schema.meta.VoidType;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TsonSchemaRegistryTest {

    private static final List<TsonLibrary> LIBRARIES = List.of();

    private static TsonSchema schemaWithARecordField(TsonSchemaRegistry registry) {
        Map<String, Top> entries = new LinkedHashMap<>();
        entries.put("token", new VoidType());
        entries.put("set_token", RecordBody.of(RecordBody.fieldMap()));
        entries.put("container", RecordBody.of(RecordBody.fieldMap(
                Map.entry("members", RecordField.required(TypeRef.of("set_token"))))));
        return new TsonSchema("https://example.test/registry-test.tn",
                List.of(), entries, registry);
    }

    /**
     * {@code register} accepts only a linked schema, so every call site needs one. These tests are about the
     * registry's own storage and identity behaviour, not about linking, so they construct one directly rather
     * than running {@code TsonSchemaLinker} (which lives in {@code tson-compiler}, a module this one cannot reach);
     * {@code TsonSchemaLinkerTest} covers what linking itself does.
     */
    private static TsonSchema linkedSchema(TsonSchemaRegistry registry) {
        return schemaWithARecordField(registry);
    }

    @Test
    void registerStoresTheSchemaAndTheResultIsFindableByItsRawId() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
        TsonSchema registered = registry.register(linkedSchema(registry));

        // register only stores what it was handed, entries untouched.
        assertEquals(3, registered.entries().size());

        Optional<TsonSchema> found = registry.get("https://example.test/registry-test.tn");
        assertTrue(found.isPresent());
        assertEquals(registered.entries().keySet(), found.get().entries().keySet());
    }

    @Test
    void aDifferentSchemeFindsTheSameRegisteredSchema() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
        registry.register(linkedSchema(registry));

        assertTrue(registry.get("http://example.test/registry-test.tn").isPresent());
    }

    /**
     * The two registration paths differ by exactly what a second call does, and the difference is the point:
     * {@code register} is the explicit "put this here" and a duplicate is a caller error, while
     * {@code registerIfAbsent} is the tail of an idempotent resolve, where a duplicate means another thread
     * got there first and its entry is the one to use.
     */
    @Test
    void registerRejectsADuplicateIdentityWhereRegisterIfAbsentTakesTheEntryAlreadyThere() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
        TsonSchema first = registry.register(linkedSchema(registry));

        assertThrows(SchemaValidationException.class, () -> registry.register(linkedSchema(registry)));
        assertSame(first, registry.registerIfAbsent(linkedSchema(registry)), "the winner's entry, not the newcomer's");
    }

    @Test
    void registerIfAbsentStoresWhenTheIdentityIsFree() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
        TsonSchema stored = registry.registerIfAbsent(linkedSchema(registry));

        assertSame(stored, registry.get("https://example.test/registry-test.tn").orElseThrow());
    }

    @Test
    void getReturnsEmptyForAnUnregisteredIdentity() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
        assertFalse(registry.get("https://example.test/never-registered.tn").isPresent());
    }

    /**
     * {@code id} is required now (2026-07-26, on the user's own explicit direction) -- a schema with
     * no {@code !!id} can no longer be constructed at all, so the rejection this test used to prove
     * at {@code register}-time is now a construction-time {@link NullPointerException} instead; see
     * {@code TsonResolvedSchema}'s own Javadoc for why.
     */
    @Test
    void constructingASchemaWithNoIdIsRejected() {
        assertThrows(NullPointerException.class,
                () -> new TsonResolvedSchema(null, List.of(), Map.of()));
    }

    @Test
    void rejectsRegisteringTheSameIdentityTwice() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
        registry.register(linkedSchema(registry));

        assertThrows(SchemaValidationException.class,
                () -> registry.register(linkedSchema(registry)));
    }

    @Test
    void rejectsRegisteringTheSameIdentityTwiceEvenUnderADifferentScheme() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
        registry.register(linkedSchema(registry));

        TsonSchema linked = new TsonSchema(
                "http://example.test/registry-test.tn", List.of(), Map.of(), registry);

        assertThrows(SchemaValidationException.class, () -> registry.register(linked));
    }

    @Test
    void aRegistryStatesTheConfigItWasCreatedWith() {
        ProcessorConfig config = ProcessorConfig.defaults().withLimits(LimitsPolicy.defaults().withMaxDepth(17));

        assertSame(config, new TsonSchemaRegistry(config, LIBRARIES).config());
    }

    @Test
    void aRegistryRequiresAConfig() {
        assertThrows(NullPointerException.class, () -> new TsonSchemaRegistry(null, LIBRARIES));
    }

    @Test
    void aRegistryRequiresItsLibraries() {
        assertThrows(NullPointerException.class, () -> new TsonSchemaRegistry(ProcessorConfig.defaults(), null));
    }

    private static TsonLibrary library(String id) {
        return TsonLibrary.of(id, "0".repeat(64), () -> "").build();
    }

    @Test
    void everyForkReadsWithItsRootsLibrariesAndAtoms() {
        TsonSchemaRegistry root = new TsonSchemaRegistry(ProcessorConfig.defaults(), List.of(library(A)));
        ProcessorConfig other = ProcessorConfig.defaults().withLimits(LimitsPolicy.defaults().withMaxDepth(17));

        for (TsonSchemaRegistry registry : List.of(root.fork(), root.fork().fork(), root.fork(other))) {
            assertSame(root.atoms(), registry.atoms());
            assertSame(root.libraries(), registry.libraries());
        }
    }

    @Test
    void aLibraryIsFoundByAnySpellingOfItsIdentity() {
        TsonLibrary a = library(A);
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), List.of(a, library(B)));

        assertSame(a, registry.library("http://example.test/a.tn?sha256=" + "0".repeat(64)).orElseThrow());
        assertEquals(Optional.empty(), registry.library(C));
    }

    @Test
    void twoLibrariesOfOneIdentityAreRefusedNamingIt() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class, () -> new TsonSchemaRegistry(
                ProcessorConfig.defaults(), List.of(library(A), library("http://example.test/a.tn"))));

        assertTrue(refused.getMessage().contains("'example.test/a.tn'"), refused.getMessage());
    }

    // ── Fork and lock ──

    private static final String A = "https://example.test/a.tn";
    private static final String B = "https://example.test/b.tn";
    private static final String C = "https://example.test/c.tn";

    private static TsonSchema schema(String id, TsonSchemaRegistry linkedIn, String... imports) {
        return new TsonSchema(id, List.of(imports), Map.of(), linkedIn);
    }

    @Test
    void aForkHoldsACopyOfEachOfItsBasesSchemasSharingItsContentUnderItsBasesConfig() {
        ProcessorConfig config = ProcessorConfig.defaults().withLimits(LimitsPolicy.defaults().withMaxDepth(17));
        TsonSchemaRegistry base = new TsonSchemaRegistry(config, LIBRARIES);
        TsonSchema a = base.register(schema(A, base, B));

        TsonSchemaRegistry fork = base.fork();
        TsonSchema copy = fork.get(A).orElseThrow();

        assertNotSame(a, copy);
        assertSame(fork, copy.registry());
        assertSame(base, a.registry());
        assertSame(a.entries(), copy.entries());
        assertSame(a.imports(), copy.imports());
        assertSame(a.facts(), copy.facts());
        assertSame(a.entryOrigins(), copy.entryOrigins());
        assertSame(a.contentHash(), copy.contentHash());
        assertSame(config, fork.config());
    }

    @Test
    void everySchemaARegistryHoldsNamesThatRegistryAndEachCopySharesItsOriginalsEntries() {
        TsonSchemaRegistry root = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
        TsonSchema a = root.register(schema(A, root));
        TsonSchemaRegistry middle = root.fork();
        TsonSchema b = middle.register(schema(B, middle, A));
        TsonSchemaRegistry fork = middle.fork();
        fork.register(schema(C, fork, B));

        Map<TsonSchemaRegistry, List<String>> held = Map.of(root, List.of(A), middle, List.of(A, B),
                fork, List.of(A, B, C));
        held.forEach((registry, ids) -> ids.forEach(id ->
                assertSame(registry, registry.get(id).orElseThrow().registry(), id)));
        assertSame(a, root.get(A).orElseThrow());
        assertSame(b, middle.get(B).orElseThrow());
        assertSame(a.entries(), middle.get(A).orElseThrow().entries());
        assertSame(a.entries(), fork.get(A).orElseThrow().entries());
        assertSame(b.entries(), fork.get(B).orElseThrow().entries());
        assertSame(middle, fork.base().orElseThrow());
        assertTrue(fork.isForkOf(root));
        assertTrue(root.base().isEmpty());
    }

    @Test
    void aRegistryIsAForkOfItsBasesOnly() {
        TsonSchemaRegistry root = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
        TsonSchemaRegistry fork = root.fork().fork();
        TsonSchemaRegistry sibling = root.fork();

        assertTrue(fork.isForkOf(root));
        assertFalse(fork.isForkOf(fork));
        assertFalse(fork.isForkOf(sibling));
        assertFalse(root.isForkOf(fork));
    }

    @Test
    void aForkAndItsBaseEachRegisterWhatTheOtherDoesNotSee() {
        TsonSchemaRegistry base = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
        TsonSchemaRegistry fork = base.fork();

        fork.register(schema(A, fork));
        base.register(schema(B, base));

        assertTrue(base.get(A).isEmpty());
        assertTrue(fork.get(B).isEmpty());
    }

    @Test
    void aForkIsForkedUnderAnotherConfigOnlyFromARoot() {
        ProcessorConfig other = ProcessorConfig.defaults().withLimits(LimitsPolicy.defaults().withMaxDepth(17));
        ProcessorConfig linkedUnder = ProcessorConfig.defaults();
        TsonSchemaRegistry root = new TsonSchemaRegistry(linkedUnder, LIBRARIES);
        TsonSchema a = root.register(schema(A, root));

        TsonSchemaRegistry fork = root.fork(other);

        assertSame(other, fork.config());
        assertSame(other, fork.get(A).orElseThrow().registry().config());
        assertSame(linkedUnder, a.registry().config());
        assertTrue(assertThrows(IllegalStateException.class, () -> fork.fork(other)).getMessage()
                .contains("a fork takes its base's config"));
        assertSame(other, fork.fork().config());
    }

    @Test
    void aLockedRegistryRegistersNothingAndForksAnUnlockedRegistry() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
        registry.lock();

        assertTrue(registry.isLocked());
        assertThrows(IllegalStateException.class, () -> registry.register(schema(A, registry)));
        assertThrows(IllegalStateException.class, () -> registry.registerIfAbsent(schema(A, registry)));
        assertTrue(registry.get(A).isEmpty());

        TsonSchemaRegistry fork = registry.fork();
        assertFalse(fork.isLocked());
        fork.register(schema(A, fork));
        assertTrue(fork.get(A).isPresent());
    }

    /** Handing back what is held registers nothing, so a resolution that lost a race to the lock reads it. */
    @Test
    void aLockedRegistryHandsBackTheSchemaItHoldsUnderAnIdentity() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
        TsonSchema held = registry.register(schema(A, registry));
        registry.lock();

        assertSame(held, registry.registerIfAbsent(schema(A, registry)));
        assertThrows(IllegalArgumentException.class,
                () -> registry.registerIfAbsent(schema(A, new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES))));
    }

    @Test
    void aRegistryListsItsSchemasByIdentity() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
        List<String> ids = List.of("https://example.test/zz.tn", "https://example.test/q/r.tn",
                "https://example.test/m.tn", "https://example.test/b.tn", "https://example.test/a0.tn");
        for (String id : ids) {
            registry.register(schema(id, registry));
        }

        assertEquals(ids.stream().map(text -> SchemaReference.parse(text).identity()).sorted().toList(),
                registry.schemas().stream().map(held -> SchemaReference.parse(held.id()).identity()).toList());
    }

    @Test
    void aSchemaIsRegisteredOnlyWhereItWasLinked() {
        TsonSchemaRegistry one = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
        TsonSchemaRegistry other = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
        TsonSchemaRegistry fork = one.fork();

        assertThrows(IllegalArgumentException.class, () -> one.register(schema(A, other)));
        assertThrows(IllegalArgumentException.class, () -> one.registerIfAbsent(schema(A, other)));
        assertThrows(IllegalArgumentException.class, () -> one.register(schema(A, fork)));
        assertTrue(one.get(A).isEmpty());
    }

    /**
     * A fork has its base's schemas from the fork alone: one linked in the base since may depend on schemas the
     * fork does not hold.
     */
    @Test
    void aSchemaLinkedInAForksBaseIsRefusedByTheFork() {
        TsonSchemaRegistry base = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
        base.register(schema(A, base));
        TsonSchemaRegistry fork = base.fork();

        assertThrows(IllegalArgumentException.class, () -> fork.register(schema(B, base, A)));
        assertThrows(IllegalArgumentException.class, () -> fork.registerIfAbsent(schema(B, base, A)));
        assertTrue(fork.get(B).isEmpty());
        assertSame(fork.register(schema(B, fork, A)), fork.get(B).orElseThrow());
    }

    /**
     * A fork taken while its base registers a chain, each link importing the one before, holds no link without its
     * predecessor. An unsynchronised copy of the map walks its bins in index order, so it misses an entry put into a
     * bin it has passed and sees one put into a bin ahead of it; the filler makes each copy long enough for that to
     * happen within a few rounds when the copy is not excluded from registration.
     */
    @Test
    void aForkTakenWhileItsBaseRegistersIsClosed() throws Exception {
        int links = 1_000;
        for (int round = 0; round < 20; round++) {
            TsonSchemaRegistry base = new TsonSchemaRegistry(ProcessorConfig.defaults(), LIBRARIES);
            for (int i = 0; i < 4_000; i++) {
                base.register(schema("https://example.test/filler-" + i + ".tn", base));
            }
            String[] chain = new String[links];
            for (int i = 0; i < links; i++) {
                chain[i] = "https://example.test/r" + round + "/link-" + i + ".tn";
            }
            AtomicBoolean done = new AtomicBoolean();
            Thread writer = new Thread(() -> {
                for (int i = 0; i < links; i++) {
                    base.register(i == 0 ? schema(chain[i], base) : schema(chain[i], base, chain[i - 1]));
                }
                done.set(true);
            });
            writer.start();
            try {
                while (!done.get()) {
                    TsonSchemaRegistry fork = base.fork();
                    for (int i = 1; i < links; i++) {
                        if (fork.get(chain[i]).isPresent() && fork.get(chain[i - 1]).isEmpty()) {
                            throw new AssertionError("round " + round + ": the fork holds " + chain[i]
                                    + " without " + chain[i - 1] + ", which it imports");
                        }
                    }
                }
            } finally {
                writer.join();
            }
        }
    }
}
