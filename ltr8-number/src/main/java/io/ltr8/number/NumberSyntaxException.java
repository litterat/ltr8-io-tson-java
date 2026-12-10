package io.ltr8.number;

/**
 * Thrown by a {@code parse} of {@link NumberGrammar}, and by {@link NumberRefusal#throwing()} in any read of
 * {@link NumberParser} given it, when a text is not of the grammar's form or names a value the read's target does not
 * hold. {@link #reason()} and {@link #index()} say what was wrong and where, and are the same in every port of this
 * library; the message is for reading, and may change.
 *
 * <p>An index counts from the start of the sequence given, so where a range of it was read the index is into the
 * caller's own buffer. Every character of the text before it is ASCII, so its offset into the text is the same counted
 * in UTF-16 units, in code points or in UTF-8 octets.
 */
public final class NumberSyntaxException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The characters of the text a message quotes at most. */
    private static final int QUOTED = 40;

    /** What was wrong with the text: the first two of its form, the other three of its value. */
    public enum Reason {

        /**
         * A character no text of the form continues with: every character before it is as the grammar requires, and
         * this one is not, so a construct whose switch is off is refused here at its first character. The index is
         * that character.
         */
        CHARACTER,

        /**
         * The text ends before its form is complete, every character of it as the grammar requires: an empty text,
         * {@code -}, {@code 1.}, {@code 1e+}, {@code 0x}. The index is the end of the text, one past its last
         * character.
         */
        END,

        /**
         * A decimal, written with a point or an exponent, read as an integer: refused unless the parser allows an
         * integral decimal, and then where its value is not an integer ({@code 1.5}, {@code 1e-1}). The index is the
         * point, or the exponent's {@code e} where there is no point.
         */
        DECIMAL,

        /**
         * A special value, {@code .nan} or an infinity, read to a target that has none: a {@code long}, a
         * {@code BigInteger} or a {@code BigDecimal}. The index is the number's first character.
         */
        SPECIAL_VALUE,

        /**
         * A value the target does not hold: outside a {@code long}'s range, a value that rounds to an infinity as a
         * {@code double}, an integer beyond what a {@code BigInteger} holds, or a decimal whose scale is beyond
         * an {@code int}, as a {@code BigDecimal} holds one. The index is the number's first character.
         */
        RANGE
    }

    private final Reason reason;
    private final int index;

    NumberSyntaxException(Reason reason, int index, CharSequence text, int begin, int end) {
        super(message(reason, index, text, begin, end));
        this.reason = reason;
        this.index = index;
    }

    /** Why the text was refused. */
    public Reason reason() {
        return reason;
    }

    /** The index, from 0, the {@link Reason} names. */
    public int index() {
        return index;
    }

    private static String message(Reason reason, int index, CharSequence text, int begin, int end) {
        String quoted = "\"" + quote(text, begin, end) + "\"";
        return switch (reason) {
            case CHARACTER -> quoted + " has a character out of place at index " + index;
            case END -> quoted + " ends at index " + index + " before its form is complete";
            case DECIMAL -> quoted + " is written as a decimal, at index " + index + ", where an integer is read";
            case SPECIAL_VALUE -> quoted + " is a special value, which the target does not hold";
            case RANGE -> quoted + " is outside the range the target holds";
        };
    }

    /**
     * The first {@link #QUOTED} characters of {@code [begin, end)}, each outside printable ASCII escaped, so that no
     * text can break, forge or reorder a line of a log the message is written to.
     */
    private static String quote(CharSequence text, int begin, int end) {
        int stop = end - begin > QUOTED ? begin + QUOTED : end;
        StringBuilder out = new StringBuilder(stop - begin + 3);
        for (int i = begin; i < stop; i++) {
            char c = text.charAt(i);
            if (c >= 0x20 && c <= 0x7E && c != '"' && c != '\\') {
                out.append(c);
            } else {
                out.append(String.format("\\u%04X", (int) c));
            }
        }
        if (stop < end) {
            out.append("...");
        }
        return out.toString();
    }
}
