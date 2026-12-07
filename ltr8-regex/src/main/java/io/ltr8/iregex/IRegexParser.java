/*
 * Copyright (c) 2026, Litterat Pty Ltd. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.ltr8.iregex;

import io.ltr8.iregex.RegexNode.Alternation;
import io.ltr8.iregex.RegexNode.AnyChar;
import io.ltr8.iregex.RegexNode.CategoryEscape;
import io.ltr8.iregex.RegexNode.CharClass;
import io.ltr8.iregex.RegexNode.ClassRange;
import io.ltr8.iregex.RegexNode.Group;
import io.ltr8.iregex.RegexNode.Literal;
import io.ltr8.iregex.RegexNode.Member;
import io.ltr8.iregex.RegexNode.Repeat;
import io.ltr8.iregex.RegexNode.Sequence;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.OptionalInt;

/**
 * A parser for the grammar of RFC 9485 (I-Regexp), producing a {@link RegexNode} tree.
 * Code-point addressed (surrogate pairs are single atoms), so supplementary-plane characters parse. The
 * grammar itself is the subset gate: anything the productions don't admit -- {@code \d}/{@code \w}/{@code
 * \s}, character-class subtraction, capture/back-references, lookaround, Unicode blocks, non-greedy
 * quantifiers -- is a {@link IRegexSyntaxException}, no separate rejection pass needed. Each refusal is
 * reported at the first code point of the construct refused, which is why a production records where it starts
 * before it advances. A fragment of the pattern a description quotes is shown as {@link IRegexSyntaxException#show}
 * makes it.
 * <p>The groups open are kept on a stack of their own rather than the Java stack, so that a parse takes the same
 * Java stack however deeply the pattern nests; {@link #MAX_NESTING} bounds that heap stack and the tree's depth.
 *
 * <p>The ABNF productions quoted on the methods of this class are from section 3 of RFC 9485, and carry its terms:
 *
 * <p>Copyright (c) 2023 IETF Trust and the persons identified as authors of the code. All rights reserved.
 *
 * <p>Redistribution and use in source and binary forms, with or without modification, is permitted pursuant to, and
 * subject to the license terms contained in, the Revised BSD License set forth in Section 4.c of the IETF Trust's
 * Legal Provisions Relating to IETF Documents (https://trustee.ietf.org/license-info).
 */
final class IRegexParser {

    /** The deepest nesting of groups admitted. */
    static final int MAX_NESTING = 1000;

    /** The code points of an unknown category's name that its description quotes. */
    private static final int CATEGORY_NAME_SHOWN = 16;

    private final String source;
    private final int[] cp;
    private int pos;

    IRegexParser(String source) {
        this.source = source;
        this.cp = source.codePoints().toArray();
    }

    /** {@code i-regexp} to end of input, with the {@code "(" i-regexp ")"} of each group. */
    RegexNode parse() {
        Deque<Level> open = new ArrayDeque<>();
        Level level = new Level(-1);
        while (!atEnd()) {
            int c = current();
            if (c == '|') {
                level.bar(pos);
                advance();
            } else if (c == ')') {
                if (open.isEmpty()) {
                    throw error("unexpected ')'");
                }
                advance();
                RegexNode group = new Group(level.close());
                level = open.pop();
                level.add(piece(group));
            } else if (c == '(') {
                if (open.size() == MAX_NESTING) {
                    throw error("groups are nested too deeply");
                }
                open.push(level);
                level = new Level(pos);
                advance();
            } else {
                level.add(piece(atom()));
            }
        }
        if (!open.isEmpty()) {
            throw error("expected ')'", level.start);
        }
        return level.close();
    }

    // ── Grammar productions ──────────────────────────────────────────────────

    /**
     * {@code i-regexp = branch *( "|" branch )} and {@code branch = *piece}, as far as they are read: the whole
     * pattern's, or a group's, opened at {@code start}.
     */
    private static final class Level {

        private final int start;
        private final List<RegexNode> branches = new ArrayList<>();
        private final List<Integer> bars = new ArrayList<>();
        private List<RegexNode> pieces = new ArrayList<>();

        Level(int start) {
            this.start = start;
        }

        void add(RegexNode piece) {
            pieces.add(piece);
        }

        void bar(int position) {
            branches.add(branch());
            bars.add(position);
            pieces = new ArrayList<>();
        }

        RegexNode close() {
            branches.add(branch());
            return branches.size() == 1 ? branches.get(0) : new Alternation(branches, bars);
        }

        private RegexNode branch() {
            return pieces.size() == 1 ? pieces.get(0) : new Sequence(pieces);
        }
    }

    /** {@code piece = atom [ quantifier ]}, the atom read. */
    private RegexNode piece(RegexNode atom) {
        int start = pos;
        Quant q = quantifier();
        return q == null ? atom : new Repeat(atom, q.min(), q.max(), start);
    }

