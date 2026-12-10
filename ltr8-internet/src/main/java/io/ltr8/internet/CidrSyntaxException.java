package io.ltr8.internet;

/**
 * Thrown when text is not a CIDR network of the family asked for: an address, a {@code /} and a prefix length.
 * {@link #reason()} and {@link #index()} say what was wrong and where, and are the same in every port of this
 * library; the message is for reading, and may change.
 *
 * <p>The parts are judged in the order the reasons are declared: the {@code /}, the prefix length after it, then the
 * address before it. So a prefix length longer than the family's address is reported as that whatever the address
 * holds, and a caller that treats an over-long prefix as a value out of range, rather than as text not of the
 * format, needs no second look.
 */
public final class CidrSyntaxException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** What was wrong with the text. */
    public enum Reason {

        /** The text does not hold exactly one {@code /}; the index is the second, or the text's end. */
        SLASH,

        /**
         * What follows the {@code /} is not one to three decimal digits without a leading zero; the index is the
         * first character that cannot continue one, or the text's end where nothing follows.
         */
        PREFIX_LENGTH,

        /**
         * The prefix length is well-formed and above the family's width, 32 or 128; the index is its first digit,
         * so the prefix length is the text from there to the end.
         */
        PREFIX_ABOVE_WIDTH,

        /**
         * What precedes the {@code /} is not an address of the family; the index is the address's own, and the
         * {@linkplain #getCause() cause} is the {@link InternetAddressSyntaxException} saying why.
         */
        ADDRESS
    }

    private final Reason reason;
    private final int index;

    CidrSyntaxException(AddressFamily family, long refusal, CharSequence text, int from, int to) {
        this(family, AddressGrammar.cidrReason(refusal), AddressGrammar.index(refusal), text, from, to,
                AddressGrammar.cidrReason(refusal) != Reason.ADDRESS ? null
                        : new InternetAddressSyntaxException(family,
                                InternetAddressSyntaxException.Reason.values()[AddressGrammar.addressReason(refusal)],
                                AddressGrammar.index(refusal), text, from, AddressGrammar.slash(text, from, to)));
    }

    private CidrSyntaxException(AddressFamily family, Reason reason, int index, CharSequence text, int from, int to,
            InternetAddressSyntaxException cause) {
        super("not an " + family.label + " network: " + message(reason) + " at index " + index + " in "
                + AddressGrammar.quote(text, from, to), cause);
        this.reason = reason;
        this.index = index;
    }

    private static String message(Reason reason) {
        return switch (reason) {
            case SLASH -> "expected exactly one '/'";
            case PREFIX_LENGTH -> "expected a prefix length of one to three digits, no leading zero";
            case PREFIX_ABOVE_WIDTH -> "the prefix length is longer than the address";
            case ADDRESS -> "the address is not one";
        };
    }

    /** Why the text was refused. */
    public Reason reason() {
        return reason;
    }

    /**
     * The index, from 0, the {@link Reason} names. It counts UTF-16 units: the address is judged after the prefix
     * length, so a character before a prefix length's index may be outside ASCII. The text is the range read, and the
     * index counts from the start of the sequence given, so a ranged parse's index is into the caller's own buffer
     * and the text's end is the range's.
     */
    public int index() {
        return index;
    }
}
