package io.ltr8.tson.http;

import io.ltr8.http.AcceptSyntaxException;
import io.ltr8.http.MediaTypeSyntaxException;
import io.ltr8.unicode.units.Quote;
import java.util.Locale;

/**
 * A text {@code ltr8-http} refuses as a media type or a media range, in TSON's words: the character by its code
 * point, and the part or the parameter it stands in. The library's refusal holds a reason and an index and nothing of
 * the text, so a length, a parameter's name and a weight are read back from the text at the index.
 */
final class MediaTypeDiagnostics {

    private MediaTypeDiagnostics() {
    }

    /**
     * What is wrong with {@code text} over {@code [from, to)}, refused with {@code reason} at {@code index}, as a
     * predicate on the text that does not quote it.
     */
    public static String detail(CharSequence text, int from, int to, MediaTypeSyntaxException.Reason reason,
                                int index) {
        return switch (reason) {
            case NO_SLASH -> "has no '/', and a media type is a type and a subtype";
            case MEDIA_RANGE -> "is a media range, Accept's pattern over media types, and not a media type";
            case TYPE_LENGTH -> length("type", Character.codePointCount(text, from, slash(text, from, to)));
            case TYPE_CHARACTER -> character("type", codePoint(text, index, to), index == from);
            case SUBTYPE_LENGTH -> length("subtype", Character.codePointCount(text, index, subtypeEnd(text, index, to)));
            case SUBTYPE_CHARACTER -> character("subtype", codePoint(text, index, to),
                    index == slash(text, from, to) + 1);
            case TRAILING_WHITESPACE -> "ends in whitespace";
            case SEPARATOR -> "has " + Quote.of(Character.toString(codePoint(text, index, to))) + " where ';' or the "
                    + "end belongs";
            case PARAMETER_NAME -> "has a parameter that is not a token name, '=', and a value";
            case UNCLOSED_QUOTE -> "has a quoted parameter value with no closing '\"'";
            case QUOTED_PAIR -> "has a '\\' escaping nothing it may escape";
            case QUOTED_CHARACTER -> "holds U+%04X in a quoted parameter value, where it may not stand"
                    .formatted(codePoint(text, index, to));
            case NO_VALUE -> "has the parameter " + Quote.of(fold(text, tokenStart(text, from, index - 1), index - 1))
                    + " with no value";
            case DUPLICATE_PARAMETER -> "has the parameter " + Quote.of(fold(text, index, tokenEnd(text, index, to)))
                    + " twice, and parameters are a map";
            // A minor version of the library may add a reason, and a consumer may resolve one newer than this.
            default -> "is refused as " + reason + " at index " + (index - from);
        };
    }

    /**
     * What is wrong with {@code text} over {@code [from, to)}, refused as a media range with {@code reason} at
     * {@code index}, in the words of a media type's refusal where the two share a reason.
     */
    public static String detail(CharSequence text, int from, int to, AcceptSyntaxException.Reason reason,
                                int index) {
        // The library has no reason for a comma: it is refused for whatever a comma cannot be where it stands, or
        // for the length of the name it runs into, and wherever it stands it is what ends an element of Accept.
        if (endsAnElement(text, to, reason, index)) {
            return "has ',', and a media range is one element of an Accept list, not the list";
        }
        return switch (reason) {
            case NO_SLASH -> "has no '/', and a media range is */*, type/* or type/subtype";
            case TYPE_LENGTH -> detail(text, from, to, MediaTypeSyntaxException.Reason.TYPE_LENGTH, index);
            case TYPE_CHARACTER -> index == from && slash(text, from, to) == from + 1 && text.charAt(from) == '*'
                    ? "has the type '*' before a subtype that is not '*', and only */* has a wildcard type"
                    : detail(text, from, to, MediaTypeSyntaxException.Reason.TYPE_CHARACTER, index);
            case SUBTYPE_LENGTH -> detail(text, from, to, MediaTypeSyntaxException.Reason.SUBTYPE_LENGTH, index);
            case SUBTYPE_CHARACTER -> detail(text, from, to, MediaTypeSyntaxException.Reason.SUBTYPE_CHARACTER, index);
            case TRAILING_WHITESPACE -> detail(text, from, to, MediaTypeSyntaxException.Reason.TRAILING_WHITESPACE,
                    index);
            case SEPARATOR -> detail(text, from, to, MediaTypeSyntaxException.Reason.SEPARATOR, index);
            case PARAMETER_NAME -> detail(text, from, to, MediaTypeSyntaxException.Reason.PARAMETER_NAME, index);
            case UNCLOSED_QUOTE -> detail(text, from, to, MediaTypeSyntaxException.Reason.UNCLOSED_QUOTE, index);
            case QUOTED_PAIR -> detail(text, from, to, MediaTypeSyntaxException.Reason.QUOTED_PAIR, index);
            case QUOTED_CHARACTER -> detail(text, from, to, MediaTypeSyntaxException.Reason.QUOTED_CHARACTER, index);
            case NO_VALUE -> detail(text, from, to, MediaTypeSyntaxException.Reason.NO_VALUE, index);
            case DUPLICATE_PARAMETER -> fold(text, index, tokenEnd(text, index, to)).equals("q")
                    ? "has two weights, and 'q' is a media range's weight, not one of its parameters"
                    : detail(text, from, to, MediaTypeSyntaxException.Reason.DUPLICATE_PARAMETER, index);
            case WEIGHT -> "has the weight " + weight(text, from, to, index) + ", and a weight is 0 to 1 with up to "
                    + "three decimal places, unquoted (RFC 9110 §12.4.2)";
            // A minor version of the library may add a reason, and a consumer may resolve one newer than this.
            default -> "is refused as " + reason + " at index " + (index - from);
        };
    }