    /** {@code atom = NormalChar / charClass}; a group is read by {@link #parse}. */
    private RegexNode atom() {
        int c = current();
        int start = pos;
        if (c == '.') {
            advance();
            return new AnyChar(start);
        }
        if (c == '\\') {
            return escape();
        }
        if (c == '[') {
            return charClassExpr();
        }
        if (isNormalChar(c)) {
            advance();
            return new Literal(c, start);
        }
        throw error("unexpected '" + display(c) + "' where an atom was expected");
    }

    /** {@code SingleCharEsc} (a literal) or {@code charClassEsc} ({@code \p}/{@code \P}). */
    private RegexNode escape() {
        int start = pos;
        advance(); // the backslash
        if (atEnd()) {
            throw error("trailing '\\' escape", start);
        }
        int c = current();
        if (c == 'p' || c == 'P') {
            return categoryEscape(start);
        }
        return new Literal(singleCharEsc(start), start);
    }

    /** {@code catEsc}/{@code complEsc} -- {@code \p{Cat}}/{@code \P{Cat}}; current is {@code p}/{@code P}. */
    private CategoryEscape categoryEscape(int start) {
        boolean complement = current() == 'P';
        advance(); // 'p' or 'P'
        expect('{', start);
        StringBuilder name = new StringBuilder();
        while (!atEnd() && current() != '}') {
            name.appendCodePoint(current());
            advance();
        }
        expect('}', start);
        return new CategoryEscape(category(name.toString(), start), complement, start);
    }

    /** {@code charClassExpr = "[" [ "^" ] ( "-" / CCE1 ) *CCE1 [ "-" ] "]"} */
    private CharClass charClassExpr() {
        int start = pos;
        advance(); // '['
        boolean negated = !atEnd() && current() == '^';
        if (negated) {
            advance();
        }
        List<Member> members = new ArrayList<>();
        boolean first = true;
        while (true) {
            if (atEnd()) {
                throw error("unterminated character class", start);
            }
            int c = current();
            if (c == ']') {
                if (first) {
                    throw error("empty character class", start);
                }
                break;
            }
            if (c == '-' && peekAt(pos + 1) == -1) {
                // Only a range or the closing ']' may follow a '-', so the class, not the '-', is cut short.
                throw error("unterminated character class", start);
            }
            if (c == '-' && (first || peekAt(pos + 1) == ']')) {
                // A '-' is a literal only as the first member or immediately before the closing ']'.
                members.add(new Literal('-', pos));
                advance();
            } else if (c == '\\' && (peekAt(pos + 1) == 'p' || peekAt(pos + 1) == 'P')) {
                int escape = pos;
                advance(); // '\'
                members.add(categoryEscape(escape));
            } else {
                int low = pos;
                int lo = ccChar();
                if (!atEnd() && current() == '-' && peekAt(pos + 1) != -1 && peekAt(pos + 1) != ']') {
                    advance(); // '-'
                    int hi = ccChar();
                    if (hi < lo) {
                        throw error("character range '" + display(lo) + "-" + display(hi) + "' is out of order",
                                low);
                    }
                    members.add(new ClassRange(lo, hi));
                } else {
                    members.add(new Literal(lo, low));
                }
            }
            first = false;
        }
        advance(); // ']'
        return new CharClass(negated, members, start);
    }

    /** {@code CCchar} -- a bare class character or a {@code SingleCharEsc}. */
    private int ccChar() {
        int c = current();
        int start = pos;
        if (c == '\\') {
            advance();
            if (atEnd()) {
                throw error("trailing '\\' in character class", start);
            }
            return singleCharEsc(start);
        }
        if (isCCchar(c)) {
            advance();
            return c;
        }
        throw error("'" + display(c) + "' is not valid inside a character class", start);
    }

    /** A {@code SingleCharEsc} body (the char after the {@code \} at {@code start}); the code point it denotes. */
    private int singleCharEsc(int start) {
        int c = current();
        int decoded = switch (c) {
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 't' -> '\t';
            default -> {
                if (isSingleCharEscMeta(c)) {
                    yield c;
                }
                throw error("'\\" + display(c) + "' is not a valid I-Regexp escape", start);
            }
        };
        advance();
        return decoded;
    }

    /** {@code quantifier} -- {@code * + ?} or a {@code {n}}/{@code {n,}}/{@code {n,m}} range; null if none. */
    private Quant quantifier() {
        if (atEnd()) {
            return null;
        }
        return switch (current()) {
            case '*' -> { advance(); yield new Quant(0, OptionalInt.empty()); }
            case '+' -> { advance(); yield new Quant(1, OptionalInt.empty()); }
            case '?' -> { advance(); yield new Quant(0, OptionalInt.of(1)); }
            case '{' -> rangeQuantifier();
            default -> null;
        };
    }

