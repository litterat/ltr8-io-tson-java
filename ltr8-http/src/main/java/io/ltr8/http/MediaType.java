package io.ltr8.http;

import io.ltr8.http.MediaTypeSyntaxException.Reason;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

/**
 * A media type (RFC 6838) with its parameters (RFC 9110 §8.3.1): {@code text/html;charset=utf-8}. The value is the
 * type, the subtype and a map of parameters, so every spelling of one is one value.
 *
 * <p><b>Equality is the RFCs'.</b> The type, subtype and parameter names compare without ASCII case; parameters are a
 * map, so their order carries no meaning and a repeated name is refused; a quoted value equals its token form. A
 * parameter value keeps its case, except {@code charset}'s, which folds (RFC 9110 §8.3.2) -- and only
 * {@code charset}'s, a closed list, since which other registrations fold their values is the registry's to say and
 * not a rule a processor can hold.
 *
 * <p><b>The grammar.</b> The type and subtype are RFC 6838 §4.2's {@code restricted-name}: at most 127 characters,
 * the first a letter or digit. Parameters are RFC 9110's: {@code ;} with optional whitespace around it, a token name,
 * {@code =}, and a token or quoted-string value. Nothing beyond US-ASCII. A media range ({@code text/*}) is
 * {@code Accept}'s syntax for a pattern over media types, and not one.
 *
 * <p>{@link #toString()} is the canonical text: lowercase names, the {@code charset} value folded, parameters sorted
 * by name with each value a token where it is one and a quoted-string otherwise, joined by {@code ;} with no
 * whitespace.
 *
 * <p>{@link #tryParse} and {@link #isValid} answer the judgement {@link #parse} makes, building no exception;
 * {@link #parser()} builds a {@link MediaTypeParser}, which may also refuse a media type its options do not admit.
 *
 * <p>Text is any {@link CharSequence}, read as the {@code String} it converts to: a {@code String} is not copied, and
 * any other sequence once. It must not change during a call, and nothing retains it after the call returns.
 */
public final class MediaType {

    /** RFC 6838 §4.2's longest {@code restricted-name}. */
    private static final int MAX_NAME = 127;

    private final String type;
    private final String subtype;
    private final Map<String, String> parameters;

    private MediaType(String type, String subtype, Map<String, String> parameters) {
        this.type = type;
        this.subtype = subtype;
        this.parameters = Collections.unmodifiableMap(parameters);
    }

    /**
     * The media type {@code text} spells.
     *
     * @throws MediaTypeSyntaxException if it is not a media type
     * @throws NullPointerException if {@code text} is null
     */
    public static MediaType parse(CharSequence text) {
        String written = Objects.requireNonNull(text, "text").toString();
        Object judged = judge(written);
        if (judged instanceof MediaTypeRefusal refusal) {
            throw refusal.exception(written);
        }
        return (MediaType) judged;
    }

    public static Optional<MediaType> tryParse(CharSequence text) {
        return judge(Objects.requireNonNull(text, "text").toString()) instanceof MediaType type ? Optional.of(type)
                : Optional.empty();
    }

    public static boolean isValid(CharSequence text) {
        return judge(Objects.requireNonNull(text, "text").toString()) instanceof MediaType;
    }

    /** A builder of a parser of media types that may refuse parameters, or a type or suffix not listed. */
    public static MediaTypeParser.Builder parser() {
        return new MediaTypeParser.Builder();
    }

