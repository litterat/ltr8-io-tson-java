package io.ltr8.unicode.units;

import io.ltr8.unicode.units.Utf8SyntaxException.Reason;
import java.nio.ByteBuffer;

/**
 * Answers octets that are not UTF-8, given as arguments and not as an exception: what {@link Utf8#read} calls in
 * place of throwing, so that the caller decides what a refusal is. It returns the read's result or throws.
 *
 * <p>It receives the octets and the range the read was given, so that a function capturing nothing serves every call
 * and nothing is allocated for a refusal it handles. The octets must not be retained past the call.
 *
 * @param <S> the octets: a {@code byte[]} or a {@code ByteBuffer}
 * @param <T> the read's result
 */
@FunctionalInterface
public interface Utf8Refusal<S, T> {

    /**
     * Answers {@code octets} over {@code [from, to)}, which are not UTF-8.
     *
     * @param reason why, as {@link Utf8SyntaxException#reason()} says it
     * @param index  where, as {@link Utf8SyntaxException#index()} says it: into {@code octets}, not into the range
     * @param length the maximal subpart's octets, as {@link Utf8SyntaxException#length()} says it
     * @return the read's result
     */
    T refuse(S octets, int from, int to, Reason reason, int index, int length);

    /**
     * The refusal {@link Utf8#decode} and {@link Utf8#check} use: it throws a {@link Utf8SyntaxException} with the
     * reason, index, length and message they give, and returns nothing, so it serves a read of any value.
     */
    @SuppressWarnings("unchecked")
    static <S, T> Utf8Refusal<S, T> throwing() {
        return (Utf8Refusal<S, T>) ThrowingRefusal.INSTANCE;
    }

    /**
     * What is wrong with {@code octets} over {@code [from, to)}, refused for {@code reason} at {@code index} with a
     * subpart of {@code length}, as a {@link Utf8SyntaxException}'s message words it.
     */
    static String detail(byte[] octets, int from, int to, Reason reason, int index, int length) {
        return Utf8SyntaxException.words(reason, index, length, octets[index] & 0xFF,
                index + length < to ? octets[index + length] & 0xFF : -1);
    }

    /** {@link #detail(byte[], int, int, Reason, int, int)} of a buffer's octets, by absolute index. */
    static String detail(ByteBuffer octets, int from, int to, Reason reason, int index, int length) {
        return Utf8SyntaxException.words(reason, index, length, octets.get(index) & 0xFF,
                index + length < to ? octets.get(index + length) & 0xFF : -1);
    }
}
