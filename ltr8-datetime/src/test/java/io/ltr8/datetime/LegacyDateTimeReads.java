package io.ltr8.datetime;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The read paths this library replaced, kept as the oracle its verdicts are tested against: a regular expression for
 * the shape, a count of the fraction's digits, then {@code java.time}'s own parse, whose refusal is caught; and the
 * fraction grid and the four bounds judged over each format's order. Test-only, and never to be fixed: where it
 * is wrong, the library reproduces it under a reason of its own.
 */
final class LegacyDateTimeReads {

    /** How the old read refused a text, in the order it judged them. */
    enum Refusal {
        SHAPE, PRECISION, JAVA_TIME
    }

    static final class Refused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        final Refusal refusal;

        Refused(Refusal refusal) {
            super(refusal.name(), null, false, false);
            this.refusal = refusal;
        }
    }

    /** Which bound refused a value, in the order the old read judged them. */
    enum Broken {
        FRACTION_DIGITS, MIN, EXCLUSIVE_MIN, MAX, EXCLUSIVE_MAX
    }

    static final Comparator<OffsetTime> TIME_ORDER =
            Comparator.comparing(time -> time.withOffsetSameInstant(ZoneOffset.UTC).toLocalTime());
    static final Comparator<OffsetDateTime> DATE_TIME_ORDER = OffsetDateTime.timeLineOrder();

    private static final Pattern FULL_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final Pattern FULL_TIME =
            Pattern.compile("\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?([Zz]|[+-]\\d{2}:\\d{2})");
    private static final Pattern DATE_TIME = Pattern.compile(
            "\\d{4}-\\d{2}-\\d{2}[Tt]\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?([Zz]|[+-]\\d{2}:\\d{2})");

    private LegacyDateTimeReads() {
    }

    static LocalDate date(String text) {
        if (!FULL_DATE.matcher(text).matches()) {
            throw new Refused(Refusal.SHAPE);
        }
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw new Refused(Refusal.JAVA_TIME);
        }
    }

    static OffsetTime time(String text) {
        if (!FULL_TIME.matcher(text).matches()) {
            throw new Refused(Refusal.SHAPE);
        }
        checkRepresentable(text);
        try {
            return OffsetTime.parse(text);
        } catch (DateTimeParseException e) {
            throw new Refused(Refusal.JAVA_TIME);
        }
    }

    static OffsetDateTime dateTime(String text) {
        if (!DATE_TIME.matcher(text).matches()) {
            throw new Refused(Refusal.SHAPE);
        }
        checkRepresentable(text);
        try {
            return OffsetDateTime.parse(text);
        } catch (DateTimeParseException e) {
            throw new Refused(Refusal.JAVA_TIME);
        }
    }

    private static void checkRepresentable(String text) {
        int dot = text.lastIndexOf('.');
        if (dot < 0) {
            return;
        }
        int end = dot + 1;
        while (end < text.length() && text.charAt(end) >= '0' && text.charAt(end) <= '9') {
            end++;
        }
        if (end - dot - 1 > 9) {
            throw new Refused(Refusal.PRECISION);
        }
    }

    static Optional<Broken> judgeFraction(Optional<Long> fractionDigits, int nanoOfSecond) {
        if (fractionDigits.isEmpty() || fractionDigits.get() >= 9) {
            return Optional.empty();
        }
        int step = (int) Math.pow(10, 9 - fractionDigits.get().intValue());
        return nanoOfSecond % step != 0 ? Optional.of(Broken.FRACTION_DIGITS) : Optional.empty();
    }

    static <T> Optional<Broken> judgeBounds(T value, Comparator<? super T> order, Optional<T> min,
            Optional<T> exclusiveMin, Optional<T> max, Optional<T> exclusiveMax) {
        if (min.isPresent() && order.compare(value, min.get()) < 0) {
            return Optional.of(Broken.MIN);
        }
        if (exclusiveMin.isPresent() && order.compare(value, exclusiveMin.get()) <= 0) {
            return Optional.of(Broken.EXCLUSIVE_MIN);
        }
        if (max.isPresent() && order.compare(value, max.get()) > 0) {
            return Optional.of(Broken.MAX);
        }
        if (exclusiveMax.isPresent() && order.compare(value, exclusiveMax.get()) >= 0) {
            return Optional.of(Broken.EXCLUSIVE_MAX);
        }
        return Optional.empty();
    }
}
