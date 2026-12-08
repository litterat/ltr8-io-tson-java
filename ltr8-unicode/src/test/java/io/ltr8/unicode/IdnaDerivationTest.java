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
}
