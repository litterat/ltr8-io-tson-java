package io.ltr8.datetime;

import io.ltr8.datetime.SpanSyntaxException.Reason;
import java.time.Duration;
import java.time.Period;
import java.util.Objects;

/**
 * The one scanner behind every form of {@link Durations} and {@link Periods}: where {@code refuse} is false a fault
 * answers null instead of throwing, so that the non-throwing forms build no exception and catch none. The form is
 * walked once from the left, each component added to the sum as it is passed, and what the walk found is judged after
 * it in the order {@link SpanSyntaxException} states. The sum is exact in a {@code long}: a component that would take
 * it past the span's range leaves it {@link #PAST}, never wrapped, and a value is built only from a sum in range.
 */
final class SpanGrammar {

    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    private static final long NANOS_PER_MINUTE = 60 * NANOS_PER_SECOND;
    private static final long NANOS_PER_HOUR = 60 * NANOS_PER_MINUTE;
    private static final long NANOS_PER_DAY = 24 * NANOS_PER_HOUR;
    private static final long NANOS_PER_WEEK = 7 * NANOS_PER_DAY;
    private static final int NANO_DIGITS = 9;
    private static final int MONTHS_PER_YEAR = 12;
    /** A duration's widest magnitude, the most a signed 64-bit count of nanoseconds holds. */
    private static final long LONGEST_NANOS = Long.MAX_VALUE;
    /** The sum once a component has taken it past the span's range; a sum in range is never negative. */
    private static final long PAST = -1;

    private static final String DIGIT = "a digit";
    private static final String P = "'P'";
    private static final String SIGN_OR_P = "'-' or 'P'";
    /** What may follow a number of a duration's time part, by the last of {@code H}, {@code M}, {@code S} passed. */
    private static final String[] TIME_DESIGNATORS = {"'H', 'M', 'S' or '.'", "'M', 'S' or '.'", "'S' or '.'"};

    private SpanGrammar() {
    }

