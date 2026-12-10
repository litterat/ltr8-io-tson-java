package io.ltr8.internet;

/**
 * Thrown when text is not a {@link Mailbox}. {@link #reason()} and {@link #index()} say what was wrong and where, and
 * are the same in every port of this library; the message is for reading, and may change.
 *
 * <p>The text is judged from the left and refused at its first fault: a character that cannot continue the mailbox,
 * or the text's end where it cannot end. Where the text ends with no {@code @}, the refusal is {@link
 * Reason#MISSING_AT}, whatever the last character.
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

        /** An {@code @} after the first; the index is that {@code @}. */
        SECOND_AT,

        /** The text begins with the {@code @}; the index is that {@code @}. */
        EMPTY_LOCAL_PART,

        /** The text ends with the {@code @}; the index is the text's end. */
        EMPTY_DOMAIN,

        /**
         * A dot that begins a side, follows a dot, or ends a side: an atom with no character. The index is where the
         * atom's first character belongs, which holds the dot, the {@code @}, or is the text's end.
         */
        EMPTY_ATOM,

        /**
         * A character other than {@code atext}, {@code .} or {@code @}, any character beyond US-ASCII among them;
         * the index is that character, the first unit of a surrogate pair.
         */
        CHARACTER
    }

    private final Reason reason;
    private final int index;

    MailboxSyntaxException(Reason reason, int index, CharSequence text, int from, int to) {
        super("not a mailbox: " + switch (reason) {
            case MISSING_AT -> "expected '@'";
            case SECOND_AT -> "expected one '@'";
            case EMPTY_LOCAL_PART -> "expected a local part before '@'";
            case EMPTY_DOMAIN -> "expected a domain after '@'";
            case EMPTY_ATOM -> "expected an atom";
            case CHARACTER -> "expected an atext character, '.' or '@'";
        } + " at index " + index + " in " + AddressGrammar.quote(text, from, to));
        this.reason = reason;
        this.index = index;
    }

    /** Why the text was refused. */
    public Reason reason() {
        return reason;
    }

    /**
     * The index, from 0, the {@link Reason} names. The text is the range read, and the index counts from the start of
     * the sequence given, so a ranged parse's index is into the caller's own buffer and the text's end is the range's.
     * Every character of the text before the index is ASCII, so its offset into the text is the same counted in
     * UTF-16 units, code points or UTF-8 octets.
     */
    public int index() {
        return index;
    }
}
