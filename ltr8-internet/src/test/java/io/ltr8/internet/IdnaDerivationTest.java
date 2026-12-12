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
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * RFC 5892's derived property, computed by its own rules, against the last table IANA published: Unicode 12.0's
 * {@code idna-tables-properties.csv}, carried as its code point and property columns. Every code point 12.0
 * assigns must derive to 12.0's value at this library's Unicode version -- the property is built never to move
 * for an assigned code point -- and only what 12.0 left unassigned may differ.
 *
 * <p>A literal's characters beyond ASCII are escapes.
 */
class IdnaDerivationTest {

    @Test
    void everyCodePointTwelveAssignsDerivesToTwelvesValue() throws IOException {
        Idna.Property[] expected = new Idna.Property[Character.MAX_CODE_POINT + 1];
        try (BufferedReader in = new BufferedReader(new InputStreamReader(Objects.requireNonNull(
                IdnaDerivationTest.class.getResourceAsStream("idna-tables-12.0.0-properties.csv")),
                StandardCharsets.UTF_8))) {
            in.readLine();
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                String[] fields = line.split(",");
                String[] range = fields[0].split("-");
                int from = Integer.parseInt(range[0], 16);
                int to = range.length > 1 ? Integer.parseInt(range[1], 16) : from;
                for (int cp = from; cp <= to; cp++) {
                    expected[cp] = Idna.Property.valueOf(fields[1]);
                }
            }
        }
        List<String> differences = new ArrayList<>();
        int compared = 0;
        for (int cp = 0; cp <= Character.MAX_CODE_POINT; cp++) {
            if (expected[cp] == null || expected[cp] == Idna.Property.UNASSIGNED
                    || (cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE)) {
                continue;
            }
            compared++;
            Idna.Property derived = Idna.property(cp);
            if (derived != expected[cp] && differences.size() < 20) {
                differences.add("U+%04X: 12.0 says %s, derived %s".formatted(cp, expected[cp], derived));
            }
        }
        assertEquals(List.of(), differences);
        assertTrue(compared > 270_000, "compared " + compared);
    }

    @Test
    void theAsciiValuesAreLdhAlone() {
        assertEquals(Idna.Property.PVALID, Idna.property('a'));
        assertEquals(Idna.Property.PVALID, Idna.property('7'));
        assertEquals(Idna.Property.PVALID, Idna.property('-'));
        assertEquals(Idna.Property.DISALLOWED, Idna.property('A'));
        assertEquals(Idna.Property.DISALLOWED, Idna.property('_'));
        assertEquals(Idna.Property.DISALLOWED, Idna.property('.'));
    }

    /** Uppercase beyond ASCII is unstable under the fold, so a U-label never holds one. */
    @Test
    void uppercaseIsDisallowedAndItsLowercasePvalid() {
        assertEquals(Idna.Property.DISALLOWED, Idna.property('\u00DC'));
        assertEquals(Idna.Property.PVALID, Idna.property('\u00FC'));
        assertEquals(Idna.Property.DISALLOWED, Idna.property('\uFF45'));
    }

    @Test
    void theJoinersAreContextJ() {
        assertEquals(Idna.Property.CONTEXTJ, Idna.property(0x200C));
        assertEquals(Idna.Property.CONTEXTJ, Idna.property(0x200D));
    }

    /**
     * Assigned after 12.0 and derived like any other: U+1E290, a Toto letter of Unicode 14.0, is a letter; U+1E030,
     * a Cyrillic modifier letter of 15.0, has a compatibility decomposition and so is unstable.
     */
    @Test
    void aCodePointAssignedSinceTwelveDerivesToo() {
        assertEquals(Idna.Property.PVALID, Idna.property(0x1E290));
        assertEquals(Idna.Property.DISALLOWED, Idna.property(0x1E030));
        assertEquals(Idna.Property.UNASSIGNED, Idna.property(0x0378));
    }

    @Test
    void zwnjNeedsAViramaBeforeOrAJoiningContext() {
        assertTrue(Idna.permitted("\u0915\u094D\u200C\u0937", 2));
        assertTrue(Idna.permitted("\u0628\u200C\u0628", 1));
        assertFalse(Idna.permitted("ab\u200Cc", 2));
        assertFalse(Idna.permitted("\u200Cab", 0));
    }

    @Test
    void zwjNeedsAViramaBefore() {
        assertTrue(Idna.permitted("\u0915\u094D\u200D", 2));
        assertFalse(Idna.permitted("\u0628\u200D\u0628", 1));
    }

    @Test
    void theContextORules() {
        assertTrue(Idna.permitted("l\u00B7l", 1));
        assertFalse(Idna.permitted("a\u00B7l", 1));
        assertTrue(Idna.permitted("\u0375\u03B1", 0));
        assertFalse(Idna.permitted("\u0375a", 0));
        assertTrue(Idna.permitted("\u05D0\u05F3", 1));
        assertFalse(Idna.permitted("a\u05F3", 1));
        assertTrue(Idna.permitted("\u30A2\u30FB\u30A4", 1));
        assertFalse(Idna.permitted("a\u30FBb", 1));
        assertTrue(Idna.permitted("\u0628\u0661", 1));
        assertFalse(Idna.permitted("\u0661\u06F1", 0));
        assertFalse(Idna.permitted("\u06F1\u0661", 0));
    }

    /** {@code permitted} answers every code point: its property, and Appendix A's rule where it has one. */
    @Test
    void aCodePointIsPermittedByItsPropertyOrItsRule() {
        assertTrue(Idna.permitted("abc", 0), "PVALID ASCII");
        assertTrue(Idna.permitted("b\u00FCcher", 1), "PVALID beyond ASCII");
        assertTrue(Idna.permitted("l\u00B7l", 1), "CONTEXTO in context");
        assertFalse(Idna.permitted("a\u00B7l", 1), "CONTEXTO out of context");
        assertFalse(Idna.permitted("B", 0), "DISALLOWED");
        assertFalse(Idna.permitted("a\u0378", 1), "UNASSIGNED");
        assertFalse(Idna.permitted("a\uD83D\uDE00", 2), "the low half of a surrogate pair");
        // Every contextual code point here stands in context, so each index answers by its property alone.
        String label = "\u0915\u094D\u200C\u0937l\u00B7l\u0628\u200C\u0628xY";
        for (int i = 0; i < label.length(); i++) {
            boolean expected = switch (Idna.property(label.codePointAt(i))) {
                case PVALID, CONTEXTJ, CONTEXTO -> true;
                case DISALLOWED, UNASSIGNED -> false;
            };
            assertEquals(expected, Idna.permitted(label, i), "index " + i);
        }
    }

    @Test
    void aLabelOfPermittedCodePointsHasNoCharacterViolation() {
        assertEquals(Optional.empty(), Idna.characterViolation("b\u00FCcher"));
        assertEquals(Optional.empty(), Idna.characterViolation("\u0915\u094D\u200C\u0937"));
        assertEquals(Optional.empty(), Idna.characterViolation("l\u00B7l"));
        assertEquals(Optional.empty(), Idna.characterViolation(""), "the empty label is the protocol's");
        assertEquals(Optional.empty(), Idna.characterViolation("-ab-"), "hyphens are the protocol's");
        assertEquals(Optional.empty(), Idna.characterViolation("\u0301a"), "a leading mark is the protocol's");
    }

    @Test
    void theFirstCodePointNotPermittedIsTheCharacterViolation() {
        assertViolation(Violation.Rule.DISALLOWED_CHARACTER, 4, 'B', Idna.characterViolation("abc-Bx\u00B7"));
        assertViolation(Violation.Rule.DISALLOWED_CHARACTER, 1, 0x00DC, Idna.characterViolation("b\u00DCcher"));
        assertViolation(Violation.Rule.UNASSIGNED_CHARACTER, 1, 0x0378, Idna.characterViolation("a\u0378b"));
        assertViolation(Violation.Rule.CHARACTER_OUT_OF_CONTEXT, 1, 0x00B7, Idna.characterViolation("a\u00B7l"));
        assertViolation(Violation.Rule.CHARACTER_OUT_OF_CONTEXT, 2, 0x200C, Idna.characterViolation("ab\u200Cc"));
        assertViolation(Violation.Rule.DISALLOWED_CHARACTER, 1, 0x1F600,
                Idna.characterViolation("a\uD83D\uDE00"));
    }

    private static void assertViolation(Violation.Rule rule, int index, int codePoint, Optional<Violation> found) {
        Violation violation = found.orElseThrow();
        assertEquals(List.of(rule, index, codePoint),
                List.of(violation.rule(), violation.index(), violation.codePoint()), violation.message());
        assertTrue(violation.message().contains("U+%04X".formatted(codePoint)), violation.message());
    }
}
