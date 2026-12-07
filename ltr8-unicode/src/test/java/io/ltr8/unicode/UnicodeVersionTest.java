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
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnicodeVersionTest {

    @Test
    void aVersionIsWrittenAsMajorAndMinor() {
        assertEquals("15.0", UnicodeVersion.V15_0.toString());
        assertEquals("16.0", UnicodeVersion.V16_0.toString());
        assertEquals("18.0", UnicodeVersion.V18_0.toString());
    }

    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void nfcReadsWhatToStringWrites(UnicodeVersion version) {
        assertEquals(version, UnicodeVersion.of(version.toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"16", "16.0.0", "14.0", "19.0", "V16_0", ""})
    void textNamingNoCarriedVersionIsRefusedWithTheCarriedOnes(String text) {
        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> UnicodeVersion.of(text));
        assertTrue(refusal.getMessage().contains("'" + text + "'"), refusal.getMessage());
        assertTrue(refusal.getMessage().contains("[15.0, 15.1, 16.0, 17.0, 18.0]"), refusal.getMessage());
    }

    @Test
    void nullIsRefusedAtOnce() {
        assertThrows(NullPointerException.class, () -> UnicodeVersion.of(null));
    }
}
