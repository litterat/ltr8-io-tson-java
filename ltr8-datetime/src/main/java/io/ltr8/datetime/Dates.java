package io.ltr8.datetime;

import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/**
 * RFC 3339's {@code full-date} read strictly to a {@link LocalDate}: {@code YYYY-MM-DD}, exactly four digits of year
 * and two each of month and day, {@code 0} to {@code 9} only, separated by single hyphens, the day within its month
 * in the proleptic Gregorian calendar. Nothing else is accepted: no sign or fifth digit of year, which
 * {@link LocalDate#parse} accepts, no short field, no space before or after. Every year from {@code 0000} to
 * {@code 9999} is one, {@code 0000} a leap year. {@link LocalDate#toString()} writes the same form for those years.
 *
 * <p>Every function refuses a null argument with a {@link NullPointerException} naming it. Text is any
 * {@link CharSequence}, read in place by index: a parse copies none of it, a {@code String} included, unless it
 * throws a refusal, and every form also takes a range {@code [from, to)} of a larger buffer. The sequence must not
 * change during a call, and nothing retains it after the call returns.
 */
public final class Dates {

    private Dates() {
    }

    /**
     * Reads a date from its text.
     *
     * @param text the text to read; not null
     * @return the date the text names
     * @throws DateTimeSyntaxException if the text is not of the form, or names a day its month does not have
     * @throws NullPointerException if {@code text} is null
     */
    public static LocalDate parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * Reads a date from the text {@code text} holds over {@code [from, to)}, as {@link #parse(CharSequence)} reads a
     * whole text. A refusal's {@link DateTimeSyntaxException#index()} is into {@code text}, not into the range.
     *
     * @throws DateTimeSyntaxException if the text is not of the form, or names a day its month does not have
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static LocalDate parse(CharSequence text, int from, int to) {
        return DateTimeGrammar.date(text, from, to, true);
    }

    /** The date {@code text} names, or empty where {@link #parse(CharSequence)} would refuse it. */
    public static Optional<LocalDate> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The date {@code text} names over {@code [from, to)}, or empty where {@link #parse(CharSequence, int, int)}
     * would refuse it.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public static Optional<LocalDate> tryParse(CharSequence text, int from, int to) {
        return Optional.ofNullable(DateTimeGrammar.date(text, from, to, false));
    }

    /** Whether {@link #parse(CharSequence)} would return a date. */
    public static boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * Whether {@link #parse(CharSequence, int, int)} would return a date.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public static boolean isValid(CharSequence text, int from, int to) {
        return DateTimeGrammar.date(text, from, to, false) != null;
    }

    /**
     * {@code date} as RFC 3339's {@code full-date}, {@code YYYY-MM-DD}, which {@link #parse(CharSequence)} reads to
     * an equal date.
     *
     * @throws DateTimeTextException if its year is outside {@code 0000} to {@code 9999}
     */
    public static String text(LocalDate date) {
        return DateTimeText.date(date);
    }

    /**
     * Makes a {@link DateParser} that admits only the dates within the bounds given. Each option is unset until
     * given, and a parser with none set admits every date, as {@link DateParser#ANY} does.
     */
    public static DateParser.Builder parser() {
        return new DateParser.Builder();
    }
}
