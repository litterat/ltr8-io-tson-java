package io.ltr8.net;

/**
 * Thrown when text is not RFC 9542's EUI-48 text form. {@link #reason()} and {@link #index()} say what was wrong and
 * where, and are the same in every port of this library; the message is for reading, and may change.
 *
 * <p>Each character up to the 17th is judged from the left before the length, so a refusal is the first character
 * out of place, or the length where every one up to the 17th is as the form requires.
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
         * Where a separator belongs, the text's 3rd, 6th, 9th, 12th or 15th character: as the 3rd a character other
         * than {@code :} or {@code -}, and after it a character other than the 3rd. The index is that character.
         */
        SEPARATOR,

        /**
         * Every character up to the 17th is as the form requires, and there are fewer than 17 or more; the index is
         * the text's end where it is shorter, and its 18th character where it is longer.
         */
        LENGTH
    }

    private final Reason reason;
    private final int index;

    MacAddressSyntaxException(Reason reason, int index, CharSequence text, int from, int to) {
        super("not an EUI-48 address: " + switch (reason) {
            case DIGIT -> "expected a hexadecimal digit";
            case SEPARATOR -> "expected the separator";
            case LENGTH -> "expected 17 characters";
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
