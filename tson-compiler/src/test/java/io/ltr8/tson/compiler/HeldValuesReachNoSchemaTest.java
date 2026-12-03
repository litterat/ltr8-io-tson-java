package io.ltr8.tson.compiler;

import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.ExternTarget;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.meta.TypeInline;
import io.ltr8.tson.schema.meta.TypeRef;
import io.ltr8.tson.schema.meta.ValueEntry;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What a linked schema's entries hold reaches no schema and no registry, so a name a data document writes under a
 * reference is judged through an extern ([TSON-SCHEMA] §5.12, §5.13) with nothing looked up, and a schema holds nothing
 * that would point a copy of it back at the registry it was linked in.
 */
class HeldValuesReachNoSchemaTest {

    private static final String LIB = "https://example.test/lib.tn";
    private static final String USER = "https://example.test/user.tn";

    private static final Map<String, String> SOURCES = Map.of(LIB, """
            !!id:"https://example.test/lib.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema {
              order    => { id: text }
              standard => !order { id: x }
              card     => { n: text }
              other    => !card { n: y }
            }
            """, USER, """
            !!id:"https://example.test/user.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !!import:"https://example.test/lib.tn"
            !schema {
              o1        => !meta.extern { schema: "https://example.test/lib.tn"  type: order }
              by_extern => { r: meta.ref<o1> }
            }
            """);

    private final TsonCompiledVocabularyRegistry core = TsonCompiledVocabularyRegistry.withStandardLibrary(
            SchemaModelNameBinder.defaultContext(), SchemaSource.ofMap(SOURCES));

    @Test
    void aNameUnderAReferenceOverAnExternIsJudgedByWhatTheEntriesHoldWhichReachesNoSchema() {
        TsonSchema user = core.resolveLinked(USER);
        RefBody reference = (RefBody) ((TypeInline) ((RecordBody) user.entries().get("by_extern"))
                .fields().get("r").typeExpr()).of();
        RefBody.Values values = reference.values().orElseThrow();
        Object standard = ((ValueEntry) core.resolveLinked(LIB).entries().get("standard")).value();

        assertSame(standard, values.reach("r", TypeRef.of("standard")));
        assertTrue(assertThrows(SchemaValidationException.class, () -> values.reach("r", TypeRef.of("other")))
                .getMessage().contains("which is no 'o1'"));
        assertEquals(List.of(), held(user.entries()));
    }

    /** The paths from {@code root} to every schema, registry, extern target or landing reachable from it. */
    private static List<String> held(Object root) {
        List<String> found = new ArrayList<>();
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<Step> pending = new ArrayDeque<>();
        pending.add(new Step(root, "entries"));
        while (!pending.isEmpty()) {
            Step step = pending.poll();
            Object value = step.value();
            if (value == null || !seen.add(value)) {
                continue;
            }
            if (value instanceof TsonSchema || value instanceof TsonSchemaRegistry || value instanceof ExternTarget
                    || value instanceof ExternTarget.Landing) {
                found.add(step.path() + " -> " + value.getClass().getSimpleName());
                continue;
            }
            switch (value) {
                case Map<?, ?> map -> map.forEach((key, each) -> {
                    pending.add(new Step(key, step.path() + "{key}"));
                    pending.add(new Step(each, step.path() + "[" + key + "]"));
                });
                case Collection<?> collection -> collection.forEach(each -> pending.add(new Step(each,
                        step.path() + "[]")));
                case Optional<?> optional -> optional.ifPresent(each -> pending.add(new Step(each, step.path())));
                case AtomicReference<?> reference -> pending.add(new Step(reference.get(), step.path() + ".get()"));
                case Object[] array -> {
                    for (Object each : array) {
                        pending.add(new Step(each, step.path() + "[]"));
                    }
                }
                default -> fields(value, step, pending);
            }
        }
        return found;
    }

    /** Each reference field of {@code value}, a JDK class's left alone: none holds a schema. */
    private static void fields(Object value, Step step, Deque<Step> pending) {
        for (Class<?> type = value.getClass(); type != null && !type.getName().startsWith("java.")
                && !type.getName().startsWith("jdk.") && !type.getName().startsWith("sun."); type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) {
                    continue;
                }
                field.setAccessible(true);
                try {
                    pending.add(new Step(field.get(value), step.path() + "." + field.getName()));
                } catch (IllegalAccessException unreadable) {
                    throw new IllegalStateException(unreadable);
                }
            }
        }
    }

    private record Step(Object value, String path) {
    }
}
