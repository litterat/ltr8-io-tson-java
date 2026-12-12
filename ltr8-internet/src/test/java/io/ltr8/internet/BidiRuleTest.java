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
package io.ltr8.internet;

import io.ltr8.internet.Idna.Violation;
import io.ltr8.internet.Idna.Violation.Rule;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** RFC 5893's six conditions, one label at a time. A literal's characters beyond ASCII are escapes. */
class BidiRuleTest {

    /** {@code مثال}, Arabic for "example". */
    private static final String ARABIC = "\u0645\u062B\u0627\u0644";

    /** {@code שלום}, Hebrew. */
    private static final String HEBREW = "\u05E9\u05DC\u05D5\u05DD";

    /** What a caller routes on: the rule, the {@code String} index and the code point. */
    private static List<Object> where(String label) {
        Violation violation = Idna.bidiViolation(label).orElseThrow();
        return List.of(violation.rule(), violation.index(), violation.codePoint());
    }

    @Test
    void rightToLeftTextMakesABidiName() {
        assertTrue(Idna.hasRightToLeft(ARABIC));
        assertTrue(Idna.hasRightToLeft("a\u0661"));
        assertFalse(Idna.hasRightToLeft("example"));
    }

    @Test
    void wellFormedLabelsPass() {
        assertTrue(Idna.bidiViolation(ARABIC).isEmpty());
        assertTrue(Idna.bidiViolation(HEBREW + "1").isEmpty());
        assertTrue(Idna.bidiViolation("example").isEmpty());
        assertTrue(Idna.bidiViolation("abc1").isEmpty());
    }

    @Test
    void aLabelMustBeginInOneDirection() {
        assertTrue(Idna.bidiViolation("1abc").orElseThrow().message().contains("rule 1"));
        assertEquals(List.of(Rule.BIDI_RULE_1, 0, (int) '1'), where("1abc"));
    }

    @Test
    void aRightToLeftLabelHoldsNoLeftToRightCharacter() {
        assertTrue(Idna.bidiViolation(HEBREW + "a").orElseThrow().message().contains("rule 2"));
        assertEquals(List.of(Rule.BIDI_RULE_2, 4, (int) 'a'), where(HEBREW + "a"));
    }

    @Test
    void aRightToLeftLabelEndsRightToLeftOrInADigit() {
        assertTrue(Idna.bidiViolation(HEBREW + "-").orElseThrow().message().contains("rule 3"));
        assertEquals(List.of(Rule.BIDI_RULE_3, 4, (int) '-'), where(HEBREW + "-"));
    }

    @Test
    void aRightToLeftLabelMixesNoDigitSystems() {
        assertEquals(true, Idna.bidiViolation(ARABIC + "1\u0661").orElseThrow().message().contains("rule 4"));
        assertEquals(List.of(Rule.BIDI_RULE_4, -1, -1), where(ARABIC + "1\u0661"));
    }

    @Test
    void aLeftToRightLabelHoldsNoRightToLeftCharacter() {
        assertTrue(Idna.bidiViolation("a" + HEBREW).orElseThrow().message().contains("rule 5"));
        assertEquals(List.of(Rule.BIDI_RULE_5, 1, 0x05E9), where("a" + HEBREW));
    }

    @Test
    void aLeftToRightLabelEndsLeftToRightOrInADigit() {
        assertTrue(Idna.bidiViolation("abc-").orElseThrow().message().contains("rule 6"));
        assertEquals(List.of(Rule.BIDI_RULE_6, 3, (int) '-'), where("abc-"));
    }

    /** Rules 3 and 6 judge the last character before any trailing NSM, and point at it. */
    @Test
    void anEndingRuleNamesTheLastCharacterThatIsNoMark() {
        assertEquals(List.of(Rule.BIDI_RULE_6, 3, (int) '-'), where("abc-\u0301\u0301"));
        assertEquals(List.of(Rule.BIDI_RULE_3, 4, (int) '-'), where(HEBREW + "-\u0301"));
    }
}
