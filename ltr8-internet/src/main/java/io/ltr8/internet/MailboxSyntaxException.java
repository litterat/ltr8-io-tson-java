package io.ltr8.internet;

/**
 * Thrown when text is not a {@link Mailbox}. {@link #reason()} and {@link #index()} say what was wrong and where, and
 * are the same in every port of this library; the message is for reading, and may change.
 *
 * <p><b>The order a mailbox is judged in</b>, which decides the reason where text breaks two rules: the local part
 * from the left up to the first {@code @}, refused at its first fault; then {@link Reason#MISSING_AT},
 * {@link Reason#LOCAL_PART_TOO_LONG} and {@link Reason#EMPTY_DOMAIN}; then a second {@code @}; then, without
 * {@code allowInternationalized}, a character beyond US-ASCII in the domain; then the domain as a host name. Under
 * {@code allowDotAtomDomain} the whole text is read from the left, the domain as the local part is, and the two
 * length reasons do not arise.
 */
public final class MailboxSyntaxException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** What was wrong with the text. */
    public enum Reason {

        /**
         * The text ends with no {@code @}, each of its characters {@code atext} or a dot that follows an atom; the
         * index is the text's end.
         */
        MISSING_AT,

        /** An {@code @} after the first; the index is the second. */
        SECOND_AT,

        /** The text begins with the {@code @}; the index is that {@code @}. */
        EMPTY_LOCAL_PART,

        /** The text ends with the {@code @}; the index is the text's end. */
        EMPTY_DOMAIN,

        /**
         * A dot that begins the local part, follows a dot, or ends the local part -- the domain too under
         * {@code allowDotAtomDomain}: an atom with no character. The index is where the atom's first character
         * belongs, which holds the dot, the {@code @}, or is the text's end.
         */
        EMPTY_ATOM,

        /**
         * A character other than {@code atext}, {@code .} or {@code @} in the local part, or in the domain under
         * {@code allowDotAtomDomain}; or, without {@code allowInternationalized}, a character beyond US-ASCII in a
         * host-name domain. Beyond US-ASCII, {@code atext} under that option is any character but a surrogate
         * standing alone, and octets that are not well-formed UTF-8 are none. The index is that character, the first
         * unit of a surrogate pair or octet of a sequence.
         */
        CHARACTER,

        /** The local part is more than 64 octets of UTF-8 (RFC 5321 §4.5.3.1.1); the index is -1. */
        LOCAL_PART_TOO_LONG,

        /**
         * The domain is not a host name, as {@link HostName} judges one; the index is where that judgement refuses
         * it, counted as the mailbox's are.
         */
        DOMAIN,

        /**
         * The domain is a host name of more than 253 octets in its A-label form, beyond RFC 5321 §4.5.3.1.2's 255
         * with the root; the index is -1.
         */
        DOMAIN_TOO_LONG
    }

    private final Reason reason;
    private final int index;

    MailboxSyntaxException(Reason reason, int index, String text) {
        super("not a mailbox: " + switch (reason) {
            case MISSING_AT -> "expected '@'";
            case SECOND_AT -> "expected one '@'";
            case EMPTY_LOCAL_PART -> "expected a local part before '@'";
            case EMPTY_DOMAIN -> "expected a domain after '@'";
            case EMPTY_ATOM -> "expected an atom";
            case CHARACTER -> "expected an atext character, '.' or '@'";
            case LOCAL_PART_TOO_LONG -> "expected a local part of at most 64 octets";
            case DOMAIN -> "expected a host name as the domain";
            case DOMAIN_TOO_LONG -> "expected a domain of at most 253 octets";
        } + (index < 0 ? "" : " at index " + index) + " in " + AddressGrammar.quote(text));
        this.reason = reason;
        this.index = index;
    }

    /** Why the text was refused. */
    public Reason reason() {
        return reason;
    }

    /**
     * The index, from 0, the {@link Reason} names, or -1 where it names none. The text is the range read, and the
     * index counts from the start of the sequence given, so a ranged parse's index is into the caller's own buffer
     * and the text's end is the range's: in UTF-16 units into a {@code CharSequence}, and in octets into octets.
     */
    public int index() {
        return index;
    }
}
