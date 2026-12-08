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
package io.ltr8.unicode.identifier;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Normalization#ASCII_CASEFOLD}: A..Z lowercased, and no other character touched; and the decomposed forms
 * the JDK's {@code Normalizer} computes.
 */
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
        assertTrue(Normalization.ASCII_CASEFOLD.isNormalized(name));
        assertFalse(Normalization.ASCII_CASEFOLD.isNormalized("Idempotency-Key"));
    }

    /** The decomposed forms of UAX #15, beside the composed ones: e with an acute, and the fi ligature. */
    @Test
    void theDecomposedFormsSplitWhatTheComposedFormsJoin() {
        String composed = "caf\u00E9";
        String decomposed = "cafe\u0301";
        assertEquals(decomposed, Normalization.NFD.apply(composed));
        assertEquals(decomposed, Normalization.NFKD.apply(composed));
        assertEquals(composed, Normalization.NFC.apply(decomposed));
        assertEquals("\uFB01", Normalization.NFD.apply("\uFB01"));
        assertEquals("fi", Normalization.NFKD.apply("\uFB01"));
        assertEquals("e\u0301", Normalization.NFKD.apply("\uFF45\u0301"));
        assertTrue(Normalization.NFD.isNormalized(decomposed));
        assertFalse(Normalization.NFD.isNormalized(composed));
        assertTrue(Normalization.NFKD.isNormalized(decomposed));
        assertFalse(Normalization.NFKD.isNormalized("\uFB01"));
        assertTrue(Normalization.NFD.isNormalized("\uFB01"));
    }

    @Test
    void eachFormReturnsTextAlreadyInItAsItIs() {
        String decomposed = "cafe\u0301";
        assertSame(decomposed, Normalization.NFD.apply(decomposed));
        assertSame(decomposed, Normalization.NFKD.apply(decomposed));
        for (Normalization form : Normalization.values()) {
            String text = form.apply("Caf\u00E9 \uFB01le");
            assertTrue(form.isNormalized(text), form.toString());
            // NFKC_CASEFOLD copies text beyond ASCII even when it is folded already.
            if (form != Normalization.NFKC_CASEFOLD) {
                assertSame(text, form.apply(text), form.toString());
            }
        }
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
