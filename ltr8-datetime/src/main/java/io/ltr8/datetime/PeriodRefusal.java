package io.ltr8.datetime;

import io.ltr8.datetime.PeriodConstraintException.Constraint;
import io.ltr8.datetime.SpanSyntaxException.Reason;

/**
 * Answers a parse's refusal of a period, given as arguments and not as an exception, as {@link DateRefusal} answers
 * a date's: each method returns the parse's result or throws, receives the sequence and the range the parse was
 * given, and must not retain the sequence past the call. {@link #throwing()} is the refusal {@code parse} uses.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface PeriodRefusal<T> {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not a period. {@link #detail} words it.
     *
     * @param reason what was wrong, as {@link SpanSyntaxException#reason()} says it
     * @param index where, as {@link SpanSyntaxException#index()} says it: into {@code text}, not into the range
     * @return the parse's result
     */
    T syntax(CharSequence text, int from, int to, Reason reason, int index);

    /**
     * Answers a period {@code parser}'s options refuse: the text over {@code [from, to)} of {@code text} is the
     * period of {@code months}, as {@link PeriodValue#of} receives it, and it breaks {@code constraint}, the first
     * option in judging order it breaks.
     *
     * @return the parse's result
     * @throws PeriodConstraintException unless overridden, as {@code parse} throws it
     */
    default T constraint(CharSequence text, int from, int to, PeriodParser parser, Constraint constraint, int months) {
        return PeriodRefusal.<T>throwing().constraint(text, from, to, parser, constraint, months);
    }

    /**
     * The refusal {@link PeriodParser#parse(CharSequence)} uses: it throws a {@link SpanSyntaxException} for text
     * that is not a period and a {@link PeriodConstraintException} for one the options refuse, each with the reason,
     * index, constraint, period and message {@code parse} gives, and returns nothing, so it serves a parse of any
     * value.
     */
    @SuppressWarnings("unchecked")
    static <T> PeriodRefusal<T> throwing() {
        return (PeriodRefusal<T>) ThrowingRefusals.PERIOD;
    }

    /**
     * What is wrong with text over {@code [from, to)} of {@code text} that a parse refused for {@code reason} at
     * {@code index}, as {@link SpanSyntaxException#detail()} words it.
     */
    static String detail(CharSequence text, int from, int to, Reason reason, int index) {
        return SpanGrammar.detail(false, text, from, to, reason, index);
    }
}
