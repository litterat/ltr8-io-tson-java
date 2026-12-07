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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link NfaProgram} matches a program by sets of bits while its stopping instructions fit 64 to a word, and by
 * thread lists past that: each side of the boundary answers alike, the accepting instruction landing on the last bit
 * of a word included. {@link ClosureStackTest} compares the paths on random patterns.
 */
class MatchPathTest {

    @ParameterizedTest
    @ValueSource(ints = {1, 62, 63, 64, 65, 127, 128, 254, 255, 256, 257})
    void aRunOfOneCharacterMatchesItsLengthOnly(int count) {
        IRegex regex = IRegex.parse("a{" + count + "}");
        assertTrue(regex.matches("a".repeat(count)));
        assertFalse(regex.matches("a".repeat(count - 1)));
        assertFalse(regex.matches("a".repeat(count + 1)));
        assertFalse(regex.matches("a".repeat(count - 1) + "b"));
    }

    @ParameterizedTest
    @ValueSource(ints = {62, 63, 64, 126, 127, 254, 255, 256})
    void anOptionalTailMatchesEveryLengthItAllows(int count) {
        IRegex regex = IRegex.parse("b[a-c]{0," + count + "}");
        assertFalse(regex.matches(""));
        for (int length = 0; length <= count; length++) {
            assertTrue(regex.matches("b" + "c".repeat(length)), "length " + length);
        }
        assertFalse(regex.matches("b" + "c".repeat(count + 1)));
    }
}
