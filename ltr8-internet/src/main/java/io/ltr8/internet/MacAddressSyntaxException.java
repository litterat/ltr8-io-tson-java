package io.ltr8.internet;

/**
 * Thrown when text is not the EUI-48 or EUI-64 text form {@link MacAddress} reads. {@link #reason()} and
 * {@link #index()} say what was wrong and where, and are the same in every port of this library; the message is for
 * reading, and may change.
 *
 * <p>Each character up to the form's length, 17 for EUI-48 and 23 for EUI-64, is judged from the left before the
 * length, so a refusal is the first character out of place, or the length where every one up to the form's length is
 * as the form requires.
 */
public final class MacAddressSyntaxException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** What was wrong with the text. */
    public enum Reason {

        /**
         * A character other than {@code 0}-{@code 9}, {@code a}-{@code f} or {@code A}-{@code F} where a hexadecimal
         * digit belongs; a digit of any other script is refused as this. The index is that character.
         */
        DIGIT,

        /**
         * Where a separator belongs, every third character of the text: as the 3rd a character other than {@code :}
         * or {@code -}, and after it a character other than the 3rd. The index is that character.
         */
        SEPARATOR,

        /**
         * Every character up to the form's length is as the form requires, and there are fewer or more; the index is
         * the text's end where it is shorter, and the character after the form's length where it is longer.
         */
        LENGTH
    }

    private final Reason reason;
    private final int index;

    MacAddressSyntaxException(Reason reason, int index, int octets, CharSequence text, int from, int to) {
        super("not an EUI-" + octets * 8 + " address: " + switch (reason) {
            case DIGIT -> "expected a hexadecimal digit";
            case SEPARATOR -> "expected the separator";
            case LENGTH -> "expected " + length(octets) + " characters";
        } + " at index " + index + " in " + AddressGrammar.quote(text, from, to));
        this.reason = reason;
        this.index = index;
    }

    static int length(int octets) {
        return octets * 3 - 1;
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
