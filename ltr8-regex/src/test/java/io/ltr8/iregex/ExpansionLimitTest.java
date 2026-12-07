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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.Random;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * The expansion limit is judged at {@link IRegex#parse}, agrees exactly with the automaton the pattern compiles to,
 * and is refused at the construct that crosses it; {@link IRegex#matches} never meets it.
 */
class ExpansionLimitTest {

    private static final String TOO_LARGE = "pattern expands to too many states to compile";

    /** Each exactly at the limit of 200,000 instructions, the final accepting one included. */
    @ParameterizedTest
    @ValueSource(strings = {
        "a{199999}",                // 199,999 copies
        "a{1,100000}",              // 1 + 99,999 optional copies of two instructions each
        "(a{199997})*",             // a star is its atom and two
        "(a{1000}){199}a{999}",
        "a{199996}|b",              // an alternation adds a choice and a jump per branch but the last
        "[a-z]{199999}",
    })
    void acceptsAPatternAtTheLimit(String pattern) {
        IRegex regex = IRegex.parse(pattern);
        assertEquals(NfaProgram.MAX_INSTRUCTIONS, NfaProgram.size(new IRegexParser(pattern).parse()) + 1);
        assertFalse(regex.matches("b".repeat(3)));
    }

    static Stream<Arguments> onePast() {
        return Stream.of(
                arguments("a{200000}", 1),
                arguments("a{2,100001}", 1),
                arguments("(a{199998})*", 11),
                arguments("(a{1000}){199}a{1000}", 15),
                arguments("a{199997}|b", 10),         // the last branch's own instruction crosses
                arguments("a{199999}b", 9),           // a character, not a repetition, crosses
                arguments("a{199999}.", 9),
                arguments("a{199999}\\p{L}", 9),
                arguments("a{199999}[bc]", 9),
                arguments("[a-z]{200000}", 5));
    }

    @ParameterizedTest
    @MethodSource("onePast")
    void refusesOnePastTheLimitAtTheConstructThatCrosses(String pattern, int position) {
        assertEquals(NfaProgram.MAX_INSTRUCTIONS + 1, NfaProgram.size(new IRegexParser(pattern).parse()) + 1);
        IRegexSyntaxException e = assertThrows(IRegexSyntaxException.class, () -> IRegex.parse(pattern));
        assertEquals(TOO_LARGE, e.description());
        assertEquals(position, e.position());
    }

    static Stream<Arguments> crossings() {
        return Stream.of(
                arguments("(a{1000}){1000}", 9),      // the inner repeat fits; the outer's copies cross
                arguments("(a{300000}){2}", 2),       // the inner repeat crosses on its own
                arguments("a{0,1000000}", 1),
                arguments("x((ab){1000}){1000}", 13),
                arguments("a{199998}|b", 9),          // the first branch's jump crosses, which is its '|'
                arguments("(a{199998}|b)", 10),
                arguments("a{199997}|b|c", 11),       // the second branch's choice crosses, which is its '|'
                arguments("a{199999}(b)?", 12),       // an optional atom's choice is its quantifier's
                arguments("a{199998}(bc)?", 10),      // the first copy of an optional atom is the atom's own
                // Capped while sized, so three levels of the largest quantity cannot overflow.
                arguments("((a{2147483647}){2147483647}){2147483647}", 3));
    }

    @ParameterizedTest
    @MethodSource("crossings")
    void refusesAtTheConstructThatCrosses(String pattern, int position) {
        IRegexSyntaxException e = assertThrows(IRegexSyntaxException.class, () -> IRegex.parse(pattern));
        assertEquals(TOO_LARGE, e.description());
        assertEquals(position, e.position());
    }

    @Test
    void aRepeatOfZeroCompilesToNothingHoweverLargeItsAtom() {
        IRegex regex = IRegex.parse("x(a{1000000}){0}((a{1000}){1000}){0}");
        assertTrue(regex.matches("x"));
        assertFalse(regex.matches("xa"));
    }

    /**
     * An atom that compiles to nothing is repeated at no cost however large its quantity, and an atom holding many
     * that compile to nothing costs its instructions per copy, not its length. Neither pattern finishes where the
     * builder walks the atom once per copy.
     */
    @ParameterizedTest
    @ValueSource(strings = {"(){2147483647}", "((){2147483647}){2147483647}", "x(a{0}){2147483647}", "(()|){99999}"})
    void anAtomThatCompilesToNothingCostsNothingToRepeat(String pattern) {
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            IRegex regex = IRegex.parse(pattern);
            assertTrue(regex.matches(pattern.startsWith("x") ? "x" : ""));
            assertFalse(regex.matches("a"));
        });
    }

    @Test
    void aCopyCostsTheInstructionsItAddsNotTheLengthOfItsAtom() {
        String pattern = "(" + "()".repeat(100_000) + "a){199998}";
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            IRegex regex = IRegex.parse(pattern);
            assertTrue(regex.matches("a".repeat(199_998)));
            assertFalse(regex.matches("a".repeat(199_997)));
        });
    }

    @Test
    void aPatternAtTheLimitMatchesWithoutThrowing() {
        IRegex regex = IRegex.parse("a{1,100000}");
        assertTrue(regex.matches("a"));
        assertTrue(regex.matches("a".repeat(100_000)));
        assertFalse(regex.matches("a".repeat(100_001)));
        assertFalse(regex.matches(""));
    }

    /**
     * Random patterns of nested groups, alternations and quantifiers, sized about the limit. {@link NfaProgram}
     * throws {@link IllegalStateException} where its size and its builder disagree, so a pattern accepted here
     * compiled to exactly the size judged, and one refused was judged past the limit.
     */
    @Test
    void theSizeJudgedAtParseIsTheSizeBuilt() {
        Random random = new Random(9485);
        int accepted = 0;
        int refused = 0;
        for (int i = 0; i < 2000; i++) {
            String pattern = randomPattern(random, 3);
            long size = NfaProgram.size(new IRegexParser(pattern).parse()) + 1;
            if (size <= NfaProgram.MAX_INSTRUCTIONS) {
                IRegex.parse(pattern).matches("ab");
                accepted++;
            } else {
                IRegexSyntaxException e = assertThrows(IRegexSyntaxException.class, () -> IRegex.parse(pattern));
                assertEquals(TOO_LARGE, e.description(), pattern);
                refused++;
            }
        }
        assertTrue(accepted > 200 && refused > 200, "accepted " + accepted + ", refused " + refused);
    }

    private static String randomPattern(Random random, int depth) {
        StringBuilder out = new StringBuilder();
        int branches = 1 + random.nextInt(3);
        for (int b = 0; b < branches; b++) {
            if (b > 0) {
                out.append('|');
            }
            int pieces = random.nextInt(4);
            for (int p = 0; p < pieces; p++) {
                if (depth > 0 && random.nextInt(3) == 0) {
                    out.append('(').append(randomPattern(random, depth - 1)).append(')');
                } else {
                    out.append(switch (random.nextInt(4)) {
                        case 0 -> "a";
                        case 1 -> ".";
                        case 2 -> "[a-c]";
                        default -> "\\p{L}";
                    });
                }
                out.append(switch (random.nextInt(7)) {
                    case 0 -> "";
                    case 1 -> "*";
                    case 2 -> "+";
                    case 3 -> "?";
                    case 4 -> "{" + random.nextInt(120) + "}";
                    case 5 -> "{" + random.nextInt(60) + ",}";
                    default -> {
                        int min = random.nextInt(60);
                        yield "{" + min + "," + (min + random.nextInt(60)) + "}";
                    }
                });
            }
        }
        return out.toString();
    }
}
