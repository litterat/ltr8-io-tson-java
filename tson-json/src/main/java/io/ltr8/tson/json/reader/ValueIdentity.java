package io.ltr8.tson.json.reader;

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
     * TreeAtomKeyedReader}).
     */
    record Identified(Object value, Object identity) {
    }

    static Object of(AtomVocabulary atoms, Object decoded) {
        return of(null, atoms, decoded);
    }

    /**
     * {@code decoded}, read at a position whose type is {@code atom}, as what it compares as: the atom's own identity
     * ([TSON-SCHEMA] §5.5) for a value of its natural type. A value a bound position reads as another class, and a
     * value at a position of no atom ({@code atom} null), compares as {@code atoms} compares its class: the atom's
     * identity is stated over its natural type alone, and a {@code BigDecimal} read from a float is still scaled.
     */
    static Object of(RuntimeAtom<?, ?> atom, AtomVocabulary atoms, Object decoded) {
        return switch (decoded) {
            case Identified identified -> identified.identity();
            case JsonValue node -> ofNode(node);
            default -> atom != null && atom.naturalType().isInstance(decoded) ? atom.identity(decoded)
                    : atoms.identity(decoded);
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
