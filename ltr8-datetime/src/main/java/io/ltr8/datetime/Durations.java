package io.ltr8.datetime;

import java.time.Duration;
import java.util.Optional;

/**
 * Elapsed time read strictly to a {@link Duration}: a signed exact number of seconds, of which a day is 86400 and a
 * week seven days, so {@code PT90M}, {@code PT1H30M} and {@code P0DT5400S} are one value, and {@code PT0S},
 * {@code P0D} and {@code -PT0S} are one value.
 *
 * <p><b>The form is RFC 3339 Appendix A's {@code duration}, cut as XML Schema 1.1 Part 2 cuts ISO 8601's duration</b>:
 * this is the cut of a fixed length, {@code dayTimeDuration} (§3.4.27), and {@link Periods} reads the other,
 * {@code yearMonthDuration} (§3.4.26). A year and a month have no fixed number of seconds, so neither is a
 * component here: {@code P1M} is a month and a period's, a minute being {@code PT1M}. What is read is an optional
 * {@code -}, then {@code P}, then either a week, {@code nW}, standing alone as in RFC 3339's ABNF, or an optional
 * day, {@code nD}, and an optional time part, {@code T} with {@code nH}, {@code nM} and {@code nS} in that order,
 * any of them omitted, a {@code T} being followed by at least one. Each {@code n} is one or more of {@code 0} to
 * {@code 9}; the seconds alone may carry a fraction of one to nine digits after a {@code .}.
 *
 * <p>Against RFC 3339's {@code duration} that is wider by the sign, the fraction and a time component omitted
 * between two others ({@code PT1H30S}, as {@link Duration#toString()} writes it); and narrower by the cut, by the
 * nine digits of the fraction, and by the magnitude. Against {@code dayTimeDuration} it is wider by the week, and
 * narrower by the nine digits and the magnitude. {@code P1DT}, a {@code T} with nothing after it, is refused as
 * RFC 3339's {@code dur-time} and XML Schema's production [13] refuse it ({@link SpanSyntaxException.Reason#END}).
 *
 * <p><b>The magnitude is at most 2<sup>63</sup> - 1 nanoseconds</b>, about 292 years, either side of zero, and a
 * text naming a longer span is refused ({@link SpanSyntaxException.Reason#MAGNITUDE}): that is this library's range,
 * a signed 64-bit count of nanoseconds, which every common host holds, and a range that depends on which host read
 * the text is not a range. Stated as a magnitude, so that negating a duration read is one that reads. A fraction
 * finer than a nanosecond is refused whatever its digits ({@link SpanSyntaxException.Reason#FRACTION_LENGTH}), not
 * rounded.
 *
 * <p>Every function refuses a null argument with a {@link NullPointerException} naming it. Text is any
 * {@link CharSequence}, read in place by index: a parse copies none of it, a {@code String} included, unless it
 * throws a refusal, and every form also takes a range {@code [from, to)} of a larger buffer. Text held as ASCII or
 * UTF-8 octets is read in place from a range of a {@code byte[]}. The sequence or array must not change during a
 * call, and nothing retains it after the call returns.
 */
public final class Durations {

    /** The longest duration read, 2<sup>63</sup> - 1 nanoseconds, and its negation, the most negative. */
    static final Duration LONGEST = Duration.ofNanos(Long.MAX_VALUE);
    static final Duration LONGEST_NEGATED = LONGEST.negated();

    private Durations() {
    }

    /**
     * Reads a duration from its text.
     *
     * @param text the text to read; not null
     * @return the duration the text names
     * @throws SpanSyntaxException if the text is not of the form, or names a duration past the magnitude
     * @throws NullPointerException if {@code text} is null
     */
    public static Duration parse(CharSequence text) {
        return DurationParser.ANY.parse(text);
    }

    /**
     * Reads a duration from the text {@code text} holds over {@code [from, to)}, as {@link #parse(CharSequence)}
     * reads a whole text. A refusal's {@link SpanSyntaxException#index()} is into {@code text}, not into the range.
     *
     * @throws SpanSyntaxException if the text is not of the form, or names a duration past the magnitude
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static Duration parse(CharSequence text, int from, int to) {
        return DurationParser.ANY.parse(text, from, to);
    }

    /**
     * What {@code value} makes of the duration {@code text} names, and otherwise what {@code refusal} answers:
     * {@link DurationParser#parse(CharSequence, DurationValue, DurationRefusal)} of {@link DurationParser#ANY},
     * which refuses only text that is not a duration.
     *
     * @throws NullPointerException if an argument is null
     */
    public static <T> T parse(CharSequence text, DurationValue<T> value, DurationRefusal<T> refusal) {
        return DurationParser.ANY.parse(text, value, refusal);
    }

