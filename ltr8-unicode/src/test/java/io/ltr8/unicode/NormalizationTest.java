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
package io.ltr8.unicode;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link Normalization#ASCII_CASEFOLD}: A..Z lowercased, and no other character touched. */
class NormalizationTest {

    @Test
    void asciiCasefoldLowercasesAsciiLetters() {
        assertEquals("content-type", Normalization.ASCII_CASEFOLD.apply("Content-Type"));
        assertEquals("cafÉ", Normalization.ASCII_CASEFOLD.apply("CAFÉ"));
    }

    @Test
    void asciiCasefoldReturnsAFoldedTextAsItIs() {
        String name = "idempotency-key";
        assertSame(name, Normalization.ASCII_CASEFOLD.apply(name));
        assertTrue(Normalization.ASCII_CASEFOLD.holds(name));
        assertFalse(Normalization.ASCII_CASEFOLD.holds("Idempotency-Key"));
    }

    @Test
    void asciiCasefoldLeavesCompatibilityCharactersAlone() {
        assertEquals("Ｃontent", Normalization.ASCII_CASEFOLD.apply("Ｃontent"));
        assertEquals("Keep", Normalization.ASCII_CASEFOLD.apply("Keep"));
        assertEquals("preſent", Normalization.ASCII_CASEFOLD.apply("preſent"));
        assertEquals("ab­c", Normalization.ASCII_CASEFOLD.apply("AB­C"));
    }

    @Test
    void asciiCasefoldDoesNotNormalize() {
        assertEquals("é", Normalization.ASCII_CASEFOLD.apply("É"));
    }
}
