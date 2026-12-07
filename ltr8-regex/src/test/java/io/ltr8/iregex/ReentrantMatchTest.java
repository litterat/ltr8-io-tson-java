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
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * A category source runs inside {@link IRegex#matches} and may itself match, on the same pattern or another, on the
 * same thread: the inner match and the outer one each answer as if alone, and an exception from the source leaves
 * the next match on the thread answering correctly. The patterns run on both the small and the large path.
 */
class ReentrantMatchTest {

    private static final IRegex OTHER = IRegex.parse("(\\p{L}|[0-9]){0,70}");

    @ParameterizedTest
    @ValueSource(strings = {"(\\p{Lu}|[a-z])+[0-9]?", "(\\p{L}\\p{N}?){1,3}", "\\p{Lu}[a-z]*|[a-z]\\p{Ll}{0,70}",
        "(\\p{Lu}|[a-z]){0,40}[0-9]?\\p{Ll}?"})
    void aSourceThatMatchesWithinAMatchChangesNoAnswer(String pattern) {
        IRegex plain = IRegex.parse(pattern);
        IRegex[] self = new IRegex[1];
        int[] depth = {0};
        IntUnaryOperator source = cp -> {
            if (depth[0] < 2) {
                depth[0]++;
                try {
                    assertEquals(plain.matches("Ab1"), self[0].matches("Ab1"));
                    assertEquals(true, OTHER.matches("b1A"));
                } finally {
                    depth[0]--;
                }
            }
            return Character.getType(cp);
        };
        self[0] = IRegex.parse(pattern, source);
        for (String input : inputs("Ab1", 4)) {
            assertEquals(plain.matches(input), self[0].matches(input), "\"" + pattern + "\" on \"" + input + "\"");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"(\\p{Lu}|[a-z])+[0-9]?", "\\p{Lu}[a-z]*|[a-z]\\p{Ll}{0,70}"})
    void aMatchAfterTheSourceThrowsAnswersCorrectly(String pattern) {
        IRegex plain = IRegex.parse(pattern);
        IRegex throwing = IRegex.parse(pattern, cp -> {
            if (cp == '!') {
                throw new UnsupportedOperationException("no table");
            }
            return cp == '?' ? -1 : Character.getType(cp);
        });
        for (String input : inputs("Ab1", 4)) {
            assertThrows(UnsupportedOperationException.class, () -> throwing.matches("a!" + input));
            assertThrows(IllegalArgumentException.class, () -> throwing.matches("a?" + input));
            assertEquals(plain.matches(input), throwing.matches(input), "\"" + pattern + "\" on \"" + input + "\"");
        }
    }

    private static List<String> inputs(String alphabet, int maxLength) {
        List<String> inputs = new ArrayList<>();
        inputs.add("");
        for (int start = 0; start < inputs.size(); start++) {
            String prefix = inputs.get(start);
            if (prefix.length() < maxLength) {
                for (char c : alphabet.toCharArray()) {
                    inputs.add(prefix + c);
                }
            }
        }
        return inputs;
    }
}
