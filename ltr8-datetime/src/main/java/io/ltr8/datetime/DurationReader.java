package io.ltr8.datetime;

import java.util.Objects;

/**
 * A {@link DurationParser} with a value function and a refusal function bound to it once, from
 * {@link DurationParser#reader}: each read is the parser's
 * {@link DurationParser#parse(CharSequence, int, int, DurationValue, DurationRefusal)} with those two functions.
 * Immutable, and safe to share between threads where the two functions are.
 *
 * @param <T> the value a read returns
 */
public final class DurationReader<T> {

    private final DurationParser parser;
    private final DurationValue<T> value;
    private final DurationRefusal<T> refusal;

    DurationReader(DurationParser parser, DurationValue<T> value, DurationRefusal<T> refusal) {
        this.parser = parser;
        this.value = Objects.requireNonNull(value, "value");
        this.refusal = Objects.requireNonNull(refusal, "refusal");
    }

    /**
     * What the value function makes of the duration {@code text} names, if the parser's options admit it, and
     * otherwise what the refusal function answers.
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
        return parser.read(text, from, to, value, refusal);
    }

    /**
     * {@link #read(CharSequence)} of the octets of {@code text} over {@code [from, to)}, read as
     * {@link DurationParser#parse(byte[], int, int, DurationValue, DurationRefusal)} reads them.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public T read(byte[] text, int from, int to) {
        return parser.read(text, from, to, value, refusal);
    }

    public DurationParser parser() {
        return parser;
    }
}
