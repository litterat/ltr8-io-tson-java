package io.ltr8.tson.json.reader;

import io.ltr8.bind.DataClass;
import io.ltr8.bind.DataClassAnnotated;
import io.ltr8.bind.DataClassArray;
import io.ltr8.bind.DataClassAtom;
import io.ltr8.bind.DataClassMap;
import io.ltr8.bind.DataClassRecord;
import io.ltr8.bind.DataClassTuple;
import io.ltr8.tson.base.diagnostics.BindingDiagnostics;
import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.atom.AtomRangeException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.json.JsonTypeReader;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.Token;
import io.ltr8.tson.schema.meta.ValueRef;
import io.ltr8.tson.schema.meta.TypeRef;

import java.lang.invoke.MethodType;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A position's reader bound to what a Java target holds -- a record component, or a collection's element --
 * decided once, when the reader is built. Bind mode compiles each schema type to its natural reading (an atom to
 * its family's host value, an array to a {@code List}); a target that declares something more specific is met
 * here, and a target the position cannot fill is a mismatch named before any document exists.
 *
 * <ul>
 *   <li><b>An atom</b> is bound to the target's wire class ({@link AtomReader#boundTo}) -- an {@code int32} into a
 *       {@code long} -- and through the target's bridge where it has one. A target that binds structurally
 *       cannot hold an atom. A type's reference binds a {@code TypeRef} and a value's a {@code ValueRef}, each to the
 *       family's own production, never through a bridge from its name, so the {@code TypeRef} keeps its referent and
 *       the {@code ValueRef} receives the value its name reaches ({@link AtomReader#readsAReference}); either is the
 *       other's mismatch.</li>
 *   <li><b>An array or set</b> is read again for the target's own collection or array class, its element bound to
 *       the target's element in turn -- so {@code List<Long>}, {@code long[]} and {@code Set<UUID>} each receive
 *       what they declare.</li>
 *   <li><b>A map</b> is read again for the target's own map class, its keys and values bound to the class's; a
 *       namespace type's value at a {@link Namespace} target is read for its {@code entries} and delivered as a
 *       value of the namespace type.</li>
 *   <li><b>A tuple</b> is read again for the target's own tuple class, each position bound to its element.</li>
 *   <li><b>A record</b> is bound by its schema type's own name, so its class is checked against the target and
 *       nothing is rebuilt -- except where the target is a bridged wrapper over that class ({@code ToData}, or
 *       {@code @Transparent} over a record), which the record's value is carried through. A record written in
 *       place has no name to bind by, and is read into the target's own record class ({@link
 *       RecordInPlaceReader}).</li>
 * </ul>
 * A boundary binds the target its extern lands on, in the foreign schema ({@link ExternReader#boundTo}). Anything
 * else -- a dispatcher, a choice, a gap -- is read as it is.
 */
final class BindTargets {

    private BindTargets() {
    }

    /**
     * {@code reader} bound to {@code target}, recording a mismatch where it cannot be.
     *
     * @param what  the position, as a message names it -- {@code field 'age'}
     * @param where the target, as a message names it -- {@code component 'age'}
     */
    static JsonTypeReader<?> to(JsonTypeReader<?> reader, DataClass target, String what, String where,
                                List<String> mismatches) {
        if (target.typeClass() == Token.class) {
            // A Token holds a value's TSON spelling and token form, which a JSON value does not carry: a gap of this
            // encoding's, since what a JSON value's spelling is as a Token is not settled, and no wiring mistake.
            throw new UnsupportedOperationException(what + " binds " + where + ", a " + Token.class.getName()
                    + ", which holds a value's TSON spelling; reading one from JSON is not implemented");
        }
        if (reader instanceof DependentReader) {
            // A dependent field's value is of whichever type its sibling names per object, so the component holds
            // what that type's reader builds: an Object, the one class every such value is.
            if (target.typeClass() != Object.class) {
                mismatches.add(what + " is a dependent field, whose type its sibling's value names per object, and "
                        + where + " binds " + target.typeClass().getName() + " -- declare it Object, which receives "
                        + "what the named type reads to");
            }
            return reader;
        }
        if (reader instanceof ExternReader boundary) {
            return boundary.boundTo(target, what, where, mismatches);
        }
        if (reader instanceof AtomReader<?> atom) {
            if (!(target instanceof DataClassAtom bound)) {
                mismatches.add(what + " is an atom, and " + where + " binds " + target.typeClass().getName()
                        + " structurally");
                return reader;
            }
            if (atom.readsAReference() && (bound.typeClass() == TypeRef.class || bound.typeClass() == ValueRef.class)) {
                // A type's reference, carrying what it names, or the cell holding the value a value's name reaches: a
                // bridge from the name would drop both, and each is the other's mismatch.
                try {
                    return atom.boundTo(bound.typeClass());
                } catch (AtomBindException refused) {
                    // Each is the other's mismatch, worded below.
                }
                mismatches.add(bound.typeClass() == TypeRef.class
                        ? what + " holds a value by name, and " + where + " binds a TypeRef -- a value is no type, so "
                                + "declare it ValueRef, which receives the value its name reaches, or String, which "
                                + "receives the name"
                        : what + " holds a type's name, and " + where + " binds a ValueRef -- declare it TypeRef");
                return reader;
            }
            AtomReader<?> atTarget;
            try {
                atTarget = atom.boundTo(bound.dataClass());
            } catch (AtomRangeException narrower) {
                mismatches.add(what + " " + narrower.getMessage() + ", which is what " + where + " binds");
                return reader;
            } catch (AtomBindException refused) {
                mismatches.add(what + " cannot produce " + bound.dataClass().getName() + ", which is what " + where
                        + " binds");
                return reader;
            }
            return bound.bridge().isPresent()
                    ? BridgedReader.ofAtom(atTarget, bound.bridge().get(), bound.typeClass())
                    : atTarget;
        }
        if (reader instanceof ArrayReader array) {
            if (!(target instanceof DataClassArray collection)) {
                mismatches.add(what + " is an array, and " + where + " binds " + target.typeClass().getName());
                return reader;
            }
            return BindArrayBuilder.forTarget(array, collection, what, mismatches);
        }
        if (reader instanceof MapObjectReader || reader instanceof MapPairsReader) {
            if (target.typeClass() == Namespace.class) {
                return BindMapBuilder.forNamespace(reader, target, what, where, mismatches);
            }
            if (!(target instanceof DataClassMap map)) {
                mismatches.add(what + " is a map, and " + where + " binds " + target.typeClass().getName());
                return reader;
            }
            return BindMapBuilder.forTarget(reader, map, what, mismatches);
        }
        if (reader instanceof TupleReader tuple) {
            if (!(target instanceof DataClassTuple positional)) {
                mismatches.add(what + " is a tuple, and " + where + " binds " + target.typeClass().getName()
                        + ", which is not a tuple class (@Tuple)");
                return reader;
            }
            return BindTupleBuilder.forTarget(tuple, positional, what, mismatches);
        }
        if (reader instanceof RecordInPlaceReader inPlace) {
            if (!(target instanceof DataClassRecord record)) {
                mismatches.add(what + " is a record written in place, and " + where + " binds "
                        + target.typeClass().getName() + ", which is not a record class -- a record in place binds to "
                        + "the record class its component declares");
                return reader;
            }
            return inPlace.boundTo(record);
        }
        if (reader instanceof RecordReader record && record.builder() instanceof BindRecordBuilder bound) {
            Class<?> built = bound.typeClass();
            if (target.typeClass().isAssignableFrom(built)) {
                return reader;
            }
            if (target.bridge().isPresent() && target.dataClass().isAssignableFrom(built)) {
                return BridgedReader.ofRecord(reader, target.bridge().get(), target.typeClass());
            }
            mismatches.add(what + " binds " + built.getName() + ", which " + where + " ("
                    + target.typeClass().getName() + ") cannot hold");
        }
        return reader;
    }

    /**
     * A key or a set's element typed by a choice keeps the variant its tag selected ([TSON-SCHEMA] §7.5), and the
     * choice reads each variant to that variant's own host value, never to {@code target}: so where two variants
     * read to one class -- or {@code target}'s bridge carries every variant into its own -- the bound collection
     * holds two values the schema counts apart as one, and the binding is refused.
     */
    static void keepsVariants(JsonTypeReader<?> reader, DataClass target, String what, String where, String counted,
                              List<String> mismatches) {
        if (!(reader instanceof DispatchChoiceReader choice)) {
            return;
        }
        DataClass payload = target instanceof DataClassAnnotated boxed ? boxed.valueClass() : target;
        Map<Class<?>, Set<String>> byClass = new LinkedHashMap<>();
        readsTo(choice, payload, byClass);
        byClass.forEach((held, variants) -> {
            if (variants.size() > 1) {
                mismatches.add(BindingDiagnostics.variantsShareAClass(what, where, choice.name(),
                        List.copyOf(variants), held, counted));
            }
        });
    }

    /** Each variant of {@code choice}, a nested choice's own included, by the class its value reaches the host as. */
    private static void readsTo(DispatchChoiceReader choice, DataClass payload, Map<Class<?>, Set<String>> byClass) {
        choice.variantReaders().forEach((variant, read) -> {
            if (read instanceof DispatchChoiceReader nested) {
                readsTo(nested, payload, byClass);
                return;
            }
            RuntimeAtom<?, ?> atom = AtomReader.atomAt(read);
            Class<?> held = payload.bridge().isPresent() ? payload.typeClass()
                    : atom != null ? MethodType.methodType(atom.naturalType()).wrap().returnType()
                    : read instanceof RecordReader record && record.builder() instanceof BindRecordBuilder bound
                    ? bound.typeClass()
                    // A dispatcher, a structure or a cycle's edge: what it builds is no one class to compare.
                    : null;
            if (held != null) {
                byClass.computeIfAbsent(held, ignored -> new LinkedHashSet<>()).add(variant);
            }
        });
    }
}
