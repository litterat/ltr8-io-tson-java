package io.ltr8.internet;

import io.ltr8.internet.CidrConstraintException.Constraint;
import io.ltr8.internet.CidrSyntaxException.Reason;

/**
 * Answers a parse's refusal of an IPv4 network, given as arguments and not as an exception: what a parse calls in
 * place of throwing, so that the caller decides what a refusal is. Each method returns the parse's result or throws:
 * the caller's own exception, the value the parse would have made, or a replacement. What it returns is not judged
 * again.
 *
 * <p>Each method receives the sequence and the range the parse was given, so that a function capturing nothing serves
 * every call and nothing is allocated for a refusal it handles. The sequence must not be retained past the call.
 * {@link #throwing()} is the refusal {@code parse} uses.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface CidrInet4NetworkRefusal<T> {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not an IPv4 network.
     *
     * @param reason what was wrong, as {@link CidrSyntaxException#reason()} says it
     * @param index where, as {@link CidrSyntaxException#index()} says it: into {@code text}
     * @return the parse's result
     */
    T syntax(CharSequence text, int from, int to, Reason reason, int index);

    /**
     * Answers a network the parser refuses, its host bits included: the text over {@code [from, to)} of {@code text}
     * names the network, as {@link CidrInet4NetworkValue#of} receives it, and it breaks {@code constraint}, the first
     * in judging order it breaks. Unless overridden, throws the {@link CidrConstraintException} {@link #throwing()}
     * throws.
     *
     * @return the parse's result
     */
    default T constraint(CharSequence text, int from, int to, Constraint constraint, int address, int prefixLength) {
        return CidrInet4NetworkRefusal.<T>throwing().constraint(text, from, to, constraint, address, prefixLength);
    }

    /**
     * The refusal {@link CidrNetworkParser#parse(CharSequence)} uses: it throws a {@link CidrSyntaxException} for text
     * that is not a network and a {@link CidrConstraintException} for one refused, each with the reason, index, cause,
     * constraint, network and message {@code parse} gives, and returns nothing, so it serves a parse of any value.
     */
    @SuppressWarnings("unchecked")
    static <T> CidrInet4NetworkRefusal<T> throwing() {
        return (CidrInet4NetworkRefusal<T>) ThrowingRefusal.CIDR4;
    }
}
