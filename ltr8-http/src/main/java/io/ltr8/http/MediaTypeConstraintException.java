package io.ltr8.http;

/**
 * Thrown by {@link MediaTypeParser#parse}, and by {@link MediaTypeRefusal#constraint} unless a caller overrides it,
 * when the text is a media type and the parser's options refuse it: a different type from
 * {@link MediaTypeSyntaxException} so that text not of the grammar and a value outside the options are told apart.
 * {@link #constraint()} names the option and {@link #mediaType()} is the media type refused; the message is for
 * reading, and may change.
 */
public final class MediaTypeConstraintException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The option that refused the media type, in the order a parser judges them. */
    public enum Constraint {

        /** The media type has parameters, and {@code allowParameters} is false. */
        ALLOW_PARAMETERS,

        /** The media type's type is not one {@code types} lists. */
        TYPES,

        /** The media type's subtype neither is nor ends {@code +} and a suffix {@code suffixes} lists. */
        SUFFIXES
    }

    private final Constraint constraint;
    private final transient MediaType mediaType;

    MediaTypeConstraintException(Constraint constraint, MediaType mediaType) {
        super(Quoting.quote(mediaType.toString()) + " " + switch (constraint) {
            case ALLOW_PARAMETERS -> "carries parameters, which are not admitted";
            case TYPES -> "has the type " + Quoting.quote(mediaType.type()) + ", which is not admitted";
            case SUFFIXES -> "has the subtype " + Quoting.quote(mediaType.subtype()) + ", which neither is nor ends with an "
                    + "admitted suffix";
        });
        this.constraint = constraint;
        this.mediaType = mediaType;
    }

    /** The option that refused the media type. */
    public Constraint constraint() {
        return constraint;
    }

    public MediaType mediaType() {
        return mediaType;
    }
}
