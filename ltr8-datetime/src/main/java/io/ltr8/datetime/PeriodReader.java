package io.ltr8.datetime;

import java.util.Objects;

/**
 * A {@link PeriodParser} with a value function and a refusal function bound to it once, from
 * {@link PeriodParser#reader}: each read is the parser's
 * {@link PeriodParser#parse(CharSequence, int, int, PeriodValue, PeriodRefusal)} with those two functions. Immutable,
 * and safe to share between threads where the two functions are.
 *
 * @param <T> the value a read returns
 */
public final class PeriodReader<T> {

    private final PeriodParser parser;
    private final PeriodValue<T> value;
    private final PeriodRefusal<T> refusal;

    PeriodReader(PeriodParser parser, PeriodValue<T> value, PeriodRefusal<T> refusal) {
        this.parser = parser;
        this.value = Objects.requireNonNull(value, "value");
        this.refusal = Objects.requireNonNull(refusal, "refusal");
    }

    /**
     * What the value function makes of the period {@code text} names, if the parser's options admit it, and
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
     * {@link PeriodParser#parse(byte[], int, int, PeriodValue, PeriodRefusal)} reads them.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public T read(byte[] text, int from, int to) {
        return parser.read(text, from, to, value, refusal);
    }

    public PeriodParser parser() {
        return parser;
    }
}
