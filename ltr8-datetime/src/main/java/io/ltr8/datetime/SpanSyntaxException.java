package io.ltr8.datetime;

/**
 * Thrown when text is not a duration or a period of the form {@link Durations} or {@link Periods} reads, or names one
 * outside the span's range. {@link #reason()} and {@link #index()} say what was wrong and where, and are the same in
 * every port of this library; {@link #detail()} and the message are for reading, and may change.
 *
 * <p><b>The order a text is judged in</b>, which decides the reason where text breaks two rules: first its form, from
 * the left, so that text out of form is refused for the first character out of place, or for ending early, or for
 * continuing after the form is complete, whatever its numbers hold; then whether it has a component; then the length
 * of the fraction; then the range of the value. The reasons are declared in that order.
 *
 * <p>An index counts from the start of the sequence given, so where a range of it was read the index is into the
 * caller's own buffer. Every character of the text before it is ASCII, so its offset into the text is the same
 * counted in UTF-16 units, in code points or in UTF-8 octets.
 */
public final class SpanSyntaxException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** What was wrong with the text, with the index each reports, in the order they are judged. */
    public enum Reason {

        /**
         * A character where a digit belongs that is not {@code 0} to {@code 9}: after {@code P} or {@code T}, after a
         * component, or after the {@code .} of a fraction. Directly after {@code P} a {@code T} belongs there too, in
         * a duration. The index is that character.
         */
        DIGIT,

        /**
         * A character where a designator belongs that is not one the form admits there: {@code P} at the start,
         * after a number the designators that may follow it ({@code W} or {@code D} before a duration's {@code T},
         * {@code H}, {@code M}, {@code S} or {@code .} after it, {@code S} after a fraction; {@code Y} or {@code M}
         * in a period), and {@code T} after a duration's {@code D}. The index is that character.
         */
        DESIGNATOR,

        /**
         * A component the span does not hold: in a duration a year or a month, {@code Y} or {@code M} before
         * {@code T}, neither having a fixed number of seconds; in a period a week or a day, {@code W} or {@code D},
         * or a time part, {@code T}, each a fixed number of seconds and no number of months. The index is the
         * designator.
         */
        COMPONENT,

        /**
         * A designator of the span written after one that follows it in the form, or a second time: {@code PT1M1H},
         * {@code P1Y1Y}. The index is the designator.
         */
        ORDER,

        /** The text ends before its form is complete; the index is the end of the text, one past its last character. */
        END,

        /**
         * A character after the form is complete: after a duration's {@code W}, which stands alone, or its
         * {@code S}, or a period's {@code M}. The index is that character.
         */
        TRAILING,

        /**
         * The text is of the form and has no component: {@code P} or {@code PT}, with or without a sign. The index
         * is the end of the text.
         */
        EMPTY,

        /**
         * A duration's fraction of more than nine digits, finer than a nanosecond; refused whatever the digits are.
         * The index is the tenth digit.
         */
        FRACTION_LENGTH,

        /**
         * A duration whose magnitude is past 2<sup>63</sup> - 1 nanoseconds. The index is the first digit of the
         * component that takes the sum of the components past it.
         */
        MAGNITUDE,

        /**
         * A period whose number of months lies outside {@code -2147483648} to {@code 2147483647}, the range of an
         * {@code int}, which {@link java.time.Period#ofMonths} takes. The index is the first digit of the component
         * that takes the sum of the components past it.
         */
        MONTHS_RANGE
    }

    private final Reason reason;
    private final int index;
    private final String detail;

    SpanSyntaxException(Reason reason, int index, String detail, CharSequence text, int from, int to) {
        super("\"" + DateTimeSyntaxException.quote(text, from, to) + "\" " + detail);
        this.reason = reason;
        this.index = index;
        this.detail = detail;
    }

    /** Why the text was refused. */
    public Reason reason() {
        return reason;
    }

    /** The index, from 0, the {@link Reason} names. */
    public int index() {
        return index;
    }

    /**
     * What is wrong, for a person, as a predicate on the text that does not quote it, so a caller can lead with its
     * own subject: {@code "has 'Y' at index 2, a component a duration does not hold"}. Its words may change; it is
     * not the contract and not a format to parse.
     */
    public String detail() {
        return detail;
    }
}
