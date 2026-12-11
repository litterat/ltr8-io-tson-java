package io.ltr8.internet;

import io.ltr8.internet.InternetAddressConstraintException.Constraint;
import io.ltr8.internet.InternetAddressSyntaxException.Reason;

/**
 * Answers a parse's refusal of an IPv6 address, as {@link Inet4AddressRefusal} answers one of an IPv4 address: given
 * as arguments, returning the parse's result or throwing, nothing it returns judged again, and the sequence not
 * retained past the call. {@link #throwing()} is the refusal {@code parse} uses.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface Inet6AddressRefusal<T> {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not an IPv6 address.
     *
     * @param reason what was wrong, as {@link InternetAddressSyntaxException#reason()} says it
     * @param index where, as {@link InternetAddressSyntaxException#index()} says it: into {@code text}
     * @return the parse's result
     */
    T syntax(CharSequence text, int from, int to, Reason reason, int index);

    /**
     * Answers an address the parser's options refuse: the text over {@code [from, to)} of {@code text} names the
     * address whose halves are {@code high} and {@code low}, as {@link Inet6AddressValue#of} receives them, and it
     * breaks {@code constraint}, the first option in judging order it breaks. Unless overridden, throws the
     * {@link InternetAddressConstraintException} {@link #throwing()} throws.
     *
     * @return the parse's result
     */
    default T constraint(CharSequence text, int from, int to, Constraint constraint, long high, long low) {
        return Inet6AddressRefusal.<T>throwing().constraint(text, from, to, constraint, high, low);
    }

    /**
     * The refusal {@link InternetAddressParser#parse(CharSequence)} uses: it throws an
     * {@link InternetAddressSyntaxException} for text that is not an address and an
     * {@link InternetAddressConstraintException} for one the options refuse, each with the reason, index, constraint,
     * address and message {@code parse} gives, and returns nothing, so it serves a parse of any value.
     */
    @SuppressWarnings("unchecked")
    static <T> Inet6AddressRefusal<T> throwing() {
        return (Inet6AddressRefusal<T>) ThrowingRefusal.INET6;
    }
}
