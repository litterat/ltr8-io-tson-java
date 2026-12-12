package io.ltr8.internet;

import io.ltr8.internet.UriTemplateExpansionException.Reason;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SequencedMap;
import java.util.Set;
import java.util.function.Function;

/**
 * A URI Template, RFC 6570: text with expressions in braces, {@code https://example.com/users{/id}{?fields*}}, which
 * expansion replaces with the values of their variables. Every level is read, by §2's Level 4 grammar; {@link #level()}
 * is the lowest of §1.2's levels that holds the template, and a {@link UriTemplateParser} may refuse one above a
 * level. Matching a URI against a template, expansion's reverse, is not offered: §1.4 leaves it to regular
 * expressions.
 *
 * <p><b>A template is parsed once and expanded many times.</b> A parse judges the text and keeps its literal runs
 * already encoded (§3.1) and its expressions read, so that expansion only looks up and encodes values. Two templates
 * are equal when their texts are.
 *
 * <p><b>Expansion</b> (§3) takes the variables as a function from a name to a {@link Value} -- a string, a list or an
 * associative array, or null where the variable is undefined -- or as a map. Its result is US-ASCII, every other
 * character percent-encoded as its UTF-8 octets, and it is not judged: RFC 6570 does not promise a URI reference
 * (§1.4), and an expansion is one only as its template and values make it. {@link #expand(Function, IriReferenceParser)}
 * reads it under the caller's parser. A refusal is whole: §3's partial result is never returned, and a builder handed
 * to {@link #expand(Function, StringBuilder)} is left as it was. Values are expanded as given, never normalised (§1.6).
 *
 * <p>Text is any {@link CharSequence}, taken whole or as a range {@code [from, to)}, read by {@code charAt} within the
 * range and copied once, into the value. It must not change during a call, and nothing retains it after the call
 * returns.
 */
public final class UriTemplate {

    private static final long ACCEPTED = -1L;

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    /** §1.5's {@code unreserved}, as the bits of characters 0 to 63 and 64 to 127. */
    private static final long UNRESERVED_LOW = UriTemplateGrammar.mask("-.0123456789");
    private static final long UNRESERVED_HIGH = UriTemplateGrammar.mask(
            "ABCDEFGHIJKLMNOPQRSTUVWXYZ_abcdefghijklmnopqrstuvwxyz~");

    /** {@code unreserved} and §1.5's {@code reserved}, which the {@code +} and {@code #} operators pass. */
    private static final long RESERVED_LOW = UNRESERVED_LOW | UriTemplateGrammar.mask(":/?#!$&'()*+,;=");
    private static final long RESERVED_HIGH = UNRESERVED_HIGH | UriTemplateGrammar.mask("[]@");

    private final String text;
    private final int level;
    private final Object[] parts;
    private final List<String> variables;

    private UriTemplate(String text, int level) {
        Set<String> names = new LinkedHashSet<>();
        this.text = text;
        this.level = level;
        this.parts = UriTemplateGrammar.compile(text, names);
        this.variables = List.copyOf(names);
    }

    /** The template {@code text} read, at the level {@link UriTemplateGrammar#scan} found. */
    static UriTemplate of(String text, int level) {
        return new UriTemplate(text, level);
    }

    /**
     * The template {@code text} holds, as {@link UriTemplateParser#ANY} reads it.
     *
     * @throws UriTemplateSyntaxException if it is not a URI Template
     * @throws NullPointerException if {@code text} is null
     */
    public static UriTemplate parse(CharSequence text) {
        return UriTemplateParser.ANY.parse(text);
    }

    /**
     * The template {@code text} holds over {@code [from, to)}, as {@link UriTemplateParser#ANY} reads it.
     *
     * @throws UriTemplateSyntaxException if it is not a URI Template
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static UriTemplate parse(CharSequence text, int from, int to) {
        return UriTemplateParser.ANY.parse(text, from, to);
    }

    public static Optional<UriTemplate> tryParse(CharSequence text) {
        return UriTemplateParser.ANY.tryParse(text);
    }

    public static Optional<UriTemplate> tryParse(CharSequence text, int from, int to) {
        return UriTemplateParser.ANY.tryParse(text, from, to);
    }

    /** Whether {@code text} is a URI Template; allocates nothing. */
    public static boolean isValid(CharSequence text) {
        return UriTemplateParser.ANY.isValid(text);
    }

    public static boolean isValid(CharSequence text, int from, int to) {
        return UriTemplateParser.ANY.isValid(text, from, to);
    }

