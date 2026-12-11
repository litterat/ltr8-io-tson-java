package io.ltr8.internet;

/**
 * Makes the value of a mailbox a parse admits, from the range of the text it spans and the index of its {@code @}:
 * given to a parse in place of {@link Mailbox#value()}, so that the caller decides what is built.
 *
 * <p>A parse calls it once for a text it admits, and never for a text it refuses. A function that captures nothing
 * and builds nothing makes a parse that allocates nothing. The sequence must not be retained past the call; read from
 * octets, it is the octets, each the character of its value, and the indexes count octets.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface MailboxValue<T> {

    /**
     * The value of the mailbox {@code text} holds over {@code [from, to)}: its local part is {@code [from, at)} and
     * its domain {@code (at, to)}. What it returns, null included, is the parse's result.
     */
    T of(CharSequence text, int from, int to, int at);
}
