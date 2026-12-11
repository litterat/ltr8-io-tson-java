package io.ltr8.internet;

/**
 * Thrown by {@link IriReferenceParser#parse} when the text is a reference and the parser's options refuse it: a
 * different type from {@link IriSyntaxException} so that text not of the format and a value outside the options are
 * told apart. {@link #constraint()} names the option and {@link #iri()} is the reference refused; the message is for
 * reading, and may change.
 */
public final class IriConstraintException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The option that refused the reference, in the order a parser judges them. */
    public enum Constraint {

        /** The reference is relative, and {@code allowRelative} is false. */
        ALLOW_RELATIVE,

        /** The reference has no scheme, or one outside {@code schemes}, a list that is not empty. */
        SCHEMES,

        /** The reference has a fragment, an empty one included, and {@code allowFragment} is false. */
        ALLOW_FRAGMENT
    }

    private final Constraint constraint;
    private final transient Iri iri;

    IriConstraintException(Constraint constraint, Iri iri) {
        super(AddressGrammar.quote(iri.text()) + switch (constraint) {
            case ALLOW_RELATIVE -> " is a relative reference, and a scheme is required";
            case SCHEMES -> iri.isRelative() ? " has no scheme, and one of a list is required"
                    : " has a scheme outside the list admitted";
            case ALLOW_FRAGMENT -> " has a fragment, which is refused";
        });
        this.constraint = constraint;
        this.iri = iri;
    }

    /** The option that refused the reference. */
    public Constraint constraint() {
        return constraint;
    }

    public Iri iri() {
        return iri;
    }
}