    /** A builder of a parser that may refuse a template above a level. */
    public static UriTemplateParser.Builder parser() {
        return new UriTemplateParser.Builder();
    }

    /** The template as written. */
    public String text() {
        return text;
    }

    /** The lowest of RFC 6570 §1.2's levels, 1 to 4, whose syntax holds the template. */
    public int level() {
        return level;
    }

    /** The names of the template's variables, each once, in the order the template first uses them. */
    public List<String> variables() {
        return variables;
    }

    /**
     * The template expanded with the value {@code variables} gives each variable, null where it is undefined.
     *
     * @throws UriTemplateExpansionException if a value cannot be expanded where the template uses it
     * @throws NullPointerException if {@code variables} is null
     */
    public String expand(Function<String, Value> variables) {
        StringBuilder out = new StringBuilder(text.length() + 16);
        expand(variables, out);
        return out.toString();
    }

    /**
     * {@link #expand(Function)} with the values {@code variables} maps each name to, a name it does not hold
     * undefined.
     *
     * @throws UriTemplateExpansionException if a value cannot be expanded where the template uses it
     * @throws NullPointerException if {@code variables} is null
     */
    public String expand(Map<String, Value> variables) {
        return expand(lookup(variables));
    }

    /**
     * {@link #expand(Function)} appended to {@code destination}, which is left as it was where the expansion is
     * refused.
     *
     * @throws UriTemplateExpansionException if a value cannot be expanded where the template uses it
     * @throws NullPointerException if an argument is null
     */
    public void expand(Function<String, Value> variables, StringBuilder destination) {
        Objects.requireNonNull(variables, "variables");
        int start = destination.length();
        for (Object part : parts) {
            if (part instanceof String literal) {
                destination.append(literal);
                continue;
            }
            Expression expression = (Expression) part;
            long refused = expression.expand(variables, destination);
            if (refused != ACCEPTED) {
                destination.setLength(start);
                int index = (int) refused;
                throw new UriTemplateExpansionException(Reason.values()[(int) (refused >>> 32) & 0x7FFFFFFF], index,
                        text, expression.name(index));
            }
        }
    }

    /**
     * {@link #expand(Function)} read as a reference by {@code parser}, which judges it as it judges any text.
     *
     * @throws UriTemplateExpansionException if a value cannot be expanded where the template uses it
     * @throws IriSyntaxException if the expansion is not a reference under the parser's grammar
     * @throws IriConstraintException if it is one and the parser's options refuse it
     * @throws NullPointerException if an argument is null
     */
    public Iri expand(Function<String, Value> variables, IriReferenceParser parser) {
        Objects.requireNonNull(parser, "parser");
        return parser.parse(expand(variables));
    }

    /**
     * {@link #expand(Map)} read as a reference by {@code parser}, as {@link #expand(Function, IriReferenceParser)}.
     *
     * @throws UriTemplateExpansionException if a value cannot be expanded where the template uses it
     * @throws IriSyntaxException if the expansion is not a reference under the parser's grammar
     * @throws IriConstraintException if it is one and the parser's options refuse it
     * @throws NullPointerException if an argument is null
     */
    public Iri expand(Map<String, Value> variables, IriReferenceParser parser) {
        return expand(lookup(variables), parser);
    }

    private static Function<String, Value> lookup(Map<String, Value> variables) {
        Objects.requireNonNull(variables, "variables");
        return variables::get;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof UriTemplate template && text.equals(template.text);
    }

    @Override
    public int hashCode() {
        return text.hashCode();
    }

    /** The template as written. */
    @Override
    public String toString() {
        return text;
    }

    /**
     * {@code codePoint} as RFC 3986 §2.1 percent-encodes a character: each octet of its UTF-8 as {@code %} and two
     * uppercase hexadecimal digits.
     */
    static void encode(StringBuilder out, int codePoint) {
        if (codePoint < 0x80) {
            octet(out, codePoint);
        } else if (codePoint < 0x800) {
            octet(out, 0xC0 | codePoint >> 6);
            octet(out, 0x80 | codePoint & 0x3F);
        } else if (codePoint < 0x10000) {
            octet(out, 0xE0 | codePoint >> 12);
            octet(out, 0x80 | codePoint >> 6 & 0x3F);
            octet(out, 0x80 | codePoint & 0x3F);
        } else {
            octet(out, 0xF0 | codePoint >> 18);
            octet(out, 0x80 | codePoint >> 12 & 0x3F);
            octet(out, 0x80 | codePoint >> 6 & 0x3F);
            octet(out, 0x80 | codePoint & 0x3F);
        }
    }

