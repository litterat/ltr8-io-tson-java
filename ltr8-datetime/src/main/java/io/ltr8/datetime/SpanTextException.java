package io.ltr8.datetime;

import java.time.temporal.TemporalAmount;

/**
 * Thrown by {@link Durations#text} and {@link Periods#text} when the form has no text for the value: the value is a
 * {@code java.time} one, which holds more than the form spells, and it is refused rather than written as text
 * {@code parse} would refuse or read to another value. {@link #reason()} says what the form cannot spell and
 * {@link #value()} is the value refused; the message is for reading, and may change.
 */
public final class SpanTextException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** What the form cannot spell, in the order a value is judged. */
    public enum Reason {

        /** A duration whose magnitude is past 2<sup>63</sup> - 1 nanoseconds, which no text reads to. */
        MAGNITUDE,

        /** A period with days, where a period read is a number of months and has none. */
        DAYS,

        /** A period of a number of months outside {@code -2147483648} to {@code 2147483647}, which no text reads to. */
        MONTHS_RANGE
    }

    private final Reason reason;
    private final transient TemporalAmount value;

    SpanTextException(Reason reason, TemporalAmount value) {
        super(value + " has no text of the form: " + switch (reason) {
            case MAGNITUDE -> "its magnitude is past 2^63 - 1 nanoseconds";
            case DAYS -> "it has days, where the form's period is a number of months";
            case MONTHS_RANGE -> "its months are outside -2147483648 to 2147483647";
        });
        this.reason = reason;
        this.value = value;
    }

    public Reason reason() {
        return reason;
    }

    /** A {@link java.time.Duration} or a {@link java.time.Period}. */
    public TemporalAmount value() {
        return value;
    }
}
