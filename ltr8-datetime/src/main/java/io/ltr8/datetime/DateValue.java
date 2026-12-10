package io.ltr8.datetime;

/**
 * Makes the value of a date a parse admits, from its fields: given to a parse in place of {@link java.time.LocalDate}'s
 * factory, so that the caller decides what is built. {@code LocalDate::of} is one, and the one {@code parse} uses.
 *
 * <p>A parse calls it once for a text it admits, after the text is read and the parser's options are judged, and
 * never for a text it refuses. A function that captures nothing and builds nothing makes a parse that allocates
 * nothing.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface DateValue<T> {

    /**
     * The value of the date {@code year}-{@code month}-{@code day}: a year of {@code 0} to {@code 9999}, a month of
     * {@code 1} to {@code 12} and a day within that month. What it returns, null included, is the parse's result.
     */
    T of(int year, int month, int day);
}