    private static void octet(StringBuilder out, int octet) {
        out.append('%').append(HEX[octet >> 4]).append(HEX[octet & 0xF]);
    }

    /**
     * A variable's value, RFC 6570 §2.3's string, list or associative array. An empty list or array is undefined, as
     * §2.3 says, and expands as an undefined variable does.
     */
    public sealed interface Value permits Value.Text, Value.Items, Value.Pairs {

        /**
         * A string.
         *
         * @throws NullPointerException if {@code text} is null
         */
        static Value of(String text) {
            return new Text(text);
        }

        /**
         * A list, its members in the order given.
         *
         * @throws NullPointerException if {@code items} or a member is null, which §2.3's list does not hold
         */
        static Value of(List<String> items) {
            return new Items(items);
        }

        /**
         * An associative array, its pairs in {@code pairs}' order, which is the order they expand in. A pair with a
         * null value is undefined and is left out (§2.4.2).
         *
         * @throws NullPointerException if {@code pairs} or a name is null
         */
        static Value of(SequencedMap<String, String> pairs) {
            return new Pairs(pairs);
        }

        /** A string value. */
        record Text(String text) implements Value {

            public Text {
                Objects.requireNonNull(text, "text");
            }
        }

        /** A list value, immutable; empty, it is undefined. */
        record Items(List<String> items) implements Value {

            public Items {
                items = List.copyOf(items);
            }
        }

        /** An associative array, immutable and holding only its defined pairs; empty, it is undefined. */
        record Pairs(SequencedMap<String, String> pairs) implements Value {

            public Pairs {
                SequencedMap<String, String> defined = new LinkedHashMap<>();
                for (Map.Entry<String, String> pair : pairs.entrySet()) {
                    if (pair.getValue() != null) {
                        defined.put(Objects.requireNonNull(pair.getKey(), "name"), pair.getValue());
                    }
                }
                pairs = Collections.unmodifiableSequencedMap(defined);
            }
        }
    }

    /**
     * An expression read: its operator, 0 for none, and each varspec's name, index in the template, prefix length (0
     * for none) and explode modifier. What the operator does is Appendix A's table.
     */
    static final class Expression {

        private final String[] names;
        private final int[] indexes;
        private final int[] prefixes;
        private final boolean[] explodes;
        private final char first;
        private final char separator;
        private final boolean named;
        private final boolean form;
        private final boolean reserved;

        Expression(char operator, String[] names, int[] indexes, int[] prefixes, boolean[] explodes) {
            this.names = names;
            this.indexes = indexes;
            this.prefixes = prefixes;
            this.explodes = explodes;
            this.first = operator == '+' ? 0 : operator;
            this.separator = switch (operator) {
                case '.', '/', ';' -> operator;
                case '?', '&' -> '&';
                default -> ',';
            };
            this.named = operator == ';' || operator == '?' || operator == '&';
            this.form = operator == '?' || operator == '&';
            this.reserved = operator == '+' || operator == '#';
        }

        String name(int index) {
            for (int k = 0; k < indexes.length; k++) {
                if (indexes[k] == index) {
                    return names[k];
                }
            }
            throw new IllegalStateException("no varspec at index " + index);
        }

        /** §3.2.1 for each varspec, appended to {@code out}: {@link #ACCEPTED}, or the refusal packed. */
        long expand(Function<String, Value> variables, StringBuilder out) {
            boolean any = false;
            for (int k = 0; k < names.length; k++) {
                Value value = variables.apply(names[k]);
                if (value == null || value instanceof Value.Items items && items.items().isEmpty()
                        || value instanceof Value.Pairs pairs && pairs.pairs().isEmpty()) {
                    continue;
                }
                if (prefixes[k] > 0 && !(value instanceof Value.Text)) {
                    return refusal(Reason.PREFIX_OF_COMPOSITE, indexes[k]);
                }
                if (any) {
                    out.append(separator);
                } else if (first != 0) {
                    out.append(first);
                }
                any = true;
                boolean encoded = switch (value) {
                    case Value.Text text -> text(text.text(), k, out);
                    case Value.Items items -> explodes[k] ? explodedItems(items.items(), k, out)
                            : items(items.items(), k, out);
                    case Value.Pairs pairs -> explodes[k] ? explodedPairs(pairs.pairs(), out)
                            : pairs(pairs.pairs(), k, out);
                };
                if (!encoded) {
                    return refusal(Reason.NOT_UNICODE, indexes[k]);
                }
            }
            return ACCEPTED;
        }

