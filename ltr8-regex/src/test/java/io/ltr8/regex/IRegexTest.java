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

import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link IRegex}: parsing and subset-validating I-Regexp (RFC 9485). Proves the interoperable subset is
 * accepted, that constructs outside it (the whole point of the pin) are rejected, and that a few AST shapes
 * and I-Regexp's own semantic quirks (anchors are literals, {@code .} excludes line terminators) come out
 * right.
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
        // I-Regexp has no anchors: ^ and $ are ordinary literal characters.
        assertEquals(new Literal('^'), IRegex.parse("^").ast());
        assertEquals(new Literal('$'), IRegex.parse("$").ast());
    }

    @Test
    void buildsTheExpectedAst() {
        assertEquals(new Repeat(new Literal('a'), 2, OptionalInt.of(4)), IRegex.parse("a{2,4}").ast());

        RegexNode alt = IRegex.parse("ab|cd").ast();
        Alternation alternation = assertInstanceOf(Alternation.class, alt);
        assertEquals(2, alternation.alternatives().size());
        assertInstanceOf(Sequence.class, alternation.alternatives().get(0));

        CharClass cls = assertInstanceOf(CharClass.class, IRegex.parse("[^a-z0]").ast());
        assertTrue(cls.negated());
        assertEquals(new ClassRange('a', 'z'), cls.members().get(0));
        assertEquals(new Literal('0'), cls.members().get(1));

        CategoryEscape cat = assertInstanceOf(CategoryEscape.class, IRegex.parse("\\P{Nd}").ast());
        assertEquals(RegexCategory.Nd, cat.category());
        assertTrue(cat.complement());

        assertInstanceOf(AnyChar.class, IRegex.parse(".").ast());
    }

    @Test
    void reportsThePositionOfAFailure() {
        IRegexSyntaxException e = assertThrows(IRegexSyntaxException.class, () -> IRegex.parse("ab\\d"));
        assertEquals(3, e.position());          // the 'd' after the backslash
        assertFalse(e.getMessage().isBlank());
    }
}
