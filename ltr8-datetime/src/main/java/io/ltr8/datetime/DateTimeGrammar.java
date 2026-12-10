package io.ltr8.datetime;

import io.ltr8.datetime.DateTimeSyntaxException.Reason;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.ZoneOffset;
import java.util.Objects;

/**
 * The one scanner behind every form of {@link Dates}, {@link Times} and {@link DateTimes}: where {@code refuse} is
 * false a fault answers null, or {@code REFUSED} within, instead of throwing, so that the non-throwing forms build
 * no exception and catch none. The form is walked first and the fields judged after it, in the order
 * {@link DateTimeSyntaxException} states; a value is built from fields already judged, so {@code java.time} is never
 * asked to refuse one, an offset it cannot hold included.
 */
final class DateTimeGrammar {

    private static final int REFUSED = -1;

    /** {@code d} is a digit and any other character itself. */
    private static final String DATE = "dddd-dd-dd";
    private static final String TIME = "dd:dd:dd";
    private static final String OFFSET_FIELDS = "dd:dd";

    private static final String DIGIT = "a digit";
    private static final String DATE_TIME_SEPARATOR = "'T' or 't'";
    private static final String AFTER_SECONDS = "'.', 'Z', 'z', '+' or '-'";
    private static final String AFTER_FRACTION_DIGIT = "a digit, 'Z', 'z', '+' or '-'";

    private static final int NANO_DIGITS = 9;
    private static final int FRACTION = TIME.length() + 1;
    /** The most {@link ZoneOffset} holds; beyond it, to RFC 3339's 23:59, a value is returned at UTC. */
    private static final int MOST_OFFSET_SECONDS = 18 * 3600;

    private DateTimeGrammar() {
    }

