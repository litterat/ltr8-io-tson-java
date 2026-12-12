package io.ltr8.internet;

import io.ltr8.internet.HostPortConstraintException.Constraint;
import io.ltr8.internet.HostPortSyntaxException.Reason;

/**
 * Answers a parse's refusal of a host and port, given as arguments and not as an exception: what a parse calls in
 * place of throwing, so that the caller decides what a refusal is. Each method returns the parse's result or throws:
 * the caller's own exception, the value the parse would have made, or a replacement. What it returns is not judged
 * again.
 *
 * <p>Each method receives the sequence and the range the parse was given, so that a function capturing nothing serves
 * every call and nothing is allocated for a refusal it handles. The sequence must not be retained past the call; read
 * from octets, it is the octets, each the character of its value, and the index counts octets.
 * {@link HostPortSyntaxException#detail} words a refusal as the exception would. A parser with no option set refuses
 * no host and port it reads, so its refusal can be a lambda of {@link #syntax} alone.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface HostPortRefusal<T> {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not a host and port.
     *
     * @param reason what was wrong, as {@link HostPortSyntaxException#reason()} says it
     * @param index where, as {@link HostPortSyntaxException#index()} says it: into {@code text}, or -1 where the
     *        reason names no index
     * @return the parse's result
     */
    T syntax(CharSequence text, int from, int to, Reason reason, int index);

    /**
     * Answers a host and port the parser's options refuse: the text over {@code [from, to)} of {@code text} is one,
     * and it breaks {@code constraint}. Unless overridden, throws the {@link HostPortConstraintException}
     * {@link #throwing()} throws.
     *
     * @return the parse's result
     */
    default T constraint(CharSequence text, int from, int to, Constraint constraint) {
        return HostPortRefusal.<T>throwing().constraint(text, from, to, constraint);
    }

    /**
     * The refusal {@link HostPortParser#parse(CharSequence)} uses: it throws a {@link HostPortSyntaxException} for
     * text that is not a host and port and a {@link HostPortConstraintException} for one the options refuse, each as
     * {@code parse} throws it, and returns nothing, so it serves a parse of any value.
     */
    @SuppressWarnings("unchecked")
    static <T> HostPortRefusal<T> throwing() {
        return (HostPortRefusal<T>) ThrowingRefusal.HOST_PORT;
    }
}