    /** {@code range-quantifier = "{" QuantExact [ "," [ QuantExact ] ] "}"} */
    private Quant rangeQuantifier() {
        int start = pos;
        advance(); // '{'
        int min = quantExact(start);
        OptionalInt max;
        if (!atEnd() && current() == ',') {
            advance();
            if (!atEnd() && current() == '}') {
                max = OptionalInt.empty(); // {n,}
            } else {
                int m = quantExact(start);
                if (m < min) {
                    throw error("quantifier {" + min + "," + m + "} is out of order", start);
                }
                max = OptionalInt.of(m);
            }
        } else {
            max = OptionalInt.of(min); // {n}
        }
        expect('}', start);
        return new Quant(min, max);
    }

    /** {@code QuantExact = 1*DIGIT}, inside the quantifier at {@code start}. */
    private int quantExact(int start) {
        if (atEnd() || !isDigit(current())) {
            throw error("expected a decimal quantity", start);
        }
        long value = 0;
        while (!atEnd() && isDigit(current())) {
            value = value * 10 + (current() - '0');
            if (value > Integer.MAX_VALUE) {
                throw error("quantifier is too large", start);
            }
            advance();
        }
        return (int) value;
    }

    // ── Character-class predicates (verbatim from the RFC's code-point ranges) ─

    /** {@code NormalChar} -- every code point except the twelve metacharacters and the surrogate range. */
    private static boolean isNormalChar(int c) {
        return (c >= 0x00 && c <= 0x27)          // up to '
            || c == 0x2C || c == 0x2D            // , -
            || (c >= 0x2F && c <= 0x3E)          // / .. > (excludes '.')
            || (c >= 0x40 && c <= 0x5A)          // @ A-Z
            || (c >= 0x5E && c <= 0x7A)          // ^ _ ` a-z
            || (c >= 0x7E && c <= 0xD7FF)        // ~ .. (before surrogates)
            || (c >= 0xE000 && c <= 0x10FFFF);   // (after surrogates)
        // excluded: ( ) * + . ? [ \ ] { | } and D800-DFFF
    }

    /** {@code CCchar} -- a bare character permitted inside a class (excludes {@code - [ \ ]} and surrogates). */
    private static boolean isCCchar(int c) {
        return (c >= 0x00 && c <= 0x2C)          // up to ',' (excludes '-')
            || (c >= 0x2E && c <= 0x5A)          // . .. Z (excludes '[')
            || (c >= 0x5E && c <= 0xD7FF)        // ^ .. (excludes '\' and ']')
            || (c >= 0xE000 && c <= 0x10FFFF);
    }

    /** The metacharacters a {@code SingleCharEsc} may escape (besides {@code \n \r \t}). */
    private static boolean isSingleCharEscMeta(int c) {
        return (c >= 0x28 && c <= 0x2B)          // ( ) * +
            || c == '-' || c == '.' || c == '?'
            || (c >= 0x5B && c <= 0x5E)          // [ \ ] ^
            || (c >= 0x7B && c <= 0x7D);         // { | }
    }

    private static boolean isDigit(int c) {
        return c >= '0' && c <= '9';
    }

    private RegexCategory category(String name, int start) {
        try {
            return RegexCategory.valueOf(name);
        } catch (IllegalArgumentException e) {
            boolean cut = name.codePointCount(0, name.length()) > CATEGORY_NAME_SHOWN;
            String shown = cut ? name.substring(0, name.offsetByCodePoints(0, CATEGORY_NAME_SHOWN)) + "..." : name;
            throw error("'\\p{" + IRegexSyntaxException.show(shown) + "}' is not a valid I-Regexp Unicode category",
                    start);
        }
    }

    // ── Cursor ───────────────────────────────────────────────────────────────

    private boolean atEnd() {
        return pos >= cp.length;
    }

    private int current() {
        return cp[pos];
    }

    private int peekAt(int index) {
        return index >= 0 && index < cp.length ? cp[index] : -1;
    }

    private void advance() {
        pos++;
    }

    /** Consumes {@code ch}, or refuses the construct begun at {@code start} that needed it. */
    private void expect(int ch, int start) {
        if (atEnd() || cp[pos] != ch) {
            throw error("expected '" + display(ch) + "'", start);
        }
        pos++;
    }

    private IRegexSyntaxException error(String message) {
        return error(message, pos);
    }

    private IRegexSyntaxException error(String message, int at) {
        return new IRegexSyntaxException(message, source, at);
    }

    private static String display(int codePoint) {
        return IRegexSyntaxException.show(Character.toString(codePoint));
    }

    /** A parsed quantifier's bounds; {@code max} empty means unbounded. */
    private record Quant(int min, OptionalInt max) {}
}