    /** Whether a {@code ,} is what {@code reason} refused: the character at {@code index}, or in the name it measures. */
    private static boolean endsAnElement(CharSequence text, int to, AcceptSyntaxException.Reason reason, int index) {
        return switch (reason) {
            case TYPE_CHARACTER, SUBTYPE_CHARACTER, SEPARATOR, PARAMETER_NAME, NO_VALUE, WEIGHT ->
                    index >= 0 && index < to && text.charAt(index) == ',';
            case TYPE_LENGTH -> holdsComma(text, index, slash(text, index, to));
            case SUBTYPE_LENGTH -> holdsComma(text, index, subtypeEnd(text, index, to));
            default -> false;
        };
    }

    private static boolean holdsComma(CharSequence text, int from, int to) {
        for (int i = Math.max(from, 0); i < to; i++) {
            if (text.charAt(i) == ',') {
                return true;
            }
        }
        return false;
    }

    /** The {@code q} parameter's value, quotes and all, about {@code index}, a character within it. */
    private static String weight(CharSequence text, int from, int to, int index) {
        int start = index;
        while (start > from && text.charAt(start - 1) != '=') {
            start--;
        }
        int end = text.charAt(start) == '"' ? quotedEnd(text, start, to) : tokenEnd(text, start, to);
        return Quote.of(text, start, end);
    }

    private static int quotedEnd(CharSequence text, int quote, int to) {
        for (int i = quote + 1; i < to; i++) {
            if (text.charAt(i) == '\\') {
                i++;
            } else if (text.charAt(i) == '"') {
                return i + 1;
            }
        }
        return to;
    }

    private static String length(String part, int length) {
        return "has a " + part + " of " + length + " characters, and a " + part + " is 1 to 127 (RFC 6838 §4.2)";
    }

    private static String character(String part, int c, boolean first) {
        return first ? "has a " + part + " beginning with " + Quote.of(Character.toString(c)) + ", and a " + part
                + " begins with a letter or digit (RFC 6838 §4.2)"
                : ("has U+%04X in its " + part + ", and a " + part + " is letters, digits and ! # $ & - ^ _ . + (RFC "
                        + "6838 §4.2)").formatted(c);
    }

    /** The character at {@code index}, a surrogate pair within the range named as the one code point it is. */
    private static int codePoint(CharSequence text, int index, int to) {
        char c = text.charAt(index);
        return Character.isHighSurrogate(c) && index + 1 < to && Character.isLowSurrogate(text.charAt(index + 1))
                ? Character.toCodePoint(c, text.charAt(index + 1)) : c;
    }

    private static int slash(CharSequence text, int from, int to) {
        int i = from;
        while (i < to && text.charAt(i) != '/') {
            i++;
        }
        return i;
    }

    private static int subtypeEnd(CharSequence text, int i, int to) {
        while (i < to && text.charAt(i) != ';' && text.charAt(i) != ' ' && text.charAt(i) != '\t') {
            i++;
        }
        return i;
    }

    private static String fold(CharSequence text, int from, int to) {
        return text.subSequence(from, to).toString().toLowerCase(Locale.ROOT);
    }

    private static int tokenStart(CharSequence text, int from, int end) {
        while (end > from && isTchar(text.charAt(end - 1))) {
            end--;
        }
        return end;
    }

    private static int tokenEnd(CharSequence text, int i, int to) {
        while (i < to && isTchar(text.charAt(i))) {
            i++;
        }
        return i;
    }

    /** RFC 9110 §5.6.2's {@code tchar}. */
    private static boolean isTchar(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || "!#$%&'*+-.^_`|~".indexOf(c) >= 0;
    }
}
