package io.ltr8.datetime;

import io.ltr8.datetime.TimeConstraintException.Constraint;
import java.time.OffsetTime;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Reads a time as {@link Times#parse} does and judges it against the options: from {@link Times#parser()}.
 * Immutable, and safe to share between threads.
 *
 * <p>A time is judged against {@code fractionDigits}, then its lower bound, {@code min} or {@code exclusiveMin},
 * then its upper, {@code max} or {@code exclusiveMax}. <b>The bounds compare the time of day in UTC</b>, on
 * {@code [00:00:00, 24:00:00)}: the offset is a spelling, so {@code 10:00:00+01:00} and {@code 09:00:00Z} are one
 * time, and {@code 23:30:00-02:00} is {@code 01:30:00Z}, which is before {@code 02:00:00Z}. Neither
 * {@link OffsetTime#compareTo}, which breaks a tie on the local time, nor {@link OffsetTime#isBefore}, which does not
 * wrap at midnight, is that order.
 *
 * <p>Text is read as {@link Times} reads it: copied only to build a refusal, and taken whole or as a range
 * {@code [from, to)}. It must not change during a call, and nothing retains it after the call returns.
 */
public final class TimeParser {

    /** The parser of every time: no option set. */
    public static final TimeParser ANY = Times.parser().build();

    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    private static final long NANOS_PER_DAY = 86_400L * NANOS_PER_SECOND;

    /** Each null where unset. */
    private final OffsetTime min;
    private final OffsetTime exclusiveMin;
    private final OffsetTime max;
    private final OffsetTime exclusiveMax;
    private final Integer fractionDigits;
    private final int fractionStep;

    private TimeParser(Builder builder, int fractionStep) {
        this.min = builder.min;
        this.exclusiveMin = builder.exclusiveMin;
        this.max = builder.max;
        this.exclusiveMax = builder.exclusiveMax;
        this.fractionDigits = builder.fractionDigits;
        this.fractionStep = fractionStep;
    }

    /**
     * The time {@code text} names, if the options admit it.
     *
     * @throws DateTimeSyntaxException if the text is not a time
     * @throws TimeConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public OffsetTime parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The time {@code text} names over {@code [from, to)}, if the options admit it.
     *
     * @throws DateTimeSyntaxException if the text is not a time
     * @throws TimeConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public OffsetTime parse(CharSequence text, int from, int to) {
        OffsetTime time = DateTimeGrammar.time(text, from, to, true);
        Constraint broken = judge(time);
        if (broken != null) {
            throw new TimeConstraintException(broken, time, limit(broken));
        }
        return time;
    }

    /** The time {@code text} names, or empty where it is not one or an option refuses it. */
    public Optional<OffsetTime> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** The time {@code text} names over {@code [from, to)}, or empty where it is not one or is refused. */
    public Optional<OffsetTime> tryParse(CharSequence text, int from, int to) {
        OffsetTime time = DateTimeGrammar.time(text, from, to, false);
        return time == null || judge(time) != null ? Optional.empty() : Optional.of(time);
    }

    /** Whether {@link #parse(CharSequence)} would return a time. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a time. */
    public boolean isValid(CharSequence text, int from, int to) {
        OffsetTime time = DateTimeGrammar.time(text, from, to, false);
        return time != null && judge(time) == null;
    }

    /** The first option {@code time} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(OffsetTime time) {
        return Optional.ofNullable(judge(Objects.requireNonNull(time, "time")));
    }

    public Optional<OffsetTime> min() {
        return Optional.ofNullable(min);
    }

    public Optional<OffsetTime> exclusiveMin() {
        return Optional.ofNullable(exclusiveMin);
    }

    public Optional<OffsetTime> max() {
        return Optional.ofNullable(max);
    }

    public Optional<OffsetTime> exclusiveMax() {
        return Optional.ofNullable(exclusiveMax);
    }

    public OptionalInt fractionDigits() {
        return fractionDigits == null ? OptionalInt.empty() : OptionalInt.of(fractionDigits);
    }

    private Constraint judge(OffsetTime time) {
        if (time.getNano() % fractionStep != 0) {
            return Constraint.FRACTION_DIGITS;
        }
        long utc = utcNanoOfDay(time);
        if (min != null && utc < utcNanoOfDay(min)) {
            return Constraint.MIN;
        }
        if (exclusiveMin != null && utc <= utcNanoOfDay(exclusiveMin)) {
            return Constraint.EXCLUSIVE_MIN;
        }
        if (max != null && utc > utcNanoOfDay(max)) {
            return Constraint.MAX;
        }
        return exclusiveMax != null && utc >= utcNanoOfDay(exclusiveMax) ? Constraint.EXCLUSIVE_MAX : null;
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

    /** The order the bounds compare in, as a key: the time of day in UTC, in nanoseconds from midnight. */
    private static long utcNanoOfDay(OffsetTime time) {
        return Math.floorMod(time.toLocalTime().toNanoOfDay()
                - time.getOffset().getTotalSeconds() * NANOS_PER_SECOND, NANOS_PER_DAY);
    }

    /** The options of a {@link TimeParser}, each unset until given; an option given twice is the second. */
    public static final class Builder {

        private OffsetTime min;
        private OffsetTime exclusiveMin;
        private OffsetTime max;
        private OffsetTime exclusiveMax;
        private Integer fractionDigits;

        Builder() {
        }

        /** The earliest time of day in UTC admitted. */
        public Builder min(OffsetTime min) {
            this.min = Objects.requireNonNull(min, "min");
            return this;
        }

        /** The time of day in UTC every time admitted is after. */
        public Builder exclusiveMin(OffsetTime exclusiveMin) {
            this.exclusiveMin = Objects.requireNonNull(exclusiveMin, "exclusiveMin");
            return this;
        }

        /** The latest time of day in UTC admitted. */
        public Builder max(OffsetTime max) {
            this.max = Objects.requireNonNull(max, "max");
            return this;
        }

        /** The time of day in UTC every time admitted is before. */
        public Builder exclusiveMax(OffsetTime exclusiveMax) {
            this.exclusiveMax = Objects.requireNonNull(exclusiveMax, "exclusiveMax");
            return this;
        }

        /**
         * Admits only a time that is a whole number of 10<sup>-N</sup> seconds, {@code N} at most 9. It constrains
         * the value and not a spelling: {@code 12:00:00.500} is admitted under 1, being the half-second.
         */
        public Builder fractionDigits(int fractionDigits) {
            this.fractionDigits = fractionDigits;
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the options, where {@code min} and {@code exclusiveMin} are both
         *         set, or {@code max} and {@code exclusiveMax}, or the bounds admit no time of day: the lower after
         *         the upper, or the two one time of day and either exclusive; or where {@code fractionDigits} is
         *         outside 0 to 9
         */
        public TimeParser build() {
            Options.checkBounds(min, exclusiveMin, max, exclusiveMax, Comparator.comparingLong(
                    TimeParser::utcNanoOfDay));
            return new TimeParser(this, fractionDigits == null ? 1 : Options.fractionStep(fractionDigits));
        }
    }
}
