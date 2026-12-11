package io.ltr8.internet;

import java.util.Objects;

/**
 * An {@link InternetAddressParser} with a value function and a refusal function bound to it once, from
 * {@link InternetAddressParser#reader}: each read is the parser's {@code parse} with those two functions. Immutable,
 * and safe to share between threads where the two functions are.
 *
 * @param <T> the value a read returns
 */
public final class InternetAddressReader<T> {

    private final InternetAddressParser<?, ?> parser;
    private final Object value;
    private final Object refusal;

    InternetAddressReader(InternetAddressParser<?, ?> parser, Object value, Object refusal) {
        this.parser = parser;
        this.value = Objects.requireNonNull(value, "value");
        this.refusal = Objects.requireNonNull(refusal, "refusal");
    }

    /**
     * What the value function makes of the address {@code text} names, if the parser's options admit it, and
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
     * {@link InternetAddressParser#parse(byte[], int, int, Inet4AddressValue, Inet4AddressRefusal)} reads them.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public T read(byte[] text, int from, int to) {
        return parser.read(text, from, to, value, refusal);
    }

    public InternetAddressParser<?, ?> parser() {
        return parser;
    }
}
