package io.ltr8.internet;

import java.util.Optional;

/**
 * A mailbox, {@code local-part "@" domain}: by default RFC 5321 §4.1.2's {@code Mailbox} with a {@code Dot-string}
 * local part, which {@link MailboxParser} reads and whose options widen:
 *
 * <pre>
 * mailbox       = dot-atom-text "@" host-name
 * dot-atom-text = 1*atext *("." 1*atext)
 * atext         = ALPHA / DIGIT / "!" / "#" / "$" / "%" / "&amp;" / "'" / "*" / "+" / "-" / "/" / "=" / "?" /
 *                 "^" / "_" / "`" / "{" / "|" / "}" / "~"
 * </pre>
 *
 * <p>{@code ALPHA} and {@code DIGIT} are US-ASCII's, the local part is at most 64 octets, and the domain is a host
 * name as {@link HostName} reads one, its labels written in ASCII. Nothing else is read under any option: no
 * quoted-string local part, address literal, comment or folding white space, and none of RFC 5322 §4.4's obsolete
 * forms.
 *
 * <p>A mailbox is its text as written, and two are equal exactly when their texts are: the local part is
 * case-sensitive (RFC 5321 §2.4), and the domain is not folded here.
 *
 * <p>Text is any {@link CharSequence}, taken whole or as a range {@code [from, to)}, and read by {@code charAt}
 * within the range. {@code isValid} copies nothing; a parse copies the range once, into the value it returns, and a
 * refusal copies it only to build the exception. It must not change during a call, and nothing retains it after the
 * call returns.
 */
public final class Mailbox {

    /** The value function of {@link MailboxParser#parse(CharSequence)}, which a read builds directly. */
    static final MailboxValue<Mailbox> NEW = Mailbox::of;

    private final String text;
    private final int at;

    private Mailbox(String text, int at) {
        this.text = text;
        this.at = at;
    }

    /**
     * The mailbox {@code text} holds, as {@link MailboxParser#SMTP} reads it.
     *
     * @throws MailboxSyntaxException if it is not a mailbox
     * @throws NullPointerException if {@code text} is null
     */
    public static Mailbox parse(CharSequence text) {
        return MailboxParser.SMTP.parse(text);
    }

    /**
     * The mailbox {@code text} holds over {@code [from, to)}, as {@link MailboxParser#SMTP} reads it.
     *
     * @throws MailboxSyntaxException if it is not a mailbox
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static Mailbox parse(CharSequence text, int from, int to) {
        return MailboxParser.SMTP.parse(text, from, to);
    }

    /** The mailbox {@code text} holds, or empty if it is not one. */
    public static Optional<Mailbox> tryParse(CharSequence text) {
        return MailboxParser.SMTP.tryParse(text);
    }

    /** The mailbox {@code text} holds over {@code [from, to)}, or empty if it is not one. */
    public static Optional<Mailbox> tryParse(CharSequence text, int from, int to) {
        return MailboxParser.SMTP.tryParse(text, from, to);
    }

    /** Whether {@code text} is a mailbox; allocates nothing. */
    public static boolean isValid(CharSequence text) {
        return MailboxParser.SMTP.isValid(text);
    }

    /** Whether {@code text} over {@code [from, to)} is a mailbox; allocates nothing. */
    public static boolean isValid(CharSequence text, int from, int to) {
        return MailboxParser.SMTP.isValid(text, from, to);
    }

    /** A builder of a parser whose options widen what a mailbox may be. */
    public static MailboxParser.Builder parser() {
        return new MailboxParser.Builder();
    }

    /**
     * The value function that builds a {@code Mailbox}, for a parse that builds one beside its own refusal: a parse
     * given it builds the mailbox it has read, and called directly it reads its range again, with every option set,
     * and throws an {@link IllegalArgumentException} where that is no mailbox with its {@code @} where given.
     */
    public static MailboxValue<Mailbox> value() {
        return NEW;
    }

    private static Mailbox of(CharSequence text, int from, int to, int at) {
        Object source = Octets.source(text);
        if (MailboxParser.scan(source, from, to, true, true) != at) {
            throw new IllegalArgumentException(AddressGrammar.quote(Octets.string(source, from, to)) + " is not a "
                    + "mailbox with its '@' at index " + at);
        }
        return build(source, from, to, at);
    }

    /** The value of a mailbox a parse admitted, its {@code @} at {@code at}. */
    static Mailbox build(Object text, int from, int to, int at) {
        String written = Octets.string(text, from, to);
        return new Mailbox(written, text instanceof byte[] && written.length() != to - from
                ? Octets.string(text, from, at).length() : at - from);
    }

    /** The text before the {@code @}, as written; taken from the mailbox's text on each call. */
    public String localPart() {
        return text.substring(0, at);
    }

    /** The text after the {@code @}, as written; taken from the mailbox's text on each call. */
    public String domain() {
        return text.substring(at + 1);
    }

    /** The mailbox as written. */
    @Override
    public String toString() {
        return text;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Mailbox mailbox && text.equals(mailbox.text);
    }

    @Override
    public int hashCode() {
        return text.hashCode();
    }
}
