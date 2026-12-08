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
 * Spot checks of {@code toNFKC_Casefold}, one per way the derivation can go wrong. The whole property is checked
 * against {@code DerivedNormalizationProps.txt} by {@link UcdTablesTest}.
 */
class NfkcCasefoldTest {

    @Test
    void asciiLowercases() {
        assertEquals("content-type", Unicode.nfkcCasefold("Content-Type"));
    }

    @Test
    void foldedAsciiComesBackAsItIs() {
        String name = "idempotency-key";
        assertSame(name, Unicode.nfkcCasefold(name));
    }

    @Test
    void compatibilityCharactersFoldToTheirAsciiForms() {
        assertEquals("content", Unicode.nfkcCasefold("Ｃｏｎｔｅｎｔ"));
        assertEquals("file", Unicode.nfkcCasefold("ﬁle"));
        assertEquals("k", Unicode.nfkcCasefold("K"));
    }

    @Test
    void sharpSFoldsToTwoLettersAndTheCapitalNeedsASecondPass() {
        assertEquals("strasse", Unicode.nfkcCasefold("straße"));
        assertEquals("ss", Unicode.nfkcCasefold("ẞ"));
    }

    @Test
    void dotlessIFoldsToItself() {
        assertEquals("ı", Unicode.nfkcCasefold("ı"));
        assertEquals("i̇", Unicode.nfkcCasefold("İ"));
    }

    @Test
    void cherokeeFoldsToUppercase() {
        assertEquals("Ꭰ", Unicode.nfkcCasefold("ꭰ"));
        assertEquals("Ᏸ", Unicode.nfkcCasefold("ᏸ"));
        assertEquals("Ꭰ", Unicode.nfkcCasefold("Ꭰ"));
    }

    @Test
    void finalSigmaAndMicroFoldToTheirOrdinaryForms() {
        assertEquals("σ", Unicode.nfkcCasefold("ς"));
        assertEquals("μ", Unicode.nfkcCasefold("µ"));
    }

    @Test
    void defaultIgnorablesAreRemoved() {
        assertEquals("ab", Unicode.nfkcCasefold("a‍b"));
        assertEquals("ab", Unicode.nfkcCasefold("a­b"));
        assertTrue(NfkcCasefold.isDefaultIgnorable(0xe0001));
        assertFalse(NfkcCasefold.isDefaultIgnorable('a'));
    }

    @Test
    void theResultIsNfc() {
        assertEquals("café", Unicode.nfkcCasefold("CAFÉ"));
    }

    @Test
    void isFoldedTellsAFoldedTextFromOneThatIsNot() {
        assertTrue(NfkcCasefold.isFolded("straße".replace("ß", "ss")));
        assertFalse(NfkcCasefold.isFolded("Straße"));
    }
}
