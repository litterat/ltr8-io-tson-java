package io.ltr8.bytes;

/**
 * Thrown when text is not of the {@link BytesEncoding} it is read in. {@link #reason()} and {@link #index()} say what
 * was wrong and where, and are the same in every port of this library; the message is for reading, and may change.
 *
 * <p><b>The order a text is judged in</b>, which decides the reason where text breaks two rules, is its encoding's,
 * stated on each {@link BytesEncoding} constant: its length first in every encoding, so that a text of the wrong length
 * is refused for that whatever its characters are.
 *
 * <p>An index counts from the start of the sequence given, so where a range of it was read the index is into the
 * caller's own buffer. Every character of the text before it is ASCII, so its offset into the text is the same
 * counted in UTF-16 units, in code points or in UTF-8 octets.
 */
public final class BytesSyntaxException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The characters of the text a message quotes at most; past that, the index alone shows what is wrong. */
    private static final int QUOTED = 40;

    /** What was wrong with the text, with the index each reports. */
    public enum Reason {

        /**
         * The text's length is not a whole number of its encoding's quanta: 4 characters in base64 and base64url, 8 in
         * base32, 2 in base16. The index is -1.
         */
        LENGTH,

        /**
         * A character outside the encoding's alphabet where a character of it belongs: a space, a line break, a
         * character beyond ASCII, the other base64 alphabet's {@code +}, {@code /}, {@code -} or {@code _}, a lower-case
         * letter in base32, and a {@code =} in base32 before the run of padding that ends the text, or anywhere in
         * base16. The index is that character.
         */
        CHARACTER,

        /**
         * Padding that cannot end the text. In base64 and base64url, a {@code =} that begins a quantum, or follows its
         * first character, or follows its second without a second {@code =} after it; the index is that first
         * {@code =} of the quantum. In base32, a run of padding ending the text whose length is not 0, 1, 3, 4 or 6;
         * the index is the run's first {@code =}.
         */
        PADDING,

        /**
         * A character after the padding that ends a quantum, in base64 and base64url: the padding must end the text.
         * The index is the first character after it.
         */
        TRAILING
    }

    private final Reason reason;
    private final int index;

    BytesSyntaxException(BytesEncoding encoding, Reason reason, int index, CharSequence text, int from, int to) {
        super(message(encoding, reason, index, text, from, to));
        this.reason = reason;
        this.index = index;
    }

    /** Why the text was refused. */
    public Reason reason() {
        return reason;
    }

    /** The index, from 0, the {@link Reason} names, or -1 where it is {@link Reason#LENGTH}. */
    public int index() {
        return index;
    }

    private static String message(BytesEncoding encoding, Reason reason, int index, CharSequence text, int from,
            int to) {
        String quoted = " in \"" + quote(text, from, to) + "\"";
        return switch (reason) {
            case LENGTH -> "expected " + encoding.label + " in a multiple of " + encoding.quantum + " characters, found "
                    + (to - from) + quoted;
            case CHARACTER -> "expected a " + encoding.label + " character at index " + index + quoted;
            case PADDING -> "padding that cannot end " + encoding.label + " at index " + index + quoted;
            case TRAILING -> "expected the end of the " + encoding.label + " after its padding, found more at index "
                    + index + quoted;
        };
    }

    /**
     * The first {@link #QUOTED} characters of {@code [from, to)}, each outside printable ASCII escaped, so that no
     * text can break, forge or reorder a line of a log the message is written to.
     */
    private static String quote(CharSequence text, int from, int to) {
        int end = to - from > QUOTED ? from + QUOTED : to;
        StringBuilder out = new StringBuilder(end - from + 3);
        for (int i = from; i < end; i++) {
            char c = text.charAt(i);
            if (c >= 0x20 && c <= 0x7E && c != '"' && c != '\\') {
                out.append(c);
            } else {
                out.append(String.format("\\u%04X", (int) c));
            }
        }
        if (end < to) {
            out.append("...");
        }
        return out.toString();
    }
}
