package io.ltr8.tson.schema;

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TsonSchemaRegistryTest {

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
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults());
        TsonSchema registered = registry.register(linkedSchema(registry));

        // register only stores what it was handed, entries untouched.
        assertEquals(3, registered.entries().size());

        Optional<TsonSchema> found = registry.get("https://example.test/registry-test.tn");
        assertTrue(found.isPresent());
        assertEquals(registered.entries().keySet(), found.get().entries().keySet());
    }

    @Test
    void aDifferentSchemeFindsTheSameRegisteredSchema() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults());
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
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults());
        TsonSchema first = registry.register(linkedSchema(registry));

        assertThrows(SchemaValidationException.class, () -> registry.register(linkedSchema(registry)));
        assertSame(first, registry.registerIfAbsent(linkedSchema(registry)), "the winner's entry, not the newcomer's");
    }

    @Test
    void registerIfAbsentStoresWhenTheIdentityIsFree() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults());
        TsonSchema stored = registry.registerIfAbsent(linkedSchema(registry));

        assertSame(stored, registry.get("https://example.test/registry-test.tn").orElseThrow());
    }

    @Test
    void getReturnsEmptyForAnUnregisteredIdentity() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults());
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
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults());
        registry.register(linkedSchema(registry));

        assertThrows(SchemaValidationException.class,
                () -> registry.register(linkedSchema(registry)));
    }

    @Test
    void rejectsRegisteringTheSameIdentityTwiceEvenUnderADifferentScheme() {
        TsonSchemaRegistry registry = new TsonSchemaRegistry(ProcessorConfig.defaults());
        registry.register(linkedSchema(registry));

        TsonSchema linked = new TsonSchema(
                "http://example.test/registry-test.tn", List.of(), Map.of(), registry);

        assertThrows(SchemaValidationException.class, () -> registry.register(linked));
    }

    @Test
    void aRegistryStatesTheConfigItWasCreatedWith() {
        ProcessorConfig config = ProcessorConfig.defaults().withLimits(LimitsPolicy.defaults().withMaxDepth(17));

        assertSame(config, new TsonSchemaRegistry(config).config());
    }

    @Test
    void aRegistryRequiresAConfig() {
        assertThrows(NullPointerException.class, () -> new TsonSchemaRegistry(null));
    }
}