    /**
     * {@link #parse(CharSequence, DurationValue, DurationRefusal)} of the text {@code text} holds over
     * {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public static <T> T parse(CharSequence text, int from, int to, DurationValue<T> value,
            DurationRefusal<T> refusal) {
        return DurationParser.ANY.parse(text, from, to, value, refusal);
    }

    /** The duration {@code text} names, or empty where {@link #parse(CharSequence)} would refuse it. */
    public static Optional<Duration> tryParse(CharSequence text) {
        return DurationParser.ANY.tryParse(text);
    }

    /**
     * The duration {@code text} names over {@code [from, to)}, or empty where
     * {@link #parse(CharSequence, int, int)} would refuse it.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public static Optional<Duration> tryParse(CharSequence text, int from, int to) {
        return DurationParser.ANY.tryParse(text, from, to);
    }

    /** Whether {@link #parse(CharSequence)} would return a duration. */
    public static boolean isValid(CharSequence text) {
        return DurationParser.ANY.isValid(text);
    }

    /**
     * Whether {@link #parse(CharSequence, int, int)} would return a duration.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public static boolean isValid(CharSequence text, int from, int to) {
        return DurationParser.ANY.isValid(text, from, to);
    }

    /**
     * Reads a duration from the octets of {@code text} over {@code [from, to)}, as ASCII or UTF-8:
     * {@link DurationParser#parse(byte[], int, int)} of {@link DurationParser#ANY}.
     *
     * @throws SpanSyntaxException if the text is not of the form, or names a duration past the magnitude
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static Duration parse(byte[] text, int from, int to) {
        return DurationParser.ANY.parse(text, from, to);
    }

    /**
     * {@link DurationParser#parse(byte[], int, int, DurationValue, DurationRefusal)} of {@link DurationParser#ANY}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public static <T> T parse(byte[] text, int from, int to, DurationValue<T> value, DurationRefusal<T> refusal) {
        return DurationParser.ANY.parse(text, from, to, value, refusal);
    }

    /** Whether {@link #parse(byte[], int, int)} would return a duration. */
    public static boolean isValid(byte[] text, int from, int to) {
        return DurationParser.ANY.isValid(text, from, to);
    }

    /**
     * {@code duration} as {@code PTnHnMnS}, which {@link #parse(CharSequence)} reads to an equal duration: the hours
     * carry every whole day, a zero component is left out, the seconds carry a fraction in the fewest digits that
     * state it ({@code PT0.5S}), a negative duration is led by {@code -}, and zero is {@code PT0S}. A week or a day
     * read is written in hours, {@code P3W} as {@code PT504H}: the value is a number of seconds, and holds no trace
     * of the designators that spelled it.
     *
     * @throws SpanTextException if its magnitude is past 2<sup>63</sup> - 1 nanoseconds
     */
    public static String text(Duration duration) {
        return SpanText.duration(duration);
    }

    /**
     * Writes the text of the duration of {@code seconds} and {@code nano}, as {@link DurationValue#of} receives them,
     * into {@code destination} from {@code offset}: ASCII octets, as {@link #text} writes a duration.
     *
     * @return the index after the last octet written
     * @throws IllegalArgumentException if {@code nano} is outside {@code 0} to {@code 999999999}, or the magnitude is
     *         past 2<sup>63</sup> - 1 nanoseconds
     * @throws IndexOutOfBoundsException if {@code destination} holds too few octets from {@code offset}, before
     *         anything is written
     * @throws NullPointerException if {@code destination} is null
     */
    public static int writeText(long seconds, int nano, byte[] destination, int offset) {
        return SpanText.writeDuration(seconds, nano, destination, offset);
    }

    /**
     * Makes a {@link DurationParser} that admits only the durations within the bounds, on the fraction grid and on
     * the step given. Each option is unset until given, and a parser with none set admits every duration, as
     * {@link DurationParser#ANY} does.
     */
    public static DurationParser.Builder parser() {
        return new DurationParser.Builder();
    }
}
