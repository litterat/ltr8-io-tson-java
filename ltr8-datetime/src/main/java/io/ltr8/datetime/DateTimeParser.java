package io.ltr8.datetime;

import io.ltr8.datetime.DateTimeConstraintException.Constraint;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Reads a date-time as {@link DateTimes#parse} does and judges it against the options: from
 * {@link DateTimes#parser()}. Immutable, and safe to share between threads.
 *
 * <p>A date-time is judged against {@code fractionDigits}, then its lower bound, {@code min} or
 * {@code exclusiveMin}, then its upper, {@code max} or {@code exclusiveMax}. <b>The bounds compare the instant</b>,
 * as {@link OffsetDateTime#timeLineOrder()} does: the offset is a spelling, so {@code 2026-01-01T10:00:00+01:00} and
 * {@code 2026-01-01T09:00:00Z} are one date-time. {@link OffsetDateTime#compareTo} breaks a tie on the local
 * date-time, and is not that order.
 *
 * <p>Text is read as {@link DateTimes} reads it: copied only to build a refusal, and taken whole or as a range
 * {@code [from, to)}. It must not change during a call, and nothing retains it after the call returns.
 */
public final class DateTimeParser {

    /** The parser of every date-time: no option set. */
    public static final DateTimeParser ANY = DateTimes.parser().build();

    /** Each null where unset. */
    private final OffsetDateTime min;
    private final OffsetDateTime exclusiveMin;
    private final OffsetDateTime max;
    private final OffsetDateTime exclusiveMax;
    private final Integer fractionDigits;
    private final int fractionStep;

    private DateTimeParser(Builder builder, int fractionStep) {
        this.min = builder.min;
        this.exclusiveMin = builder.exclusiveMin;
        this.max = builder.max;
        this.exclusiveMax = builder.exclusiveMax;
        this.fractionDigits = builder.fractionDigits;
        this.fractionStep = fractionStep;
    }

    /**
     * The date-time {@code text} names, if the options admit it.
     *
     * @throws DateTimeSyntaxException if the text is not a date-time
     * @throws DateTimeConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public OffsetDateTime parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The date-time {@code text} names over {@code [from, to)}, if the options admit it.
     *
     * @throws DateTimeSyntaxException if the text is not a date-time
     * @throws DateTimeConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public OffsetDateTime parse(CharSequence text, int from, int to) {
        OffsetDateTime dateTime = DateTimeGrammar.dateTime(text, from, to, true);
        Constraint broken = judge(dateTime);
        if (broken != null) {
            throw new DateTimeConstraintException(broken, dateTime, limit(broken));
        }
        return dateTime;
    }

    /** The date-time {@code text} names, or empty where it is not one or an option refuses it. */
    public Optional<OffsetDateTime> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** The date-time {@code text} names over {@code [from, to)}, or empty where it is not one or is refused. */
    public Optional<OffsetDateTime> tryParse(CharSequence text, int from, int to) {
        OffsetDateTime dateTime = DateTimeGrammar.dateTime(text, from, to, false);
        return dateTime == null || judge(dateTime) != null ? Optional.empty() : Optional.of(dateTime);
    }

    /** Whether {@link #parse(CharSequence)} would return a date-time. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a date-time. */
    public boolean isValid(CharSequence text, int from, int to) {
        OffsetDateTime dateTime = DateTimeGrammar.dateTime(text, from, to, false);
        return dateTime != null && judge(dateTime) == null;
    }

    /** The first option {@code dateTime} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(OffsetDateTime dateTime) {
        return Optional.ofNullable(judge(Objects.requireNonNull(dateTime, "dateTime")));
    }

    public Optional<OffsetDateTime> min() {
        return Optional.ofNullable(min);
    }

    public Optional<OffsetDateTime> exclusiveMin() {
        return Optional.ofNullable(exclusiveMin);
    }

    public Optional<OffsetDateTime> max() {
        return Optional.ofNullable(max);
    }

    public Optional<OffsetDateTime> exclusiveMax() {
        return Optional.ofNullable(exclusiveMax);
    }

    public OptionalInt fractionDigits() {
        return fractionDigits == null ? OptionalInt.empty() : OptionalInt.of(fractionDigits);
    }

    private Constraint judge(OffsetDateTime dateTime) {
        if (dateTime.getNano() % fractionStep != 0) {
            return Constraint.FRACTION_DIGITS;
        }
        if (min != null && dateTime.isBefore(min)) {
            return Constraint.MIN;
        }
        if (exclusiveMin != null && !dateTime.isAfter(exclusiveMin)) {
            return Constraint.EXCLUSIVE_MIN;
        }
        if (max != null && dateTime.isAfter(max)) {
            return Constraint.MAX;
        }
        return exclusiveMax != null && !dateTime.isBefore(exclusiveMax) ? Constraint.EXCLUSIVE_MAX : null;
    }

    private Object limit(Constraint constraint) {
        return switch (constraint) {
            case FRACTION_DIGITS -> fractionDigits;
            case MIN -> min;
            case EXCLUSIVE_MIN -> exclusiveMin;
            case MAX -> max;
            case EXCLUSIVE_MAX -> exclusiveMax;
        };
    }

    /** The options of a {@link DateTimeParser}, each unset until given; an option given twice is the second. */
    public static final class Builder {

        private OffsetDateTime min;
        private OffsetDateTime exclusiveMin;
        private OffsetDateTime max;
        private OffsetDateTime exclusiveMax;
        private Integer fractionDigits;

        Builder() {
        }

        /** The earliest instant admitted. */
        public Builder min(OffsetDateTime min) {
            this.min = Objects.requireNonNull(min, "min");
            return this;
        }

        /** The instant every date-time admitted is after. */
        public Builder exclusiveMin(OffsetDateTime exclusiveMin) {
            this.exclusiveMin = Objects.requireNonNull(exclusiveMin, "exclusiveMin");
            return this;
        }

        /** The latest instant admitted. */
        public Builder max(OffsetDateTime max) {
            this.max = Objects.requireNonNull(max, "max");
            return this;
        }

        /** The instant every date-time admitted is before. */
        public Builder exclusiveMax(OffsetDateTime exclusiveMax) {
            this.exclusiveMax = Objects.requireNonNull(exclusiveMax, "exclusiveMax");
            return this;
        }

        /**
         * Admits only a date-time that is a whole number of 10<sup>-N</sup> seconds, {@code N} at most 9. It
         * constrains the value and not a spelling, as {@link TimeParser.Builder#fractionDigits} does.
         */
        public Builder fractionDigits(int fractionDigits) {
            this.fractionDigits = fractionDigits;
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the options, where {@code min} and {@code exclusiveMin} are both
         *         set, or {@code max} and {@code exclusiveMax}, or the bounds admit no instant: the lower after the
         *         upper, or the two one instant and either exclusive; or where {@code fractionDigits} is outside 0
         *         to 9
         */
        public DateTimeParser build() {
            Options.checkBounds(min, exclusiveMin, max, exclusiveMax, OffsetDateTime.timeLineOrder());
            return new DateTimeParser(this, fractionDigits == null ? 1 : Options.fractionStep(fractionDigits));
        }
    }
}
