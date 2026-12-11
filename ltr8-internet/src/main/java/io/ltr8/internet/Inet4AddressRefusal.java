package io.ltr8.internet;

import io.ltr8.internet.InternetAddressConstraintException.Constraint;
import io.ltr8.internet.InternetAddressSyntaxException.Reason;

/**
 * Answers a parse's refusal of an IPv4 address, given as arguments and not as an exception: what a parse calls in
 * place of throwing, so that the caller decides what a refusal is. Each method returns the parse's result or throws:
 * the caller's own exception, the value the parse would have made, or a replacement. What it returns is not judged
 * again.
 *
 * <p>Each method receives the sequence and the range the parse was given, so that a function capturing nothing serves
 * every call and nothing is allocated for a refusal it handles. The sequence must not be retained past the call.
 * {@link #throwing()} is the refusal {@code parse} uses; a parser with no option set refuses no address, so its
 * refusal can be a lambda of {@link #syntax} alone.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface Inet4AddressRefusal<T> {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not an IPv4 address.
     *
     * @param reason what was wrong, as {@link InternetAddressSyntaxException#reason()} says it
     * @param index where, as {@link InternetAddressSyntaxException#index()} says it: into {@code text}
     * @return the parse's result
     */
    T syntax(CharSequence text, int from, int to, Reason reason, int index);

    /**
     * Answers an address the parser's options refuse: the text over {@code [from, to)} of {@code text} names the
     * address, as {@link Inet4AddressValue#of} receives it, and it breaks {@code constraint}, the first option in
     * judging order it breaks. Unless overridden, throws the {@link InternetAddressConstraintException}
     * {@link #throwing()} throws.
     *
     * @return the parse's result
     */
    default T constraint(CharSequence text, int from, int to, Constraint constraint, int address) {
        return Inet4AddressRefusal.<T>throwing().constraint(text, from, to, constraint, address);
    }

    /**
     * The refusal {@link InternetAddressParser#parse(CharSequence)} uses: it throws an
     * {@link InternetAddressSyntaxException} for text that is not an address and an
     * {@link InternetAddressConstraintException} for one the options refuse, each with the reason, index, constraint,
     * address and message {@code parse} gives, and returns nothing, so it serves a parse of any value.
     */
    @SuppressWarnings("unchecked")
    static <T> Inet4AddressRefusal<T> throwing() {
        return (Inet4AddressRefusal<T>) ThrowingRefusal.INET4;
    }
}
