package io.ltr8.number;

/**
 * Thrown by a read of {@link NumberParser}, and by {@link NumberRefusal#constraint} unless a caller overrides it, when
 * the text is a number its target holds and the parser's options refuse its value: a different type from
 * {@link NumberSyntaxException} so that a text the read cannot take and a value outside the options are told apart.
 * {@link #constraint()} names the option; the message is for reading, and may change.
 */
public final class NumberConstraintException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The option that refused the value, in the order a parser judges them. */
    public enum Constraint {

        /** The value is less than {@code min}. */
        MIN,

        /** The value is not greater than {@code exclusiveMin}. */
        EXCLUSIVE_MIN,

        /** The value is greater than {@code max}. */
        MAX,

        /** The value is not less than {@code exclusiveMax}. */
        EXCLUSIVE_MAX,

        /** The value is not an integer multiple of {@code multipleOf}. */
        MULTIPLE_OF
    }

    private final Constraint constraint;

    NumberConstraintException(Constraint constraint, CharSequence text, int begin, int end) {
        super("\"" + NumberSyntaxException.quote(text, begin, end) + "\" " + switch (constraint) {
            case MIN -> "is less than min";
            case EXCLUSIVE_MIN -> "is not greater than exclusiveMin";
            case MAX -> "is greater than max";
            case EXCLUSIVE_MAX -> "is not less than exclusiveMax";
            case MULTIPLE_OF -> "is not a multiple of multipleOf";
        });
        this.constraint = constraint;
    }

    /** The option that refused the value. */
    public Constraint constraint() {
        return constraint;
    }
}
