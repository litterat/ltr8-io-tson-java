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

import io.ltr8.unicode.identifier.data.GeneralCategories;
import io.ltr8.unicode.identifier.data.RangeTable;
import io.ltr8.unicode.identifier.tables.UcdFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link VersionDetection} driven by each carried version's {@code DerivedGeneralCategory.txt} in place of
 * {@link Character#getType(int)}: a JDK whose character data is that file, or that file changed at a few code points.
 */
class VersionDetectionTest {

    /** General_Category's 30 values, as {@link Character#getType(int)} reports each. */
    private static final Map<String, Byte> CATEGORIES = Map.ofEntries(
            Map.entry("Cn", Character.UNASSIGNED), Map.entry("Lu", Character.UPPERCASE_LETTER),
            Map.entry("Ll", Character.LOWERCASE_LETTER), Map.entry("Lt", Character.TITLECASE_LETTER),
            Map.entry("Lm", Character.MODIFIER_LETTER), Map.entry("Lo", Character.OTHER_LETTER),
            Map.entry("Mn", Character.NON_SPACING_MARK), Map.entry("Me", Character.ENCLOSING_MARK),
            Map.entry("Mc", Character.COMBINING_SPACING_MARK), Map.entry("Nd", Character.DECIMAL_DIGIT_NUMBER),
            Map.entry("Nl", Character.LETTER_NUMBER), Map.entry("No", Character.OTHER_NUMBER),
            Map.entry("Zs", Character.SPACE_SEPARATOR), Map.entry("Zl", Character.LINE_SEPARATOR),
            Map.entry("Zp", Character.PARAGRAPH_SEPARATOR), Map.entry("Cc", Character.CONTROL),
            Map.entry("Cf", Character.FORMAT), Map.entry("Co", Character.PRIVATE_USE),
            Map.entry("Cs", Character.SURROGATE), Map.entry("Pd", Character.DASH_PUNCTUATION),
            Map.entry("Ps", Character.START_PUNCTUATION), Map.entry("Pe", Character.END_PUNCTUATION),
            Map.entry("Pc", Character.CONNECTOR_PUNCTUATION), Map.entry("Po", Character.OTHER_PUNCTUATION),
            Map.entry("Sm", Character.MATH_SYMBOL), Map.entry("Sc", Character.CURRENCY_SYMBOL),
            Map.entry("Sk", Character.MODIFIER_SYMBOL), Map.entry("So", Character.OTHER_SYMBOL),
            Map.entry("Pi", Character.INITIAL_QUOTE_PUNCTUATION), Map.entry("Pf", Character.FINAL_QUOTE_PUNCTUATION));

    /** Plane 4, which no Unicode version assigns. */
    private static final int UNASSIGNED_PLANE = 0x40000;

    private final List<String> warnings = new ArrayList<>();

    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void eachVersionIsRecognisedExactlyAndWithoutAWarning(UnicodeVersion version) throws IOException {
        assertEquals(version, detect(generalCategory(version)));
        assertEquals(List.of(), warnings);
    }

    @Test
    void aJdkNewerThanEveryTableGetsTheNewestAndOneWarning() throws IOException {
        byte[] newer = generalCategory(UnicodeVersion.V18_0);
        for (int cp = UNASSIGNED_PLANE; cp < UNASSIGNED_PLANE + 16; cp++) {
            newer[cp] = Character.OTHER_LETTER;
        }
        assertEquals(UnicodeVersion.V18_0, detect(newer));
        assertOneWarningNaming(UnicodeVersion.V18_0);
    }

    /** U+20C1 SAUDI RIYAL SIGN, new in 17.0, carried by a JDK whose character data is otherwise 16.0. */
    @Test
    void aBackportedCharacterGetsTheVersionItWasBackportedToAndOneWarning() throws IOException {
        byte[] backported = generalCategory(UnicodeVersion.V16_0);
        backported[0x20C1] = generalCategory(UnicodeVersion.V17_0)[0x20C1];
        assertEquals(Character.CURRENCY_SYMBOL, backported[0x20C1]);
        assertEquals(UnicodeVersion.V16_0, detect(backported));
        assertOneWarningNaming(UnicodeVersion.V16_0);
    }

    /** No carried version's new characters are all assigned, so the oldest answers. */
    @Test
    void aJdkMatchingNoneAndAssigningNothingNewGetsTheOldestAndOneWarning() throws IOException {
        byte[] older = generalCategory(UnicodeVersion.V15_0);
        older['A'] = Character.UNASSIGNED;
        assertEquals(UnicodeVersion.V15_0, detect(older));
        assertOneWarningNaming(UnicodeVersion.V15_0);
    }

    @Test
    void theNewlyAssignedCodePointsAreEachVersionsFileLessThePrevious() throws IOException {
        UnicodeVersion[] versions = UnicodeVersion.values();
        for (int i = 1; i < versions.length; i++) {
            byte[] previous = generalCategory(versions[i - 1]);
            byte[] current = generalCategory(versions[i]);
            BitSet expected = new BitSet();
            for (int cp = 0; cp < current.length; cp++) {
                if (current[cp] != Character.UNASSIGNED && previous[cp] == Character.UNASSIGNED) {
                    expected.set(cp);
                }
            }
            BitSet carried = new BitSet();
            RangeTable table = GeneralCategories.newlyAssigned(versions[i]);
            for (int cp = 0; cp < current.length; cp++) {
                if (table.contains(cp)) {
                    carried.set(cp);
                }
            }
            assertEquals(expected, carried, "assigned in " + versions[i] + ", not in " + versions[i - 1]);
        }
    }

    private UnicodeVersion detect(byte[] generalCategory) {
        return VersionDetection.detect(cp -> generalCategory[cp], warnings::add);
    }

    private void assertOneWarningNaming(UnicodeVersion version) {
        assertEquals(1, warnings.size(), warnings.toString());
        String warning = warnings.getFirst();
        assertTrue(warning.contains("matches no Unicode version"), warning);
        assertTrue(warning.contains("Unicode " + version + ";"), warning);
        assertTrue(warning.contains("Unicode.ofVersion(UnicodeVersion)"), warning);
    }

    /** {@code version}'s General_Category at every code point, as {@link Character#getType(int)} reports it. */
    private static byte[] generalCategory(UnicodeVersion version) throws IOException {
        UcdFile file = UcdTablesTest.file(UcdTablesTest.directory(version), "DerivedGeneralCategory.txt");
        byte[] types = new byte[Character.MAX_CODE_POINT + 1];
        for (Map.Entry<String, Byte> category : CATEGORIES.entrySet()) {
            file.where(1, category.getKey()).stream().forEach(cp -> types[cp] = category.getValue());
        }
        return types;
    }
}