    /** The media type {@code text} spells, or the {@link MediaTypeRefusal} of it: the one judgement every form shares. */
    static Object judge(String text) {
        int slash = text.indexOf('/');
        if (slash < 0) {
            return new MediaTypeRefusal(Reason.NO_SLASH, -1, "has no '/', and a media type is a type and a subtype");
        }
        int end = slash + 1;
        while (end < text.length() && text.charAt(end) != ';' && text.charAt(end) != ' '
                && text.charAt(end) != '\t') {
            end++;
        }
        String type = text.substring(0, slash);
        String subtype = text.substring(slash + 1, end);
        if (type.equals("*") || subtype.equals("*")) {
            return new MediaTypeRefusal(Reason.MEDIA_RANGE, type.equals("*") ? 0 : slash + 1, "is a media range, "
                    + "Accept's pattern over media types, and not a media type");
        }
        MediaTypeRefusal refusal = nameRefusal("type", type, 0, Reason.TYPE_LENGTH, Reason.TYPE_CHARACTER);
        if (refusal == null) {
            refusal = nameRefusal("subtype", subtype, slash + 1, Reason.SUBTYPE_LENGTH, Reason.SUBTYPE_CHARACTER);
        }
        if (refusal != null) {
            return refusal;
        }
        Map<String, String> parameters = new TreeMap<>();
        int i = end;
        while (i < text.length()) {
            int whitespace = i;
            i = skipWhitespace(text, i);
            if (i == text.length()) {
                return new MediaTypeRefusal(Reason.TRAILING_WHITESPACE, whitespace, "ends in whitespace");
            }
            if (text.charAt(i) != ';') {
                return new MediaTypeRefusal(Reason.SEPARATOR, i, "has '" + text.charAt(i) + "' where ';' or the end "
                        + "belongs");
            }
            i = skipWhitespace(text, i + 1);
            if (i == text.length() || text.charAt(i) == ';') {
                continue;
            }
            int nameStart = i;
            int nameEnd = i;
            while (nameEnd < text.length() && isTchar(text.charAt(nameEnd))) {
                nameEnd++;
            }
            String name = text.substring(i, nameEnd).toLowerCase(Locale.ROOT);
            if (name.isEmpty() || nameEnd == text.length() || text.charAt(nameEnd) != '=') {
                return new MediaTypeRefusal(Reason.PARAMETER_NAME, nameEnd, "has a parameter that is not a token "
                        + "name, '=', and a value");
            }
            int valueStart = nameEnd + 1;
            String value;
            if (valueStart < text.length() && text.charAt(valueStart) == '"') {
                StringBuilder quoted = new StringBuilder();
                int j = valueStart + 1;
                while (true) {
                    if (j >= text.length()) {
                        return new MediaTypeRefusal(Reason.UNCLOSED_QUOTE, valueStart, "has a quoted parameter value "
                                + "with no closing '\"'");
                    }
                    char c = text.charAt(j);
                    if (c == '"') {
                        break;
                    }
                    if (c == '\\') {
                        if (j + 1 >= text.length() || !isQuotedPairChar(text.charAt(j + 1))) {
                            return new MediaTypeRefusal(Reason.QUOTED_PAIR, j, "has a '\\' escaping nothing it may "
                                    + "escape");
                        }
                        quoted.append(text.charAt(j + 1));
                        j += 2;
                        continue;
                    }
                    if (!isQdtext(c)) {
                        return new MediaTypeRefusal(Reason.QUOTED_CHARACTER, j, ("holds U+%04X in a quoted parameter "
                                + "value, where it may not stand").formatted((int) c));
                    }
                    quoted.append(c);
                    j++;
                }
                value = quoted.toString();
                i = j + 1;
            } else {
                int valueEnd = valueStart;
                while (valueEnd < text.length() && isTchar(text.charAt(valueEnd))) {
                    valueEnd++;
                }
                if (valueEnd == valueStart) {
                    return new MediaTypeRefusal(Reason.NO_VALUE, valueStart, "has the parameter '" + name + "' with "
                            + "no value");
                }
                value = text.substring(valueStart, valueEnd);
                i = valueEnd;
            }
            if (name.equals("charset")) {
                value = value.toLowerCase(Locale.ROOT);
            }
            if (parameters.putIfAbsent(name, value) != null) {
                return new MediaTypeRefusal(Reason.DUPLICATE_PARAMETER, nameStart, "has the parameter '" + name
                        + "' twice, and parameters are a map");
            }
        }
        return new MediaType(type.toLowerCase(Locale.ROOT), subtype.toLowerCase(Locale.ROOT), parameters);
    }

    /** The top-level type, lowercase: {@code text} in {@code text/html}. */
    public String type() {
        return type;
    }

    /** The subtype, lowercase: {@code ld+json} in {@code application/ld+json}. */
    public String subtype() {
        return subtype;
    }

    /** RFC 6839's structured suffix, the subtype's text after its last {@code +}: {@code json} in {@code ld+json}. */
    public Optional<String> suffix() {
        int plus = subtype.lastIndexOf('+');
        return plus < 0 ? Optional.empty() : Optional.of(subtype.substring(plus + 1));
    }

