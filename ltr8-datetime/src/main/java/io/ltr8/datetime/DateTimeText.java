package io.ltr8.datetime;

import io.ltr8.datetime.DateTimeTextException.Reason;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAccessor;
import java.util.Objects;

/**
 * The RFC 3339 text of a value, built into a {@code char[]} of the exact length: what {@link DateTimeGrammar} reads,
 * its fraction the fewest digits that state the value. The value is judged before a character is written, so a
 * refusal is the only way out and no partial text escapes.
 */
final class DateTimeText {

    private static final int DATE = 10;
    private static final int TIME = 8;
    private static final int NUMERIC_OFFSET = 6;
    private static final int NANO_DIGITS = 9;
    private static final int LARGEST_YEAR = 9999;

    private DateTimeText() {
    }

    static String date(LocalDate date) {
        Objects.requireNonNull(date, "date");
        checkYear(date.getYear(), date);
        char[] text = new char[DATE];
        writeDate(text, date);
        return new String(text);
    }

    static String time(OffsetTime time) {
        Objects.requireNonNull(time, "time");
        int offset = offsetMinutes(time.getOffset(), time);
        char[] text = new char[timeLength(time.getNano(), offset)];
        writeTime(text, 0, time.getHour(), time.getMinute(), time.getSecond(), time.getNano(), offset);
        return new String(text);
    }

    static String dateTime(OffsetDateTime dateTime) {
        Objects.requireNonNull(dateTime, "dateTime");
        checkYear(dateTime.getYear(), dateTime);
        int offset = offsetMinutes(dateTime.getOffset(), dateTime);
        char[] text = new char[DATE + 1 + timeLength(dateTime.getNano(), offset)];
        writeDate(text, dateTime.toLocalDate());
        text[DATE] = 'T';
        writeTime(text, DATE + 1, dateTime.getHour(), dateTime.getMinute(), dateTime.getSecond(), dateTime.getNano(),
                offset);
        return new String(text);
    }

    private static void checkYear(int year, TemporalAccessor value) {
        if (year < 0 || year > LARGEST_YEAR) {
            throw new DateTimeTextException(Reason.YEAR, value);
        }
    }

    /** {@code -00:00} is RFC 3339 §4.3's unknown offset, which a value never is: zero is written {@code Z}. */
    private static int offsetMinutes(ZoneOffset offset, TemporalAccessor value) {
        int seconds = offset.getTotalSeconds();
        if (seconds % 60 != 0) {
            throw new DateTimeTextException(Reason.OFFSET_SECONDS, value);
        }
        return seconds / 60;
    }

    private static int timeLength(int nano, int offsetMinutes) {
        int fraction = fractionDigits(nano);
        return TIME + (fraction == 0 ? 0 : 1 + fraction) + (offsetMinutes == 0 ? 1 : NUMERIC_OFFSET);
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

    private static void writeDate(char[] text, LocalDate date) {
        digits(text, 0, date.getYear(), 4);
        text[4] = '-';
        digits(text, 5, date.getMonthValue(), 2);
        text[7] = '-';
        digits(text, 8, date.getDayOfMonth(), 2);
    }

    private static void writeTime(char[] text, int at, int hour, int minute, int second, int nano, int offset) {
        digits(text, at, hour, 2);
        text[at + 2] = ':';
        digits(text, at + 3, minute, 2);
        text[at + 5] = ':';
        digits(text, at + 6, second, 2);
        int end = at + TIME;
        int fraction = fractionDigits(nano);
        if (fraction != 0) {
            text[end] = '.';
            digits(text, end + 1, nano / pow10(NANO_DIGITS - fraction), fraction);
            end += 1 + fraction;
        }
        if (offset == 0) {
            text[end] = 'Z';
            return;
        }
        text[end] = offset < 0 ? '-' : '+';
        int magnitude = Math.abs(offset);
        digits(text, end + 1, magnitude / 60, 2);
        text[end + 3] = ':';
        digits(text, end + 4, magnitude % 60, 2);
    }

    /** {@code value}, not negative, as {@code width} decimal digits from {@code at}, zero padded. */
    private static void digits(char[] text, int at, int value, int width) {
        for (int i = at + width - 1; i >= at; i--) {
            text[i] = (char) ('0' + value % 10);
            value /= 10;
        }
    }

    private static int pow10(int exponent) {
        int power = 1;
        for (int i = 0; i < exponent; i++) {
            power *= 10;
        }
        return power;
    }
}
