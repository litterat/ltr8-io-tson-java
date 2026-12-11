package io.ltr8.vectors;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A strict reader of JSON (RFC 8259), for the conformance suite: the JDK has none, and the tests take no dependency.
 *
 * <p>An object is a {@code Map<String, Object>} in the order of its members, an array a {@code List<Object>}, a string
 * a {@code String}, a number written without a fraction or an exponent a {@code BigInteger} and any other number a
 * {@code BigDecimal}, {@code true} and {@code false} a {@code Boolean}, and {@code null} {@link #NULL}. Anything
 * outside the grammar is refused with an {@code IllegalArgumentException} naming the line and column, and so is an
 * object naming one member twice, which the grammar admits but which a reader of it could take either way.
 */
final class Json {

    /** JSON's {@code null}, which a map's {@code get} could not tell from an absent member. */
    static final Object NULL = new Object() {
        @Override
        public String toString() {
            return "null";
        }
    };

    // Each level takes a frame; a bound keeps hostile nesting a refusal rather than a StackOverflowError.
    private static final int MAX_DEPTH = 512;

    private final String text;
    private int at;

    private Json(String text) {
        this.text = text;
    }

    /** Reads {@code text}, which must be exactly one JSON value with only JSON whitespace about it. */
    static Object parse(String text) {
        Json json = new Json(text);
        json.whitespace();
        Object value = json.value(0);
        json.whitespace();
        if (json.at != text.length()) {
            throw json.error("text after the value");
        }
        return value;
    }

    private Object value(int depth) {
        if (at == text.length()) {
            throw error("the text ends where a value was expected");
        }
        char c = text.charAt(at);
        return switch (c) {
            case '{' -> object(depth + 1);
            case '[' -> array(depth + 1);
            case '"' -> string();
            case 't' -> literal("true", Boolean.TRUE);
            case 'f' -> literal("false", Boolean.FALSE);
            case 'n' -> literal("null", NULL);
            default -> {
                if (c == '-' || (c >= '0' && c <= '9')) {
                    yield number();
                }
                throw error("unexpected " + show(c) + " where a value was expected");
            }
        };
    }

    private Map<String, Object> object(int depth) {
        nest(depth);
        at++;
        Map<String, Object> members = new LinkedHashMap<>();
        whitespace();
        if (peek() == '}') {
            at++;
            return Collections.unmodifiableMap(members);
        }
        while (true) {
            if (peek() != '"') {
                throw error("expected a member's name in double quotes");
            }
            int nameAt = at;
            String name = string();
            whitespace();
            expect(':');
            whitespace();
            Object member = value(depth);
            if (members.putIfAbsent(name, member) != null) {
                at = nameAt;
                throw error("the member \"" + name + "\" appears twice in one object");
            }
            whitespace();
            char c = peek();
            at++;
            if (c == '}') {
                return Collections.unmodifiableMap(members);
            }
            if (c != ',') {
                at--;
                throw error("expected ',' or '}' after a member");
            }
            whitespace();
        }
    }

    private List<Object> array(int depth) {
        nest(depth);
        at++;
        List<Object> elements = new ArrayList<>();
        whitespace();
        if (peek() == ']') {
            at++;
            return Collections.unmodifiableList(elements);
        }
        while (true) {
            elements.add(value(depth));
            whitespace();
            char c = peek();
            at++;
            if (c == ']') {
                return Collections.unmodifiableList(elements);
            }
            if (c != ',') {
                at--;
                throw error("expected ',' or ']' after an element");
            }
            whitespace();
        }
    }

    private String string() {
        at++;
        StringBuilder out = new StringBuilder();
        while (true) {
            if (at == text.length()) {
                throw error("the text ends inside a string");
            }
            char c = text.charAt(at);
            if (c == '"') {
                at++;
                return out.toString();
            }
            if (c < 0x20) {
                throw error("a control character " + show(c) + " in a string, where it must be escaped");
            }
            if (c != '\\') {
                out.append(c);
                at++;
                continue;
            }
            if (at + 1 == text.length()) {
                throw error("the text ends inside an escape");
            }
            char e = text.charAt(at + 1);
            switch (e) {
                case '"', '\\', '/' -> out.append(e);
                case 'b' -> out.append('\b');
                case 'f' -> out.append('\f');
                case 'n' -> out.append('\n');
                case 'r' -> out.append('\r');
                case 't' -> out.append('\t');
                case 'u' -> {
                    int unit = 0;
                    for (int i = 2; i < 6; i++) {
                        int digit = at + i < text.length() ? hex(text.charAt(at + i)) : -1;
                        if (digit < 0) {
                            throw error("'\\u' is not followed by four hexadecimal digits");
                        }
                        unit = unit * 16 + digit;
                    }
                    // A lone surrogate is kept, as a char: whether one may stand there is the caller's to judge.
                    out.append((char) unit);
                    at += 4;
                }
                default -> throw error("'\\" + (e < 0x20 || e > 0x7E ? show(e) : String.valueOf(e))
                        + "' is not a JSON escape");
            }
            at += 2;
        }
    }

    private Object number() {
        int start = at;
        if (peek() == '-') {
            at++;
        }
        if (peek() == '0') {
            at++;
            if (isDigit(peek())) {
                throw error("a number with a leading zero");
            }
        } else if (isDigit(peek())) {
            digits();
        } else {
            throw error("a '-' not followed by a digit");
        }
        boolean integer = true;
        if (peek() == '.') {
            at++;
            if (!isDigit(peek())) {
                throw error("a '.' not followed by a digit");
            }
            digits();
            integer = false;
        }
        if (peek() == 'e' || peek() == 'E') {
            at++;
            if (peek() == '+' || peek() == '-') {
                at++;
            }
            if (!isDigit(peek())) {
                throw error("an exponent with no digit");
            }
            digits();
            integer = false;
        }
        String literal = text.substring(start, at);
        return integer ? new BigInteger(literal) : new BigDecimal(literal);
    }

    private void digits() {
        while (isDigit(peek())) {
            at++;
        }
    }

    private Object literal(String word, Object value) {
        if (!text.startsWith(word, at)) {
            throw error("unexpected " + show(text.charAt(at)) + " where a value was expected");
        }
        at += word.length();
        return value;
    }

    private void nest(int depth) {
        if (depth > MAX_DEPTH) {
            throw error("arrays and objects nested more than " + MAX_DEPTH + " deep");
        }
    }

    private void whitespace() {
        while (at < text.length()) {
            char c = text.charAt(at);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r') {
                return;
            }
            at++;
        }
    }

    private void expect(char c) {
        if (peek() != c) {
            throw error("expected '" + c + "'");
        }
        at++;
    }

    // U+FFFF stands for the end of the text: no JSON token begins with it, so every caller refuses it as it would the end.
    private char peek() {
        return at < text.length() ? text.charAt(at) : '\uFFFF';
    }

    // Not Character.digit, which takes the fullwidth digits and letters too: JSON's hexadecimal digits are ASCII.
    private static int hex(char c) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        if (c >= 'a' && c <= 'f') {
            return c - 'a' + 10;
        }
        if (c >= 'A' && c <= 'F') {
            return c - 'A' + 10;
        }
        return -1;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static String show(char c) {
        return c >= 0x20 && c <= 0x7E ? "'" + c + "'" : String.format("U+%04X", (int) c);
    }

    private IllegalArgumentException error(String what) {
        int line = 1;
        int lineStart = 0;
        for (int i = 0; i < at && i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                line++;
                lineStart = i + 1;
            }
        }
        return new IllegalArgumentException(what + ", at line " + line + ", column " + (at - lineStart + 1));
    }
}
