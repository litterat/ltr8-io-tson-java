package io.ltr8.internet;

import java.util.Objects;

/**
 * A {@link MailboxParser} with a value function and a refusal function bound to it once, from
 * {@link MailboxParser#reader}: each read is the parser's {@code parse} with those two functions. Immutable, and safe
 * to share between threads where the two functions are.
 *
 * @param <T> the value a read returns
 */
public final class MailboxReader<T> {

    private final MailboxParser parser;
    private final MailboxValue<T> value;
    private final MailboxRefusal<T> refusal;

    MailboxReader(MailboxParser parser, MailboxValue<T> value, MailboxRefusal<T> refusal) {
        this.parser = parser;
        this.value = Objects.requireNonNull(value, "value");
        this.refusal = Objects.requireNonNull(refusal, "refusal");
    }

    /**
     * What the value function makes of the mailbox {@code text} holds, and otherwise what the refusal function
     * answers.
     *
     * @throws NullPointerException if {@code text} is null
     */
    public T read(CharSequence text) {
        return read(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * {@link #read(CharSequence)} of the text {@code text} holds over {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public T read(CharSequence text, int from, int to) {
        return parser.read(text, from, to, value, refusal);
    }

    /**
     * {@link #read(CharSequence)} of the octets of {@code text} over {@code [from, to)}, read as
     * {@link MailboxParser#parse(byte[], int, int, MailboxValue, MailboxRefusal)} reads them.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public T read(byte[] text, int from, int to) {
        return parser.read(text, from, to, value, refusal);
    }

    public MailboxParser parser() {
        return parser;
    }
}
