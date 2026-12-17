package io.ltr8.tson.base.diagnostics;

import io.ltr8.http.MediaTypeSyntaxException;
import io.ltr8.unicode.units.Quote;
import java.util.Locale;

/**
 * A text {@code ltr8-http} refuses as a media type, in TSON's words: the character by its code point, and the part
 * or the parameter it stands in. The library's refusal holds a reason and an index and nothing of the text, so a
 * length and a parameter's name are read back from the text at the index.
 */
public final class MediaTypeDiagnostics {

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
        };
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
