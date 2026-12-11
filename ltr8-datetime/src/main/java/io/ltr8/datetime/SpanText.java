package io.ltr8.datetime;

import io.ltr8.datetime.SpanTextException.Reason;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Period;
import java.util.Objects;

/**
 * The text of a duration or a period, or of its fields, written as ASCII octets: what {@link SpanGrammar} reads, its
 * fraction the fewest digits that state the value. The value is judged and the room counted before an octet is
 * written, so a refusal is the only way out and no partial text escapes.
 */
final class SpanText {

    private static final int NANOS_PER_SECOND = 1_000_000_000;
    private static final int SECONDS_PER_HOUR = 3600;
    private static final int LARGEST_NANO = NANOS_PER_SECOND - 1;
    private static final int MONTHS_PER_YEAR = 12;
    /** The seconds and nanosecond of the most negative duration read, -(2<sup>63</sup> - 1) nanoseconds. */
    private static final long LEAST_SECONDS = -9_223_372_037L;
    private static final int LEAST_NANO = 145_224_193;
    /** The seconds and nanosecond of the longest duration read, 2<sup>63</sup> - 1 nanoseconds. */
    private static final long MOST_SECONDS = 9_223_372_036L;
    private static final int MOST_NANO = 854_775_807;
    /** {@code -PT2562047H47M16.854775807S}. */
    private static final int LONGEST_DURATION = 27;

    private SpanText() {
    }

    static String duration(Duration duration) {
        Objects.requireNonNull(duration, "duration");
        if (duration.compareTo(Durations.LONGEST) > 0 || duration.compareTo(Durations.LONGEST_NEGATED) < 0) {
            throw new SpanTextException(Reason.MAGNITUDE, duration);
        }
        byte[] text = new byte[LONGEST_DURATION];
        int end = writeDuration(text, 0, duration.getSeconds(), duration.getNano());
        return new String(text, 0, end, StandardCharsets.ISO_8859_1);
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
        byte[] text = new byte[periodLength((int) months)];
        writePeriod(text, 0, (int) months);
        return new String(text, StandardCharsets.ISO_8859_1);
    }

    static int writeDuration(long seconds, int nano, byte[] destination, int offset) {
        checkDuration(seconds, nano);
        int size = Objects.requireNonNull(destination, "destination").length;
        if (offset < 0 || size - offset < LONGEST_DURATION) {
            // Counted only where the room might be short: counting costs as much as writing.
            Objects.checkFromIndexSize(offset, durationLength(seconds, nano), size);
        }
        return writeDuration(destination, offset, seconds, nano);
    }

    static int writePeriod(int months, byte[] destination, int offset) {
        int length = periodLength(months);
        Objects.checkFromIndexSize(offset, length, Objects.requireNonNull(destination, "destination").length);
        return writePeriod(destination, offset, months);
    }

    /** The fields as {@link Duration} holds them, within the magnitude a read gives, and no others. */
    private static void checkDuration(long seconds, int nano) {
        DateTimeText.checkField("nano", nano, 0, LARGEST_NANO);
        if (seconds < LEAST_SECONDS || seconds == LEAST_SECONDS && nano < LEAST_NANO || seconds > MOST_SECONDS
                || seconds == MOST_SECONDS && nano > MOST_NANO) {
            throw new IllegalArgumentException("seconds " + seconds + " and nano " + nano + " have a magnitude past "
                    + "2^63 - 1 nanoseconds, which no duration read has");
        }
    }

    /**
     * The whole seconds of the magnitude of the duration of {@code seconds} and {@code nano}: a negative duration's
     * nano counts up from its seconds, toward zero, so its magnitude is a second fewer where it has one.
     */
    private static long magnitudeSeconds(long seconds, int nano) {
        return seconds >= 0 ? seconds : nano == 0 ? -seconds : -seconds - 1;
    }

    private static int magnitudeNano(long seconds, int nano) {
        return seconds >= 0 || nano == 0 ? nano : NANOS_PER_SECOND - nano;
    }

    private static int durationLength(long seconds, int nano) {
        if (seconds == 0 && nano == 0) {
            return 4;
        }
        long whole = magnitudeSeconds(seconds, nano);
        int hours = (int) (whole / SECONDS_PER_HOUR);
        int rest = (int) (whole % SECONDS_PER_HOUR);
        int minutes = rest / 60;
        int second = rest % 60;
        int fraction = DateTimeText.fractionDigits(magnitudeNano(seconds, nano));
        return (seconds < 0 ? 1 : 0) + 2 + (hours == 0 ? 0 : width(hours) + 1)
                + (minutes == 0 ? 0 : width(minutes) + 1)
                + (second != 0 || fraction != 0 ? width(second) + (fraction == 0 ? 0 : 1 + fraction) + 1 : 0);
    }

    private static int writeDuration(byte[] text, int at, long seconds, int nano) {
        if (seconds < 0) {
            text[at++] = '-';
        }
        text[at++] = 'P';
        text[at++] = 'T';
        if (seconds == 0 && nano == 0) {
            text[at] = '0';
            text[at + 1] = 'S';
            return at + 2;
        }
        long whole = magnitudeSeconds(seconds, nano);
        int hours = (int) (whole / SECONDS_PER_HOUR);
        int rest = (int) (whole % SECONDS_PER_HOUR);
        int minutes = rest / 60;
        int second = rest % 60;
        int fractionNano = magnitudeNano(seconds, nano);
        if (hours != 0) {
            at = component(text, at, hours, 'H');
        }
        if (minutes != 0) {
            at = component(text, at, minutes, 'M');
        }
        int fraction = DateTimeText.fractionDigits(fractionNano);
        if (second != 0 || fraction != 0) {
            int width = width(second);
            DateTimeText.digits(text, at, second, width);
            at += width;
            if (fraction != 0) {
                text[at++] = '.';
                DateTimeText.fraction(text, at, fractionNano, fraction);
                at += fraction;
            }
            text[at++] = 'S';
        }
        return at;
    }

    private static int periodLength(int months) {
        if (months == 0) {
            return 3;
        }
        long magnitude = Math.abs((long) months);
        int years = (int) (magnitude / MONTHS_PER_YEAR);
        int rest = (int) (magnitude % MONTHS_PER_YEAR);
        return (months < 0 ? 1 : 0) + 1 + (years == 0 ? 0 : width(years) + 1) + (rest == 0 ? 0 : width(rest) + 1);
    }

    private static int writePeriod(byte[] text, int at, int months) {
        if (months == 0) {
            text[at] = 'P';
            text[at + 1] = '0';
            text[at + 2] = 'M';
            return at + 3;
        }
        if (months < 0) {
            text[at++] = '-';
        }
        text[at++] = 'P';
        long magnitude = Math.abs((long) months);
        int years = (int) (magnitude / MONTHS_PER_YEAR);
        int rest = (int) (magnitude % MONTHS_PER_YEAR);
        if (years != 0) {
            at = component(text, at, years, 'Y');
        }
        if (rest != 0) {
            at = component(text, at, rest, 'M');
        }
        return at;
    }

    /** {@code value} and its designator from {@code at}; the index after them. */
    private static int component(byte[] text, int at, int value, char designator) {
        int width = width(value);
        DateTimeText.digits(text, at, value, width);
        text[at + width] = (byte) designator;
        return at + width + 1;
    }

    /** The decimal digits of {@code value}, not negative, {@code 0} having one. */
    private static int width(int value) {
        int digits = 1;
        for (int rest = value / 10; rest != 0; rest /= 10) {
            digits++;
        }
        return digits;
    }
}
