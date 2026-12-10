package io.ltr8.datetime;

import java.time.Duration;

/**
 * Thrown by {@link DurationParser#parse} when the text is a duration and the parser's options refuse it: a different
 * type from {@link SpanSyntaxException} so that text not of the form and a duration outside the options are told
 * apart. {@link #constraint()} names the option and {@link #duration()} is the duration refused; the message is for
 * reading, and may change.
 */
public final class DurationConstraintException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The option that refused the duration, in the order a parser judges them. The bounds compare signed values. */
    public enum Constraint {

        /** The duration is not a whole number of 10<sup>-N</sup> seconds, {@code N} being {@code fractionDigits}. */
        FRACTION_DIGITS,

        /** The duration is less than {@code min}. */
        MIN,

        /** The duration is not greater than {@code exclusiveMin}. */
        EXCLUSIVE_MIN,

        /** The duration is greater than {@code max}. */
        MAX,

        /** The duration is not less than {@code exclusiveMax}. */
        EXCLUSIVE_MAX,

        /** The duration's magnitude is not a whole multiple of {@code multipleOf}. */
        MULTIPLE_OF
    }

    private final Constraint constraint;
    private final Duration duration;

    DurationConstraintException(Constraint constraint, Duration duration, Object limit) {
        super(Options.refusal(constraint.name(), duration, limit));
        this.constraint = constraint;
        this.duration = duration;
    }

    /** The option that refused the duration. */
    public Constraint constraint() {
        return constraint;
    }

    public Duration duration() {
        return duration;
    }
}
