package io.ltr8.tson.schema.atom;

/**
 * A write of a host type a caller registers on a library's type constructor, handed the atom of the definition being
 * written: what it calls on the atom, its format among it, and any conversion, is the caller's.
 *
 * <p>The atom refuses a value in the words a write of the natural type uses, and leaves the sink as it was.
 *
 * @param <A> the atom
 * @param <V> the host type written
 */
@FunctionalInterface
public interface AtomWrite<A, V> {

    /** Appends {@code value}'s text to {@code sink}. */
    void write(A atom, StringBuilder sink, V value);
}
