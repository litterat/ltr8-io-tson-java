package io.ltr8.datetime;

/**
 * Makes the value of a time a parse admits, from its fields: given to a parse in place of {@link Times#of}, the
 * function {@code parse} uses, so that the caller decides what is built.
 *
 * <p>A parse calls it once for a text it admits, after the text is read and the parser's options are judged, and
 * never for a text it refuses. A function that captures nothing and builds nothing makes a parse that allocates
 * nothing.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface TimeValue<T> {

    /**
     * The value of the time the fields state: {@code hour} {@code 0} to {@code 23}, {@code minute} and
     * {@code second} {@code 0} to {@code 59}, {@code nano} the fraction in nanoseconds, {@code 0} to
     * {@code 999999999}, and {@code offsetSeconds} the offset as written, east of UTC positive, a whole number of
     * minutes within {@code -23:59} to {@code +23:59}. {@code unknownOffset} is true for {@code -00:00}, RFC 3339
     * §4.3's unknown local offset, whose {@code offsetSeconds} is 0. What it returns, null included, is the parse's
     * result.
     */
    T of(int hour, int minute, int second, int nano, int offsetSeconds, boolean unknownOffset);
}
