package io.ltr8.tson.compiler.reader;

import io.ltr8.bind.annotation.Annotated;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.tree.TsonArray;
import io.ltr8.tson.tree.TsonAtom;
import io.ltr8.tson.tree.TsonMap;
import io.ltr8.tson.tree.TsonRecord;
import io.ltr8.tson.tree.TsonTuple;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.tree.TsonVoid;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What a decoded value compares as -- the equality contract [TSON-SCHEMA] §7.5, §5.2 and [TSON-DATA] §2.6
 * each delegate to and none of them defines.
 *
 * <p><b>Four rules in the series compare two decoded values, and they must not disagree.</b> §7.5's
 * duplicate rule ("two values are duplicates if the element type's equality contract considers them equal"),
 * §2.6's map-key identity ("the decoded host value, type-ref and annotations stripped"), §5.2's check of a
 * stated FIXED value against its declared one, and the distinctness of a sealed family's pins ({@code
 * RecordExtension}, which is why this is visible outside its own package) are four questions with one answer,
 * so they ask it here rather than each at its own call site. §4.3 writes the contract down for one family;
 * this is where the others get theirs.
 *
 * <p><b>A host value compares as what the library that reads it declares</b> ({@link AtomVocabulary#identity}):
 * text under NFC, octets by content, an instant as an instant and an exact number by value, each a spelling §5.5
 * puts outside the value space. A reader hands back the value as written; this is an identity and never a value.
 *
 * <p><b>Annotations are never part of an identity, and a type annotation is only where it selected a
 * variant.</b> {@code @a 1} and {@code @b 1} are one value, and so are {@code !int32 1} and {@code 1} where the
 * position declares {@code int32}: the tag restates the type. Under a choice the tag says which variant the
 * value is, so {@code !cm 5} and {@code !inch 5} are two, and the reader that chose says so ({@link Selected}),
 * naming the variant rather than the tag's spelling, so an alias of a variant is that variant. A tree node is
 * judged without its own tag and annotations; a node it holds loses its annotations and keeps the rest.
 */
public final class ValueIdentity {

    private ValueIdentity() {
    }

    /**
     * {@code decoded} as the thing it compares as in {@code atoms} -- itself, for every host type whose Java equality
     * is already its value equality.
     */
    public static Object of(AtomVocabulary atoms, Object decoded) {
        return of(null, atoms, decoded);
    }

    /**
     * {@code decoded}, read at a position whose type is {@code atom}, as what it compares as: the atom's own identity
     * ([TSON-SCHEMA] §5.5) of the atom's own value, whatever class the position binds -- carried beside a value bound
     * as another class ({@link Identified}), a bridged or boxed one ({@link Carried}) or one a variant was chosen for
     * ({@link Selected}). A value at a position of no atom ({@code atom} null) compares as {@code atoms} compares its
     * class.
     */
    public static Object of(RuntimeAtom<?, ?> atom, AtomVocabulary atoms, Object decoded) {
        return switch (decoded) {
            case Identified identified -> identified.identity();
            case Carried carried -> of(atom, atoms, carried.wire());
            case Selected selected -> selected.variant() == null ? of(selected.atom(), atoms, selected.value())
                    : new Variant(selected.variant(), of(selected.atom(), atoms, selected.value()));
            case TsonValue node -> node(atom, atoms, node, true);
            case Annotated<?> annotated -> of(atom, atoms, annotated.value());
            case null -> null;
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
     * A tree node without its annotations, at any depth. A node's tag names the type that read it: at the top it is
     * dropped, a reader that chose the type saying so beside the node ({@link Selected}); below, it is kept with the
     * value as read, no reader at that depth having judged either.
     */
    private static Object node(RuntimeAtom<?, ?> atom, AtomVocabulary atoms, TsonValue node, boolean top) {
        Optional<String> tag = top ? Optional.empty() : node.typeRef();
        return switch (node) {
            case TsonAtom leaf when top -> of(atom, atoms, leaf.value());
            case TsonAtom leaf -> new Compound(TsonAtom.class, tag, leaf.value());
            case TsonRecord record -> {
                Map<String, Object> fields = new LinkedHashMap<>();
                record.fields().forEach((name, value) -> fields.put(name, node(null, atoms, value, false)));
                yield new Compound(TsonRecord.class, tag, fields);
            }
            case TsonArray array -> new Compound(TsonArray.class, tag, nodes(atoms, array.elements()));
            case TsonTuple tuple -> new Compound(TsonTuple.class, tag, nodes(atoms, tuple.elements()));
            case TsonMap map -> {
                List<Object> entries = new ArrayList<>();
                for (TsonMap.Entry entry : map.entries()) {
                    entries.add(List.of(node(null, atoms, entry.key(), false), node(null, atoms, entry.value(), false)));
                }
                yield new Compound(TsonMap.class, tag, entries);
            }
            case TsonVoid ignored -> new Compound(TsonVoid.class, tag, List.of());
            default -> node;
        };
    }

    private static List<Object> nodes(AtomVocabulary atoms, List<TsonValue> elements) {
        List<Object> identities = new ArrayList<>(elements.size());
        for (TsonValue element : elements) {
            identities.add(node(null, atoms, element, false));
        }
        return identities;
    }

    /**
     * The name a value of an identifier-keyed map or a unique array of names decoded to, whichever mode read it: the
     * text itself in object binding, boxed where the bound value is {@code Annotated}, and a tree's atom node. It
     * is the value, in its type's normalization form, that a look-alike scope judges, never the spelling.
     */
    static String nameOf(Object decoded) {
        return switch (decoded) {
            case String text -> text;
            case TsonAtom atom when atom.value() instanceof String text -> text;
            case Annotated<?> annotated when annotated.value() instanceof String text -> text;
            case null, default -> null;
        };
    }

    /**
     * A value read as another class than its atom's natural type, beside what the atom's natural read of the same text
     * compares as ({@link AtomTypeReader#identifying}). The reader judging identity unwraps it; nothing past that
     * reader ever sees one.
     */
    record Identified(Object value, Object identity) {
    }

    /**
     * A value a bridge or an {@code Annotated} box made of what the position read, beside that read, which is what
     * compares: the class a bridge reaches and the annotations a box holds say nothing of the value's identity.
     */
    record Carried(Object value, Object wire) {
    }

    /**
     * A value a tag chose the type of, beside what was chosen and the chosen type's atom, null where it is none.
     * {@code variant} is null where the tag chose no variant, a subtype of an atom position ([TSON-SCHEMA] §7.2):
     * the value compares as that subtype's atom compares it, and its tag makes no second value.
     */
    record Selected(Object value, Object variant, RuntimeAtom<?, ?> atom) {
    }

    /** A value of one variant: two variants' values are two values, whatever each compares as within its own. */
    private record Variant(Object variant, Object identity) {
    }

    /**
     * A tree node's identity: its kind, a nested node's tag, and its content's identities. A record rather than a
     * rebuilt node, because a normalised value is not a value the tree model should ever be able to hand back -- a
     * {@link ByteBuffer} is an identity, not a host type any reader produces.
     */
    private record Compound(Class<?> kind, Optional<String> tag, Object content) {
    }
}
