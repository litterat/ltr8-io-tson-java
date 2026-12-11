package io.ltr8.internet;

import java.util.Objects;

/**
 * {@link Host}'s parse with a value function and a refusal function bound to it once, from {@link Host#reader}.
 * Immutable, and safe to share between threads where the two functions are.
 *
 * @param <T> the value a read returns
 */
public final class HostReader<T> {

    private final HostValue<T> value;
    private final HostRefusal<T> refusal;

    HostReader(HostValue<T> value, HostRefusal<T> refusal) {
        this.value = Objects.requireNonNull(value, "value");
        this.refusal = Objects.requireNonNull(refusal, "refusal");
    }

    /**
     * What the value function makes of the host {@code text} names, and otherwise what the refusal function answers.
     *
     * @throws NullPointerException if {@code text} is null
     */
    public T read(CharSequence text) {
        return read(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * {@link #read(CharSequence)} of the text {@code text} holds over {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public T read(CharSequence text, int from, int to) {
        return HostGrammar.read(text, from, to, value, refusal);
    }

    /**
     * {@link #read(CharSequence)} of the octets of {@code text} over {@code [from, to)}, read as
     * {@link Host#parse(byte[], int, int, HostValue, HostRefusal)} reads them.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public T read(byte[] text, int from, int to) {
        return HostGrammar.read(text, from, to, value, refusal);
    }
}
