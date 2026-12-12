package io.ltr8.internet;

/**
 * Thrown by {@link UriTemplateParser#parse} when the text is a template and the parser's options refuse it: a
 * different type from {@link UriTemplateSyntaxException} so that text not of the format and a template outside the
 * options are told apart. {@link #constraint()} names the option and {@link #template()} is the template refused; the
 * message is for reading, and may change.
 */
public final class UriTemplateConstraintException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The option that refused the template. */
    public enum Constraint {

        /** The template's {@link UriTemplate#level()} is above {@code maxLevel}. */
        MAX_LEVEL
    }

    private final Constraint constraint;
    private final transient UriTemplate template;

    UriTemplateConstraintException(Constraint constraint, int maxLevel, UriTemplate template) {
        super(Quoting.quote(template.text()) + " is a Level " + template.level() + " template, above the maximum, "
                + maxLevel);
        this.constraint = constraint;
        this.template = template;
    }

    /** The option that refused the template. */
    public Constraint constraint() {
        return constraint;
    }

    public UriTemplate template() {
        return template;
    }
}
