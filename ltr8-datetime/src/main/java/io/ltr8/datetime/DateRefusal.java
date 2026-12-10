package io.ltr8.datetime;

import io.ltr8.datetime.DateConstraintException.Constraint;
import io.ltr8.datetime.DateTimeSyntaxException.Reason;

/**
 * Answers a parse's refusal of a date, given as arguments and not as an exception: what a parse calls in place of
 * throwing, so that the caller decides what a refusal is. Each method returns the parse's result or throws: the
 * caller's own exception, the value the parse would have made, or a replacement. What it returns is not judged again.
 *
 * <p>Each method receives the sequence and the range the parse was given, so that a function capturing nothing
 * serves every call and nothing is allocated for a refusal it handles. The sequence must not be retained past the
 * call. {@link #throwing()} is the refusal {@code parse} uses.
 *
 * <p>A parser with no option set refuses no date, so its refusal can be a lambda of {@link #syntax} alone,
 * {@link #constraint} keeping its default.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface DateRefusal<T> {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not a {@code full-date}.
     * {@link #detail} words it.
     *
     * @param reason what was wrong, as {@link DateTimeSyntaxException#reason()} says it
     * @param index where, as {@link DateTimeSyntaxException#index()} says it: into {@code text}, not into the range
     * @return the parse's result
     */
    T syntax(CharSequence text, int from, int to, Reason reason, int index);

    /**
     * Answers a date {@code parser}'s options refuse: the text over {@code [from, to)} of {@code text} is the date
     * {@code year}-{@code month}-{@code day}, as {@link DateValue#of} receives it, and it breaks {@code constraint},
     * the first option in judging order it breaks.
     *
     * @return the parse's result
     * @throws DateConstraintException unless overridden, as {@code parse} throws it
     */
    default T constraint(CharSequence text, int from, int to, DateParser parser, Constraint constraint, int year,
            int month, int day) {
        return DateRefusal.<T>throwing().constraint(text, from, to, parser, constraint, year, month, day);
    }

    /**
     * The refusal {@link DateParser#parse(CharSequence)} uses: it throws a {@link DateTimeSyntaxException} for text
     * that is not a date and a {@link DateConstraintException} for one the options refuse, each with the reason,
     * index, constraint, date and message {@code parse} gives, and returns nothing, so it serves a parse of any value.
     */
    @SuppressWarnings("unchecked")
    static <T> DateRefusal<T> throwing() {
        return (DateRefusal<T>) ThrowingRefusals.DATE;
    }

    /**
     * What is wrong with text over {@code [from, to)} of {@code text} that a parse refused for {@code reason} at
     * {@code index}, as {@link DateTimeSyntaxException#detail()} words it: a predicate on the text that does not
     * quote it, {@code "has day 30, outside 01 to 28 in 2023-02"}.
     */
    static String detail(CharSequence text, int from, int to, Reason reason, int index) {
        return DateTimeGrammar.detail(DateTimeGrammar::date, text, from, to, reason, index);
    }
}
