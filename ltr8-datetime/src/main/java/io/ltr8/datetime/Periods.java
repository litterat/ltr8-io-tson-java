package io.ltr8.datetime;

import java.time.Period;
import java.util.Optional;

/**
 * A calendar span read strictly to a {@link Period}: a signed whole number of months, of which a year is twelve, so
 * {@code P1Y} and {@code P12M} are one value, and {@code P0Y}, {@code P0M} and {@code -P0M} are one value. The period
 * returned is in years and months, each of the sign of the whole, as {@link Period#normalized()} gives, and has no
 * days.
 *
 * <p><b>The form is RFC 3339 Appendix A's {@code duration}, cut as XML Schema 1.1 Part 2 cuts ISO 8601's duration</b>:
 * this is the calendar cut, {@code yearMonthDuration} (§3.4.26), and {@link Durations} reads the other,
 * {@code dayTimeDuration} (§3.4.27). A week, a day and a time part each have a fixed number of seconds and no number
 * of months, so none is a component here. What is read is an optional {@code -}, then {@code P}, then {@code nY},
 * {@code nM}, or both in that order, each {@code n} one or more of {@code 0} to {@code 9}, with no fraction.
 *
 * <p>Against RFC 3339's {@code duration} that is wider by the sign, and narrower by the cut, which drops the day
 * {@code dur-month} may carry ({@code P1M15D}) and the time part of {@code dur-date}; it is {@code yearMonthDuration}'s
 * form. Its range is narrower than either form's: this library's range is a signed 32-bit number of months,
 * {@code -2147483648} to {@code 2147483647}, which every common host holds, and a text naming more is refused
 * ({@link SpanSyntaxException.Reason#MONTHS_RANGE}).
 *
 * <p>Every function refuses a null argument with a {@link NullPointerException} naming it. Text is any
 * {@link CharSequence}, read in place by index: a parse copies none of it, a {@code String} included, unless it
 * throws a refusal, and every form also takes a range {@code [from, to)} of a larger buffer. Text held as ASCII or
 * UTF-8 octets is read in place from a range of a {@code byte[]}. The sequence or array must not change during a
 * call, and nothing retains it after the call returns.
 */
public final class Periods {

    private static final int MONTHS_PER_YEAR = 12;

    private Periods() {
    }

    /**
     * Reads a period from its text.
     *
     * @param text the text to read; not null
     * @return the period the text names, in years and months
     * @throws SpanSyntaxException if the text is not of the form, or names more months than an {@code int} holds
     * @throws NullPointerException if {@code text} is null
     */
    public static Period parse(CharSequence text) {
        return PeriodParser.ANY.parse(text);
    }

    /**
     * Reads a period from the text {@code text} holds over {@code [from, to)}, as {@link #parse(CharSequence)} reads
     * a whole text. A refusal's {@link SpanSyntaxException#index()} is into {@code text}, not into the range.
     *
     * @throws SpanSyntaxException if the text is not of the form, or names more months than an {@code int} holds
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static Period parse(CharSequence text, int from, int to) {
        return PeriodParser.ANY.parse(text, from, to);
    }

    /**
     * What {@code value} makes of the period {@code text} names, and otherwise what {@code refusal} answers:
     * {@link PeriodParser#parse(CharSequence, PeriodValue, PeriodRefusal)} of {@link PeriodParser#ANY}, which
     * refuses only text that is not a period.
     *
     * @throws NullPointerException if an argument is null
     */
    public static <T> T parse(CharSequence text, PeriodValue<T> value, PeriodRefusal<T> refusal) {
        return PeriodParser.ANY.parse(text, value, refusal);
    }

