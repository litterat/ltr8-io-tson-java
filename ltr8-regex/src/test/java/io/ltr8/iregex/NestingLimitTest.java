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
import org.junit.jupiter.params.provider.ValueSource;

import java.util.stream.Stream;

import static io.ltr8.iregex.IRegexParser.MAX_NESTING;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * Groups nest at most {@link IRegexParser#MAX_NESTING} deep, refused past that at {@link IRegex#parse}, and neither a
 * pattern nested to the limit nor a long run of any other construct takes more stack than a small thread has: no
 * {@link StackOverflowError} escapes {@code parse} or {@code matches}.
 */
class NestingLimitTest {

    /** Nested to the limit, with a quantifier, a branch or a sequence on every level. */
    static Stream<Arguments> nestedToTheLimit() {
        int d = MAX_NESTING;
        return Stream.of(
                arguments("(".repeat(d) + "a" + ")*".repeat(d), "aa"),
                arguments("(".repeat(d) + "a" + ")?".repeat(d), "a"),
                arguments("(".repeat(d) + "a" + "){1}".repeat(d), "a"),
                arguments("(".repeat(d) + "a" + "){0,1}".repeat(d), ""),
                arguments("(b".repeat(d) + "a" + "|c)*".repeat(d), "bbc"),
                arguments("(".repeat(d) + "a" + "b)*".repeat(d), "bb"),
                arguments("(".repeat(d) + "a" + ")".repeat(d), "a"));
    }

    @ParameterizedTest
    @MethodSource("nestedToTheLimit")
    void aPatternNestedToTheLimitParsesAndMatchesOnASmallStack(String pattern, String input) {
        SmallStack.run(() -> {
            IRegex regex = IRegex.parse(pattern);
            assertTrue(regex.matches(input));
            assertFalse(regex.matches("x"));
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "a", "x|", "[a](b)"})
    void oneLevelPastTheLimitIsRefusedAtTheGroupThatCrosses(String prefix) {
        int d = MAX_NESTING + 1;
        String pattern = prefix + "(".repeat(d) + "a" + ")".repeat(d);
        IRegexSyntaxException e = assertThrows(IRegexSyntaxException.class, () -> IRegex.parse(pattern));
        assertEquals("groups are nested too deeply", e.description());
        assertEquals(prefix.length() + MAX_NESTING, e.position());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void theLimitCountsOpenGroupsNotGroups(int siblings) {
        String nested = "(".repeat(MAX_NESTING) + "a" + ")".repeat(MAX_NESTING);
        assertTrue(IRegex.parse(nested.repeat(siblings)).matches("a".repeat(siblings)));
    }

    @ParameterizedTest
    @ValueSource(ints = {MAX_NESTING + 1, 100_000})
    void aDeeperNestIsRefusedOnASmallStack(int depth) {
        SmallStack.run(() -> {
            IRegexSyntaxException e = assertThrows(IRegexSyntaxException.class,
                    () -> IRegex.parse("(".repeat(depth) + "a" + ")".repeat(depth)));
            assertEquals(MAX_NESTING, e.position());
        });
    }

    /** 100,000 of one construct side by side, each pattern within the expansion limit, and an input it matches. */
    static Stream<Arguments> longRuns() {
        int n = 100_000;
        return Stream.of(
                arguments("|".repeat(n - 1), ""),                          // branches
                arguments("a".repeat(n), "a".repeat(n)),                   // pieces of a sequence
                arguments("(a)".repeat(n), "a".repeat(n)),                 // groups
                arguments("()".repeat(n), ""),                             // groups compiling to nothing
                arguments("a?".repeat(n - 1), "a"),                        // quantified pieces
                arguments("\\.".repeat(n), ".".repeat(n)),                 // escapes
                arguments("\\p{L}".repeat(n), "a".repeat(n)),              // category escapes
                arguments("[" + "\\p{Nd}".repeat(n) + "a]", "a"),          // class members, categories
                arguments("[" + "b-c".repeat(n) + "a]", "a"));             // class members, ranges
    }

    @ParameterizedTest
    @MethodSource("longRuns")
    void noOtherConstructTakesStackPerElement(String pattern, String input) {
        SmallStack.run(() -> assertTrue(IRegex.parse(pattern).matches(input)));
    }
}
