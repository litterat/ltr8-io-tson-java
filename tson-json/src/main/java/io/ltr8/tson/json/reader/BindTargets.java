package io.ltr8.tson.json.reader;

import io.ltr8.annotation.Annotations;
import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassAnnotated;
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassMap;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.DataClassTuple;
import io.ltr8.tson.encoding.plan.Agreement;
import io.ltr8.tson.encoding.plan.Agreements;
import io.ltr8.tson.json.JsonTypeReader;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.Token;
import io.ltr8.tson.schema.meta.ValueRef;
import io.ltr8.tson.schema.meta.TypeExpr;
import io.ltr8.tson.schema.meta.TypeRef;

import java.util.List;
import java.util.Optional;

/**
 * A position's reader bound to what a Java target holds -- a record component, or a collection's element --
 * decided once, when the reader is built. Bind mode compiles each schema type to its natural reading (an atom to
 * its family's host value, an array to a {@code List}); a target that declares something more specific is met
 * here. Whether it can be met is {@link Agreements}' verdict, asked at every position, the one {@code tson-compiler}'s
 * {@code BindTargets} asks; this builds the reader the verdict allows.
 *
 * <ul>
 *   <li><b>An atom</b> is bound to the target's wire class ({@link AtomReader#boundTo}) -- an {@code int32} into a
 *       {@code long} -- and through the target's bridge where it has one. A type's reference binds a {@code TypeRef}
 *       and a value's a {@code ValueRef}, each to the family's own production, never through a bridge from its name,
 *       so the {@code TypeRef} keeps its referent and the {@code ValueRef} receives the value its name reaches
 *       ({@link AtomReader#readsAReference}).</li>
 *   <li><b>An array or set</b> is read again for the target's own collection or array class, its element bound to
 *       the target's element in turn -- so {@code List<Long>}, {@code long[]} and {@code Set<UUID>} each receive
 *       what they declare.</li>
 *   <li><b>A map</b> is read again for the target's own map class, its keys and values bound to the class's; a
 *       namespace type's value at a {@link Namespace} target is read for its {@code entries} and delivered as a
 *       value of the namespace type.</li>
 *   <li><b>A tuple</b> is read again for the target's own tuple class, each position bound to its element.</li>
 *   <li><b>A record</b> is bound by its schema type's own name, so nothing is rebuilt -- except where the target
 *       is a bridged wrapper over that class ({@code ToData}, or {@code @Transparent} over a record), which the
 *       record's value is carried through. A record written in place has no name to bind by, and is read into the
 *       target's own record class ({@link RecordInPlaceReader}).</li>
 * </ul>
 * A boundary binds the target its extern lands on, in the foreign schema ({@link ExternReader#boundTo}). Anything
 * else -- a dispatcher, a choice, a gap -- is read as it is.
 */
final class BindTargets {

    private BindTargets() {
    }

    /**
     * {@code reader}, the reader of {@code type}, bound to {@code target}, recording why it cannot be. The verdict is
     * {@link Agreements}'; this builds from it, and judges only a position the verdict leaves unjudged where this
     * encoding's reading of it differs from the other's. An {@code Annotated} box is filled with no annotations, the
     * JSON wire carrying none ([TSON-JSON] §4.3).
     *
     * @param what  the position, as a message names it -- {@code field 'age'}
     * @param where the target, as a message names it -- {@code component 'age'}
     */
    static JsonTypeReader<?> to(JsonTypeReader<?> reader, TypeExpr type, DataClass target, String what, String where,
                                Agreements agreements, List<String> mismatches) {
        if (target.typeClass() == Token.class) {
            // A Token holds a value's TSON spelling and token form, which a JSON value does not carry: a gap of this
            // encoding's, since what a JSON value's spelling is as a Token is not settled, and no wiring mistake.
            throw new UnsupportedOperationException(what + " binds " + where + ", a " + Token.class.getName()
                    + ", which holds a value's TSON spelling; reading one from JSON is not implemented");
        }
        Agreement verdict = agreements.at(type, target, what, where);
        if (verdict instanceof Agreement.Disagrees disagrees) {
            mismatches.addAll(disagrees.reasons());
        }
        boolean unjudged = verdict instanceof Agreement.NotJudged;
        if (target instanceof DataClassAnnotated box) {
            return boxed(shaped(reader, type, box.valueClass(), unjudged, what, where, agreements, mismatches), box);
        }
        return shaped(reader, type, target, unjudged, what, where, agreements, mismatches);
    }

