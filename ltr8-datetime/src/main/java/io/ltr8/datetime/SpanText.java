package io.ltr8.datetime;

import io.ltr8.datetime.SpanTextException.Reason;
import java.time.Duration;
import java.time.Period;
import java.util.Objects;

/**
 * The text of a duration or a period, built into a {@code char[]} of the exact length: what {@link SpanGrammar}
 * reads, its fraction the fewest digits that state the value. The value is judged before a character is written, so a
 * refusal is the only way out and no partial text escapes.
 */
final class SpanText {

    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    private static final long NANOS_PER_MINUTE = 60 * NANOS_PER_SECOND;
    private static final long NANOS_PER_HOUR = 60 * NANOS_PER_MINUTE;
    private static final int NANO_DIGITS = 9;
    private static final int MONTHS_PER_YEAR = 12;

    private SpanText() {
    }

    static String duration(Duration duration) {
        Objects.requireNonNull(duration, "duration");
        if (duration.compareTo(Durations.LONGEST) > 0 || duration.compareTo(Durations.LONGEST_NEGATED) < 0) {
            throw new SpanTextException(Reason.MAGNITUDE, duration);
        }
        if (duration.isZero()) {
            return "PT0S";
        }
        long nanos = duration.toNanos();
        long magnitude = Math.abs(nanos);
        long hours = magnitude / NANOS_PER_HOUR;
        long minutes = magnitude % NANOS_PER_HOUR / NANOS_PER_MINUTE;
        long seconds = magnitude % NANOS_PER_MINUTE / NANOS_PER_SECOND;
        int nano = (int) (magnitude % NANOS_PER_SECOND);
        int fraction = fractionDigits(nano);
        boolean hasSeconds = seconds != 0 || nano != 0;
        char[] text = new char[(nanos < 0 ? 1 : 0) + 2 + (hours == 0 ? 0 : digits(hours) + 1)
                + (minutes == 0 ? 0 : digits(minutes) + 1)
                + (hasSeconds ? digits(seconds) + (fraction == 0 ? 0 : 1 + fraction) + 1 : 0)];
        int at = 0;
        if (nanos < 0) {
            text[at++] = '-';
        }
        text[at++] = 'P';
        text[at++] = 'T';
        if (hours != 0) {
            at = component(text, at, hours, 'H');
        }
        if (minutes != 0) {
            at = component(text, at, minutes, 'M');
        }
        if (hasSeconds) {
            at = write(text, at, seconds, digits(seconds));
            if (fraction != 0) {
                text[at++] = '.';
                at = write(text, at, nano / pow10(NANO_DIGITS - fraction), fraction);
            }
            text[at] = 'S';
        }
        return new String(text);
    }

    static String period(Period period) {
        Objects.requireNonNull(period, "period");
        if (period.getDays() != 0) {
            throw new SpanTextException(Reason.DAYS, period);
        }
        long months = period.toTotalMonths();
        if (months < Integer.MIN_VALUE || months > Integer.MAX_VALUE) {
            throw new SpanTextException(Reason.MONTHS_RANGE, period);
        }
        if (months == 0) {
            return "P0M";
        }
        long magnitude = Math.abs(months);
        long years = magnitude / MONTHS_PER_YEAR;
        long rest = magnitude % MONTHS_PER_YEAR;
        char[] text = new char[(months < 0 ? 1 : 0) + 1 + (years == 0 ? 0 : digits(years) + 1)
                + (rest == 0 ? 0 : digits(rest) + 1)];
        int at = 0;
        if (months < 0) {
            text[at++] = '-';
        }
        text[at++] = 'P';
        if (years != 0) {
            at = component(text, at, years, 'Y');
        }
        if (rest != 0) {
            component(text, at, rest, 'M');
        }
        return new String(text);
    }

    /** {@code value} and its designator from {@code at}; the index after them. */
    private static int component(char[] text, int at, long value, char designator) {
        int end = write(text, at, value, digits(value));
        text[end] = designator;
        return end + 1;
    }

    /** {@code value}, not negative, as {@code width} decimal digits from {@code at}, zero padded; the index after. */
    private static int write(char[] text, int at, long value, int width) {
        for (int i = at + width - 1; i >= at; i--) {
            text[i] = (char) ('0' + value % 10);
            value /= 10;
        }
        return at + width;
    }

    /** The decimal digits of {@code value}, not negative, {@code 0} having one. */
    private static int digits(long value) {
        int digits = 1;
        for (long rest = value / 10; rest != 0; rest /= 10) {
            digits++;
        }
        return digits;
    }

    /** The fewest digits that state {@code nano}: {@code .500} is {@code .5}, and a whole second has none. */
    private static int fractionDigits(int nano) {
        if (nano == 0) {
            return 0;
        }
        int digits = NANO_DIGITS;
        for (int rest = nano; rest % 10 == 0; rest /= 10) {
            digits--;
        }
        return digits;
    }

    private static int pow10(int exponent) {
        int power = 1;
        for (int i = 0; i < exponent; i++) {
            power *= 10;
        }
        return power;
    }
}
