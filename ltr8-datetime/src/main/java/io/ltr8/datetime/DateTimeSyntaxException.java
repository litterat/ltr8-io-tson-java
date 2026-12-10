package io.ltr8.datetime;

/**
 * Thrown when text is not a date, a time or a date-time of the form {@link Dates}, {@link Times} or
 * {@link DateTimes} reads, or names one no {@code java.time} value holds. {@link #reason()} and {@link #index()} say
 * what was wrong and where, and are the same in every port of this library; {@link #detail()} and the message are
 * for reading, and may change.
 *
 * <p><b>The order a text is judged in</b>, which decides the reason where text breaks two rules: first its form, from
 * the left, so that text out of form is refused for the first character out of place, or for ending early, or for
 * continuing after the form is complete, whatever its fields hold; then the length of the fraction; then each
 * field's range from the left, in the order the reasons are declared.
 *
 * <p>An index counts from the start of the sequence given, so where a range of it was read the index is into the
 * caller's own buffer. Every character of the text before it is ASCII, so its offset into the text is the same
 * counted in UTF-16 units, in code points or in UTF-8 octets.
 */
public final class DateTimeSyntaxException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The characters of the text a message quotes at most. */
    private static final int QUOTED = 40;

    /** What was wrong with the text, with the index each reports, in the order they are judged. */
    public enum Reason {

        /** A character where a digit belongs that is not {@code 0} to {@code 9}; the index is that character. */
        DIGIT,

        /**
         * A character other than the separator the form requires: {@code -} in a date, {@code :} in a time or an
         * offset, {@code T} or {@code t} between a date and a time. The index is that character.
         */
        SEPARATOR,

        /**
         * A character where the offset begins that is not {@code Z}, {@code z}, {@code +} or {@code -}, nor, after
         * the seconds, the {@code .} of a fraction, nor, within a fraction, a digit. The index is that character.
         */
        OFFSET,

        /** The text ends before its form is complete; the index is the end of the text, one past its last character. */
        END,

        /** A character after the form is complete; the index is that character. */
        TRAILING,

        /**
         * A fraction of more than nine digits, which RFC 3339 admits and a nanosecond, the finest resolution
         * {@code java.time} holds, does not; refused whatever the digits are. The index is the tenth digit.
         */
        FRACTION_LENGTH,

        /** A month of {@code 00} or above {@code 12}; the index is its first digit. */
        MONTH,

        /** A day of {@code 00} or past the last day of its month in its year; the index is its first digit. */
        DAY,

        /** An hour above {@code 23}; the index is its first digit. */
        HOUR,

        /** A minute above {@code 59}; the index is its first digit. */
        MINUTE,

        /** A second above {@code 60}; the index is its first digit. */
        SECOND,

        /**
         * Second {@code 60}, a leap second, which RFC 3339 admits and no {@code java.time} value holds; the index is
         * its first digit.
         */
        LEAP_SECOND,

        /** An offset's hour above {@code 23}; the index is its first digit. */
        OFFSET_HOUR,

        /** An offset's minute above {@code 59}; the index is its first digit. */
        OFFSET_MINUTE,

        /**
         * An offset beyond {@code -18:00} to {@code +18:00}, which RFC 3339 admits as far as {@code -23:59} and
         * {@code +23:59} and {@link java.time.ZoneOffset} does not hold; the index is its sign.
         */
        OFFSET_RANGE
    }

    private final Reason reason;
    private final int index;
    private final String detail;

    DateTimeSyntaxException(Reason reason, int index, String detail, CharSequence text, int from, int to) {
        super("\"" + quote(text, from, to) + "\" " + detail);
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
     * own subject: {@code "has day 30, outside 01 to 28 in 2023-02"}. Its words may change; it is not the contract
     * and not a format to parse.
     */
    public String detail() {
        return detail;
    }

    /**
     * The first {@link #QUOTED} characters of {@code [from, to)}, each outside printable ASCII escaped, so that no
     * text can break, forge or reorder a line of a log the message is written to.
     */
    private static String quote(CharSequence text, int from, int to) {
        int end = to - from > QUOTED ? from + QUOTED : to;
        StringBuilder out = new StringBuilder(end - from + 3);
        for (int i = from; i < end; i++) {
            char c = text.charAt(i);
            if (c >= 0x20 && c <= 0x7E && c != '"' && c != '\\') {
                out.append(c);
            } else {
                out.append(String.format("\\u%04X", (int) c));
            }
        }
        if (end < to) {
            out.append("...");
        }
        return out.toString();
    }
}
