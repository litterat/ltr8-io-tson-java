package io.ltr8.http;

import io.ltr8.http.MediaTypeConstraintException.Constraint;
import io.ltr8.http.MediaTypeSyntaxException.Reason;

/**
 * Answers a parse's refusal, given as arguments and not as an exception: what a parse calls in place of throwing, so
 * that the caller decides what a refusal is. Each method returns the parse's result or throws: the caller's own
 * exception, the value the parse would have made, or a replacement. What it returns is not judged again.
 *
 * <p>Each method receives the sequence and the range the parse was given, so that a function capturing nothing
 * serves every call and nothing is allocated for a refusal it handles. The sequence must not be retained past the
 * call. {@link #constraint} throws what {@link MediaTypeParser#parse(CharSequence)} throws unless it is overridden,
 * so that a caller of a parser with no option set writes one lambda. {@link #throwing()} is the refusal
 * {@code parse} uses.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface MediaTypeRefusal<T> {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not a media type.
     * {@link MediaTypeSyntaxException#detail(CharSequence, int, int, Reason, int)} words it.
     *
     * @param reason what was wrong, as {@link MediaTypeSyntaxException#reason()} says it
     * @param index the index into {@code text}, not into the range, that {@code reason} names, or -1 where it names
     *        none
     * @return the parse's result
     */
    T syntax(CharSequence text, int from, int to, Reason reason, int index);

    /**
     * Answers a media type the parser's options refuse: the text over {@code [from, to)} of {@code text} is a media
     * type, whose components lie as {@link MediaTypeValue#of} receives them, and it breaks {@code constraint}, the
     * first option in judging order it breaks.
     *
     * @return the parse's result
     * @throws MediaTypeConstraintException unless overridden, as {@code parse} throws it
     */
    default T constraint(CharSequence text, int from, int to, Constraint constraint, int slash, int subtypeEnd) {
        throw new MediaTypeConstraintException(constraint, MediaType.of(text, from, to, slash, subtypeEnd));
    }

    /**
     * The refusal {@link MediaTypeParser#parse(CharSequence)} uses: it throws a {@link MediaTypeSyntaxException} for
     * text that is not a media type and a {@link MediaTypeConstraintException} for one the options refuse, each with
     * the reason, index, constraint, media type and message {@code parse} gives, and returns nothing, so it serves a
     * parse of any value.
     */
    @SuppressWarnings("unchecked")
    static <T> MediaTypeRefusal<T> throwing() {
        return (MediaTypeRefusal<T>) ThrowingRefusal.INSTANCE;
    }
}
