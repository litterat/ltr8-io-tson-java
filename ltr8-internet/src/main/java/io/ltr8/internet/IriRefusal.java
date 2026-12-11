package io.ltr8.internet;

import io.ltr8.internet.IriConstraintException.Constraint;
import io.ltr8.internet.IriSyntaxException.Reason;

/**
 * Answers a parse's refusal of a reference, given as arguments and not as an exception: what a parse calls in place
 * of throwing, so that the caller decides what a refusal is. Each method returns the parse's result or throws: the
 * caller's own exception, the value the parse would have made, or a replacement. What it returns is not judged again.
 *
 * <p>Each method receives the sequence and the range the parse was given, so that a function capturing nothing serves
 * every call and nothing is allocated for a refusal it handles. The sequence must not be retained past the call; read
 * from octets, it is the octets, each the character of its value, and an index counts octets.
 * {@link IriSyntaxException#detail} words a refusal as the exception would. A parser with no option set refuses no
 * reference, so its refusal can be a lambda of {@link #syntax} alone.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface IriRefusal<T> {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not a reference under the parser's grammar.
     *
     * @param reason what was wrong, as {@link IriSyntaxException#reason()} says it
     * @param index where, as {@link IriSyntaxException#index()} says it: into {@code text}
     * @return the parse's result
     */
    T syntax(CharSequence text, int from, int to, Reason reason, int index);

    /**
     * Answers a reference the parser's options refuse: the text over {@code [from, to)} of {@code text} is one, whose
     * scheme ends at {@code schemeEnd}, -1 where it has none, as {@link IriValue#of} receives it, and it breaks
     * {@code constraint}, the first option in judging order it breaks. Unless overridden, throws the
     * {@link IriConstraintException} {@code parse} throws.
     *
     * @return the parse's result
     */
    default T constraint(CharSequence text, int from, int to, Constraint constraint, int schemeEnd) {
        return IriRefusal.<T>throwing(Iri.Grammar.IRI).constraint(text, from, to, constraint, schemeEnd);
    }

    /**
     * The refusal {@code parse} uses under {@code grammar}: it throws an {@link IriSyntaxException} for text that is
     * not a reference and an {@link IriConstraintException} for one the options refuse, each with the reason, index,
     * constraint, reference and message {@code parse} gives, and returns nothing, so it serves a parse of any value.
     * The grammar words the refusal, and a refusal of one grammar is no refusal of the other.
     *
     * @throws NullPointerException if {@code grammar} is null
     */
    @SuppressWarnings("unchecked")
    static <T> IriRefusal<T> throwing(Iri.Grammar grammar) {
        return (IriRefusal<T>) (switch (grammar) {
            case URI -> ThrowingRefusal.URI;
            case IRI -> ThrowingRefusal.IRI;
        });
    }
}
