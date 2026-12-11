package io.ltr8.http;

import io.ltr8.http.MediaTypeSyntaxException.Reason;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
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
 * <p>{@link #parse}, {@link #tryParse} and {@link #isValid} are {@link MediaTypeParser#ANY}'s; {@link #parser()}
 * builds a {@link MediaTypeParser}, which may also refuse a media type its options do not admit, and takes the
 * caller's functions for what a parse builds.
 *
 * <p>Text is any {@link CharSequence}, read by index and copied only into the strings of the value built. It must
 * not change during a call, and nothing retains it after the call returns.
 */
public final class MediaType {

    /** RFC 6838 §4.2's longest {@code restricted-name}. */
    private static final int MAX_NAME = 127;

    /** What {@link #parameters} answers where no refusal is found; never a refusal function's answer. */
    static final Object PASSED = new Object();

    /** {@link #of}'s refusal: its arguments are a caller's, which a parse would not have given. */
    private static final MediaTypeRefusal<Object> NOT_COMPONENTS = (text, from, to, reason, index) -> {
        throw new IllegalArgumentException("the parameters of '" + text.subSequence(from, to) + "' are not a "
                + "media type's: " + MediaTypeSyntaxException.detail(text, from, to, reason, index));
    };

    /** The parameters of every media type with none: never written to, so one map serves them all. */
    private static final Map<String, String> NO_PARAMETERS = Collections.unmodifiableMap(new TreeMap<>());

    /** The one parameter name whose value folds, held so that a parse that reads it copies nothing for the name. */
    private static final String CHARSET = "charset";

    private final String type;
    private final String subtype;
    private final Map<String, String> parameters;

    private MediaType(String type, String subtype, Map<String, String> parameters) {
        this.type = type;
        this.subtype = subtype;
        this.parameters = parameters.isEmpty() ? NO_PARAMETERS : Collections.unmodifiableMap(parameters);
    }

    /**
     * The media type {@code text} spells.
     *
     * @throws MediaTypeSyntaxException if it is not a media type
     * @throws NullPointerException if {@code text} is null
     */
    public static MediaType parse(CharSequence text) {
        return MediaTypeParser.ANY.parse(text);
    }

    public static Optional<MediaType> tryParse(CharSequence text) {
        return MediaTypeParser.ANY.tryParse(text);
    }

    public static boolean isValid(CharSequence text) {
        return MediaTypeParser.ANY.isValid(text);
    }

    /** A builder of a parser of media types that may refuse parameters, or a type or suffix not listed. */
    public static MediaTypeParser.Builder parser() {
        return new MediaTypeParser.Builder();
    }

    /**
     * The media type {@code text} spells over {@code [from, to)}, whose type is {@code [from, slash)}, subtype
     * {@code [slash + 1, subtypeEnd)} and parameters {@code [subtypeEnd, to)}: the {@link MediaTypeValue} that makes
     * the value {@link MediaTypeParser#parse(CharSequence)} returns. Each component is judged again as it is read,
     * so that no arguments a parse would not give make a media type.
     *
     * @throws IllegalArgumentException if those are not the components of a media type
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static MediaType of(CharSequence text, int from, int to, int slash, int subtypeEnd) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        if (slash < from || subtypeEnd <= slash || subtypeEnd > to || text.charAt(slash) != '/'
                || !isRestrictedName(text, from, slash) || !isRestrictedName(text, slash + 1, subtypeEnd)
                || subtypeEnd < to && subtypeEnd(text, subtypeEnd, to) != subtypeEnd) {
            throw new IllegalArgumentException("'" + text.subSequence(from, to) + "' has no type over [" + from + ", "
                    + slash + ") and subtype over [" + (slash + 1) + ", " + subtypeEnd + ")");
        }
        Map<String, String> parameters = hasParameters(text, subtypeEnd, to) ? new TreeMap<>() : null;
        parameters(text, from, to, subtypeEnd, parameters, NOT_COMPONENTS);
        return new MediaType(fold(text, from, slash), fold(text, slash + 1, subtypeEnd),
                parameters == null ? NO_PARAMETERS : parameters);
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
        return isRestrictedName(name, 0, name.length());
    }

    private static boolean isRestrictedName(CharSequence text, int from, int to) {
        return isNameLength(text, from, to) && nameCharacterRefused(text, from, to) < 0;
    }

    /**
     * Whether the name over {@code [from, to)} is 1 to 127 code points long. Code points are counted only past 127
     * UTF-16 units, where a name of ASCII alone is already too long, and to twice that, beyond which no name is short
     * enough however many surrogate pairs it holds.
     */
    static boolean isNameLength(CharSequence text, int from, int to) {
        int length = to - from;
        return length >= 1 && (length <= MAX_NAME
                || length <= 2 * MAX_NAME && Character.codePointCount(text, from, to) <= MAX_NAME);
    }

    /** The first character of the name over {@code [from, to)}, not empty, that may not stand where it does, or -1. */
    static int nameCharacterRefused(CharSequence text, int from, int to) {
        if (!isAlphaNum(text.charAt(from))) {
            return from;
        }
        for (int i = from + 1; i < to; i++) {
            if (!isRestrictedNameChar(text.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    /** The first {@code /} of {@code [from, to)}, or {@code to}. */
    static int slash(CharSequence text, int from, int to) {
        int i = from;
        while (i < to && text.charAt(i) != '/') {
            i++;
        }
        return i;
    }

    /** Where the subtype beginning at {@code i} ends: the first {@code ;}, space or tab, or {@code to}. */
    static int subtypeEnd(CharSequence text, int i, int to) {
        while (i < to && text.charAt(i) != ';' && text.charAt(i) != ' ' && text.charAt(i) != '\t') {
            i++;
        }
        return i;
    }

    /** Whether the parameters a parse admitted over {@code [i, to)} are any: there may be only separators. */
    static boolean hasParameters(CharSequence text, int i, int to) {
        for (; i < to; i++) {
            char c = text.charAt(i);
            if (c != ';' && c != ' ' && c != '\t') {
                return true;
            }
        }
        return false;
    }

    /**
     * Reads the parameters over {@code [i, to)} of the text a parse was given over {@code [from, to)}, putting each
     * into {@code into} where it is not null, and answers the first refusal through {@code refusal}, or
     * {@link #PASSED} where there is none. Read with no map, it allocates nothing for the first parameter, and from
     * the second holds the names read so that a repeat is found without reading them again.
     */
    @SuppressWarnings("unchecked")
    static <T> T parameters(CharSequence text, int from, int to, int i, Map<String, String> into,
            MediaTypeRefusal<T> refusal) {
        int first = -1;
        Set<String> names = null;
        while (i < to) {
            int whitespace = i;
            i = skipWhitespace(text, i, to);
            if (i == to) {
                return refusal.syntax(text, from, to, Reason.TRAILING_WHITESPACE, whitespace);
            }
            if (text.charAt(i) != ';') {
                return refusal.syntax(text, from, to, Reason.SEPARATOR, i);
            }
            i = skipWhitespace(text, i + 1, to);
            if (i == to || text.charAt(i) == ';') {
                continue;
            }
            int nameStart = i;
            int nameEnd = tokenEnd(text, i, to);
            if (nameEnd == nameStart || nameEnd == to || text.charAt(nameEnd) != '=') {
                return refusal.syntax(text, from, to, Reason.PARAMETER_NAME, nameEnd);
            }
            int valueStart = nameEnd + 1;
            int valueEnd;
            boolean quoted = valueStart < to && text.charAt(valueStart) == '"';
            boolean escaped = false;
            if (quoted) {
                int j = valueStart + 1;
                while (true) {
                    if (j >= to) {
                        return refusal.syntax(text, from, to, Reason.UNCLOSED_QUOTE, valueStart);
                    }
                    char c = text.charAt(j);
                    if (c == '"') {
                        break;
                    }
                    if (c == '\\') {
                        if (j + 1 >= to || !isQuotedPairChar(text.charAt(j + 1))) {
                            return refusal.syntax(text, from, to, Reason.QUOTED_PAIR, j);
                        }
                        escaped = true;
                        j += 2;
                        continue;
                    }
                    if (!isQdtext(c)) {
                        return refusal.syntax(text, from, to, Reason.QUOTED_CHARACTER, j);
                    }
                    j++;
                }
                valueEnd = j + 1;
            } else {
                valueEnd = tokenEnd(text, valueStart, to);
                if (valueEnd == valueStart) {
                    return refusal.syntax(text, from, to, Reason.NO_VALUE, valueStart);
                }
            }
            i = valueEnd;
            boolean repeated;
            if (into != null) {
                boolean charset = MediaTypeParser.isFolded(text, nameStart, nameEnd, CHARSET);
                String value = !quoted ? text.subSequence(valueStart, valueEnd).toString()
                        : escaped ? unescaped(text, valueStart + 1, valueEnd - 1)
                        : text.subSequence(valueStart + 1, valueEnd - 1).toString();
                repeated = into.putIfAbsent(charset ? CHARSET : fold(text, nameStart, nameEnd),
                        charset ? value.toLowerCase(Locale.ROOT) : value) != null;
            } else if (first < 0) {
                first = nameStart;
                repeated = false;
            } else {
                if (names == null) {
                    names = new HashSet<>();
                    names.add(fold(text, first, tokenEnd(text, first, to)));
                }
                repeated = !names.add(fold(text, nameStart, nameEnd));
            }
            if (repeated) {
                return refusal.syntax(text, from, to, Reason.DUPLICATE_PARAMETER, nameStart);
            }
        }
        return (T) PASSED;
    }

    /**
     * The text over {@code [from, to)} in lowercase: a name, which is ASCII. A name with a capital is copied twice, and
     * the copy {@code toLowerCase} folds is dropped: folding in an array instead drops less, and was measured to make
     * a parse of {@code Application/JSON} half as slow again.
     */
    static String fold(CharSequence text, int from, int to) {
        return text.subSequence(from, to).toString().toLowerCase(Locale.ROOT);
    }

    /** The {@code quoted-string} content over {@code [from, to)} with each {@code quoted-pair}'s backslash dropped. */
    private static String unescaped(CharSequence text, int from, int to) {
        char[] built = new char[to - from];
        int length = 0;
        for (int i = from; i < to; i++) {
            built[length++] = text.charAt(i) == '\\' ? text.charAt(++i) : text.charAt(i);
        }
        return new String(built, 0, length);
    }

    /** Where the run of token characters beginning at {@code i} ends. */
    static int tokenEnd(CharSequence text, int i, int to) {
        while (i < to && isTchar(text.charAt(i))) {
            i++;
        }
        return i;
    }

    /** Where the run of token characters ending at {@code end} begins, no earlier than {@code from}. */
    static int tokenStart(CharSequence text, int from, int end) {
        while (end > from && isTchar(text.charAt(end - 1))) {
            end--;
        }
        return end;
    }

    private static boolean isRestrictedNameChar(char c) {
        return isAlphaNum(c) || "!#$&-^_.+".indexOf(c) >= 0;
    }

    static int skipWhitespace(CharSequence text, int i, int to) {
        while (i < to && (text.charAt(i) == ' ' || text.charAt(i) == '\t')) {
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
    static boolean isQdtext(char c) {
        return c == '\t' || c == ' ' || c == 0x21 || (c >= 0x23 && c <= 0x5B) || (c >= 0x5D && c <= 0x7E);
    }

    /** What a {@code quoted-pair} may escape: HTAB, SP and VCHAR. */
    static boolean isQuotedPairChar(char c) {
        return c == '\t' || (c >= 0x20 && c <= 0x7E);
    }
}
