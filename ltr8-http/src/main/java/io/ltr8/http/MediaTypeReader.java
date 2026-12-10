package io.ltr8.http;

import java.util.Objects;

/**
 * A {@link MediaTypeParser} with a value function and a refusal function bound to it once, from
 * {@link MediaTypeParser#reader}: each read is the parser's
 * {@link MediaTypeParser#parse(CharSequence, int, int, MediaTypeValue, MediaTypeRefusal)} with those two functions.
 * Immutable, and safe to share between threads where the two functions are.
 *
 * @param <T> the value a read returns
 */
public final class MediaTypeReader<T> {

    private final MediaTypeParser parser;
    private final MediaTypeValue<T> value;
    private final MediaTypeRefusal<T> refusal;

    MediaTypeReader(MediaTypeParser parser, MediaTypeValue<T> value, MediaTypeRefusal<T> refusal) {
        this.parser = parser;
        this.value = Objects.requireNonNull(value, "value");
        this.refusal = Objects.requireNonNull(refusal, "refusal");
    }

    /**
     * What the value function makes of the media type {@code text} spells, if the parser's options admit it, and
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

    public MediaTypeParser parser() {
        return parser;
    }
}
