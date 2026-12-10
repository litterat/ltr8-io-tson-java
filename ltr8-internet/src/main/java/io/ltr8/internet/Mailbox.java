package io.ltr8.internet;

import io.ltr8.internet.MailboxSyntaxException.Reason;
import java.util.Optional;

/**
 * A mailbox, {@code local-part "@" domain}, read as RFC 5322 §3.4.1's {@code addr-spec} with each side its §3.2.3
 * {@code dot-atom-text}:
 *
 * <pre>
 * mailbox       = dot-atom-text "@" dot-atom-text
 * dot-atom-text = 1*atext *("." 1*atext)
 * atext         = ALPHA / DIGIT / "!" / "#" / "$" / "%" / "&amp;" / "'" / "*" / "+" / "-" / "/" / "=" / "?" /
 *                 "^" / "_" / "`" / "{" / "|" / "}" / "~"
 * </pre>
 *
 * <p>{@code ALPHA} and {@code DIGIT} are US-ASCII's. Nothing else is read: no quoted-string local part, domain
 * literal, comment or folding white space, none of RFC 5322 §4.4's obsolete forms, and no character beyond US-ASCII.
 * The domain is {@code dot-atom-text} and is not judged as a host name: a label may begin or end with any {@code
 * atext} character, a hyphen among them, and no length is applied to either side or to the whole.
 *
 * <p>A mailbox is its text as written, and two are equal exactly when their texts are: the local part is
 * case-sensitive (RFC 5321 §2.4), and the domain, read as {@code dot-atom-text}, is not interpreted here.
 *
 * <p>Text is any {@link CharSequence}, taken whole or as a range {@code [from, to)}, and read by {@code charAt}
 * within the range. {@code isValid} copies nothing; a parse copies the range once, into the value it returns, and a
 * refusal copies it only to build the exception. It must not change during a call, and nothing retains it after the
 * call returns.
 */
public final class Mailbox {

    private static final long ATEXT_LOW = mask(0);
    private static final long ATEXT_HIGH = mask(64);

    private final String text;
    private final int at;

    private Mailbox(String text, int at) {
        this.text = text;
        this.at = at;
    }

    /**
     * The mailbox {@code text} holds.
     *
     * @throws MailboxSyntaxException if it is not a mailbox
     * @throws NullPointerException if {@code text} is null
     */
    public static Mailbox parse(CharSequence text) {
        return parse(text, 0, AddressGrammar.length(text));
    }

    /**
     * The mailbox {@code text} holds over {@code [from, to)}.
     *
     * @throws MailboxSyntaxException if it is not a mailbox
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static Mailbox parse(CharSequence text, int from, int to) {
        long scanned = scan(text, from, to);
        if (scanned < 0) {
            throw new MailboxSyntaxException(Reason.values()[AddressGrammar.reason(scanned & Long.MAX_VALUE)],
                    AddressGrammar.index(scanned), text, from, to);
        }
        return of(text, from, to, (int) scanned);
    }

    /**
     * The mailbox {@code text} holds, or empty if it is not one.
     *
     * @throws NullPointerException if {@code text} is null
     */
    public static Optional<Mailbox> tryParse(CharSequence text) {
        return tryParse(text, 0, AddressGrammar.length(text));
    }

    /**
     * The mailbox {@code text} holds over {@code [from, to)}, or empty if it is not one.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static Optional<Mailbox> tryParse(CharSequence text, int from, int to) {
        long scanned = scan(text, from, to);
        return scanned < 0 ? Optional.empty() : Optional.of(of(text, from, to, (int) scanned));
    }

    /**
     * Whether {@code text} is a mailbox; allocates nothing.
     *
     * @throws NullPointerException if {@code text} is null
     */
    public static boolean isValid(CharSequence text) {
        return isValid(text, 0, AddressGrammar.length(text));
    }

    /**
     * Whether {@code text} over {@code [from, to)} is a mailbox; allocates nothing.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static boolean isValid(CharSequence text, int from, int to) {
        return scan(text, from, to) >= 0;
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

    private static Mailbox of(CharSequence text, int from, int to, int at) {
        String written = from == 0 && to == text.length() ? text.toString() : text.subSequence(from, to).toString();
        return new Mailbox(written, at - from);
    }

    /**
     * The index of the {@code @}, or the refusal packed as {@link AddressGrammar#refusal} with the sign bit set, so
     * that a negative answer is a refusal. The text is read once from the left and refused at its first fault.
     */
    private static long scan(CharSequence text, int from, int to) {
        AddressGrammar.checkRange(text, from, to);
        int at = -1;
        boolean inAtom = false;
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            if (isAtext(c)) {
                inAtom = true;
            } else if (c == '.') {
                if (!inAtom) {
                    return refusal(Reason.EMPTY_ATOM, i);
                }
                inAtom = false;
            } else if (c == '@') {
                if (at >= 0) {
                    return refusal(Reason.SECOND_AT, i);
                }
                if (i == from) {
                    return refusal(Reason.EMPTY_LOCAL_PART, i);
                }
                if (!inAtom) {
                    return refusal(Reason.EMPTY_ATOM, i);
                }
                at = i;
                inAtom = false;
            } else {
                return refusal(Reason.CHARACTER, i);
            }
        }
        if (at < 0) {
            return refusal(Reason.MISSING_AT, to);
        }
        if (at == to - 1) {
            return refusal(Reason.EMPTY_DOMAIN, to);
        }
        return inAtom ? at : refusal(Reason.EMPTY_ATOM, to);
    }

    private static long refusal(Reason reason, int index) {
        return Long.MIN_VALUE | AddressGrammar.refusal(reason.ordinal(), index);
    }

    private static boolean isAtext(char c) {
        return c < 64 ? (ATEXT_LOW >>> c & 1) != 0 : c < 128 && (ATEXT_HIGH >>> (c - 64) & 1) != 0;
    }

    /** RFC 5322 §3.2.3's {@code atext} among the 64 characters from {@code base}, one bit each. */
    private static long mask(int base) {
        String atext = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!#$%&'*+-/=?^_`{|}~";
        long mask = 0;
        for (int i = 0; i < atext.length(); i++) {
            int c = atext.charAt(i) - base;
            if (c >= 0 && c < 64) {
                mask |= 1L << c;
            }
        }
        return mask;
    }
}
