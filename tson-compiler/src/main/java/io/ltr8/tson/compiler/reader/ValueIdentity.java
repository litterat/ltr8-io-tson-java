package io.ltr8.tson.compiler.reader;

import io.ltr8.bind.annotation.Annotated;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.tree.TsonAnnotation;
import io.ltr8.tson.tree.TsonAtom;

import java.nio.ByteBuffer;
import java.util.List;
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
 * <p><b>A type-ref and its annotations stay part of an atom's identity, and that is deliberate.</b> §2.6
 * strips them for a *key*, where the schema fixes the key type and a tag can only restate it, and the tree
 * readers do that at the key sites. Stripping them here would reach set elements too, where a choice's
 * variants are told apart by exactly that tag: {@code !cm 5} and {@code !inch 5} are two values, and merging
 * them would report a duplicate in a document that has none. So an atom is identified by its normalised
 * value beside whatever it was tagged with.
 */
public final class ValueIdentity {

    private ValueIdentity() {
    }

    /**
     * {@code decoded} as the thing it compares as in {@code atoms} -- itself, for every host type whose Java equality
     * is already its value equality.
     */
    public static Object of(AtomVocabulary atoms, Object decoded) {
        return switch (decoded) {
            case TsonAtom atom -> new Atom(of(atoms, atom.value()), atom.typeRef(), atom.annotations());
            default -> atoms.identity(decoded);
        };
    }

    /**
     * {@code decoded}, read at a position whose type is {@code atom}, as what it compares as: the atom's own identity
     * ([TSON-SCHEMA] §5.5) for a value of its natural type, a tree's atom node keeping its tag and annotations as
     * {@link #of(AtomVocabulary, Object)} keeps them. A value a bound position reads as another class, and a value at
     * a position of no atom ({@code atom} null), compares as {@code atoms} compares its class: the atom's identity is
     * stated over its natural type alone, and a {@code BigDecimal} read from a float is still scaled.
     */
    public static Object of(RuntimeAtom<?, ?> atom, AtomVocabulary atoms, Object decoded) {
        return switch (decoded) {
            case TsonAtom node -> new Atom(of(atom, atoms, node.value()), node.typeRef(), node.annotations());
            default -> atom != null && atom.naturalType().isInstance(decoded) ? atom.identity(decoded)
                    : atoms.identity(decoded);
        };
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
     * A tree atom's identity: {@link TsonAtom}'s own three components with the value replaced by what it
     * compares as. A record rather than a rebuilt {@code TsonAtom}, because the normalised value is not a
     * value the tree model should ever be able to hand back -- a {@link ByteBuffer} is an identity, not a
     * host type any reader produces.
     */
    private record Atom(Object value, Optional<String> typeRef, List<TsonAnnotation> annotations) {
    }
}