        private boolean text(String value, int k, StringBuilder out) {
            if (named && nameEmpty(value, k, out)) {
                return true;
            }
            int end = value.length();
            if (prefixes[k] > 0) {
                end = 0;
                for (int n = 0; n < prefixes[k] && end < value.length(); n++) {
                    end += Character.charCount(value.codePointAt(end));
                }
            }
            return encode(value, end, out);
        }

        private boolean items(List<String> items, int k, StringBuilder out) {
            if (named) {
                out.append(names[k]).append('=');
            }
            for (int j = 0; j < items.size(); j++) {
                if (j > 0) {
                    out.append(',');
                }
                if (!encode(items.get(j), items.get(j).length(), out)) {
                    return false;
                }
            }
            return true;
        }

        private boolean explodedItems(List<String> items, int k, StringBuilder out) {
            for (int j = 0; j < items.size(); j++) {
                if (j > 0) {
                    out.append(separator);
                }
                String item = items.get(j);
                if (named && nameEmpty(item, k, out)) {
                    continue;
                }
                if (!encode(item, item.length(), out)) {
                    return false;
                }
            }
            return true;
        }

        private boolean pairs(SequencedMap<String, String> pairs, int k, StringBuilder out) {
            if (named) {
                out.append(names[k]).append('=');
            }
            boolean later = false;
            for (Map.Entry<String, String> pair : pairs.entrySet()) {
                if (later) {
                    out.append(',');
                }
                later = true;
                if (!encode(pair.getKey(), pair.getKey().length(), out)) {
                    return false;
                }
                out.append(',');
                if (!encode(pair.getValue(), pair.getValue().length(), out)) {
                    return false;
                }
            }
            return true;
        }

        /**
         * Each pair as {@code name=value}, or as {@code name} alone where the value is empty and the operator is not
         * form-style: §3.2.1, which Appendix A's hint departs from for the operators that name no parameter.
         */
        private boolean explodedPairs(SequencedMap<String, String> pairs, StringBuilder out) {
            boolean later = false;
            for (Map.Entry<String, String> pair : pairs.entrySet()) {
                if (later) {
                    out.append(separator);
                }
                later = true;
                if (!encode(pair.getKey(), pair.getKey().length(), out)) {
                    return false;
                }
                if (pair.getValue().isEmpty()) {
                    if (form) {
                        out.append('=');
                    }
                } else {
                    out.append('=');
                    if (!encode(pair.getValue(), pair.getValue().length(), out)) {
                        return false;
                    }
                }
            }
            return true;
        }

        /** The varspec's name and {@code =}, or the name and the form's {@code =} alone where {@code value} is empty. */
        private boolean nameEmpty(String value, int k, StringBuilder out) {
            out.append(names[k]);
            if (value.isEmpty()) {
                if (form) {
                    out.append('=');
                }
                return true;
            }
            out.append('=');
            return false;
        }

        /**
         * {@code value} over {@code [0, end)}, each character the operator does not pass percent-encoded, and
         * {@code %} with two hexadecimal digits passed whole by {@code +} and {@code #} (§3.2.1); false where it holds
         * a surrogate standing alone, which is no character to encode.
         */
        private boolean encode(String value, int end, StringBuilder out) {
            long low = reserved ? RESERVED_LOW : UNRESERVED_LOW;
            long high = reserved ? RESERVED_HIGH : UNRESERVED_HIGH;
            int i = 0;
            while (i < end) {
                char c = value.charAt(i);
                if (c < 0x80) {
                    if (((c < 64 ? low : high) >>> c & 1) != 0) {
                        out.append(c);
                    } else if (reserved && c == '%' && i + 2 < end && UriTemplateGrammar.isHex(value.charAt(i + 1))
                            && UriTemplateGrammar.isHex(value.charAt(i + 2))) {
                        out.append(value, i, i + 3);
                        i += 3;
                        continue;
                    } else {
                        octet(out, c);
                    }
                    i++;
                    continue;
                }
                int codePoint = value.codePointAt(i);
                if (codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE) {
                    return false;
                }
                UriTemplate.encode(out, codePoint);
                i += Character.charCount(codePoint);
            }
            return true;
        }

        private static long refusal(Reason reason, int index) {
            return Long.MIN_VALUE | (long) reason.ordinal() << 32 | index & 0xFFFFFFFFL;
        }
    }
}
