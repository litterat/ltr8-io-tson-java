package io.ltr8.internet;

import io.ltr8.internet.UriTemplateSyntaxException.Reason;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * RFC 6570 §2's {@code URI-Template}, Level 4's ABNF, judged in one left-to-right pass over a range of a
 * {@link CharSequence} ({@link #scan}), and a template already judged compiled to its literal runs, pre-encoded, and
 * its expressions ({@link #compile}). An expression runs from its <code>&#123;</code> to the first
 * <code>&#125;</code> after it, found before its content is judged, as §3.2 reads one.
 */
final class UriTemplateGrammar {

    /** §2.1's {@code literals} among US-ASCII, a {@code %} apart, as the bits of characters 0 to 63 and 64 to 127. */
    private static final long LITERAL_LOW = mask("!#$&()*+,-./0123456789:;=?");
    private static final long LITERAL_HIGH = mask("@ABCDEFGHIJKLMNOPQRSTUVWXYZ[]_abcdefghijklmnopqrstuvwxyz~");

    private static final Reason[] REASONS = Reason.values();

    private UriTemplateGrammar() {
    }

    /**
     * The lowest of §1.2's levels holding the template over {@code [from, to)}, 1 to 4, or the refusal, its reason
     * above its index with the sign bit set.
     */
    static long scan(CharSequence text, int from, int to) {
        int level = 1;
        int i = from;
        while (i < to) {
            char c = text.charAt(i);
            if (c < 0x80) {
                if (c == '{') {
                    int close = indexOf(text, '}', i + 1, to);
                    if (close < 0) {
                        return refusal(Reason.UNCLOSED_EXPRESSION, i);
                    }
                    long expression = expression(text, i + 1, close);
                    if (expression < 0) {
                        return expression;
                    }
                    level = Math.max(level, (int) expression);
                    i = close + 1;
                } else if (c == '%') {
                    if (!isPercentEncoded(text, i, to)) {
                        return refusal(Reason.PERCENT_ENCODING, i);
                    }
                    i += 3;
                } else if (((c < 64 ? LITERAL_LOW : LITERAL_HIGH) >>> c & 1) != 0) {
                    i++;
                } else {
                    return refusal(Reason.LITERAL, i);
                }
                continue;
            }
            int codePoint = codePoint(text, i, to);
            if (!IriGrammar.isUcschar(codePoint) && !IriGrammar.isIprivate(codePoint)) {
                return refusal(Reason.NOT_UCSCHAR, i);
            }
            i += Character.charCount(codePoint);
        }
        return level;
    }

    /** The expression between {@code [from, to)}, its braces outside: its level, or the refusal. */
    private static long expression(CharSequence text, int from, int to) {
        int level = 1;
        int i = from;
        char first = i < to ? text.charAt(i) : '}';
        if (first == '+' || first == '#') {
            level = 2;
            i++;
        } else if (first == '.' || first == '/' || first == ';' || first == '?' || first == '&') {
            level = 3;
            i++;
        } else if (first == '=' || first == ',' || first == '!' || first == '@' || first == '|') {
            return refusal(Reason.RESERVED_OPERATOR, i);
        }
        int varspecs = 0;
        while (true) {
            varspecs++;
            int start = i;
            int dot = -1;
            boolean needsVarchar = true;
            while (i < to) {
                char c = text.charAt(i);
                if (c == '%') {
                    if (!isPercentEncoded(text, i, to)) {
                        return refusal(Reason.PERCENT_ENCODING, i);
                    }
                    i += 3;
                } else if (isVarchar(c)) {
                    i++;
                } else if (c == '.') {
                    if (needsVarchar) {
                        return refusal(Reason.VARIABLE_NAME, i);
                    }
                    dot = i++;
                    needsVarchar = true;
                    continue;
                } else {
                    break;
                }
                needsVarchar = false;
            }
            if (i == start) {
                return refusal(Reason.VARIABLE_NAME, i);
            }
            if (needsVarchar) {
                return refusal(Reason.VARIABLE_NAME, dot);
            }
            boolean modified = false;
            if (i < to && text.charAt(i) == ':') {
                modified = true;
                i++;
                if (i == to || text.charAt(i) < '1' || text.charAt(i) > '9') {
                    return refusal(Reason.MODIFIER, i);
                }
                int digits = i + 1;
                i++;
                while (i < to && i - digits < 3 && isDigit(text.charAt(i))) {
                    i++;
                }
            } else if (i < to && text.charAt(i) == '*') {
                modified = true;
                i++;
            }
            if (modified) {
                level = 4;
            }
            if (i == to) {
                return varspecs > 1 ? Math.max(level, 3) : level;
            }
            if (text.charAt(i) != ',') {
                return refusal(modified ? Reason.MODIFIER : Reason.VARIABLE_NAME, i);
            }
            i++;
        }
    }

    /**
     * The parts of {@code text}, a template {@link #scan} admits: each literal run as a {@code String}, pre-encoded
     * as §3.1 copies it, and each expression as a {@link UriTemplate.Expression}. The variables' names in order of
     * first use are left in {@code variables}.
     */
    static Object[] compile(String text, Set<String> variables) {
        List<Object> parts = new ArrayList<>();
        int i = 0;
        while (i < text.length()) {
            int open = text.indexOf('{', i);
            int end = open < 0 ? text.length() : open;
            if (end > i) {
                parts.add(literal(text, i, end));
            }
            if (open < 0) {
                break;
            }
            int close = text.indexOf('}', open);
            parts.add(expression(text, open + 1, close, variables));
            i = close + 1;
        }
        return parts.toArray();
    }

    /** A literal run: itself where every character is one a URI holds, and otherwise with the rest encoded. */
    private static String literal(String text, int from, int to) {
        int i = from;
        while (i < to && text.charAt(i) < 0x80) {
            i++;
        }
        if (i == to) {
            return text.substring(from, to);
        }
        StringBuilder out = new StringBuilder((to - from) * 3).append(text, from, i);
        while (i < to) {
            int codePoint = text.codePointAt(i);
            if (codePoint < 0x80) {
                out.append((char) codePoint);
            } else {
                UriTemplate.encode(out, codePoint);
            }
            i += Character.charCount(codePoint);
        }
        return out.toString();
    }

    private static UriTemplate.Expression expression(String text, int from, int to, Set<String> variables) {
        char operator = text.charAt(from);
        int i = "+#./;?&".indexOf(operator) >= 0 ? from + 1 : from;
        if (i == from) {
            operator = 0;
        }
        List<String> names = new ArrayList<>();
        List<Integer> indexes = new ArrayList<>();
        List<Integer> prefixes = new ArrayList<>();
        List<Boolean> explodes = new ArrayList<>();
        while (i < to) {
            int start = i;
            while (i < to && text.charAt(i) != ':' && text.charAt(i) != '*' && text.charAt(i) != ',') {
                i++;
            }
            String name = text.substring(start, i);
            variables.add(name);
            names.add(name);
            indexes.add(start);
            int prefix = 0;
            boolean explode = false;
            if (i < to && text.charAt(i) == ':') {
                int digits = ++i;
                while (i < to && text.charAt(i) != ',') {
                    i++;
                }
                prefix = Integer.parseInt(text, digits, i, 10);
            } else if (i < to && text.charAt(i) == '*') {
                explode = true;
                i++;
            }
            prefixes.add(prefix);
            explodes.add(explode);
            i++;
        }
        int count = names.size();
        String[] nameArray = names.toArray(new String[0]);
        int[] indexArray = new int[count];
        int[] prefixArray = new int[count];
        boolean[] explodeArray = new boolean[count];
        for (int k = 0; k < count; k++) {
            indexArray[k] = indexes.get(k);
            prefixArray[k] = prefixes.get(k);
            explodeArray[k] = explodes.get(k);
        }
        return new UriTemplate.Expression(operator, nameArray, indexArray, prefixArray, explodeArray);
    }

    static Reason reason(long refusal) {
        return REASONS[(int) (refusal >>> 32) & 0x7FFFFFFF];
    }

    static int index(long refusal) {
        return (int) refusal;
    }

    private static long refusal(Reason reason, int index) {
        return Long.MIN_VALUE | (long) reason.ordinal() << 32 | index & 0xFFFFFFFFL;
    }

    private static boolean isPercentEncoded(CharSequence text, int i, int to) {
        return i + 2 < to && isHex(text.charAt(i + 1)) && isHex(text.charAt(i + 2));
    }

    /** The code point at {@code index} within {@code to}, a surrogate standing alone as itself. */
    private static int codePoint(CharSequence text, int index, int to) {
        char c = text.charAt(index);
        if (Character.isHighSurrogate(c) && index + 1 < to && Character.isLowSurrogate(text.charAt(index + 1))) {
            return Character.toCodePoint(c, text.charAt(index + 1));
        }
        return c;
    }

    private static int indexOf(CharSequence text, char c, int from, int to) {
        if (text instanceof String string) {
            return string.indexOf(c, from, to);
        }
        for (int i = from; i < to; i++) {
            if (text.charAt(i) == c) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isVarchar(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || isDigit(c) || c == '_';
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    static boolean isHex(char c) {
        return isDigit(c) || c >= 'a' && c <= 'f' || c >= 'A' && c <= 'F';
    }

    /** {@code characters} as the bits of whichever 64 of US-ASCII each falls in. */
    static long mask(String characters) {
        long mask = 0;
        for (int i = 0; i < characters.length(); i++) {
            mask |= 1L << (characters.charAt(i) & 63);
        }
        return mask;
    }
}
