package io.ltr8.unicode.units;

/**
 * Makes the value of octets {@link Utf8#read} has judged to be UTF-8: called only where they are, so the JDK's
 * substituting decoder, {@code new String(octets, from, to - from, UTF_8)}, substitutes nothing there, and a caller
 * that only judges returns without building anything.
 *
 * @param <S> the octets: a {@code byte[]} or a {@code ByteBuffer}
 * @param <T> the value
 */
@FunctionalInterface
public interface Utf8Value<S, T> {

    /**
     * The value of {@code octets} over {@code [from, to)}, which are UTF-8; a {@code ByteBuffer}'s indices are
     * absolute.
     */
    T value(S octets, int from, int to);
}
