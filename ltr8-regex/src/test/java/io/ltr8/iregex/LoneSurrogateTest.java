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
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * RFC 9485 matches sequences of Unicode scalar values, so an input holding a lone surrogate matches no pattern,
 * however permissive, and the category source is never asked about one.
 */
class LoneSurrogateTest {

    private static final String[] PERMISSIVE = {".", ".*", "\\p{C}", "\\P{L}", "[^a]", "[\\p{C}a]*", ".*a", "a?.?"};

    @ParameterizedTest
    @ValueSource(strings = {"\uD800", "\uDFFF", "a\uD800", "\uDC00a", "\uDC00\uD83D", "a\uD83D", "\uD83D\uD83D"})
    void anInputHoldingOneMatchesNoPattern(String input) {
        for (String pattern : PERMISSIVE) {
            assertFalse(IRegex.parse(pattern).matches(input), () -> pattern);
        }
    }

    @Test
    void aPairIsOneCodePoint() {
        assertTrue(IRegex.parse(".").matches("\uD83D\uDE00"));
        assertTrue(IRegex.parse("\\p{So}").matches("\uD83D\uDE00"));
        assertFalse(IRegex.parse("..").matches("\uD83D\uDE00"));
    }

    @Test
    void theCategorySourceIsNeverAskedAboutOne() {
        List<Integer> asked = new ArrayList<>();
        IRegex regex = IRegex.parse("\\p{L}*\\p{C}*", cp -> {
            asked.add(cp);
            return Character.getType(cp);
        });
        assertFalse(regex.matches("ab\uD800c"));
        assertFalse(regex.matches("\uDC00"));
        assertEquals(Set.of((int) 'a', (int) 'b'), new HashSet<>(asked));
    }
}
