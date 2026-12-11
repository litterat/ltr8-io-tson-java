package io.ltr8.internet;

import io.ltr8.internet.HostSyntaxException.Reason;

/**
 * Answers a parse's refusal of a host or a host name, given as arguments and not as an exception: what a parse calls
 * in place of throwing, so that the caller decides what a refusal is. Each method returns the parse's result or
 * throws: the caller's own exception, the value the parse would have made, or a replacement. What it returns is not
 * judged again.
 *
 * <p>Each method receives the sequence and the range the parse was given, so that a function capturing nothing serves
 * every call and nothing is allocated for a refusal it handles. The sequence must not be retained past the call; read
 * from octets, it is the octets, each the character of its value, and the index counts octets.
 * {@link HostSyntaxException#detail} words a refusal as the exception would. {@link #throwing()} is the refusal
 * {@link Host#parse(CharSequence)} uses. A {@link HostNameParser} takes a {@link HostNameRefusal}, which also
 * answers a name its options refuse.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface HostRefusal<T> {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not a host, or not a host name.
     *
     * @param reason what was wrong, as {@link HostSyntaxException#reason()} says it
     * @param index where, as {@link HostSyntaxException#index()} says it: into {@code text}, or -1 where the reason
     *        names no index
     * @return the parse's result
     */
    T syntax(CharSequence text, int from, int to, Reason reason, int index);

    /**
     * The refusal {@link Host#parse(CharSequence)} uses: it throws the {@link HostSyntaxException} {@code parse}
     * throws, with its reason, index, detail and message, and returns nothing, so it serves a parse of any value.
     */
    @SuppressWarnings("unchecked")
    static <T> HostRefusal<T> throwing() {
        return (HostRefusal<T>) ThrowingRefusal.HOST_NAME;
    }
}
