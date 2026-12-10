package io.ltr8.datetime;

import java.time.temporal.TemporalAccessor;

/**
 * Thrown by {@link Dates#text}, {@link Times#text} and {@link DateTimes#text} when RFC 3339 has no text for the
 * value: the value is a {@code java.time} one, which holds more than the form spells, and it is refused rather than
 * written as text {@code parse} would refuse or read to another value. {@link #reason()} says which part the form
 * cannot spell and {@link #value()} is the value refused; the message is for reading, and may change.
 */
public final class DateTimeTextException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** What the form cannot spell, in the order a value is judged. */
    public enum Reason {

        /** A year outside {@code 0000} to {@code 9999}, RFC 3339's four digits. */
        YEAR,

        /** An offset with a seconds component, where RFC 3339's offset is hours and minutes. */
        OFFSET_SECONDS
    }

    private final Reason reason;
    private final transient TemporalAccessor value;

    DateTimeTextException(Reason reason, TemporalAccessor value) {
        super(value + " has no RFC 3339 text: " + switch (reason) {
            case YEAR -> "its year is outside 0000 to 9999";
            case OFFSET_SECONDS -> "its offset has seconds, where the form's offset is hours and minutes";
        });
        this.reason = reason;
        this.value = value;
    }

    public Reason reason() {
        return reason;
    }

    /** A {@link java.time.LocalDate}, an {@link java.time.OffsetTime} or an {@link java.time.OffsetDateTime}. */
    public TemporalAccessor value() {
        return value;
    }
}
