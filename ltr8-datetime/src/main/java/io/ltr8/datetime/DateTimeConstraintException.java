package io.ltr8.datetime;

import java.time.OffsetDateTime;

/**
 * Thrown by {@link DateTimeParser#parse} when the text is a date-time and the parser's options refuse it: a different
 * type from {@link DateTimeSyntaxException} so that text not of the form and a date-time outside the options are told
 * apart. {@link #constraint()} names the option and {@link #dateTime()} is the date-time refused, its offset as
 * written; the message is for reading, and may change.
 */
public final class DateTimeConstraintException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The option that refused the date-time, in the order a parser judges them. The bounds compare the instant. */
    public enum Constraint {

        /** The date-time is not a whole number of 10<sup>-N</sup> seconds, {@code N} being {@code fractionDigits}. */
        FRACTION_DIGITS,

        /** The date-time is before {@code min}. */
        MIN,

        /** The date-time is not after {@code exclusiveMin}. */
        EXCLUSIVE_MIN,

        /** The date-time is after {@code max}. */
        MAX,

        /** The date-time is not before {@code exclusiveMax}. */
        EXCLUSIVE_MAX
    }

    private final Constraint constraint;
    private final OffsetDateTime dateTime;

    DateTimeConstraintException(Constraint constraint, OffsetDateTime dateTime, Object limit) {
        super(Options.refusal(constraint.name(), dateTime, limit));
        this.constraint = constraint;
        this.dateTime = dateTime;
    }

    /** The option that refused the date-time. */
    public Constraint constraint() {
        return constraint;
    }

    public OffsetDateTime dateTime() {
        return dateTime;
    }
}