    static LocalDate date(CharSequence text, int from, int to, boolean refuse) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        int end = form(text, from, DATE, from, to, refuse);
        if (end == REFUSED) {
            return null;
        }
        if (end < to) {
            return refused(refuse, Reason.TRAILING, end, null, text, from, to);
        }
        Reason fault = dateFault(text, from);
        if (fault != null) {
            return refused(refuse, fault, dateFaultIndex(fault, from), null, text, from, to);
        }
        return LocalDate.of(number(text, from, 4), number(text, from + 5, 2), number(text, from + 8, 2));
    }

    static OffsetTime time(CharSequence text, int from, int to, boolean refuse) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        int offset = timeForm(text, from, from, to, refuse);
        if (offset == REFUSED) {
            return null;
        }
        if (fractionLength(text, from, offset) > NANO_DIGITS) {
            return refused(refuse, Reason.FRACTION_LENGTH, from + FRACTION + NANO_DIGITS, null, text, from, to);
        }
        Reason fault = timeFault(text, from, offset);
        if (fault != null) {
            return refused(refuse, fault, timeFaultIndex(fault, from, offset), null, text, from, to);
        }
        int offsetSeconds = offsetSeconds(text, offset);
        boolean held = Math.abs(offsetSeconds) <= MOST_OFFSET_SECONDS;
        OffsetTime time = OffsetTime.of(number(text, from, 2), number(text, from + 3, 2), number(text, from + 6, 2),
                nano(text, from, offset), held ? ZoneOffset.ofTotalSeconds(offsetSeconds) : ZoneOffset.UTC);
        return held ? time : time.minusSeconds(offsetSeconds);
    }

    static OffsetDateTime dateTime(CharSequence text, int from, int to, boolean refuse) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        int separator = form(text, from, DATE, from, to, refuse);
        if (separator == REFUSED) {
            return null;
        }
        if (separator == to) {
            return refused(refuse, Reason.END, separator, DATE_TIME_SEPARATOR, text, from, to);
        }
        char c = text.charAt(separator);
        if (c != 'T' && c != 't') {
            return refused(refuse, Reason.SEPARATOR, separator, DATE_TIME_SEPARATOR, text, from, to);
        }
        int at = separator + 1;
        int offset = timeForm(text, at, from, to, refuse);
        if (offset == REFUSED) {
            return null;
        }
        if (fractionLength(text, at, offset) > NANO_DIGITS) {
            return refused(refuse, Reason.FRACTION_LENGTH, at + FRACTION + NANO_DIGITS, null, text, from, to);
        }
        Reason fault = dateFault(text, from);
        if (fault != null) {
            return refused(refuse, fault, dateFaultIndex(fault, from), null, text, from, to);
        }
        fault = timeFault(text, at, offset);
        if (fault != null) {
            return refused(refuse, fault, timeFaultIndex(fault, at, offset), null, text, from, to);
        }
        int offsetSeconds = offsetSeconds(text, offset);
        boolean held = Math.abs(offsetSeconds) <= MOST_OFFSET_SECONDS;
        OffsetDateTime dateTime = OffsetDateTime.of(number(text, from, 4), number(text, from + 5, 2),
                number(text, from + 8, 2), number(text, at, 2), number(text, at + 3, 2), number(text, at + 6, 2),
                nano(text, at, offset), held ? ZoneOffset.ofTotalSeconds(offsetSeconds) : ZoneOffset.UTC);
        return held ? dateTime : dateTime.minusSeconds(offsetSeconds);
    }

    /** The index after {@code form} matched at {@code at}. */
    private static int form(CharSequence text, int at, String form, int from, int to, boolean refuse) {
        for (int k = 0; k < form.length(); k++) {
            int i = at + k;
            char f = form.charAt(k);
            String expected = f == 'd' ? DIGIT : f == '-' ? "'-'" : "':'";
            if (i == to) {
                return refusedAt(refuse, Reason.END, i, expected, text, from, to);
            }
            char c = text.charAt(i);
            if (f == 'd' ? !isDigit(c) : c != f) {
                return refusedAt(refuse, f == 'd' ? Reason.DIGIT : Reason.SEPARATOR, i, expected, text, from, to);
            }
        }
        return at + form.length();
    }

    /** The index of the offset of the {@code full-time} at {@code at}, which runs to {@code to}. */
    private static int timeForm(CharSequence text, int at, int from, int to, boolean refuse) {
        int i = form(text, at, TIME, from, to, refuse);
        if (i == REFUSED) {
            return REFUSED;
        }
        String expected = AFTER_SECONDS;
        if (i < to && text.charAt(i) == '.') {
            i++;
            if (i == to) {
                return refusedAt(refuse, Reason.END, i, DIGIT, text, from, to);
            }
            if (!isDigit(text.charAt(i))) {
                return refusedAt(refuse, Reason.DIGIT, i, DIGIT, text, from, to);
            }
            while (i < to && isDigit(text.charAt(i))) {
                i++;
            }
            expected = AFTER_FRACTION_DIGIT;
        }
        int offset = i;
        if (i == to) {
            return refusedAt(refuse, Reason.END, i, expected, text, from, to);
        }
        char c = text.charAt(i);
        if (c == 'Z' || c == 'z') {
            i++;
        } else if (c == '+' || c == '-') {
            i = form(text, i + 1, OFFSET_FIELDS, from, to, refuse);
            if (i == REFUSED) {
                return REFUSED;
            }
        } else {
            return refusedAt(refuse, Reason.OFFSET, i, expected, text, from, to);
        }
        if (i < to) {
            return refusedAt(refuse, Reason.TRAILING, i, null, text, from, to);
        }
        return offset;
    }

    /** The digits of the fraction of the time at {@code at}, none where it has none. */
    private static int fractionLength(CharSequence text, int at, int offset) {
        return Math.max(0, offset - at - FRACTION);
    }

    /** The first of the date's fields at {@code at} out of range, or null where none is. */
    private static Reason dateFault(CharSequence text, int at) {
        int month = number(text, at + 5, 2);
        if (month < 1 || month > 12) {
            return Reason.MONTH;
        }
        int day = number(text, at + 8, 2);
        return day < 1 || day > lengthOfMonth(number(text, at, 4), month) ? Reason.DAY : null;
    }

    private static int dateFaultIndex(Reason fault, int at) {
        return fault == Reason.MONTH ? at + 5 : at + 8;
    }

    /** The first of the time's fields at {@code at}, its offset at {@code offset}, out of range, or null. */
    private static Reason timeFault(CharSequence text, int at, int offset) {
        if (number(text, at, 2) > 23) {
            return Reason.HOUR;
        }
        if (number(text, at + 3, 2) > 59) {
            return Reason.MINUTE;
        }
        int second = number(text, at + 6, 2);
        if (second == 60) {
            return Reason.LEAP_SECOND;
        }
        if (second > 60) {
            return Reason.SECOND;
        }
        char sign = text.charAt(offset);
        if (sign != '+' && sign != '-') {
            return null;
        }
        int hours = number(text, offset + 1, 2);
        if (hours > 23) {
            return Reason.OFFSET_HOUR;
        }
        return number(text, offset + 4, 2) > 59 ? Reason.OFFSET_MINUTE : null;
    }

    private static int timeFaultIndex(Reason fault, int at, int offset) {
        return switch (fault) {
            case HOUR -> at;
            case MINUTE -> at + 3;
            case SECOND, LEAP_SECOND -> at + 6;
            case OFFSET_HOUR -> offset + 1;
            default -> offset + 4;
        };
    }

    private static int nano(CharSequence text, int at, int offset) {
        int nano = 0;
        int digits = 0;
        for (int i = at + FRACTION; i < offset; i++, digits++) {
            nano = nano * 10 + (text.charAt(i) - '0');
        }
        for (; digits < NANO_DIGITS; digits++) {
            nano *= 10;
        }
        return nano;
    }

    /** East of UTC is positive; {@code -00:00}, RFC 3339 §4.3's unknown offset, is 0 as {@code Z} is. */
    private static int offsetSeconds(CharSequence text, int offset) {
        char sign = text.charAt(offset);
        if (sign == 'Z' || sign == 'z') {
            return 0;
        }
        int seconds = number(text, offset + 1, 2) * 3600 + number(text, offset + 4, 2) * 60;
        return sign == '-' ? -seconds : seconds;
    }

    /** The proleptic Gregorian calendar's, as {@link java.time.chrono.IsoChronology}'s. */
    private static int lengthOfMonth(int year, int month) {
        return switch (month) {
            case 2 -> (year % 4 == 0 && year % 100 != 0) || year % 400 == 0 ? 29 : 28;
            case 4, 6, 9, 11 -> 30;
            default -> 31;
        };
    }

    private static int number(CharSequence text, int at, int digits) {
        int value = 0;
        for (int i = at; i < at + digits; i++) {
            value = value * 10 + (text.charAt(i) - '0');
        }
        return value;
    }

    /** {@link Character#isDigit} is not used: it takes the digits of every script, a fullwidth one among them. */
    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static <T> T refused(boolean refuse, Reason reason, int index, String expected, CharSequence text,
            int from, int to) {
        refusedAt(refuse, reason, index, expected, text, from, to);
        return null;
    }

    private static int refusedAt(boolean refuse, Reason reason, int index, String expected, CharSequence text,
            int from, int to) {
        if (refuse) {
            throw new DateTimeSyntaxException(reason, index, detail(reason, index, expected, text), text, from, to);
        }
        return REFUSED;
    }

    private static String detail(Reason reason, int index, String expected, CharSequence text) {
        return switch (reason) {
            case DIGIT, SEPARATOR, OFFSET -> "has " + shown(text.charAt(index)) + " at index " + index + ", where "
                    + expected + " belongs";
            case END -> "ends at index " + index + ", where " + expected + " belongs";
            case TRAILING -> "has " + shown(text.charAt(index)) + " at index " + index + ", after its form is complete";
            case FRACTION_LENGTH -> "has " + digitsFrom(text, index - NANO_DIGITS) + " fractional-second digits, more "
                    + "than the nine of a nanosecond, the finest resolution java.time holds";
            case MONTH -> "has month " + field(text, index, 2) + ", outside 01 to 12";
            case DAY -> "has day " + field(text, index, 2) + ", outside 01 to "
                    + lengthOfMonth(number(text, index - 8, 4), number(text, index - 3, 2)) + " in "
                    + field(text, index - 8, 7);
            case HOUR -> "has hour " + field(text, index, 2) + ", outside 00 to 23";
            case MINUTE -> "has minute " + field(text, index, 2) + ", outside 00 to 59";
            case SECOND -> "has second " + field(text, index, 2) + ", outside 00 to 59";
            case LEAP_SECOND -> "has second 60, a leap second, which no java.time value holds";
            case OFFSET_HOUR -> "has offset hour " + field(text, index, 2) + ", outside 00 to 23";
            case OFFSET_MINUTE -> "has offset minute " + field(text, index, 2) + ", outside 00 to 59";
        };
    }

    /** Read by index rather than {@code subSequence}, which the sequence given may not answer cheaply. */
    private static String field(CharSequence text, int at, int length) {
        StringBuilder out = new StringBuilder(length);
        for (int i = at; i < at + length; i++) {
            out.append(text.charAt(i));
        }
        return out.toString();
    }

    /** The run ends within the text: a fraction is judged only once the offset after it is. */
    private static int digitsFrom(CharSequence text, int at) {
        int i = at;
        while (isDigit(text.charAt(i))) {
            i++;
        }
        return i - at;
    }

    private static String shown(char c) {
        return c > 0x20 && c < 0x7F ? "'" + c + "'" : String.format("U+%04X", (int) c);
    }
}
