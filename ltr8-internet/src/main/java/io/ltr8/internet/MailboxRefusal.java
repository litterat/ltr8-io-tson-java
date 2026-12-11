package io.ltr8.internet;

import io.ltr8.internet.MailboxSyntaxException.Reason;

/**
 * Answers a parse's refusal of a mailbox, given as arguments and not as an exception: what a parse calls in place of
 * throwing, so that the caller decides what a refusal is. It returns the parse's result or throws: the caller's own
 * exception, the value the parse would have made, or a replacement. What it returns is not judged again.
 *
 * <p>It receives the sequence and the range the parse was given, so that a function capturing nothing serves every
 * call and nothing is allocated for a refusal it handles. The sequence must not be retained past the call; read from
 * octets, it is the octets, each the character of its value, and an index counts octets. A mailbox parser's options
 * only widen what it reads, so a refusal is always of the text.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface MailboxRefusal<T> {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not a mailbox under the parser's options.
     *
     * @param reason what was wrong, as {@link MailboxSyntaxException#reason()} says it
     * @param index where, as {@link MailboxSyntaxException#index()} says it: into {@code text}, or -1 where the
     *              reason names no index
     * @return the parse's result
     */
    T syntax(CharSequence text, int from, int to, Reason reason, int index);

    /**
     * The refusal {@code parse} uses: it throws the {@link MailboxSyntaxException} {@code parse} throws, with its
     * reason, index and message, and returns nothing, so it serves a parse of any value.
     */
    @SuppressWarnings("unchecked")
    static <T> MailboxRefusal<T> throwing() {
        return (MailboxRefusal<T>) ThrowingRefusal.MAILBOX;
    }
}
