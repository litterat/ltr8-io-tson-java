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
import static org.junit.jupiter.api.Assertions.assertTrue;

/** RFC 5893's six conditions, one label at a time. Characters beyond ASCII are escapes. */
class BidiRuleTest {

    private static final Idna IDNA = Unicode.idna();

    /** {@code مثال}, Arabic for "example". */
    private static final String ARABIC = "مثال";

    /** {@code שלום}, Hebrew. */
    private static final String HEBREW = "שלום";

    @Test
    void rightToLeftTextMakesABidiName() {
        assertTrue(IDNA.hasRightToLeft(ARABIC));
        assertTrue(IDNA.hasRightToLeft("a١"));
        assertFalse(IDNA.hasRightToLeft("example"));
    }

    @Test
    void wellFormedLabelsPass() {
        assertTrue(IDNA.bidiViolation(ARABIC).isEmpty());
        assertTrue(IDNA.bidiViolation(HEBREW + "1").isEmpty());
        assertTrue(IDNA.bidiViolation("example").isEmpty());
        assertTrue(IDNA.bidiViolation("abc1").isEmpty());
    }

    @Test
    void aLabelMustBeginInOneDirection() {
        assertTrue(IDNA.bidiViolation("1abc").orElseThrow().contains("rule 1"));
    }

    @Test
    void aRightToLeftLabelHoldsNoLeftToRightCharacter() {
        assertTrue(IDNA.bidiViolation(HEBREW + "a").orElseThrow().contains("rule 2"));
    }

    @Test
    void aRightToLeftLabelEndsRightToLeftOrInADigit() {
        assertTrue(IDNA.bidiViolation(HEBREW + "-").orElseThrow().contains("rule 3"));
    }

    @Test
    void aRightToLeftLabelMixesNoDigitSystems() {
        assertEquals(true, IDNA.bidiViolation(ARABIC + "1١").orElseThrow().contains("rule 4"));
    }

    @Test
    void aLeftToRightLabelHoldsNoRightToLeftCharacter() {
        assertTrue(IDNA.bidiViolation("a" + HEBREW).orElseThrow().contains("rule 5"));
    }

    @Test
    void aLeftToRightLabelEndsLeftToRightOrInADigit() {
        assertTrue(IDNA.bidiViolation("abc-").orElseThrow().contains("rule 6"));
    }
}
