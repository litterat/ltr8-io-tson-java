package io.ltr8.datetime;

import io.ltr8.datetime.DurationConstraintException.Constraint;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Reads a duration as {@link Durations#parse} does and judges it against the options: from {@link Durations#parser()}.
 * Immutable, and safe to share between threads.
 *
 * <p>A duration is judged against {@code fractionDigits}, then its lower bound, {@code min} or {@code exclusiveMin},
 * then its upper, {@code max} or {@code exclusiveMax}, then {@code multipleOf}. The bounds compare the signed value,
 * as {@link Duration#compareTo} does, so {@code -PT1H} is less than {@code PT0S}; {@code multipleOf} judges the
 * magnitude, so {@code -PT30M} is a multiple of {@code PT15M}.
 *
 * <p>Text is read as {@link Durations} reads it: copied only to build a refusal, and taken whole or as a range
 * {@code [from, to)}. It must not change during a call, and nothing retains it after the call returns.
 */
public final class DurationParser {

    /** The parser of every duration: no option set. */
    public static final DurationParser ANY = Durations.parser().build();

    /** Each null where unset. */
    private final Duration min;
    private final Duration exclusiveMin;
    private final Duration max;
    private final Duration exclusiveMax;
    private final Integer fractionDigits;
    private final Duration multipleOf;
    private final int fractionStep;
    /** {@code multipleOf} in nanoseconds, 1 where it is unset. */
    private final long step;

    private DurationParser(Builder builder, int fractionStep) {
        this.min = builder.min;
        this.exclusiveMin = builder.exclusiveMin;
        this.max = builder.max;
        this.exclusiveMax = builder.exclusiveMax;
        this.fractionDigits = builder.fractionDigits;
        this.multipleOf = builder.multipleOf;
        this.fractionStep = fractionStep;
        this.step = multipleOf == null ? 1 : multipleOf.toNanos();
    }

    /**
     * The duration {@code text} names, if the options admit it.
     *
     * @throws SpanSyntaxException if the text is not a duration
     * @throws DurationConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public Duration parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The duration {@code text} names over {@code [from, to)}, if the options admit it.
     *
     * @throws SpanSyntaxException if the text is not a duration
     * @throws DurationConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public Duration parse(CharSequence text, int from, int to) {
        Duration duration = SpanGrammar.duration(text, from, to, true);
        Constraint broken = judge(duration);
        if (broken != null) {
            throw new DurationConstraintException(broken, duration, limit(broken));
        }
        return duration;
    }

    /** The duration {@code text} names, or empty where it is not one or an option refuses it. */
    public Optional<Duration> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** The duration {@code text} names over {@code [from, to)}, or empty where it is not one or is refused. */
    public Optional<Duration> tryParse(CharSequence text, int from, int to) {
        Duration duration = SpanGrammar.duration(text, from, to, false);
        return duration == null || judge(duration) != null ? Optional.empty() : Optional.of(duration);
    }

    /** Whether {@link #parse(CharSequence)} would return a duration. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a duration. */
    public boolean isValid(CharSequence text, int from, int to) {
        Duration duration = SpanGrammar.duration(text, from, to, false);
        return duration != null && judge(duration) == null;
    }

    /**
     * The first option {@code duration} breaks, or empty where every one admits it.
     *
     * @throws IllegalArgumentException if its magnitude is past 2<sup>63</sup> - 1 nanoseconds, which no text
     *     reads to
     */
    public Optional<Constraint> violation(Duration duration) {
        Options.checkMagnitude("duration", Objects.requireNonNull(duration, "duration"));
        return Optional.ofNullable(judge(duration));
    }

    public Optional<Duration> min() {
        return Optional.ofNullable(min);
    }

    public Optional<Duration> exclusiveMin() {
        return Optional.ofNullable(exclusiveMin);
    }

    public Optional<Duration> max() {
        return Optional.ofNullable(max);
    }

    public Optional<Duration> exclusiveMax() {
        return Optional.ofNullable(exclusiveMax);
    }

    public OptionalInt fractionDigits() {
        return fractionDigits == null ? OptionalInt.empty() : OptionalInt.of(fractionDigits);
    }

    public Optional<Duration> multipleOf() {
        return Optional.ofNullable(multipleOf);
    }

    /** {@code toNanos} is exact here: every duration judged is within the magnitude a {@code long} counts. */
    private Constraint judge(Duration duration) {
        if (duration.getNano() % fractionStep != 0) {
            return Constraint.FRACTION_DIGITS;
        }
        if (min != null && duration.compareTo(min) < 0) {
            return Constraint.MIN;
        }
        if (exclusiveMin != null && duration.compareTo(exclusiveMin) <= 0) {
            return Constraint.EXCLUSIVE_MIN;
        }
        if (max != null && duration.compareTo(max) > 0) {
            return Constraint.MAX;
        }
        if (exclusiveMax != null && duration.compareTo(exclusiveMax) >= 0) {
            return Constraint.EXCLUSIVE_MAX;
        }
        return Math.abs(duration.toNanos()) % step != 0 ? Constraint.MULTIPLE_OF : null;
    }

    private Object limit(Constraint constraint) {
        return switch (constraint) {
            case FRACTION_DIGITS -> fractionDigits;
            case MIN -> min;
            case EXCLUSIVE_MIN -> exclusiveMin;
            case MAX -> max;
            case EXCLUSIVE_MAX -> exclusiveMax;
            case MULTIPLE_OF -> multipleOf;
        };
    }

    /** The options of a {@link DurationParser}, each unset until given; an option given twice is the second. */
    public static final class Builder {

        private Duration min;
        private Duration exclusiveMin;
        private Duration max;
        private Duration exclusiveMax;
        private Integer fractionDigits;
        private Duration multipleOf;

        Builder() {
        }

        /** The least duration admitted. */
        public Builder min(Duration min) {
            this.min = Objects.requireNonNull(min, "min");
            return this;
        }

        /** The duration every duration admitted is greater than. */
        public Builder exclusiveMin(Duration exclusiveMin) {
            this.exclusiveMin = Objects.requireNonNull(exclusiveMin, "exclusiveMin");
            return this;
        }

        /** The greatest duration admitted. */
        public Builder max(Duration max) {
            this.max = Objects.requireNonNull(max, "max");
            return this;
        }

        /** The duration every duration admitted is less than. */
        public Builder exclusiveMax(Duration exclusiveMax) {
            this.exclusiveMax = Objects.requireNonNull(exclusiveMax, "exclusiveMax");
            return this;
        }

        /**
         * Admits only a duration that is a whole number of 10<sup>-N</sup> seconds, {@code N} at most 9. It
         * constrains the value and not a spelling: {@code PT0.50S} is admitted under 1, being half a second.
         */
        public Builder fractionDigits(int fractionDigits) {
            this.fractionDigits = fractionDigits;
            return this;
        }

        /** Admits only a duration whose magnitude is a whole multiple of {@code multipleOf}: {@code PT15M}. */
        public Builder multipleOf(Duration multipleOf) {
            this.multipleOf = Objects.requireNonNull(multipleOf, "multipleOf");
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the options, where {@code min} and {@code exclusiveMin} are both
         *         set, or {@code max} and {@code exclusiveMax}, or the bounds admit no duration: the lower greater
         *         than the upper, or the two one duration and either exclusive; where {@code fractionDigits} is
         *         outside 0 to 9; where {@code multipleOf} is zero or negative; or where a bound or
         *         {@code multipleOf} has a magnitude past 2<sup>63</sup> - 1 nanoseconds, which no text reads to
         */
        public DurationParser build() {
            Options.checkBounds(min, exclusiveMin, max, exclusiveMax, Duration::compareTo);
            int fractionStep = fractionDigits == null ? 1 : Options.fractionStep(fractionDigits);
            if (multipleOf != null && (multipleOf.isZero() || multipleOf.isNegative())) {
                throw new IllegalArgumentException("multipleOf " + multipleOf + " is not greater than zero, and a "
                        + "step is");
            }
            Options.checkMagnitude("min", min);
            Options.checkMagnitude("exclusiveMin", exclusiveMin);
            Options.checkMagnitude("max", max);
            Options.checkMagnitude("exclusiveMax", exclusiveMax);
            Options.checkMagnitude("multipleOf", multipleOf);
            return new DurationParser(this, fractionStep);
        }
    }
}
