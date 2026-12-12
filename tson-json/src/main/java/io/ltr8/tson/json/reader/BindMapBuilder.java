package io.ltr8.tson.json.reader;

import io.ltr8.tson.base.diagnostics.BindingDiagnostics;
import io.ltr8.tson.base.diagnostics.BindingDiagnostics.Handed;
import io.ltr8.bind.annotation.AnnotatedMap;
import io.ltr8.bind.annotation.Annotations;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassAnnotated;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassMap;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.tson.atom.AtomType;
import io.ltr8.tson.encoding.plan.Agreement;
import io.ltr8.tson.encoding.plan.Agreements;
import io.ltr8.tson.json.JsonReadContext;
import io.ltr8.tson.json.JsonTypeReader;
import io.ltr8.tson.schema.meta.MapBody;
import io.ltr8.tson.schema.meta.Namespace;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Bind mode's map, in either form: an unmodifiable {@code Map} of the keys' and values' host values, or -- where a
 * component declares one -- that component's own map class, its keys and values bound to the class's key and value.
 * All-or-nothing, as every bind builder is: a map whose read reported anything -- a repeated key included -- builds
 * nothing.
 */
final class BindMapBuilder implements MapBuilder {

    /** Bind mode's map reader for a position nothing more specific declares: the entries into a {@code Map}. */
    static final ValueReaderFactory FACTORY = (name, definition, context) -> {
        MapPlan plan = MapPlan.of(name, definition, context);
        BindMapBuilder builder = new BindMapBuilder(null, null, null);
        return plan.objectForm()
                ? new MapObjectReader(plan, plan.keyParser(), null, plan.schemaValue(), builder)
                : new MapPairsReader(plan, plan.schemaKey(), plan.schemaValue(), builder);
    };

    /**
     * {@code map} read again for {@code target}: the object form's key parser bound to the target's key class
     * (through its bridge), the pairs form's key reader and either form's value reader bound through {@link
     * BindTargets}. A key the target boxes with its annotations ({@code AnnotatedMap}'s) is boxed with none, §4.3 giving
     * the JSON wire no annotation channel.
     */
    static JsonTypeReader<?> forTarget(JsonTypeReader<?> map, DataClassMap target, String what, Agreements agreements,
                                       List<String> mismatches) {
        return forTarget(map, target, what, agreements, mismatches, null);
    }

    /**
     * {@code map}, a namespace type's value, read for the {@code entries} of the {@link Namespace} {@code target}
     * holds and delivered as one, naming the namespace type. A map that is no namespace is read as it is, the verdict
     * having refused the {@code Namespace}.
     */
    static JsonTypeReader<?> forNamespace(JsonTypeReader<?> map, DataClass target, String what, Agreements agreements,
                                          List<String> mismatches) {
        String namespace = plan(map).namespace();
        if (namespace == null) {
            return map;
        }
        if (!(target instanceof DataClassRecord record) || !record.fieldIndex().containsKey("entries")
                || !(record.fields()[record.fieldIndex().get("entries")].dataClass() instanceof DataClassMap entries)) {
            throw new IllegalStateException(Namespace.class.getName() + " binds as " + target
                    + ", which has no map of 'entries' to read the namespace's map into");
        }
        return forTarget(map, entries, what, agreements, mismatches, namespace);
    }

    private static JsonTypeReader<?> forTarget(JsonTypeReader<?> map, DataClassMap target, String what,
                                               Agreements agreements, List<String> mismatches, String namespace) {
        String targetName = target.typeClass().getSimpleName();
        DataClassAnnotated keyBox = target.keyDataClass() instanceof DataClassAnnotated box ? box : null;
        DataClass keyClass = keyBox != null ? keyBox.valueClass() : target.keyDataClass();
        BindMapBuilder builder = new BindMapBuilder(target, keyBox, namespace);
        MapBody body = plan(map).body();
        if (map instanceof MapObjectReader object) {
            MapPlan plan = object.plan();
            Agreement key = agreements.at(body.keyType(), keyClass, what + "'s key", targetName + "'s key");
            if (key instanceof Agreement.Disagrees disagrees) {
                mismatches.addAll(disagrees.reasons());
            }
            JsonTypeReader<?> value = BindTargets.to(object.value(), body.valueType(), target.valueDataClass(),
                    what + "'s value", targetName + "'s value", agreements, mismatches);
            if (!(keyClass instanceof DataClassAtom bound)) {
                // Where the verdict judges nothing -- a type's name at a TypeExpr -- this encoding refuses what binds
                // structurally, which TSON reads.
                if (key instanceof Agreement.NotJudged) {
                    mismatches.add(what + "'s key is an atom, and " + targetName + "'s key binds "
                            + keyClass.typeClass().getName() + " structurally");
                }
                return map;
            }
            Optional<AtomType<?>> keyParser = plan.keyParser().boundTo(bound.dataClass());
            return keyParser.isEmpty() ? map
                    : new MapObjectReader(plan, keyParser.get(), bound.bridge().orElse(null), value, builder);
        }
        MapPairsReader pairs = (MapPairsReader) map;
        return new MapPairsReader(pairs.plan(),
                BindTargets.to(pairs.key(), body.keyType(), keyClass, what + "'s key", targetName + "'s key",
                        agreements, mismatches),
                BindTargets.to(pairs.value(), body.valueType(), target.valueDataClass(), what + "'s value",
                        targetName + "'s value", agreements, mismatches),
                builder);
    }

    private static MapPlan plan(JsonTypeReader<?> map) {
        return map instanceof MapObjectReader object ? object.plan() : ((MapPairsReader) map).plan();
    }

    /** The target's descriptor, or null for the natural {@code Map}. */
    private final DataClassMap target;

    /** The box the target holds each key in, or null for a key held bare. */
    private final DataClassAnnotated keyBox;

    /** The namespace type the built map is delivered as a value of, or null for a map delivered as itself. */
    private final String namespace;

    private BindMapBuilder(DataClassMap target, DataClassAnnotated keyBox, String namespace) {
        this.target = target;
        this.keyBox = keyBox;
        this.namespace = namespace;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Object build(JsonReadContext ctx, List<String> names, List<Object> keys, List<Object> values,
                        boolean clean) {
        if (!clean) {
            return null;
        }
        if (target == null) {
            Map<Object, Object> map = new LinkedHashMap<>();
            for (int i = 0; i < keys.size(); i++) {
                map.put(keys.get(i), value(values.get(i)));
            }
            return Collections.unmodifiableMap(map);
        }
        Object built;
        try {
            built = target.constructor().invoke(keys.size());
            for (int i = 0; i < keys.size(); i++) {
                Object key = keyBox == null ? keys.get(i) : keyBox.constructor().invoke(keys.get(i),
                        Annotations.empty());
                target.put().invoke(built, key, value(values.get(i)));
            }
        } catch (Throwable e) {
            ctx.report(BindingDiagnostics.rejectedUnderSchema(target.typeClass(), Handed.ENTRIES, e));
            return null;
        }
        return namespace != null && built instanceof AnnotatedMap<?, ?> entries
                ? new Namespace<>(namespace, (AnnotatedMap<String, Object>) entries) : built;
    }

    @Override
    public Object refused() {
        return null;
    }

    private static Object value(Object slot) {
        return slot == Slots.VOID ? null : slot;
    }
}