    /** The parameters, names lowercase and sorted, values as read, {@code charset}'s folded. */
    public Map<String, String> parameters() {
        return parameters;
    }

    /** Two media types are equal when type, subtype and parameter map are, however each was spelled. */
    @Override
    public boolean equals(Object other) {
        return other instanceof MediaType that && type.equals(that.type) && subtype.equals(that.subtype)
                && parameters.equals(that.parameters);
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, subtype, parameters);
    }

    /** The canonical text. */
    @Override
    public String toString() {
        StringBuilder text = new StringBuilder(type).append('/').append(subtype);
        parameters.forEach((name, value) -> {
            text.append(';').append(name).append('=');
            if (!value.isEmpty() && value.chars().allMatch(c -> isTchar((char) c))) {
                text.append(value);
            } else {
                text.append('"');
                for (int i = 0; i < value.length(); i++) {
                    char c = value.charAt(i);
                    if (c == '"' || c == '\\') {
                        text.append('\\');
                    }
                    text.append(c);
                }
                text.append('"');
            }
        });
        return text.toString();
    }

    /**
     * Whether {@code name} is RFC 6838 §4.2's {@code restricted-name}: 1 to 127 characters, the first an ASCII letter
     * or digit and each other a letter, a digit or one of {@code ! # $ & - ^ _ . +}. A type and a subtype are each
     * one, and so is a structured syntax suffix, which {@link MediaTypeParser.Builder#suffixes} also requires to hold
     * no {@code +}.
     *
     * @throws NullPointerException if {@code name} is null
     */
    public static boolean isRestrictedName(CharSequence name) {
        int length = name.length();
        if (length < 1 || length > MAX_NAME || !isAlphaNum(name.charAt(0))) {
            return false;
        }
        for (int i = 1; i < length; i++) {
            if (!isRestrictedNameChar(name.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** The refusal of {@code name}, the {@code part} of the text beginning at {@code at}, or null where it is one. */
    private static MediaTypeRefusal nameRefusal(String part, String name, int at, Reason length, Reason character) {
        if (name.isEmpty() || name.length() > MAX_NAME) {
            return new MediaTypeRefusal(length, at, "has a " + part + " of " + name.length() + " characters, and a "
                    + part + " is 1 to 127 (RFC 6838 §4.2)");
        }
        if (!isAlphaNum(name.charAt(0))) {
            return new MediaTypeRefusal(character, at, "has a " + part + " beginning with '" + name.charAt(0) + "', "
                    + "and a " + part + " begins with a letter or digit (RFC 6838 §4.2)");
        }
        for (int i = 1; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!isRestrictedNameChar(c)) {
                return new MediaTypeRefusal(character, at + i, ("has U+%04X in its " + part + ", and a " + part
                        + " is letters, digits and ! # $ & - ^ _ . + (RFC 6838 §4.2)").formatted((int) c));
            }
        }
        return null;
    }

    private static boolean isRestrictedNameChar(char c) {
        return isAlphaNum(c) || "!#$&-^_.+".indexOf(c) >= 0;
    }

    private static int skipWhitespace(String text, int i) {
        while (i < text.length() && (text.charAt(i) == ' ' || text.charAt(i) == '\t')) {
            i++;
        }
        return i;
    }

    private static boolean isAlphaNum(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
    }

    /** RFC 9110 §5.6.2's {@code tchar}. */
    private static boolean isTchar(char c) {
        return isAlphaNum(c) || "!#$%&'*+-.^_`|~".indexOf(c) >= 0;
    }

    /** RFC 9110 §5.6.4's {@code qdtext}, without {@code obs-text}: nothing beyond US-ASCII. */
    private static boolean isQdtext(char c) {
        return c == '\t' || c == ' ' || c == 0x21 || (c >= 0x23 && c <= 0x5B) || (c >= 0x5D && c <= 0x7E);
    }

    /** What a {@code quoted-pair} may escape: HTAB, SP and VCHAR. */
    private static boolean isQuotedPairChar(char c) {
        return c == '\t' || (c >= 0x20 && c <= 0x7E);
    }
}
