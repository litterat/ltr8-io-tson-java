package io.ltr8.internet;

import java.util.Objects;

/**
 * An {@link IriReferenceParser} with a value function and a refusal function bound to it once, from
 * {@link IriReferenceParser#reader}: each read is the parser's {@code parse} with those two functions. Immutable, and
 * safe to share between threads where the two functions are.
 *
 * @param <T> the value a read returns
 */
public final class IriReader<T> {

    private final IriReferenceParser parser;
    private final IriValue<T> value;
    private final IriRefusal<T> refusal;

    IriReader(IriReferenceParser parser, IriValue<T> value, IriRefusal<T> refusal) {
        this.parser = parser;
        this.value = Objects.requireNonNull(value, "value");
        this.refusal = Objects.requireNonNull(refusal, "refusal");
    }

    /**
     * What the value function makes of the reference {@code text} is, if the parser's grammar and options admit it,
     * and otherwise what the refusal function answers.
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
        return IriGrammar.read(text, from, to, parser, value, refusal);
    }

    /**
     * {@link #read(CharSequence)} of the octets of {@code text} over {@code [from, to)}, read as
     * {@link IriReferenceParser#parse(byte[], int, int, IriValue, IriRefusal)} reads them.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public T read(byte[] text, int from, int to) {
        return IriGrammar.read(text, from, to, parser, value, refusal);
    }

    public IriReferenceParser parser() {
        return parser;
    }
}
