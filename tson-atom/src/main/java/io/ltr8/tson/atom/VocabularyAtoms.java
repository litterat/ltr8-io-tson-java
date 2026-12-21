package io.ltr8.tson.atom;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * The reverse of {@link BuiltinTypeVocabulary}'s name-&gt;{@link AtomType} table: which {@code AtomType}
 * (and under what type-ref name) writes a given JDK-backed host class's values. Shared by the two writers
 * that turn a value into TSON text -- {@code TsonObjectWriter} (a Java object graph) and
 * {@code TsonTreeWriter} (a {@code TsonValue} tree).
 *
 * <p>Stated per host class by the library that declares the atom, not derived from {@code BuiltinTypeVocabulary}
 * wholesale: a host class appears only where one name is the right annotation for its values. One that appears
 * nowhere is written bare on the default-atom path -- see {@code TsonObjectWriter.toTson}.
 */
public final class VocabularyAtoms {

    /**
     * Pairs an {@link AtomType} with the type-ref name a writer emits a value under. The name is the
     * value's: one host class can hold values of more than one atom, and a {@code java.net.URI} is written
     * under the narrowest of {@code uri}, {@code uri_reference}, {@code iri} and {@code iri_reference} that
     * admits it -- {@code iri} once a character is beyond US-ASCII, {@code _reference} where there is no
     * scheme -- so that it reads back.
     */
    public record Entry(Function<Object, String> typeRefOf, AtomType<?> atomType) {

        /** One type-ref name for every value of the host class. */
        public Entry(String typeRef, AtomType<?> atomType) {
            this(value -> typeRef, atomType);
        }

        /** The type-ref name {@code value} is written under. */
        public String typeRef(Object value) {
            return typeRefOf.apply(value);
        }

        @SuppressWarnings("unchecked")
        public String write(Object value) {
            return ((AtomType<Object>) atomType).write(value);
        }
    }

    private VocabularyAtoms() {
    }

    /**
     * A fresh map per writer rather than a shared static, so no writer can alter what another emits.
     *
     * <p><b>It is keyed by the <em>wire</em> class, which is why a consumer's own type never appears in
     * it.</b> A writer applies a {@code DataClass}'s bridge before dispatching, so a class registered as an
     * atom arrives here as the value it crosses to -- a {@code Money} bridged to text arrives as the
     * {@code String}, a {@code Ticket} bridged to a {@code UUID} as the {@code UUID}, which is in this table
     * and so is written {@code !uuid}. Every type an atom may bridge to is either named here or written by
     * {@code AtomWriter.writeDefaultAtom}, so there is nothing a caller could usefully add: the extension
     * point is {@code DataBindContext.Builder.registerAtom} and {@code @Atom}, one layer down, where the
     * crossing is stated once and serves both directions.
     */
    public static Map<Class<?>, Entry> defaults() {
        return new HashMap<>(AtomVocabulary.STANDARD.writes());
    }
}
