package io.ltr8.datetime;

import io.ltr8.datetime.PeriodConstraintException.Constraint;
import java.time.Period;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads a period as {@link Periods#parse} does and judges it against the options: from {@link Periods#parser()}.
 * Immutable, and safe to share between threads.
 *
 * <p>A period is judged against its lower bound, {@code min} or {@code exclusiveMin}, then its upper, {@code max} or
 * {@code exclusiveMax}, then {@code multipleOf}. <b>Each compares the number of months</b>,
 * {@link Period#toTotalMonths()}: {@code P1Y} and {@code P12M} are one bound. {@link Period} has no order of its own,
 * its days having no fixed number of months, so a period with days is refused as an option and as a period judged,
 * as {@link Periods#text} refuses it; a period read has none. {@code multipleOf} judges the magnitude, so
 * {@code -P6M} is a multiple of {@code P3M}.
 *
 * <p>Text is read as {@link Periods} reads it: copied only to build a refusal, and taken whole or as a range
 * {@code [from, to)}. It must not change during a call, and nothing retains it after the call returns.
 */
public final class PeriodParser {

    private static final Comparator<Period> MONTHS = Comparator.comparingLong(Period::toTotalMonths);

    /** The parser of every period: no option set. */
    public static final PeriodParser ANY = Periods.parser().build();

    /** Each null where unset. */
    private final Period min;
    private final Period exclusiveMin;
    private final Period max;
    private final Period exclusiveMax;
    private final Period multipleOf;
    /** {@code multipleOf} in months, 1 where it is unset. */
    private final long step;

    private PeriodParser(Builder builder) {
        this.min = builder.min;
        this.exclusiveMin = builder.exclusiveMin;
        this.max = builder.max;
        this.exclusiveMax = builder.exclusiveMax;
        this.multipleOf = builder.multipleOf;
        this.step = multipleOf == null ? 1 : multipleOf.toTotalMonths();
    }

    /**
     * The period {@code text} names, if the options admit it.
     *
     * @throws SpanSyntaxException if the text is not a period
     * @throws PeriodConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public Period parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The period {@code text} names over {@code [from, to)}, if the options admit it.
     *
     * @throws SpanSyntaxException if the text is not a period
     * @throws PeriodConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public Period parse(CharSequence text, int from, int to) {
        Period period = SpanGrammar.period(text, from, to, true);
        Constraint broken = judge(period);
        if (broken != null) {
            throw new PeriodConstraintException(broken, period, limit(broken));
        }
        return period;
    }

    /** The period {@code text} names, or empty where it is not one or an option refuses it. */
    public Optional<Period> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** The period {@code text} names over {@code [from, to)}, or empty where it is not one or is refused. */
    public Optional<Period> tryParse(CharSequence text, int from, int to) {
        Period period = SpanGrammar.period(text, from, to, false);
        return period == null || judge(period) != null ? Optional.empty() : Optional.of(period);
    }

    /** Whether {@link #parse(CharSequence)} would return a period. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a period. */
    public boolean isValid(CharSequence text, int from, int to) {
        Period period = SpanGrammar.period(text, from, to, false);
        return period != null && judge(period) == null;
    }

    /**
     * The first option {@code period}'s months break, or empty where every one admits them.
     *
     * @param period a period of years and months alone, as {@link Periods#parse} returns one; not null
     * @throws IllegalArgumentException if {@code period} has days, which no period read has
     * @throws NullPointerException if {@code period} is null
     */
    public Optional<Constraint> violation(Period period) {
        Options.checkNoDays("period", Objects.requireNonNull(period, "period"));
        return Optional.ofNullable(judge(period));
    }

    public Optional<Period> min() {
        return Optional.ofNullable(min);
    }

    public Optional<Period> exclusiveMin() {
        return Optional.ofNullable(exclusiveMin);
    }

    public Optional<Period> max() {
        return Optional.ofNullable(max);
    }

    public Optional<Period> exclusiveMax() {
        return Optional.ofNullable(exclusiveMax);
    }

    public Optional<Period> multipleOf() {
        return Optional.ofNullable(multipleOf);
    }

    private Constraint judge(Period period) {
        long months = period.toTotalMonths();
        if (min != null && months < min.toTotalMonths()) {
            return Constraint.MIN;
        }
        if (exclusiveMin != null && months <= exclusiveMin.toTotalMonths()) {
            return Constraint.EXCLUSIVE_MIN;
        }
        if (max != null && months > max.toTotalMonths()) {
            return Constraint.MAX;
        }
        if (exclusiveMax != null && months >= exclusiveMax.toTotalMonths()) {
            return Constraint.EXCLUSIVE_MAX;
        }
        return Math.abs(months) % step != 0 ? Constraint.MULTIPLE_OF : null;
    }

    private Period limit(Constraint constraint) {
        return switch (constraint) {
            case MIN -> min;
            case EXCLUSIVE_MIN -> exclusiveMin;
            case MAX -> max;
            case EXCLUSIVE_MAX -> exclusiveMax;
            case MULTIPLE_OF -> multipleOf;
        };
    }

    /** The options of a {@link PeriodParser}, each unset until given; an option given twice is the second. */
    public static final class Builder {

        private Period min;
        private Period exclusiveMin;
        private Period max;
        private Period exclusiveMax;
        private Period multipleOf;

        Builder() {
        }

        /** The fewest months admitted. */
        public Builder min(Period min) {
            this.min = Objects.requireNonNull(min, "min");
            return this;
        }

        /** The months every period admitted is more than. */
        public Builder exclusiveMin(Period exclusiveMin) {
            this.exclusiveMin = Objects.requireNonNull(exclusiveMin, "exclusiveMin");
            return this;
        }

        /** The most months admitted. */
        public Builder max(Period max) {
            this.max = Objects.requireNonNull(max, "max");
            return this;
        }

        /** The months every period admitted is fewer than. */
        public Builder exclusiveMax(Period exclusiveMax) {
            this.exclusiveMax = Objects.requireNonNull(exclusiveMax, "exclusiveMax");
            return this;
        }

        /** Admits only a period whose months, sign ignored, are a whole multiple of {@code multipleOf}'s: {@code P3M}. */
        public Builder multipleOf(Period multipleOf) {
            this.multipleOf = Objects.requireNonNull(multipleOf, "multipleOf");
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the option, where an option has days; naming the options, where
         *         {@code min} and {@code exclusiveMin} are both set, or {@code max} and {@code exclusiveMax}, or the
         *         bounds admit no number of months: the lower more than the upper, or the two one number and either
         *         exclusive; or where {@code multipleOf} is not more than zero months
         */
        public PeriodParser build() {
            Options.checkNoDays("min", min);
            Options.checkNoDays("exclusiveMin", exclusiveMin);
            Options.checkNoDays("max", max);
            Options.checkNoDays("exclusiveMax", exclusiveMax);
            Options.checkNoDays("multipleOf", multipleOf);
            Options.checkBounds(min, exclusiveMin, max, exclusiveMax, MONTHS);
            if (multipleOf != null && multipleOf.toTotalMonths() <= 0) {
                throw new IllegalArgumentException("multipleOf " + multipleOf + " is not more than zero months, and a "
                        + "step is");
            }
            return new PeriodParser(this);
        }
    }
}