    static Duration duration(CharSequence text, int from, int to, boolean refuse) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        int i = from;
        boolean negative = i < to && text.charAt(i) == '-';
        if (negative) {
            i++;
        }
        if (i == to || text.charAt(i) != 'P') {
            return refused(refuse, true, i == to ? Reason.END : Reason.DESIGNATOR, i, negative ? P : SIGN_OR_P, text,
                    from, to);
        }
        i++;
        long sum = 0;
        int pastAt = -1;
        boolean any = false;
        if (i < to && isDigit(text.charAt(i))) {
            int start = i;
            i = digitsEnd(text, i, to);
            if (i == to) {
                return refused(refuse, true, Reason.END, i, "'W' or 'D'", text, from, to);
            }
            char d = text.charAt(i);
            if (d == 'Y' || d == 'M') {
                return refused(refuse, true, Reason.COMPONENT, i, null, text, from, to);
            }
            if (d != 'W' && d != 'D') {
                return refused(refuse, true, Reason.DESIGNATOR, i, "'W' or 'D'", text, from, to);
            }
            sum = plus(sum, component(text, start, i, d == 'W' ? NANOS_PER_WEEK : NANOS_PER_DAY, 0),
                    LONGEST_NANOS);
            pastAt = sum == PAST ? start : pastAt;
            any = true;
            i++;
            if (d == 'W' && i < to) {
                return refused(refuse, true, Reason.TRAILING, i, null, text, from, to);
            }
        }
        int fraction = -1;
        if (i < to) {
            if (text.charAt(i) != 'T') {
                return any ? refused(refuse, true, Reason.DESIGNATOR, i, "'T'", text, from, to)
                        : refused(refuse, true, Reason.DIGIT, i, "a digit or 'T'", text, from, to);
            }
            i++;
            int passed = 0;
            while (i < to) {
                if (!isDigit(text.charAt(i))) {
                    return refused(refuse, true, Reason.DIGIT, i, DIGIT, text, from, to);
                }
                int start = i;
                i = digitsEnd(text, i, to);
                String expected = TIME_DESIGNATORS[passed];
                if (i == to) {
                    return refused(refuse, true, Reason.END, i, expected, text, from, to);
                }
                char c = text.charAt(i);
                long nano = 0;
                int end = i;
                if (c == '.') {
                    fraction = ++i;
                    if (i == to || !isDigit(text.charAt(i))) {
                        return refused(refuse, true, i == to ? Reason.END : Reason.DIGIT, i, DIGIT, text, from, to);
                    }
                    i = digitsEnd(text, i, to);
                    if (i == to || text.charAt(i) != 'S') {
                        return refused(refuse, true, i == to ? Reason.END : Reason.DESIGNATOR, i, "'S'", text, from,
                                to);
                    }
                    c = 'S';
                    nano = nano(text, fraction, i);
                }
                int rank = c == 'H' ? 1 : c == 'M' ? 2 : c == 'S' ? 3 : 0;
                if (rank == 0) {
                    return refused(refuse, true, Reason.DESIGNATOR, i, expected, text, from, to);
                }
                if (rank <= passed) {
                    return refused(refuse, true, Reason.ORDER, i, null, text, from, to);
                }
                long before = sum;
                sum = plus(sum, component(text, start, end, rank == 1 ? NANOS_PER_HOUR : rank == 2 ? NANOS_PER_MINUTE
                        : NANOS_PER_SECOND, nano), LONGEST_NANOS);
                pastAt = sum == PAST && before != PAST ? start : pastAt;
                any = true;
                passed = rank;
                i++;
                if (rank == 3) {
                    break;
                }
            }
            if (i < to) {
                return refused(refuse, true, Reason.TRAILING, i, null, text, from, to);
            }
        }
        if (!any) {
            return refused(refuse, true, Reason.EMPTY, to, null, text, from, to);
        }
        if (fraction >= 0 && fraction + NANO_DIGITS < to && isDigit(text.charAt(fraction + NANO_DIGITS))) {
            return refused(refuse, true, Reason.FRACTION_LENGTH, fraction + NANO_DIGITS, null, text, from, to);
        }
        if (sum == PAST) {
            return refused(refuse, true, Reason.MAGNITUDE, pastAt, null, text, from, to);
        }
        return Duration.ofNanos(negative ? -sum : sum);
    }

    static Period period(CharSequence text, int from, int to, boolean refuse) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        int i = from;
        boolean negative = i < to && text.charAt(i) == '-';
        if (negative) {
            i++;
        }
        if (i == to || text.charAt(i) != 'P') {
            return refused(refuse, false, i == to ? Reason.END : Reason.DESIGNATOR, i, negative ? P : SIGN_OR_P, text,
                    from, to);
        }
        i++;
        // An int reaches one further below zero than above it.
        long limit = negative ? -(long) Integer.MIN_VALUE : Integer.MAX_VALUE;
        long sum = 0;
        int pastAt = -1;
        int passed = 0;
        while (i < to) {
            char c = text.charAt(i);
            if (c == 'T') {
                return refused(refuse, false, Reason.COMPONENT, i, null, text, from, to);
            }
            if (!isDigit(c)) {
                return refused(refuse, false, Reason.DIGIT, i, DIGIT, text, from, to);
            }
            int start = i;
            i = digitsEnd(text, i, to);
            String expected = passed == 0 ? "'Y' or 'M'" : "'M'";
            if (i == to) {
                return refused(refuse, false, Reason.END, i, expected, text, from, to);
            }
            c = text.charAt(i);
            int rank = c == 'Y' ? 1 : c == 'M' ? 2 : 0;
            if (rank == 0) {
                return refused(refuse, false, c == 'W' || c == 'D' ? Reason.COMPONENT : Reason.DESIGNATOR, i,
                        expected, text, from, to);
            }
            if (rank <= passed) {
                return refused(refuse, false, Reason.ORDER, i, null, text, from, to);
            }
            long before = sum;
            sum = plus(sum, component(text, start, i, rank == 1 ? MONTHS_PER_YEAR : 1, 0), limit);
            pastAt = sum == PAST && before != PAST ? start : pastAt;
            passed = rank;
            i++;
            if (rank == 2) {
                break;
            }
        }
        if (i < to) {
            return refused(refuse, false, Reason.TRAILING, i, null, text, from, to);
        }
        if (passed == 0) {
            return refused(refuse, false, Reason.EMPTY, to, null, text, from, to);
        }
        if (sum == PAST) {
            return refused(refuse, false, Reason.MONTHS_RANGE, pastAt, null, text, from, to);
        }
        int months = (int) (negative ? -sum : sum);
        return Period.of(months / MONTHS_PER_YEAR, months % MONTHS_PER_YEAR, 0);
    }

    /** {@code sum + component}, or {@link #PAST} where that is past {@code limit} or {@code sum} already is. */
    private static long plus(long sum, long component, long limit) {
        return sum == PAST || component == PAST || component > limit - sum ? PAST : sum + component;
    }

    /**
     * The digits over {@code [start, end)} times {@code unit}, plus {@code extra}, or {@link #PAST} where that is
     * past {@code Long.MAX_VALUE}, which is past every span's range.
     */
    private static long component(CharSequence text, int start, int end, long unit, long extra) {
        long value = 0;
        for (int i = start; i < end; i++) {
            int digit = text.charAt(i) - '0';
            if (value > (Long.MAX_VALUE - digit) / 10) {
                return PAST;
            }
            value = value * 10 + digit;
        }
        return value > (Long.MAX_VALUE - extra) / unit ? PAST : value * unit + extra;
    }

    /** The nanoseconds of the fraction over {@code [at, end)}, from its first nine digits; more is refused. */
    private static long nano(CharSequence text, int at, int end) {
        long nano = 0;
        int digits = 0;
        for (int i = at; i < end && digits < NANO_DIGITS; i++, digits++) {
            nano = nano * 10 + (text.charAt(i) - '0');
        }
        for (; digits < NANO_DIGITS; digits++) {
            nano *= 10;
        }
        return nano;
    }

    private static int digitsEnd(CharSequence text, int at, int to) {
        int i = at;
        while (i < to && isDigit(text.charAt(i))) {
            i++;
        }
        return i;
    }

    /** {@link Character#isDigit} is not used: it takes the digits of every script, a fullwidth one among them. */
    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static <T> T refused(boolean refuse, boolean duration, Reason reason, int index, String expected,
            CharSequence text, int from, int to) {
        if (refuse) {
            throw new SpanSyntaxException(reason, index, detail(duration, reason, index, expected, text, to), text,
                    from, to);
        }
        return null;
    }

    private static String detail(boolean duration, Reason reason, int index, String expected, CharSequence text,
            int to) {
        String at = reason == Reason.END || reason == Reason.EMPTY ? null
                : "has " + shown(text.charAt(index)) + " at index " + index;
        return switch (reason) {
            case DIGIT, DESIGNATOR -> at + ", where " + expected + " belongs";
            case END -> "ends at index " + index + ", where " + expected + " belongs";
            case TRAILING -> at + ", after its form is complete";
            case COMPONENT -> at + (duration
                    ? ", a component a duration does not hold: a year and a month have no fixed number of seconds"
                    : ", a component a period does not hold: a week, a day and a time part are no number of months");
            case ORDER -> at + ", out of order: " + (duration ? "a duration's designators are W or D, then T, then H,"
                    + " M and S" : "a period's designators are Y, then M") + ", each at most once";
            case EMPTY -> "has no component";
            case FRACTION_LENGTH -> "has " + (digitsEnd(text, index, to) - index + NANO_DIGITS)
                    + " fractional-second digits, more than the nine of a nanosecond";
            case MAGNITUDE -> "has a magnitude past 9223372036.854775807 seconds, 2^63 - 1 nanoseconds";
            case MONTHS_RANGE -> "has a number of months outside -2147483648 to 2147483647";
        };
    }

    private static String shown(char c) {
        return c > 0x20 && c < 0x7F ? "'" + c + "'" : String.format("U+%04X", (int) c);
    }
}
