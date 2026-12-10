package io.ltr8.http;

/**
 * Thrown when text is not a {@link MediaType}. {@link #reason()} and {@link #index()} say what was wrong and where,
 * and are the same in every port of this library; {@link #detail()} and the message are for reading, and may change.
 *
 * <p><b>The order a media type is judged in</b>, which decides the reason where text breaks two rules: the
 * {@code /}; then {@code MEDIA_RANGE}; then the type, then the subtype, each by its length before its characters;
 * then the parameters from the left, each wholly before the next.
 *
 * <p>An index counts UTF-16 units into {@link #text()}.
 */
public final class MediaTypeSyntaxException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** What was wrong with the text, with the index each reports. */
    public enum Reason {

        /** The text holds no {@code /}, and a media type is a type and a subtype; the index is -1. */
        NO_SLASH,

        /**
         * The type or the subtype is {@code *}: a media range, {@code Accept}'s pattern over media types; the index
         * is the first {@code *}.
         */
        MEDIA_RANGE,

        /**
         * The type, the text before the {@code /}, is empty or longer than RFC 6838 §4.2's 127 characters; the index
         * is 0.
         */
        TYPE_LENGTH,

        /**
         * The type holds a character RFC 6838 §4.2's {@code restricted-name} may not hold where it stands: a first
         * that is not a letter or digit, or another that is not one of {@code restricted-name-chars}; the index is
         * that character.
         */
        TYPE_CHARACTER,

        /**
         * The subtype, from the {@code /} to the first {@code ;}, space, tab or the end, is empty or longer than 127
         * characters; the index is where the subtype begins, after the {@code /}.
         */
        SUBTYPE_LENGTH,

        /** The subtype holds a character a {@code restricted-name} may not hold where it stands; the index is it. */
        SUBTYPE_CHARACTER,

        /** The text ends in a space or tab; the index is the first of the whitespace that ends it. */
        TRAILING_WHITESPACE,

        /**
         * A character other than {@code ;} after the subtype or a parameter, where a {@code ;} or the end belongs;
         * the index is that character.
         */
        SEPARATOR,

        /**
         * A parameter is not a token name followed by {@code =}; the index is the first character after the name's
         * token characters, the text's length where the text ends there.
         */
        PARAMETER_NAME,

        /** A quoted parameter value has no closing {@code "}; the index is the opening {@code "}. */
        UNCLOSED_QUOTE,

        /**
         * A {@code \} in a quoted parameter value is not followed by a tab, space or visible ASCII character, all
         * RFC 9110 §5.6.4's {@code quoted-pair} escapes; the index is the {@code \}.
         */
        QUOTED_PAIR,

        /**
         * A quoted parameter value holds a character RFC 9110 §5.6.4's {@code qdtext} does not admit, without
         * {@code obs-text}; the index is that character.
         */
        QUOTED_CHARACTER,

        /**
         * A parameter's {@code =} is followed by neither a quoted value nor a token character; the index is the
         * character after the {@code =}, the text's length where the text ends there.
         */
        NO_VALUE,

        /**
         * A parameter's name, without case, is one an earlier parameter has; the index is the later name's first
         * character.
         */
        DUPLICATE_PARAMETER
    }

    private final Reason reason;
    private final int index;
    private final String text;
    private final String detail;

    MediaTypeSyntaxException(Reason reason, int index, String detail, String text) {
        super("'" + text + "' " + detail);
        this.reason = reason;
        this.index = index;
        this.text = text;
        this.detail = detail;
    }

    /** Why the text was refused. */
    public Reason reason() {
        return reason;
    }

    /** The index, from 0, the {@link Reason} names, or -1 where it names none. */
    public int index() {
        return index;
    }

    /** The text that failed to parse. */
    public String text() {
        return text;
    }

    /**
     * What is wrong, for a person, as a predicate on the text that does not quote it, so a caller can lead with its
     * own subject: {@code "is a media range, Accept's pattern over media types, and not a media type"}. Its words may
     * change; it is not the contract and not a format to parse.
     */
    public String detail() {
        return detail;
    }
}
