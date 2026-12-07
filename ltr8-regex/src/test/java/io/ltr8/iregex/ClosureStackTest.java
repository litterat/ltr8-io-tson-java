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
import io.ltr8.iregex.RegexNode.Group;
import io.ltr8.iregex.RegexNode.Literal;
import io.ltr8.iregex.RegexNode.Repeat;
import io.ltr8.iregex.RegexNode.Sequence;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link NfaProgram}'s thread lists and closure stack are as large as its program and do not grow, so a pattern whose
 * epsilon closure is as deep as the program matches without overflowing them.
 */
class ClosureStackTest {

    /**
     * {@code (()?){k}} compiles to {@code k} choices whose two arms both lead to the next, then the accepting
     * instruction: each choice expanded leaves the closure stack one deeper, so it reaches the program's size.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 1000, NfaProgram.MAX_INSTRUCTIONS - 1})
    void aClosureAsDeepAsTheProgramMatches(int choices) {
        String pattern = "(()?){" + choices + "}";
        assertEquals(choices + 1, NfaProgram.size(new IRegexParser(pattern).parse()) + 1);
        IRegex regex = IRegex.parse(pattern);
        assertTrue(regex.matches(""));
        assertFalse(regex.matches("a"));
    }

    /**
     * Random patterns over {@code a} and {@code b} rich in empty groups, empty branches and nested quantifiers, the
     * shapes that make deep closures, each matched against every input of up to four characters and compared with
     * the set of positions the pattern's tree reaches. Each is matched alone and as a branch beside a run of
     * {@code c}s long enough to carry the program onto each of {@link NfaProgram}'s ways of matching.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "|c{64}", "|c{256}"})
    void randomPatternsMatchTheLanguageOfTheirTree(String beside) {
        List<String> inputs = new ArrayList<>();
        inputs.add("");
        for (int length = 1; length <= 4; length++) {
            for (int bits = 0; bits < 1 << length; bits++) {
                StringBuilder input = new StringBuilder();
                for (int i = 0; i < length; i++) {
                    input.append((bits >> i & 1) == 0 ? 'a' : 'b');
                }
                inputs.add(input.toString());
            }
        }
        Random random = new Random(9485);
        int matched = 0;
        for (int p = 0; p < 1000; p++) {
            String pattern = beside.isEmpty() ? randomPattern(random, 3) : "(" + randomPattern(random, 3) + ")" + beside;
            RegexNode tree = new IRegexParser(pattern).parse();
            IRegex regex = IRegex.parse(pattern);
            for (String input : inputs) {
                boolean expected = ends(tree, input, start()).get(input.length());
                assertEquals(expected, regex.matches(input), "\"" + pattern + "\" on \"" + input + "\"");
                matched += expected ? 1 : 0;
            }
        }
        assertTrue(matched > 1000 && matched < 1000 * inputs.size() / 2, "matched " + matched);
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
                out.append(switch (random.nextInt(depth > 0 ? 4 : 3)) {
                    case 0 -> "a";
                    case 1 -> "b";
                    case 2 -> "()";
                    default -> "(" + randomPattern(random, depth - 1) + ")";
                });
                out.append(switch (random.nextInt(8)) {
                    case 0, 1 -> "";
                    case 2 -> "?";
                    case 3 -> "*";
                    case 4 -> "+";
                    case 5 -> "{2}";
                    case 6 -> "{0,2}";
                    default -> "{1,}";
                });
            }
        }
        return out.toString();
    }

    private static BitSet start() {
        BitSet start = new BitSet();
        start.set(0);
        return start;
    }

    /** The positions of {@code input} at which a match of {@code node} begun at one of {@code starts} can end. */
    private static BitSet ends(RegexNode node, String input, BitSet starts) {
        BitSet ends = new BitSet();
        switch (node) {
            case Literal lit -> starts.stream()
                    .filter(s -> s < input.length() && input.charAt(s) == lit.codePoint())
                    .forEach(s -> ends.set(s + 1));
            case Group group -> ends.or(ends(group.body(), input, starts));
            case Sequence seq -> {
                ends.or(starts);
                for (RegexNode piece : seq.pieces()) {
                    BitSet next = ends(piece, input, ends);
                    ends.clear();
                    ends.or(next);
                }
            }
            case Alternation alt -> alt.alternatives().forEach(branch -> ends.or(ends(branch, input, starts)));
            case Repeat rep -> {
                BitSet reached = (BitSet) starts.clone();
                for (int i = 0; i < rep.min(); i++) {
                    reached = ends(rep.atom(), input, reached);
                }
                ends.or(reached);
                int optional = rep.max().isEmpty() ? input.length() + 1 : rep.max().getAsInt() - rep.min();
                for (int i = 0; i < optional; i++) {
                    reached = ends(rep.atom(), input, reached);
                    ends.or(reached);
                }
            }
            default -> throw new IllegalArgumentException("not generated: " + node);
        }
        return ends;
    }
}
