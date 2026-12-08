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
 * <p>No literal character beyond ASCII appears in this source; each is an escape.
 */
class IdnaDerivationTest {

    private static final Idna IDNA = Unicode.idna();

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
            Idna.Property derived = IDNA.property(cp);
            if (derived != expected[cp] && differences.size() < 20) {
                differences.add("U+%04X: 12.0 says %s, derived %s".formatted(cp, expected[cp], derived));
            }
        }
        assertEquals(List.of(), differences);
        assertTrue(compared > 270_000, "compared " + compared);
    }

    @Test
    void theAsciiValuesAreLdhAlone() {
        assertEquals(Idna.Property.PVALID, IDNA.property('a'));
        assertEquals(Idna.Property.PVALID, IDNA.property('7'));
        assertEquals(Idna.Property.PVALID, IDNA.property('-'));
        assertEquals(Idna.Property.DISALLOWED, IDNA.property('A'));
        assertEquals(Idna.Property.DISALLOWED, IDNA.property('_'));
        assertEquals(Idna.Property.DISALLOWED, IDNA.property('.'));
    }

    /** Uppercase beyond ASCII is unstable under the fold, so a U-label never holds one. */
    @Test
    void uppercaseIsDisallowedAndItsLowercasePvalid() {
        assertEquals(Idna.Property.DISALLOWED, IDNA.property('Ü'));
        assertEquals(Idna.Property.PVALID, IDNA.property('ü'));
        assertEquals(Idna.Property.DISALLOWED, IDNA.property('ｅ'));
    }

    @Test
    void theJoinersAreContextJ() {
        assertEquals(Idna.Property.CONTEXTJ, IDNA.property(0x200C));
        assertEquals(Idna.Property.CONTEXTJ, IDNA.property(0x200D));
    }

    /**
     * Assigned after 12.0 and derived like any other: U+1E290, a Toto letter of Unicode 14.0, is a letter; U+1E030,
     * a Cyrillic modifier letter of 15.0, has a compatibility decomposition and so is unstable.
     */
    @Test
    void aCodePointAssignedSinceTwelveDerivesToo() {
        assertEquals(Idna.Property.PVALID, IDNA.property(0x1E290));
        assertEquals(Idna.Property.DISALLOWED, IDNA.property(0x1E030));
        assertEquals(Idna.Property.UNASSIGNED, IDNA.property(0x0378));
    }

    @Test
    void zwnjNeedsAViramaBeforeOrAJoiningContext() {
        assertTrue(IDNA.permitted("क्‌ष", 2));
        assertTrue(IDNA.permitted("ب‌ب", 1));
        assertFalse(IDNA.permitted("ab‌c", 2));
        assertFalse(IDNA.permitted("‌ab", 0));
    }

    @Test
    void zwjNeedsAViramaBefore() {
        assertTrue(IDNA.permitted("क्‍", 2));
        assertFalse(IDNA.permitted("ب‍ب", 1));
    }

    @Test
    void theContextORules() {
        assertTrue(IDNA.permitted("l·l", 1));
        assertFalse(IDNA.permitted("a·l", 1));
        assertTrue(IDNA.permitted("͵α", 0));
        assertFalse(IDNA.permitted("͵a", 0));
        assertTrue(IDNA.permitted("א׳", 1));
        assertFalse(IDNA.permitted("a׳", 1));
        assertTrue(IDNA.permitted("ア・イ", 1));
        assertFalse(IDNA.permitted("a・b", 1));
        assertTrue(IDNA.permitted("ب١", 1));
        assertFalse(IDNA.permitted("١۱", 0));
        assertFalse(IDNA.permitted("۱١", 0));
    }

    /** {@code permitted} answers every code point: its property, and Appendix A's rule where it has one. */
    @Test
    void aCodePointIsPermittedByItsPropertyOrItsRule() {
        assertTrue(IDNA.permitted("abc", 0), "PVALID ASCII");
        assertTrue(IDNA.permitted("b\u00FCcher", 1), "PVALID beyond ASCII");
        assertTrue(IDNA.permitted("l\u00B7l", 1), "CONTEXTO in context");
        assertFalse(IDNA.permitted("a\u00B7l", 1), "CONTEXTO out of context");
        assertFalse(IDNA.permitted("B", 0), "DISALLOWED");
        assertFalse(IDNA.permitted("a\u0378", 1), "UNASSIGNED");
        assertFalse(IDNA.permitted("a\uD83D\uDE00", 2), "the low half of a surrogate pair");
        // Every contextual code point here stands in context, so each index answers by its property alone.
        String label = "\u0915\u094D\u200C\u0937l\u00B7l\u0628\u200C\u0628xY";
        for (int i = 0; i < label.length(); i++) {
            boolean expected = switch (IDNA.property(label.codePointAt(i))) {
                case PVALID, CONTEXTJ, CONTEXTO -> true;
                case DISALLOWED, UNASSIGNED -> false;
            };
            assertEquals(expected, IDNA.permitted(label, i), "index " + i);
        }
    }

    @Test
    void aLabelOfPermittedCodePointsHasNoCharacterViolation() {
        assertEquals(Optional.empty(), IDNA.characterViolation("b\u00FCcher"));
        assertEquals(Optional.empty(), IDNA.characterViolation("\u0915\u094D\u200C\u0937"));
        assertEquals(Optional.empty(), IDNA.characterViolation("l\u00B7l"));
        assertEquals(Optional.empty(), IDNA.characterViolation(""), "the empty label is the protocol's");
        assertEquals(Optional.empty(), IDNA.characterViolation("-ab-"), "hyphens are the protocol's");
        assertEquals(Optional.empty(), IDNA.characterViolation("\u0301a"), "a leading mark is the protocol's");
    }

    @Test
    void theFirstCodePointNotPermittedIsTheCharacterViolation() {
        assertViolation(Violation.Rule.DISALLOWED_CHARACTER, 4, 'B', IDNA.characterViolation("abc-Bx\u00B7"));
        assertViolation(Violation.Rule.DISALLOWED_CHARACTER, 1, 0x00DC, IDNA.characterViolation("b\u00DCcher"));
        assertViolation(Violation.Rule.UNASSIGNED_CHARACTER, 1, 0x0378, IDNA.characterViolation("a\u0378b"));
        assertViolation(Violation.Rule.CHARACTER_OUT_OF_CONTEXT, 1, 0x00B7, IDNA.characterViolation("a\u00B7l"));
        assertViolation(Violation.Rule.CHARACTER_OUT_OF_CONTEXT, 2, 0x200C, IDNA.characterViolation("ab\u200Cc"));
        assertViolation(Violation.Rule.DISALLOWED_CHARACTER, 1, 0x1F600,
                IDNA.characterViolation("a\uD83D\uDE00"));
    }

    private static void assertViolation(Violation.Rule rule, int index, int codePoint, Optional<Violation> found) {
        Violation violation = found.orElseThrow();
        assertEquals(List.of(rule, index, codePoint),
                List.of(violation.rule(), violation.index(), violation.codePoint()), violation.message());
        assertTrue(violation.message().contains("U+%04X".formatted(codePoint)), violation.message());
    }
}
