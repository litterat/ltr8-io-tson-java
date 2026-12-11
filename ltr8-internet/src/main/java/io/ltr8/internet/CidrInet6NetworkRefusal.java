package io.ltr8.internet;

import io.ltr8.internet.CidrConstraintException.Constraint;
import io.ltr8.internet.CidrSyntaxException.Reason;

/**
 * Answers a parse's refusal of an IPv6 network, as {@link CidrInet4NetworkRefusal} answers one of an IPv4 network:
 * given as arguments, returning the parse's result or throwing, nothing it returns judged again, and the sequence not
 * retained past the call. {@link #throwing()} is the refusal {@code parse} uses.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface CidrInet6NetworkRefusal<T> {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not an IPv6 network.
     *
     * @param reason what was wrong, as {@link CidrSyntaxException#reason()} says it
     * @param index where, as {@link CidrSyntaxException#index()} says it: into {@code text}
     * @return the parse's result
     */
    T syntax(CharSequence text, int from, int to, Reason reason, int index);

    /**
     * Answers a network the parser refuses, its host bits included: the text over {@code [from, to)} of {@code text}
     * names the network whose address's halves are {@code high} and {@code low} and whose prefix length is
     * {@code prefixLength}, as {@link CidrInet6NetworkValue#of} receives them, and it breaks {@code constraint}, the
     * first in judging order it breaks. Unless overridden, throws the {@link CidrConstraintException}
     * {@link #throwing()} throws.
     *
     * @return the parse's result
     */
    default T constraint(CharSequence text, int from, int to, Constraint constraint, long high, long low,
            int prefixLength) {
        return CidrInet6NetworkRefusal.<T>throwing().constraint(text, from, to, constraint, high, low, prefixLength);
    }

    /**
     * The refusal {@link CidrNetworkParser#parse(CharSequence)} uses: it throws a {@link CidrSyntaxException} for text
     * that is not a network and a {@link CidrConstraintException} for one refused, each with the reason, index, cause,
     * constraint, network and message {@code parse} gives, and returns nothing, so it serves a parse of any value.
     */
    @SuppressWarnings("unchecked")
    static <T> CidrInet6NetworkRefusal<T> throwing() {
        return (CidrInet6NetworkRefusal<T>) ThrowingRefusal.CIDR6;
    }
}
