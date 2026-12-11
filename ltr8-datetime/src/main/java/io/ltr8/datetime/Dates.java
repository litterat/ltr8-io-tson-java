package io.ltr8.datetime;

import java.time.LocalDate;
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
 * throws a refusal, and every form also takes a range {@code [from, to)} of a larger buffer. Text held as ASCII or
 * UTF-8 octets is read in place from a range of a {@code byte[]}. The sequence or array must not change during a
 * call, and nothing retains it after the call returns.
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
        return DateParser.ANY.parse(text);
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
        return DateParser.ANY.parse(text, from, to);
    }

    /**
     * What {@code value} makes of the date {@code text} names, and otherwise what {@code refusal} answers:
     * {@link DateParser#parse(CharSequence, DateValue, DateRefusal)} of {@link DateParser#ANY}, which refuses only
     * text that is not a date.
     *
     * @throws NullPointerException if an argument is null
     */
    public static <T> T parse(CharSequence text, DateValue<T> value, DateRefusal<T> refusal) {
        return DateParser.ANY.parse(text, value, refusal);
    }

    /**
     * {@link #parse(CharSequence, DateValue, DateRefusal)} of the text {@code text} holds over {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public static <T> T parse(CharSequence text, int from, int to, DateValue<T> value, DateRefusal<T> refusal) {
        return DateParser.ANY.parse(text, from, to, value, refusal);
    }

    /** The date {@code text} names, or empty where {@link #parse(CharSequence)} would refuse it. */
    public static Optional<LocalDate> tryParse(CharSequence text) {
        return DateParser.ANY.tryParse(text);
    }

    /**
     * The date {@code text} names over {@code [from, to)}, or empty where {@link #parse(CharSequence, int, int)}
     * would refuse it.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public static Optional<LocalDate> tryParse(CharSequence text, int from, int to) {
        return DateParser.ANY.tryParse(text, from, to);
    }

    /** Whether {@link #parse(CharSequence)} would return a date. */
    public static boolean isValid(CharSequence text) {
        return DateParser.ANY.isValid(text);
    }

    /**
     * Whether {@link #parse(CharSequence, int, int)} would return a date.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public static boolean isValid(CharSequence text, int from, int to) {
        return DateParser.ANY.isValid(text, from, to);
    }

    /**
     * Reads a date from the octets of {@code text} over {@code [from, to)}, as ASCII or UTF-8:
     * {@link DateParser#parse(byte[], int, int)} of {@link DateParser#ANY}.
     *
     * @throws DateTimeSyntaxException if the text is not of the form, or names a day its month does not have
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static LocalDate parse(byte[] text, int from, int to) {
        return DateParser.ANY.parse(text, from, to);
    }

    /**
     * {@link DateParser#parse(byte[], int, int, DateValue, DateRefusal)} of {@link DateParser#ANY}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public static <T> T parse(byte[] text, int from, int to, DateValue<T> value, DateRefusal<T> refusal) {
        return DateParser.ANY.parse(text, from, to, value, refusal);
    }

    /** Whether {@link #parse(byte[], int, int)} would return a date. */
    public static boolean isValid(byte[] text, int from, int to) {
        return DateParser.ANY.isValid(text, from, to);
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
     * Writes the text of the date {@code year}-{@code month}-{@code day} into {@code destination} from
     * {@code offset}: 10 ASCII octets, as {@link #text} writes a date.
     *
     * @return the index after the last octet written, {@code offset + 10}
     * @throws IllegalArgumentException if a field is outside the range a read gives it: a year outside {@code 0} to
     *         {@code 9999}, a month outside {@code 1} to {@code 12}, or a day its month does not have
     * @throws IndexOutOfBoundsException if {@code destination} holds fewer than 10 octets from {@code offset}, before
     *         anything is written
     * @throws NullPointerException if {@code destination} is null
     */
    public static int writeText(int year, int month, int day, byte[] destination, int offset) {
        return DateTimeText.writeDate(year, month, day, destination, offset);
    }

    /**
     * Makes a {@link DateParser} that admits only the dates within the bounds given. Each option is unset until
     * given, and a parser with none set admits every date, as {@link DateParser#ANY} does.
     */
    public static DateParser.Builder parser() {
        return new DateParser.Builder();
    }
}
