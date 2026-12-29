package io.ltr8.tson.json.reader;

import io.ltr8.tson.json.JsonTypeReader;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.json.tree.JsonArray;
import io.ltr8.tson.json.tree.JsonNumber;
import io.ltr8.tson.json.tree.JsonObject;
import io.ltr8.tson.json.tree.JsonString;
import io.ltr8.tson.json.tree.JsonValue;
import io.ltr8.unicode.identifier.Unicode;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A decoded value reduced to what it <em>is</em>, so two spellings of one value compare equal.
 * [TSON-SCHEMA] §5.5 fixes each family's value space, and this applies it: what a family preserves is not
 * always part of what it is.
 *
 * <p>A host value is folded as the library that reads it declares ({@link AtomVocabulary#identity}), which both
 * encodings ask: a duplicate key and a contradicted FIXED value are the same question in both. What is this
 * encoding's own is a decoded tree's reduction, whose nodes keep their spelling.
 */
final class ValueIdentity {

    private ValueIdentity() {
    }

    /**
     * A value that carries its identity beside it, for a mode whose value does not show it: tree mode's node
     * of a set's atom element keeps the spelling, and the identity is the parsed value's ({@link
     * TreeAtomKeyedReader}); a bound value of another class than its atom's natural type, the identity of the atom's
     * natural read of the same content ({@link AtomReader#identifying}).
     */
    record Identified(Object value, Object identity) {
    }

    /**
     * A value a bridge made of what the position read, beside that read, which is what compares: the class a bridge
     * reaches says nothing of the value's identity.
     */
    record Carried(Object value, Object wire) {
    }

    /**
     * A value a choice read by the variant {@code variant} selected, beside that variant's atom, null where it is
     * none. Under a choice the tag, or the kind that stood for it, says which variant a value is ([TSON-SCHEMA]
     * §5.4), so two variants' values are two values; the variant is compared, not the name a {@code $type} spelled.
     */
    record Selected(Object value, Object variant, RuntimeAtom<?, ?> atom) {
    }

    private record Variant(Object variant, Object identity) {
    }

    static Object of(AtomVocabulary atoms, Object decoded) {
        return of(null, atoms, decoded);
    }

    /**
     * {@code decoded}, read at a position whose type is {@code atom}, as what it compares as: the atom's own identity
     * ([TSON-SCHEMA] §5.5) of the atom's own value, whatever class the position binds -- carried beside a value bound
     * as another class ({@link Identified}), a bridged one ({@link Carried}) or one a variant was chosen for ({@link
     * Selected}). A value at a position of no atom ({@code atom} null) compares as {@code atoms} compares its class.
     */
    static Object of(RuntimeAtom<?, ?> atom, AtomVocabulary atoms, Object decoded) {
        return switch (decoded) {
            case Identified identified -> identified.identity();
            case Carried carried -> of(atom, atoms, carried.wire());
            case Selected selected -> new Variant(selected.variant(), of(selected.atom(), atoms, selected.value()));
            case JsonValue node -> ofNode(node);
            default -> atom != null && atom.naturalType().isInstance(decoded) ? atom.identity(decoded)
                    : atoms.identity(decoded);
        };
    }

    /** The value {@code decoded} hands on, without the identity a judging read carries beside it. */
    static Object value(Object decoded) {
        return switch (decoded) {
            case Identified identified -> identified.value();
            case Carried carried -> carried.value();
            case Selected selected -> value(selected.value());
            case null, default -> decoded;
        };
    }

    /**
     * {@code element} as a position judging identity reads it: an atom bound to another class beside its atom's
     * identity ({@link AtomReader#identifying}), a tree's atom node beside its parsed value's ({@link
     * TreeAtomReader#keyed}), a bridge beside what it bridged, and a choice beside the variant that read the value.
     */
    static JsonTypeReader<?> identifying(JsonTypeReader<?> element, AtomVocabulary atoms) {
        return switch (element) {
            case DispatchChoiceReader choice -> choice.identifying(atoms);
            case BridgedReader bridged -> bridged.identifying(atoms);
            case TreeAtomReader node -> TreeAtomReader.keyed(node, atoms);
            default -> AtomReader.identifying(element);
        };
    }

    /**
     * A decoded tree reduced the same way, for a compound map key ([TSON-JSON] §6.4's pairs form): a
     * {@code JsonNumber} keeps its literal, so {@code 1} and {@code 1.0} would compare unequal inside a key
     * that §5.3 makes one value. Reduced recursively, since the key may be a record or an array of them.
     *
     * <p>Member order is dropped with it -- §6.1.6 gives it no meaning, so two objects differing only in
     * order are one key.
     */
    private static Object ofNode(JsonValue node) {
        return switch (node) {
            case JsonNumber number -> number.toBigDecimal().stripTrailingZeros();
            case JsonString string -> Unicode.nfc(string.value());
            case JsonArray array -> array.elements().stream().map(ValueIdentity::ofNode).toList();
            case JsonObject object -> {
                Map<Object, Object> members = new LinkedHashMap<>();
                object.members().forEach((key, value) -> members.put(Unicode.nfc(key), ofNode(value)));
                yield Map.copyOf(members);
            }
            default -> node;
        };
    }
}