    private static JsonTypeReader<?> shaped(JsonTypeReader<?> reader, TypeExpr type, DataClass target,
                                            boolean unjudged, String what, String where, Agreements agreements,
                                            List<String> mismatches) {
        if (reader instanceof DependentReader) {
            return reader;
        }
        if (reader instanceof ExternReader boundary) {
            return boundary.boundTo(target, what, where, mismatches);
        }
        if (reader instanceof AtomReader<?> atom) {
            if (!(target instanceof DataClassAtom bound)) {
                // Where the verdict judges nothing -- a type's name at a TypeExpr -- this encoding refuses what binds
                // structurally, which TSON reads.
                if (unjudged) {
                    mismatches.add(what + " is an atom, and " + where + " binds " + target.typeClass().getName()
                            + " structurally");
                }
                return reader;
            }
            if (atom.readsAReference() && (bound.typeClass() == TypeRef.class || bound.typeClass() == ValueRef.class)) {
                // A type's reference, carrying what it names, or the cell holding the value a value's name reaches: a
                // bridge from the name would drop both.
                return atom.boundTo(bound.typeClass()).<JsonTypeReader<?>>map(direct -> direct).orElse(reader);
            }
            Optional<AtomReader<?>> atTarget = atom.boundTo(bound.dataClass());
            if (atTarget.isEmpty()) {
                return reader;
            }
            return bound.bridge().isPresent()
                    ? BridgedReader.ofAtom(atTarget.get(), bound.bridge().get(), bound.typeClass())
                    : atTarget.get();
        }
        if (reader instanceof ArrayReader array) {
            return target instanceof DataClassArray collection
                    ? BindArrayBuilder.forTarget(array, collection, what, agreements, mismatches) : reader;
        }
        if (reader instanceof MapObjectReader || reader instanceof MapPairsReader) {
            if (target.typeClass() == Namespace.class) {
                return BindMapBuilder.forNamespace(reader, target, what, agreements, mismatches);
            }
            return target instanceof DataClassMap map
                    ? BindMapBuilder.forTarget(reader, map, what, agreements, mismatches) : reader;
        }
        if (reader instanceof TupleReader tuple) {
            return target instanceof DataClassTuple positional
                    && positional.elements().length == tuple.plan().arity()
                    ? BindTupleBuilder.forTarget(tuple, positional, what, agreements, mismatches) : reader;
        }
        if (reader instanceof RecordInPlaceReader inPlace) {
            return target instanceof DataClassRecord record ? inPlace.boundTo(record) : reader;
        }
        if (reader instanceof RecordReader record && record.builder() instanceof BindRecordBuilder bound) {
            Class<?> built = bound.typeClass();
            if (target.typeClass().isAssignableFrom(built)) {
                return reader;
            }
            if (target.bridge().isPresent() && target.dataClass().isAssignableFrom(built)) {
                return BridgedReader.ofRecord(reader, target.bridge().get(), target.typeClass());
            }
            // Where the verdict judges nothing -- a record family -- this encoding still holds the class to it.
            if (unjudged) {
                mismatches.add(what + " binds " + built.getName() + ", which " + where + " ("
                        + target.typeClass().getName() + ") cannot hold");
            }
        }
        return reader;
    }

    /** {@code reader}'s value in {@code box}, with the annotations the JSON wire never carries: none. */
    private static JsonTypeReader<?> boxed(JsonTypeReader<?> reader, DataClassAnnotated box) {
        return ctx -> {
            Object value = reader.read(ctx);
            if (value == null) {
                return null;
            }
            try {
                return box.constructor().invoke(value, Annotations.empty());
            } catch (RuntimeException e) {
                throw e;
            } catch (Throwable t) {
                throw new IllegalStateException("failed to box an annotated value of " + box.typeClass(), t);
            }
        };
    }
}
