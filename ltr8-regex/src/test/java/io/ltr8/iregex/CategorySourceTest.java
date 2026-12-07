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

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A caller's source of general categories judges {@code \p{..}} in place of the running JDK's; it is asked only when
 * a category escape is tested, and an answer that is no {@code Character.getType} constant a scalar value can have
 * is refused by {@link IRegex#matches}.
 */
class CategorySourceTest {

    @Test
    void theSourceJudgesInPlaceOfTheJdk() {
        IRegex upper = IRegex.parse("\\p{Lu}+", cp -> Character.UPPERCASE_LETTER);
        assertTrue(upper.matches("abc"));
        IRegex digits = IRegex.parse("[\\p{N}x]", cp -> cp == 'q' ? Character.OTHER_NUMBER : Character.OTHER_LETTER);
        assertTrue(digits.matches("q"));
        assertFalse(digits.matches("1"));
        assertTrue(digits.matches("x"));
    }

    @Test
    void theSourceIsAskedOnlyWhenACategoryEscapeIsTested() {
        AtomicInteger asked = new AtomicInteger();
        IRegex regex = IRegex.parse("[a-z]+(\\p{Nd})?", cp -> {
            asked.incrementAndGet();
            return Character.getType(cp);
        });
        assertEquals(0, asked.get());
        assertTrue(regex.matches("abc"));
        assertEquals(2, asked.get());   // 'b' and 'c': at 'a' no thread stands at the escape
        assertFalse(regex.matches("1abc"));
        assertEquals(2, asked.get());
    }

    @Test
    void everyConstantButSurrogateIsAnAnswer() {
        for (int type = 0; type <= 30; type++) {
            if (type == 17 || type == Character.SURROGATE) {
                continue;
            }
            int answer = type;
            assertEquals(type == Character.UPPERCASE_LETTER, IRegex.parse("\\p{Lu}", cp -> answer).matches("a"));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 17, Character.SURROGATE, 31, 1000})
    void anAnswerThatIsNoConstantIsRefused(int answer) {
        IRegex regex = IRegex.parse("a|b\\p{L}", cp -> answer);
        assertTrue(regex.matches("a"));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> regex.matches("b\u00E9"));
        assertEquals("the general category source returned " + answer + " for U+00E9, which is not a"
                + " Character.getType constant other than SURROGATE", e.getMessage());
    }

    @Test
    void anExceptionFromTheSourcePropagates() {
        IRegex regex = IRegex.parse("\\p{L}", cp -> {
            throw new UnsupportedOperationException("no table for U+" + Integer.toHexString(cp));
        });
        UnsupportedOperationException e = assertThrows(UnsupportedOperationException.class, () -> regex.matches("z"));
        assertEquals("no table for U+7a", e.getMessage());
    }
}
