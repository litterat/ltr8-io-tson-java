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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link IRegex#matches}: full-match (whole-string) I-Regexp matching. Covers the combinators and
 * quantifiers, Unicode category and code-point handling, I-Regexp's own quirks (anchors are literals,
 * {@code .} excludes line terminators), and -- the point of a Thompson NFA -- that a pattern which hangs a
 * backtracking engine runs in linear time here.
 */
class IRegexMatchTest {

    private static boolean matches(String pattern, String input) {
        return IRegex.parse(pattern).matches(input);
    }

    @Test
    void matchesTheWholeStringNotASubstring() {
        assertTrue(matches("abc", "abc"));
        assertFalse(matches("abc", "abcd"));
        assertFalse(matches("abc", "ab"));
        assertFalse(matches("abc", "xabc"));
    }

    @Test
    void alternationAndGrouping() {
        assertTrue(matches("a|b|c", "b"));
        assertFalse(matches("a|b|c", "d"));
        assertTrue(matches("(ab)+", "abab"));
        assertFalse(matches("(ab)+", "aba"));
        assertTrue(matches("(a|b)*c", "aabbc"));
        assertTrue(matches("(a|b)*c", "c"));
        assertFalse(matches("(a|b)*c", "aab"));
    }

    @Test
    void quantifiers() {
        assertTrue(matches("a*", ""));
        assertTrue(matches("a*", "aaa"));
        assertFalse(matches("a+", ""));
        assertTrue(matches("a+", "aaa"));
        assertTrue(matches("colou?r", "color"));
        assertTrue(matches("colou?r", "colour"));
        assertFalse(matches("colou?r", "colouur"));
        assertTrue(matches("a{2,3}", "aa"));
        assertTrue(matches("a{2,3}", "aaa"));
        assertFalse(matches("a{2,3}", "a"));
        assertFalse(matches("a{2,3}", "aaaa"));
        assertTrue(matches("a{2,}", "aaaaa"));
        assertTrue(matches("a{3}", "aaa"));
    }

    @Test
    void characterClassesAndDot() {
        assertTrue(matches("[a-z]+", "abc"));
        assertFalse(matches("[a-z]+", "abc1"));
        assertFalse(matches("[a-z]+", ""));
        assertTrue(matches("[^0-9]", "a"));
        assertFalse(matches("[^0-9]", "5"));
        assertTrue(matches("a.c", "abc"));
        assertTrue(matches("a.c", "a c"));
        assertFalse(matches("a.c", "a\nc")); // '.' excludes line terminators
        assertFalse(matches(".", "\n"));
        assertFalse(matches(".", "\r"));
        assertFalse(matches(".", ""));
    }

    @Test
    void unicodeCategoriesAndCodePoints() {
        assertTrue(matches("\\p{Nd}+", "2026"));
        assertTrue(matches("\\p{Nd}", "٥"));      // Arabic-Indic digit five is also Nd
        assertFalse(matches("\\p{Nd}+", "12a"));
        assertTrue(matches("\\p{Lu}\\p{Ll}*", "Hello"));
        assertFalse(matches("\\p{Lu}\\p{Ll}*", "hello")); // must start uppercase
        assertTrue(matches("\\P{Nd}", "a"));
        assertFalse(matches("\\P{Nd}", "5"));
        assertTrue(matches("café", "café"));  // accented literal
        assertTrue(matches("😀+", "😀😀")); // supplementary-plane atom (emoji)
        assertFalse(matches("😀+", "😀x"));
    }

    @Test
    void classesOfSingleCharactersCategoriesAndEscapes() {
        assertTrue(matches("[a_]+", "a_a"));
        assertFalse(matches("[a_]", "b"));
        assertTrue(matches("[\\p{L}_]+", "Ab_"));
        assertFalse(matches("[\\p{L}_]", "1"));
        assertTrue(matches("[\\]\\-\\\\]+", "]-\\"));
        assertFalse(matches("[\\]\\-\\\\]", "a"));
        assertTrue(matches("[^\\p{Nd}a]", "b"));
        assertFalse(matches("[^\\p{Nd}a]", "7"));
    }

