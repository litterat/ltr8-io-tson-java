package io.ltr8.datetime;

import java.time.OffsetTime;
import java.util.Objects;
import java.util.Optional;

/**
 * RFC 3339's {@code full-time} read strictly to an {@link OffsetTime}: {@code HH:MM:SS}, an optional fraction of a
 * second of one to nine digits after a {@code .}, and an offset, {@code Z} or {@code z} for UTC, or {@code +HH:MM}
 * or {@code -HH:MM}, its hour {@code 00} to {@code 23} and its minute {@code 00} to {@code 59}. The offset is
 * required.
 *
 * <p><b>The offset is kept as written where {@link java.time.ZoneOffset} holds it, to {@code -18:00} and
 * {@code +18:00}; beyond that the value is returned at {@link java.time.ZoneOffset#UTC}</b>, its local time the time
 * of day the text names in UTC: {@code 21:30:00+20:00} is {@code 01:30:00Z}. The time of day in UTC is the same
 * either way, and it is what {@link TimeParser}'s bounds compare.
 *
 * <p>Two of the times RFC 3339 admits are refused, because no {@code java.time} value holds them, each with a
 * reason of its own so that the refusal is never mistaken for one of the form:
 *
 * <ul>
 *   <li><b>A leap second</b>, second {@code 60} ({@link DateTimeSyntaxException.Reason#LEAP_SECOND}).
 *       {@link java.time.LocalTime} has no 61st second, and {@code java.time}'s time-scale smooths a leap second
 *       away rather than naming it, so the value could only be another time.</li>
 *   <li><b>A fraction of more than nine digits</b> ({@link DateTimeSyntaxException.Reason#FRACTION_LENGTH}), finer
 *       than a nanosecond, whatever the digits are: refused rather than rounded.</li>
 * </ul>
 *
 * <p>{@code -00:00}, which RFC 3339 §4.3 reserves for a time whose local offset is unknown, is read as
 * {@code +00:00}: {@link java.time.ZoneOffset} has one offset of zero.
 *
 * <p>Every function refuses a null argument with a {@link NullPointerException} naming it. Text is any
 * {@link CharSequence}, read in place by index: a parse copies none of it, a {@code String} included, unless it
 * throws a refusal, and every form also takes a range {@code [from, to)} of a larger buffer. The sequence must not
 * change during a call, and nothing retains it after the call returns.
 */
public final class Times {

    private Times() {
    }

    /**
     * Reads a time from its text.
     *
     * @param text the text to read; not null
     * @return the time the text names, with the offset it is written in
     * @throws DateTimeSyntaxException if the text is not of the form, or a field is out of its range
     * @throws NullPointerException if {@code text} is null
     */
    public static OffsetTime parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * Reads a time from the text {@code text} holds over {@code [from, to)}, as {@link #parse(CharSequence)} reads a
     * whole text. A refusal's {@link DateTimeSyntaxException#index()} is into {@code text}, not into the range.
     *
     * @throws DateTimeSyntaxException if the text is not of the form, or a field is out of its range
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static OffsetTime parse(CharSequence text, int from, int to) {
        return DateTimeGrammar.time(text, from, to, true);
    }

    /** The time {@code text} names, or empty where {@link #parse(CharSequence)} would refuse it. */
    public static Optional<OffsetTime> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The time {@code text} names over {@code [from, to)}, or empty where {@link #parse(CharSequence, int, int)}
     * would refuse it.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public static Optional<OffsetTime> tryParse(CharSequence text, int from, int to) {
        return Optional.ofNullable(DateTimeGrammar.time(text, from, to, false));
    }

    /** Whether {@link #parse(CharSequence)} would return a time. */
    public static boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * Whether {@link #parse(CharSequence, int, int)} would return a time.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public static boolean isValid(CharSequence text, int from, int to) {
        return DateTimeGrammar.time(text, from, to, false) != null;
    }

    /**
     * {@code time} as RFC 3339's {@code full-time}, which {@link #parse(CharSequence)} reads to an equal time: the
     * seconds always written, a fraction in the fewest digits that state it ({@code 12:00:00.5}, never
     * {@code 12:00:00.500}) and none for a whole second, and an offset of zero written {@code Z}.
     *
     * @throws DateTimeTextException if its offset has a seconds component, which the form cannot spell
     */
    public static String text(OffsetTime time) {
        return DateTimeText.time(time);
    }

    /**
     * Makes a {@link TimeParser} that admits only the times within the bounds and on the fraction grid given. Each
     * option is unset until given, and a parser with none set admits every time, as {@link TimeParser#ANY} does.
     */
    public static TimeParser.Builder parser() {
        return new TimeParser.Builder();
    }
}
