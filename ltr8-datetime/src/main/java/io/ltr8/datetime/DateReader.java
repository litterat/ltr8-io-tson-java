package io.ltr8.datetime;

import java.util.Objects;

/**
 * A {@link DateParser} with a value function and a refusal function bound to it once, from {@link DateParser#reader}:
 * each read is the parser's {@link DateParser#parse(CharSequence, int, int, DateValue, DateRefusal)} with those two
 * functions. Immutable, and safe to share between threads where the two functions are.
 *
 * @param <T> the value a read returns
 */
public final class DateReader<T> {

    private final DateParser parser;
    private final DateValue<T> value;
    private final DateRefusal<T> refusal;

    DateReader(DateParser parser, DateValue<T> value, DateRefusal<T> refusal) {
        this.parser = parser;
        this.value = Objects.requireNonNull(value, "value");
        this.refusal = Objects.requireNonNull(refusal, "refusal");
    }

    /**
     * What the value function makes of the date {@code text} names, if the parser's options admit it, and otherwise
     * what the refusal function answers.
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
     * {@link DateParser#parse(byte[], int, int, DateValue, DateRefusal)} reads them.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public T read(byte[] text, int from, int to) {
        return parser.read(text, from, to, value, refusal);
    }

    public DateParser parser() {
        return parser;
    }
}
