package io.ltr8.datetime;

import io.ltr8.datetime.DateTimeConstraintException.Constraint;
import io.ltr8.datetime.DateTimeSyntaxException.Reason;

/**
 * Answers a parse's refusal of a date-time, given as arguments and not as an exception, as {@link DateRefusal}
 * answers a date's: each method returns the parse's result or throws, receives the sequence and the range the parse
 * was given, and must not retain the sequence past the call. {@link #throwing()} is the refusal {@code parse} uses.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface DateTimeRefusal<T> {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not a {@code date-time}. {@link #detail} words it.
     *
     * @param reason what was wrong, as {@link DateTimeSyntaxException#reason()} says it
     * @param index where, as {@link DateTimeSyntaxException#index()} says it: into {@code text}, not into the range
     * @return the parse's result
     */
    T syntax(CharSequence text, int from, int to, Reason reason, int index);

    /**
     * Answers a date-time {@code parser}'s options refuse: the text over {@code [from, to)} of {@code text} is the
     * date-time the fields state, as {@link DateTimeValue#of} receives them, and it breaks {@code constraint}, the
     * first option in judging order it breaks.
     *
     * @return the parse's result
     * @throws DateTimeConstraintException unless overridden, as {@code parse} throws it
     */
    default T constraint(CharSequence text, int from, int to, DateTimeParser parser, Constraint constraint, int year,
            int month, int day, int hour, int minute, int second, int nano, int offsetSeconds,
            boolean unknownOffset) {
        return DateTimeRefusal.<T>throwing().constraint(text, from, to, parser, constraint, year, month, day, hour,
                minute, second, nano, offsetSeconds, unknownOffset);
    }

    /**
     * The refusal {@link DateTimeParser#parse(CharSequence)} uses: it throws a {@link DateTimeSyntaxException} for
     * text that is not a date-time and a {@link DateTimeConstraintException} for one the options refuse, each with
     * the reason, index, constraint, date-time and message {@code parse} gives, and returns nothing, so it serves a
     * parse of any value.
     */
    @SuppressWarnings("unchecked")
    static <T> DateTimeRefusal<T> throwing() {
        return (DateTimeRefusal<T>) ThrowingRefusals.DATE_TIME;
    }

    /**
     * What is wrong with text over {@code [from, to)} of {@code text} that a parse refused for {@code reason} at
     * {@code index}, as {@link DateTimeSyntaxException#detail()} words it.
     */
    static String detail(CharSequence text, int from, int to, Reason reason, int index) {
        return DateTimeGrammar.detail(DateTimeGrammar::dateTime, text, from, to, reason, index);
    }
}
