package io.ltr8.datetime;

/**
 * Makes the value of a duration a parse admits, from its seconds and nanoseconds: given to a parse in place of
 * {@link java.time.Duration}'s factory, so that the caller decides what is built. {@code Duration::ofSeconds} is one,
 * and the one {@code parse} uses.
 *
 * <p>A parse calls it once for a text it admits, after the text is read and the parser's options are judged, and
 * never for a text it refuses. A function that captures nothing and builds nothing makes a parse that allocates
 * nothing.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface DurationValue<T> {

    /**
     * The value of the duration of {@code seconds} and {@code nano} nanoseconds, as {@link java.time.Duration} holds
     * one: {@code nano} is {@code 0} to {@code 999999999} and added to {@code seconds}, which carries the sign, so
     * {@code -PT0.5S} is {@code -1} and {@code 500000000}. Its magnitude is at most 2<sup>63</sup> - 1 nanoseconds.
     * What it returns, null included, is the parse's result.
     */
    T of(long seconds, int nano);
}
