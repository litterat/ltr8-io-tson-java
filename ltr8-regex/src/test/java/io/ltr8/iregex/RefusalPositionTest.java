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

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * Every refusal {@link IRegexParser} makes, each reported at the code-point index of the first code point of the
 * construct refused, a construct cut short by the end of the pattern included.
 */
class RefusalPositionTest {

    static Stream<Arguments> refusals() {
        return Stream.of(
                arguments("a)", "unexpected ')'", 1),
                arguments("*abc", "unexpected '*' where an atom was expected", 0),
                arguments("a**", "unexpected '*' where an atom was expected", 2),
                arguments("a\\", "trailing '\\' escape", 1),
                arguments("\\d", "'\\d' is not a valid I-Regexp escape", 0),
                arguments("ab\\d", "'\\d' is not a valid I-Regexp escape", 2),
                arguments("[\\d]", "'\\d' is not a valid I-Regexp escape", 1),
                arguments("\\&", "'\\&' is not a valid I-Regexp escape", 0),     // below the lowest metacharacter
                arguments("[\\~]", "'\\~' is not a valid I-Regexp escape", 1),   // above the highest
                arguments("\\pL", "expected '{'", 0),
                arguments("\\p{L", "expected '}'", 0),
                arguments("\\p{", "expected '}'", 0),
                arguments("\\P{L", "expected '}'", 0),
                arguments("[\\p{L]", "expected '}'", 1),
                arguments("\\p{IsGreek}", "'\\p{IsGreek}' is not a valid I-Regexp Unicode category", 0),
                arguments("[a\\p{Foo}]", "'\\p{Foo}' is not a valid I-Regexp Unicode category", 2),
                arguments("[a", "unterminated character class", 0),
                arguments("[", "unterminated character class", 0),
                arguments("x[a-", "unterminated character class", 1),
                arguments("[--", "unterminated character class", 0),
                arguments("[^-", "unterminated character class", 0),
                arguments("[a-b-", "unterminated character class", 0),
                arguments("[\\p{L}-", "unterminated character class", 0),
                arguments("[a-\\", "trailing '\\' in character class", 3),
                arguments("[\\p", "expected '{'", 1),
                arguments("[\\p{", "expected '}'", 1),
                // Refused whatever follows: no range ends at a bare '-'.
                arguments("[a--]", "'-' is not valid inside a character class", 3),
                arguments("[]", "empty character class", 0),
                arguments("[^]", "empty character class", 0),
                arguments("x[z-a]", "character range 'z-a' is out of order", 2),
                arguments("[\\--!]", "character range '--!' is out of order", 1),
                arguments("[\\", "trailing '\\' in character class", 1),
                arguments("[a[]", "'[' is not valid inside a character class", 2),
                arguments("a{2,1}", "quantifier {2,1} is out of order", 1),
                arguments("a{", "expected a decimal quantity", 1),
                arguments("a{,3}", "expected a decimal quantity", 1),
                arguments("a{2,x}", "expected a decimal quantity", 1),
                arguments("a{2,", "expected a decimal quantity", 1),
                arguments("a{2147483648}", "quantifier is too large", 1),
                arguments("a{2", "expected '}'", 1),
                arguments("a{2,3", "expected '}'", 1),
                arguments("(a", "expected ')'", 0),
                arguments("a(b(c)", "expected ')'", 1),
                arguments("((a)", "expected ')'", 0),
                // Counted in code points, so a supplementary character is one.
                arguments("\uD83D\uDE00\\d", "'\\d' is not a valid I-Regexp escape", 1),
                arguments("a{200000}", "pattern expands to too many states to compile", 1));
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void refusesAtTheFirstCodePointOfTheConstruct(String pattern, String description, int position) {
        IRegexSyntaxException e = assertThrows(IRegexSyntaxException.class, () -> IRegex.parse(pattern));
        assertEquals(description, e.description());
        assertEquals(position, e.position());
        assertEquals(pattern, e.pattern());
        assertEquals(description + " (at position " + position + " in \"" + pattern + "\")", e.getMessage());
    }
}
