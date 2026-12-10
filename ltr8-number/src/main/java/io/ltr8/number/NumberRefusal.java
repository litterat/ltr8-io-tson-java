package io.ltr8.number;

import io.ltr8.number.NumberConstraintException.Constraint;
import io.ltr8.number.NumberSyntaxException.Reason;

/**
 * Answers a read's refusal, given as arguments and not as an exception: what a read of {@link NumberParser} calls in
 * place of throwing, so that the caller decides what a refusal is. Each method returns the read's result or throws:
 * the caller's own exception, or a value standing for the refused one. What it returns is not judged again.
 *
 * <p>Each method receives the sequence and the range the read was given, so a function capturing nothing serves every
 * call and nothing is allocated for a refusal it answers with a value it holds. The sequence must not be retained past
 * the call. A {@code long} or {@code double} read unboxes what it returns: a {@code Long} or {@code Double} held in a
 * field costs nothing, and a literal is boxed by the function, not the read ({@code Long.valueOf} caches -128 to 127).
 * {@link #constraint} throws what the whole-text reads throw unless it is overridden, so that a caller of a parser with
 * no constraint set writes one lambda.
 *
 * @param <T> the value the read returns
 */
@FunctionalInterface
public interface NumberRefusal<T> {

    /**
     * Answers {@code [begin, end)} of {@code text}, which the read cannot take, for {@code reason}.
     *
     * @param index the index into {@code text}, not into the range, that {@code reason} names:
     *        {@link NumberSyntaxException#index()}
     * @return the read's result
     */
    T syntax(CharSequence text, int begin, int end, Reason reason, int index);

    /**
     * Answers {@code [begin, end)} of {@code text}, a number its target holds, whose value breaks {@code constraint},
     * the first option in judging order it breaks.
     *
     * @return the read's result
     * @throws NumberConstraintException unless overridden, as the whole-text reads throw it
     */
    default T constraint(CharSequence text, int begin, int end, Constraint constraint) {
        throw new NumberConstraintException(constraint, text, begin, end);
    }

    /**
     * The refusal the whole-text reads use: it throws a {@link NumberSyntaxException} for a text the read cannot take
     * and a {@link NumberConstraintException} for a value the options refuse, each with the reason, index, constraint
     * and message they give, and returns nothing, so it serves a read of any type.
     */
    @SuppressWarnings("unchecked")
    static <T> NumberRefusal<T> throwing() {
        return (NumberRefusal<T>) ThrowingRefusal.INSTANCE;
    }
}
