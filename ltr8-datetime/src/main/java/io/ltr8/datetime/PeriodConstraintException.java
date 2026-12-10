package io.ltr8.datetime;

import java.time.Period;

/**
 * Thrown by {@link PeriodParser#parse} when the text is a period and the parser's options refuse it: a different type
 * from {@link SpanSyntaxException} so that text not of the form and a period outside the options are told apart.
 * {@link #constraint()} names the option and {@link #period()} is the period refused; the message is for reading, and
 * may change.
 */
public final class PeriodConstraintException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The option that refused the period, in the order a parser judges them. Each compares a number of months. */
    public enum Constraint {

        /** The period is fewer months than {@code min}. */
        MIN,

        /** The period is not more months than {@code exclusiveMin}. */
        EXCLUSIVE_MIN,

        /** The period is more months than {@code max}. */
        MAX,

        /** The period is not fewer months than {@code exclusiveMax}. */
        EXCLUSIVE_MAX,

        /** The period's months, sign ignored, are not a whole multiple of {@code multipleOf}'s. */
        MULTIPLE_OF
    }

    private final Constraint constraint;
    private final Period period;

    PeriodConstraintException(Constraint constraint, Period period, Period limit) {
        super(Options.refusal(constraint.name(), period, limit));
        this.constraint = constraint;
        this.period = period;
    }

    /** The option that refused the period. */
    public Constraint constraint() {
        return constraint;
    }

    public Period period() {
        return period;
    }
}