    @Test
    void emptyBranchesAndGroupsAndNestedQuantifiers() {
        assertTrue(matches("|", ""));
        assertFalse(matches("|", "a"));
        assertTrue(matches("()", ""));
        assertFalse(matches("()", "a"));
        assertTrue(matches("(a*)*", ""));
        assertTrue(matches("(a*)*", "aaa"));
        assertFalse(matches("(a*)*", "ab"));
        assertTrue(matches("(a{0})*", ""));
        assertFalse(matches("(a{0})*", "a"));
        assertTrue(matches("(a|)*", ""));
        assertTrue(matches("(a|)*", "aa"));
        assertFalse(matches("(a|)*", "b"));
    }

    @Test
    void aHyphenFirstOrLastInAClassIsLiteral() {
        assertTrue(matches("[--]", "-"));
        assertFalse(matches("[--]", "a"));
        assertFalse(matches("[--]", "--"));
        assertTrue(matches("[^-]", "a"));
        assertFalse(matches("[^-]", "-"));
        assertTrue(matches("[\\p{L}-]", "-"));
        assertTrue(matches("[\\p{L}-]", "x"));
        assertFalse(matches("[\\p{L}-]", "1"));
    }

    @Test
    void everyMetacharacterEscapesToItself() {
        String metas = "()*+-.?[\\]^{|}";
        for (char meta : metas.toCharArray()) {
            String escaped = "\\" + meta;
            assertTrue(matches(escaped, String.valueOf(meta)), escaped);
            assertTrue(matches("[" + escaped + "]", String.valueOf(meta)), escaped);
            assertFalse(matches(escaped, "a"), escaped);
        }
    }

    @Test
    void theRfcsCharacterRangesAtTheirEdges() {
        // NormalChar and CCchar run to the surrogates and resume after them; each edge is an ordinary character.
        int[] edges = {0x00, 0x27, 0x2C, 0x2F, 0x3E, 0x40, 0x5A, 0x5E, 0x7A, 0x7E, 0xD7FF, 0xE000, 0x10FFFF};
        for (int cp : edges) {
            String c = Character.toString(cp);
            assertTrue(matches(c, c), () -> Integer.toHexString(cp));
            assertTrue(matches("[a" + c + "]", c), () -> Integer.toHexString(cp));
        }
        assertTrue(matches("[.]", "."));
        assertTrue(matches("[\\P{L}]+", "1 !"));
        assertFalse(matches("[\\P{L}]", "a"));
        assertTrue(matches("[\uD7FF-\uE000]", "\uE000"));
    }

    @Test
    void controlEscapes() {
        assertTrue(matches("a\\nb\\rc\\td", "a\nb\rc\td"));
        assertFalse(matches("\\n", "n"));
        assertTrue(matches("[\\t\\n]+", "\t\n\t"));
    }

    @Test
    void matchesAnyCharSequenceAndAgainOnTheSameInstance() {
        IRegex regex = IRegex.parse("(ab)+");
        assertTrue(regex.matches(new StringBuilder("abab")));
        assertFalse(regex.matches(new StringBuilder("aba")));
        assertTrue(regex.matches("ab"));
        assertTrue(regex.matches(java.nio.CharBuffer.wrap("ababab")));
    }

    @Test
    void anchorsAreLiteralsAndTheEmptyPatternMatchesOnlyEmpty() {
        assertTrue(matches("^a$", "^a$"));   // ^ and $ are literal characters in I-Regexp
        assertFalse(matches("^a$", "a"));
        assertTrue(matches("", ""));
        assertFalse(matches("", "x"));
    }

    @Test
    @Timeout(value = 5, unit = TimeUnit.SECONDS)
    void isLinearTimeWhereABacktrackingEngineWouldHang() {
        // (a+)+b over a long run of 'a' with no 'b' is a classic catastrophic-backtracking case; a Thompson
        // NFA decides it in linear time. A backtracking engine would not return before the timeout.
        String input = "a".repeat(40);
        assertFalse(matches("(a+)+b", input));
        assertTrue(matches("(a+)+b", input + "b"));
    }
}