    /**
     * {@link #parse(CharSequence, PeriodValue, PeriodRefusal)} of the text {@code text} holds over
     * {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public static <T> T parse(CharSequence text, int from, int to, PeriodValue<T> value, PeriodRefusal<T> refusal) {
        return PeriodParser.ANY.parse(text, from, to, value, refusal);
    }

    /** The period {@code text} names, or empty where {@link #parse(CharSequence)} would refuse it. */
    public static Optional<Period> tryParse(CharSequence text) {
        return PeriodParser.ANY.tryParse(text);
    }

    /**
     * The period {@code text} names over {@code [from, to)}, or empty where {@link #parse(CharSequence, int, int)}
     * would refuse it.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public static Optional<Period> tryParse(CharSequence text, int from, int to) {
        return PeriodParser.ANY.tryParse(text, from, to);
    }

    /** Whether {@link #parse(CharSequence)} would return a period. */
    public static boolean isValid(CharSequence text) {
        return PeriodParser.ANY.isValid(text);
    }

    /**
     * Whether {@link #parse(CharSequence, int, int)} would return a period.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public static boolean isValid(CharSequence text, int from, int to) {
        return PeriodParser.ANY.isValid(text, from, to);
    }

    /**
     * Reads a period from the octets of {@code text} over {@code [from, to)}, as ASCII or UTF-8:
     * {@link PeriodParser#parse(byte[], int, int)} of {@link PeriodParser#ANY}.
     *
     * @throws SpanSyntaxException if the text is not of the form, or names more months than an {@code int} holds
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static Period parse(byte[] text, int from, int to) {
        return PeriodParser.ANY.parse(text, from, to);
    }

    /**
     * {@link PeriodParser#parse(byte[], int, int, PeriodValue, PeriodRefusal)} of {@link PeriodParser#ANY}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public static <T> T parse(byte[] text, int from, int to, PeriodValue<T> value, PeriodRefusal<T> refusal) {
        return PeriodParser.ANY.parse(text, from, to, value, refusal);
    }

    /** Whether {@link #parse(byte[], int, int)} would return a period. */
    public static boolean isValid(byte[] text, int from, int to) {
        return PeriodParser.ANY.isValid(text, from, to);
    }

    /**
     * The period of {@code months} in years and months, each of the sign of the whole: the {@link PeriodValue}
     * {@code parse} uses. {@link Period#ofMonths} is another, which keeps the months as months, so
     * {@code Period.ofMonths(18)} is {@code P18M} where this is {@code P1Y6M}, and the two are not equal.
     */
    public static Period of(int months) {
        return Period.of(months / MONTHS_PER_YEAR, months % MONTHS_PER_YEAR, 0);
    }

    /**
     * {@code period} by its months, which {@link #parse(CharSequence)} reads to {@code period.normalized()}: the
     * years carry every whole twelve months, a zero component is left out, a negative period is led by {@code -},
     * and zero is {@code P0M}. {@code Period.ofMonths(18)} and {@code Period.of(2, -6, 0)} are both {@code P1Y6M}.
     *
     * @throws SpanTextException if it has days, which a period of months cannot spell, or a number of months outside
     *     {@code -2147483648} to {@code 2147483647}, which {@link #parse(CharSequence)} refuses
     */
    public static String text(Period period) {
        return SpanText.period(period);
    }

    /**
     * Writes the text of the period of {@code months} into {@code destination} from {@code offset}: ASCII octets,
     * as {@link #text} writes a period.
     *
     * @return the index after the last octet written
     * @throws IndexOutOfBoundsException if {@code destination} holds too few octets from {@code offset}, before
     *         anything is written
     * @throws NullPointerException if {@code destination} is null
     */
    public static int writeText(int months, byte[] destination, int offset) {
        return SpanText.writePeriod(months, destination, offset);
    }

    /**
     * Makes a {@link PeriodParser} that admits only the periods within the bounds and on the step given. Each option
     * is unset until given, and a parser with none set admits every period, as {@link PeriodParser#ANY} does.
     */
    public static PeriodParser.Builder parser() {
        return new PeriodParser.Builder();
    }
}
