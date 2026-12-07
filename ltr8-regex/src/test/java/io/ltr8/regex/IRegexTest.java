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
package io.ltr8.regex;

import io.ltr8.regex.RegexNode.Alternation;
import io.ltr8.regex.RegexNode.AnyChar;
import io.ltr8.regex.RegexNode.CategoryEscape;
import io.ltr8.regex.RegexNode.CharClass;
import io.ltr8.regex.RegexNode.ClassRange;
import io.ltr8.regex.RegexNode.Literal;
import io.ltr8.regex.RegexNode.Repeat;
import io.ltr8.regex.RegexNode.Sequence;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link IRegex}: parsing and subset-validating I-Regexp (RFC 9485). Proves the interoperable subset is
 * accepted, that constructs outside it (the whole point of the pin) are rejected, that a few tree shapes
 * and I-Regexp's own semantic quirks (anchors are literals) come out right, and the public contract of
 * equality, text and null.
 */
class IRegexTest {

    @Test
    void acceptsInteroperablePatterns() {
        String[] valid = {
            "",                       // empty matches the empty string
            "abc",
            "a|b|c",
            "(a|b)c",
            "colou?r",
            "a*", "a+", "b?",
            "(ab)+",
            "a{3}", "a{2,4}", "a{2,}",
            "[a-z]", "[A-Za-z0-9]", "[^0-9]", "[abc]",
            "[-a]", "[a-]", "[a.]",   // '-' as first/last is literal; '.' in a class is literal
            ".", "\\.", "\\(", "\\\\", "\\?",
            "\\p{L}", "\\P{Nd}", "\\p{Lu}\\p{Ll}*", "[\\p{L}\\p{Nd}_]",
            "192\\.168\\.0\\.1",
            "café",              // combining/accented letters are ordinary literals
            "😀+",          // a supplementary-plane code point (emoji) is a single atom
        };
        for (String pattern : valid) {
            IRegex.parse(pattern); // must not throw
        }
    }

    @Test
    void rejectsConstructsOutsideTheSubset() {
        String[] invalid = {
            "\\d", "\\w", "\\s", "\\D",      // no multi-character escapes
            "a**", "a*?", "*abc",            // stray / non-greedy quantifiers
            "(?:a)", "(?=a)",                // no non-capturing groups or lookaround
            "\\1", "\\b",                    // no back-references or word boundaries
            "[a-z-[aeiou]]",                 // no character-class subtraction
            "[]", "[^]",                     // empty / empty-negated class
            "\\p{IsBasicLatin}",             // no Unicode blocks
            "\\p{Foo}", "\\p{ll}",           // not a valid (case-sensitive) category
            "\\pL",                          // \p must be \p{...}
            "a{2,1}",                        // range out of order
            "a{", "(", "a)", "[a", "\\", "\\p{L",  // malformed
        };
        for (String pattern : invalid) {
            assertThrows(IRegexSyntaxException.class, () -> IRegex.parse(pattern),
                    () -> "expected '" + pattern + "' to be rejected");
        }
    }

    @Test
    void anchorsAreLiteralsNotAssertions() {
        assertEquals(new Literal('^', 0), tree("^"));
        assertEquals(new Literal('$', 0), tree("$"));
    }

    @Test
    void buildsTheExpectedTree() {
        assertEquals(new Repeat(new Literal('a', 0), 2, OptionalInt.of(4), 1), tree("a{2,4}"));

        Alternation alternation = assertInstanceOf(Alternation.class, tree("ab|cd"));
        assertEquals(2, alternation.alternatives().size());
        assertEquals(List.of(2), alternation.bars());
        assertInstanceOf(Sequence.class, alternation.alternatives().get(0));

        CharClass cls = assertInstanceOf(CharClass.class, tree("[^a-z0]"));
        assertTrue(cls.negated());
        assertEquals(new ClassRange('a', 'z'), cls.members().get(0));
        assertEquals(new Literal('0', 5), cls.members().get(1));

        assertEquals(new CategoryEscape(RegexCategory.Nd, true, 1), ((Sequence) tree("x\\P{Nd}")).pieces().get(1));
        assertEquals(new AnyChar(0), tree("."));
        assertEquals(new Literal('\n', 0), tree("\\n"));
        List<RegexNode.Member> escaped = List.of(new Literal(']', 1), new Literal('-', 3), new Literal('\\', 5));
        assertEquals(new CharClass(false, escaped, 0), tree("[\\]\\-\\\\]"));
    }

    @Test
    void equalWhenPatternAndCategorySourceAreEqual() {
        assertEquals(IRegex.parse("[a-z]+"), IRegex.parse("[a-z]+"));
        assertEquals(IRegex.parse("[a-z]+").hashCode(), IRegex.parse("[a-z]+").hashCode());
        assertNotEquals(IRegex.parse("[a-z]+"), IRegex.parse("[a-z]*"));

        IntUnaryOperator source = Character::getType;
        assertEquals(IRegex.parse("\\p{L}", source), IRegex.parse("\\p{L}", source));
        assertEquals(IRegex.parse("\\p{L}", source).hashCode(), IRegex.parse("\\p{L}", source).hashCode());
        // A method reference is equal only to itself, so another one names another source.
        assertNotEquals(IRegex.parse("\\p{L}"), IRegex.parse("\\p{L}", source));
        assertNotEquals(IRegex.parse("\\p{L}", source), IRegex.parse("\\p{L}", Character::getType));
        assertNotEquals(IRegex.parse("a"), "a");
    }

    @Test
    void itsTextIsThePattern() {
        IRegex regex = IRegex.parse("[A-Z]{3}-[0-9]{4}");
        assertEquals("[A-Z]{3}-[0-9]{4}", regex.pattern());
        assertEquals("[A-Z]{3}-[0-9]{4}", regex.toString());
    }

    @Test
    void refusesNull() {
        NullPointerException pattern = assertThrows(NullPointerException.class, () -> IRegex.parse(null));
        assertEquals("pattern", pattern.getMessage());
        NullPointerException source = assertThrows(NullPointerException.class, () -> IRegex.parse("a", null));
        assertEquals("generalCategory", source.getMessage());
        NullPointerException input = assertThrows(NullPointerException.class, () -> IRegex.parse("a").matches(null));
        assertEquals("input", input.getMessage());
    }

    @Test
    void onlyIRegexAndItsExceptionArePublic() {
        assertFalse(Modifier.isPublic(RegexNode.class.getModifiers()));
        assertFalse(Modifier.isPublic(RegexCategory.class.getModifiers()));
        for (Method method : IRegex.class.getMethods()) {
            assertTrue(Modifier.isPublic(method.getReturnType().getModifiers()), method::toString);
        }
    }

    private static RegexNode tree(String pattern) {
        return new IRegexParser(pattern).parse();
    }
}
