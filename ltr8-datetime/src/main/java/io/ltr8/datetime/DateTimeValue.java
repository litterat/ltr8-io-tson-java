package io.ltr8.datetime;

/**
 * Makes the value of a date-time a parse admits, from its fields: given to a parse in place of {@link DateTimes#of},
 * the function {@code parse} uses, so that the caller decides what is built.
 *
 * <p>A parse calls it once for a text it admits, after the text is read and the parser's options are judged, and
 * never for a text it refuses. A function that captures nothing and builds nothing makes a parse that allocates
 * nothing.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface DateTimeValue<T> {

    /**
     * The value of the date-time the fields state, the date's as {@link DateValue#of} receives them and the time's as
     * {@link TimeValue#of} does: the local date and time as written, and the offset they are written in. What it
     * returns, null included, is the parse's result.
     */
    T of(int year, int month, int day, int hour, int minute, int second, int nano, int offsetSeconds,
            boolean unknownOffset);
}
