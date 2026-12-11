package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;

/**
 * Answers a refusal of a parse into the caller's array, given as arguments and not as an exception: what the parse
 * calls in place of throwing, so that the caller decides what a refusal is. Each method returns the parse's result
 * or throws: the caller's own exception, or an index the caller reads as refused, such as -1. What it returns is not
 * judged again.
 *
 * <p>Each method receives the sequence and the range the parse was given, so that a function capturing nothing
 * serves every call and nothing is allocated for a refusal it handles. The sequence must not be retained past the
 * call. {@link #constraint} throws what {@link BytesParser#parse(CharSequence)} throws unless it is overridden, so
 * that a caller of a parser with no option set writes one lambda. {@link #throwing()} is the refusal whose
 * exceptions are those {@code parse} throws.
 */
@FunctionalInterface
public interface BytesRefusal {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not of {@code encoding}.
     *
     * @param reason what was wrong, as {@link BytesSyntaxException#reason()} says it
     * @param index where, as {@link BytesSyntaxException#index()} says it: into {@code text}, not into the range
     * @return the parse's result
     */
    int syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index);

    /**
     * Answers text that {@link java.util.Base64} judged and refused, as {@link Reason#DECODER} says: {@code refused}
     * is the JDK's exception, which {@code parse} makes its exception's cause. Unless overridden, it is
     * {@link #syntax} of {@link Reason#DECODER} at index -1.
     *
     * @return the parse's result
     */
    default int decoder(CharSequence text, int from, int to, BytesEncoding encoding,
            IllegalArgumentException refused) {
        return syntax(text, from, to, encoding, Reason.DECODER, -1);
    }

    /**
     * Answers octets the parser's options refuse: the text over {@code [from, to)} of {@code text} is of its
     * encoding and holds {@code count} octets, which break {@code constraint}, whose option is {@code limit}: the
     * first option in judging order they break. Nothing is written to the caller's array first; a refusal that
     * accepts the octets reads them through the encoding's own parse.
     *
     * @return the parse's result
     * @throws BytesConstraintException unless overridden, as {@code parse} throws it
     */
    default int constraint(CharSequence text, int from, int to, Constraint constraint, int count, long limit) {
        throw new BytesConstraintException(constraint, count, limit);
    }

    /**
     * The refusal that throws a {@link BytesSyntaxException} for text not of the encoding and a
     * {@link BytesConstraintException} for octets the options refuse, each with the reason, index, cause, constraint,
     * count and message {@link BytesParser#parse(CharSequence)} gives, and returns nothing.
     */
    static BytesRefusal throwing() {
        return ThrowingRefusal.INSTANCE;
    }
}
