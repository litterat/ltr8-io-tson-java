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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnicodeTest {

    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void aVersionHasOneInstance(UnicodeVersion version) {
        assertSame(Unicode.ofVersion(version), Unicode.ofVersion(version));
        assertEquals(version, Unicode.ofVersion(version).version());
    }

    /** This build's toolchain is Java 25, whose character data is Unicode 16.0. */
    @Test
    void theRuntimeIsTheJdksVersion() {
        assertSame(Unicode.ofVersion(UnicodeVersion.V16_0), Unicode.runtime());
    }

    /** U+0114 LATIN CAPITAL LETTER E WITH BREVE: Allowed in 16.0's {@code IdentifierStatus.txt}, not in 17.0's. */
    @Test
    void aForcedVersionAnswersFromItsOwnIdentifierStatus() {
        assertTrue(Unicode.ofVersion(UnicodeVersion.V16_0).isIdentifierAllowed(0x0114));
        assertFalse(Unicode.ofVersion(UnicodeVersion.V17_0).isIdentifierAllowed(0x0114));
    }

    /** U+0CE6 KANNADA DIGIT ZERO maps to {@code o} in 16.0's {@code confusables.txt} and to {@code O} in 17.0's. */
    @Test
    void aForcedVersionAnswersFromItsOwnConfusables() {
        assertEquals("o", Unicode.ofVersion(UnicodeVersion.V16_0).skeleton("೦"));
        assertEquals("O", Unicode.ofVersion(UnicodeVersion.V17_0).skeleton("೦"));
    }

    @Test
    void anIntThatIsNoCodePointIsNotAllowed() {
        Unicode unicode = Unicode.ofVersion(UnicodeVersion.V16_0);
        assertFalse(unicode.isIdentifierAllowed(-1));
        assertFalse(unicode.isIdentifierAllowed(Character.MAX_CODE_POINT + 1));
        assertFalse(unicode.isIdentifierAllowed(Integer.MIN_VALUE));
        assertFalse(unicode.isIdentifierAllowed(Integer.MAX_VALUE));
    }

    /** U+0114 is Allowed in 16.0 and Restricted in 17.0; {@code $} is Restricted in both. */
    @Test
    void aRestrictedCharacterIsOneItsVersionRestrictsAndTheProfileDidNotAdd() {
        IdentifierProfile plain = IdentifierProfile.of(IdentifierProfile.Base.XID, IdentifierProfile.Base.XID,
                "", "", "", "", Normalization.NFC);
        IdentifierProfile dollar = IdentifierProfile.of(IdentifierProfile.Base.XID, IdentifierProfile.Base.XID,
                "$", "$", "", "", Normalization.NFC);
        Unicode sixteen = Unicode.ofVersion(UnicodeVersion.V16_0);
        Unicode seventeen = Unicode.ofVersion(UnicodeVersion.V17_0);
        assertTrue(sixteen.restrictedCharacter("a\u0114", plain).isEmpty());
        assertTrue(seventeen.restrictedCharacter("a\u0114", plain).orElseThrow().contains("U+0114"));
        assertTrue(sixteen.restrictedCharacter("a$", plain).orElseThrow().contains("U+0024"));
        assertTrue(sixteen.restrictedCharacter("a$", dollar).isEmpty());
        assertTrue(sixteen.restrictedCharacter("a\u200Db", plain).isEmpty());
    }

    @Test
    void anInstanceNamesItsVersion() {
        assertEquals("Unicode 16.0", Unicode.ofVersion(UnicodeVersion.V16_0).toString());
    }

    @Test
    void nullIsRefusedAtOnce() {
        assertThrows(NullPointerException.class, () -> Unicode.ofVersion(null));
    }
}
