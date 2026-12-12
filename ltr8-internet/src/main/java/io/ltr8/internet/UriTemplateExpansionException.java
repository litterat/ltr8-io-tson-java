package io.ltr8.internet;

/**
 * Thrown when a {@link UriTemplate} cannot be expanded with the values given: the whole expansion is refused, and no
 * part of it is returned. {@link #reason()} and {@link #index()} say what was wrong and where in the template, and are
 * the same in every port of this library; the message is for reading, and may change.
 */
public final class UriTemplateExpansionException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** What could not be expanded. */
    public enum Reason {

        /**
         * A varspec with a prefix modifier names a list or an associative array, to which RFC 6570 §2.4.1 says a
         * prefix does not apply.
         */
        PREFIX_OF_COMPOSITE,

        /** The text a varspec expands holds a surrogate standing alone, which no UTF-8 octets encode. */
        NOT_UNICODE
    }

    private final Reason reason;
    private final int index;

    UriTemplateExpansionException(Reason reason, int index, String template, String variable) {
        super(Quoting.quote(template) + " cannot expand " + Quoting.quote(variable) + " at index " + index + ": "
                + switch (reason) {
                    case PREFIX_OF_COMPOSITE -> "its value is a list or an associative array, and a prefix applies "
                            + "to a string alone (RFC 6570 §2.4.1)";
                    case NOT_UNICODE -> "its value holds a surrogate standing alone, which is no Unicode character";
                });
        this.reason = reason;
        this.index = index;
    }

    /** Why the expansion was refused. */
    public Reason reason() {
        return reason;
    }

    /** The index in the template's text of the varspec whose value was refused: its name's first character. */
    public int index() {
        return index;
    }
}
