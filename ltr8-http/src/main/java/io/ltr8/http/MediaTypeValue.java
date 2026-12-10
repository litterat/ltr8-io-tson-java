package io.ltr8.http;

/**
 * Makes the value of a media type a parse admits, from the text and the ranges of its components: given to a parse
 * in place of {@link MediaType#of}, so that the caller decides what is built. {@code MediaType::of} is one.
 *
 * <p>A parse calls it once for a text it admits, after the text is read and the parser's options are judged, and
 * never for a text it refuses. A function that captures nothing and returns an instance it holds, comparing the
 * components in place, makes a parse that allocates nothing. The sequence must not be retained past the call.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface MediaTypeValue<T> {

    /**
     * The value of the media type that {@code text} spells over {@code [from, to)}: its type is
     * {@code [from, slash)}, its subtype {@code [slash + 1, subtypeEnd)}, and its parameters, where it has any,
     * {@code [subtypeEnd, to)}. What it returns, null included, is the parse's result.
     */
    T of(CharSequence text, int from, int to, int slash, int subtypeEnd);
}
