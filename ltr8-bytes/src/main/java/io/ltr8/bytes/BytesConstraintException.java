package io.ltr8.bytes;

/**
 * Thrown by {@link BytesParser#parse} when the text is of its encoding and the parser's options refuse the number of
 * octets it holds: a different type from {@link BytesSyntaxException} so that text not of the encoding and octets of
 * the wrong number are told apart. {@link #constraint()} names the option and {@link #count()} is the number refused;
 * the message is for reading, and may change.
 *
 * <p>The octets themselves are not carried: the count is judged from the text's length and padding before an octet is
 * decoded, so a refusal decodes none.
 */
public final class BytesConstraintException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The option that refused the octets, in the order a parser judges them. */
    public enum Constraint {

        /** Fewer octets than {@code minLength}. */
        MIN_LENGTH,

        /** More octets than {@code maxLength}. */
        MAX_LENGTH,

        /** Other than {@code length} octets. */
        LENGTH
    }

    private final Constraint constraint;
    private final int count;

    BytesConstraintException(Constraint constraint, int count, long limit) {
        super(count + " octets " + switch (constraint) {
            case MIN_LENGTH -> "are fewer than minLength " + limit;
            case MAX_LENGTH -> "are more than maxLength " + limit;
            case LENGTH -> "are not length " + limit;
        });
        this.constraint = constraint;
        this.count = count;
    }

    /** The option that refused the octets. */
    public Constraint constraint() {
        return constraint;
    }

    /** The number of octets the text holds. */
    public int count() {
        return count;
    }
}
