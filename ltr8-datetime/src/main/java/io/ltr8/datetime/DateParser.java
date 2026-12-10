package io.ltr8.datetime;

import io.ltr8.datetime.DateConstraintException.Constraint;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads a date as {@link Dates#parse} does and judges it against the options: from {@link Dates#parser()}.
 * Immutable, and safe to share between threads.
 *
 * <p>A date is judged against its lower bound, {@code min} or {@code exclusiveMin}, and then its upper,
 * {@code max} or {@code exclusiveMax}, in the calendar's order.
 *
 * <p>Text is read as {@link Dates} reads it: copied only to build a refusal, and taken whole or as a range
 * {@code [from, to)}. It must not change during a call, and nothing retains it after the call returns.
 */
public final class DateParser {

    /** The parser of every date: no option set. */
    public static final DateParser ANY = Dates.parser().build();

    /** Each null where unset. */
    private final LocalDate min;
    private final LocalDate exclusiveMin;
    private final LocalDate max;
    private final LocalDate exclusiveMax;

    private DateParser(Builder builder) {
        this.min = builder.min;
        this.exclusiveMin = builder.exclusiveMin;
        this.max = builder.max;
        this.exclusiveMax = builder.exclusiveMax;
    }

    /**
     * The date {@code text} names, if the options admit it.
     *
     * @throws DateTimeSyntaxException if the text is not a date
     * @throws DateConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public LocalDate parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The date {@code text} names over {@code [from, to)}, if the options admit it.
     *
     * @throws DateTimeSyntaxException if the text is not a date
     * @throws DateConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public LocalDate parse(CharSequence text, int from, int to) {
        LocalDate date = DateTimeGrammar.date(text, from, to, true);
        Constraint broken = judge(date);
        if (broken != null) {
            throw new DateConstraintException(broken, date, limit(broken));
        }
        return date;
    }

    /** The date {@code text} names, or empty where it is not one or an option refuses it. */
    public Optional<LocalDate> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** The date {@code text} names over {@code [from, to)}, or empty where it is not one or is refused. */
    public Optional<LocalDate> tryParse(CharSequence text, int from, int to) {
        LocalDate date = DateTimeGrammar.date(text, from, to, false);
        return date == null || judge(date) != null ? Optional.empty() : Optional.of(date);
    }

    /** Whether {@link #parse(CharSequence)} would return a date. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a date. */
    public boolean isValid(CharSequence text, int from, int to) {
        LocalDate date = DateTimeGrammar.date(text, from, to, false);
        return date != null && judge(date) == null;
    }

    /** The first option {@code date} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(LocalDate date) {
        return Optional.ofNullable(judge(Objects.requireNonNull(date, "date")));
    }

    public Optional<LocalDate> min() {
        return Optional.ofNullable(min);
    }

    public Optional<LocalDate> exclusiveMin() {
        return Optional.ofNullable(exclusiveMin);
    }

    public Optional<LocalDate> max() {
        return Optional.ofNullable(max);
    }

    public Optional<LocalDate> exclusiveMax() {
        return Optional.ofNullable(exclusiveMax);
    }

    private Constraint judge(LocalDate date) {
        if (min != null && date.isBefore(min)) {
            return Constraint.MIN;
        }
        if (exclusiveMin != null && !date.isAfter(exclusiveMin)) {
            return Constraint.EXCLUSIVE_MIN;
        }
        if (max != null && date.isAfter(max)) {
            return Constraint.MAX;
        }
        return exclusiveMax != null && !date.isBefore(exclusiveMax) ? Constraint.EXCLUSIVE_MAX : null;
    }

    private LocalDate limit(Constraint constraint) {
        return switch (constraint) {
            case MIN -> min;
            case EXCLUSIVE_MIN -> exclusiveMin;
            case MAX -> max;
            case EXCLUSIVE_MAX -> exclusiveMax;
        };
    }

    /** The options of a {@link DateParser}, each unset until given; an option given twice is the second. */
    public static final class Builder {

        private LocalDate min;
        private LocalDate exclusiveMin;
        private LocalDate max;
        private LocalDate exclusiveMax;

        Builder() {
        }

        /** The earliest date admitted. */
        public Builder min(LocalDate min) {
            this.min = Objects.requireNonNull(min, "min");
            return this;
        }

        /** The date every date admitted is after. */
        public Builder exclusiveMin(LocalDate exclusiveMin) {
            this.exclusiveMin = Objects.requireNonNull(exclusiveMin, "exclusiveMin");
            return this;
        }

        /** The latest date admitted. */
        public Builder max(LocalDate max) {
            this.max = Objects.requireNonNull(max, "max");
            return this;
        }

        /** The date every date admitted is before. */
        public Builder exclusiveMax(LocalDate exclusiveMax) {
            this.exclusiveMax = Objects.requireNonNull(exclusiveMax, "exclusiveMax");
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the options, where {@code min} and {@code exclusiveMin} are both
         *         set, or {@code max} and {@code exclusiveMax}, or the bounds admit no date: the lower after the
         *         upper, or the two one date and either exclusive
         */
        public DateParser build() {
            Options.checkBounds(min, exclusiveMin, max, exclusiveMax, LocalDate::compareTo);
            return new DateParser(this);
        }
    }
}
