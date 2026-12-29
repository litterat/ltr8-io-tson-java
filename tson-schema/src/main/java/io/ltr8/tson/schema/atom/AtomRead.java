package io.ltr8.tson.schema.atom;

/**
 * A read of a host type a caller registers on a library's type constructor, handed the atom of the definition being
 * read: what it calls on the atom, its format among it, and any conversion, is the caller's.
 *
 * <p>The atom refuses a text in the words a read of the natural type uses. The text is the binder's own sequence,
 * never a copy, and must not be retained past the call.
 *
 * @param <A> the atom
 * @param <V> the host type read
 */
@FunctionalInterface
public interface AtomRead<A, V> {

    /** The value {@code [begin, end)} of {@code text} denotes. */
    V read(A atom, CharSequence text, int begin, int end);
}
