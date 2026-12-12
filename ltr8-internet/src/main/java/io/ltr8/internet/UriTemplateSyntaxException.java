package io.ltr8.internet;

/**
 * Thrown when text is not a {@link UriTemplate}. {@link #reason()} and {@link #index()} say what was wrong and where,
 * and are the same in every port of this library; the message is for reading, and may change.
 *
 * <p><b>The order a template is judged in</b>: from the left, the first fault refused. An expression is found whole
 * first, from its <code>&#123;</code> to the first <code>&#125;</code> after it, so an unclosed one is refused at
 * its <code>&#123;</code> whatever it holds; then its operator, then each varspec's name and modifier, from the
 * left.
 */
public final class UriTemplateSyntaxException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** What was wrong with the text, with the index each reports. */
    public enum Reason {

        /**
         * Outside an expression, a US-ASCII character §2.1's {@code literals} does not hold: a control, a space,
         * {@code "}, {@code '}, {@code <}, {@code >}, <code>&#92;</code>, {@code ^}, {@code `}, {@code |} or a
         * <code>&#125;</code> that closes nothing. The index is that character.
         */
        LITERAL,

        /**
         * Outside an expression, a character beyond US-ASCII that is neither {@code ucschar} nor {@code iprivate}
         * (RFC 3987 §2.2), a surrogate standing alone among them; the index is that character.
         */
        NOT_UCSCHAR,

        /** A {@code %} not followed by two hexadecimal digits, in a literal or a name; the index is the {@code %}. */
        PERCENT_ENCODING,

        /** A <code>&#123;</code> with no <code>&#125;</code> after it; the index is the <code>&#123;</code>. */
        UNCLOSED_EXPRESSION,

        /**
         * An expression beginning with one of §2.2's {@code op-reserve}, {@code =}, {@code ,}, {@code !}, {@code @}
         * or {@code |}, which RFC 6570 reserves for future extension; the index is the operator.
         */
        RESERVED_OPERATOR,

        /**
         * A variable name that is empty, holds a character other than §2.3's {@code varchar} or a {@code .} between
         * two, or is followed by a character other than a modifier, {@code ,} or <code>&#125;</code>. The index is that
         * character: a {@code .} that leads, doubles or ends a name, or where the name or what follows it should
         * begin.
         */
        VARIABLE_NAME,

        /**
         * A modifier that is not §2.4's: a prefix length that is not 1 to 9999 written without a leading zero, or a
         * modifier followed by a character other than {@code ,} or <code>&#125;</code>, a second modifier among them.
         * The index is the first character that cannot continue the modifier.
         */
        MODIFIER
    }

    private final Reason reason;
    private final int index;

    UriTemplateSyntaxException(Reason reason, int index, CharSequence text, int from, int to) {
        super("not a URI template: " + switch (reason) {
            case LITERAL -> "expected a literal character or '{'";
            case NOT_UCSCHAR -> "expected ucschar or iprivate beyond US-ASCII";
            case PERCENT_ENCODING -> "expected two hexadecimal digits after '%'";
            case UNCLOSED_EXPRESSION -> "expected '}' to close the expression";
            case RESERVED_OPERATOR -> "expected an operator RFC 6570 defines, not one it reserves";
            case VARIABLE_NAME -> "expected a variable name";
            case MODIFIER -> "expected a prefix length of 1 to 9999 or '*', then ',' or '}'";
        } + " at index " + index + " in " + Quoting.quote(text, from, to));
        this.reason = reason;
        this.index = index;
    }

    /** Why the text was refused. */
    public Reason reason() {
        return reason;
    }

    /**
     * The index, from 0, the {@link Reason} names: in UTF-16 units into the sequence given, and from its start where
     * a range of it was read.
     */
    public int index() {
        return index;
    }
}
