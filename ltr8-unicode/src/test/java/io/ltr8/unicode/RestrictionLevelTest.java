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

import java.lang.Character.UnicodeScript;
import java.util.List;
import java.util.Set;

import static io.ltr8.unicode.RestrictionLevel.ASCII_ONLY;
import static io.ltr8.unicode.RestrictionLevel.HIGHLY_RESTRICTIVE;
import static io.ltr8.unicode.RestrictionLevel.MINIMALLY_RESTRICTIVE;
import static io.ltr8.unicode.RestrictionLevel.MODERATELY_RESTRICTIVE;
import static io.ltr8.unicode.RestrictionLevel.SINGLE_SCRIPT;
import static io.ltr8.unicode.RestrictionLevel.UNRESTRICTED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** UTS #39 §5.1's resolved script set and §5.2's levels over it, each version by its own rules. */
class RestrictionLevelTest {

    /** Latin with U+064B ARABIC FATHATAN, whose Script is Inherited and Script_Extensions {Arab, Syrc}. */
    private static final String LATIN_FATHATAN = "aً";

    /** U+0780 THAANA LETTER HAA with U+0660 ARABIC-INDIC DIGIT ZERO, Script_Extensions {Arab, Thaa, Yezi}. */
    private static final String THAANA_DIGIT = "ހ٠";

    /** Han, hiragana and katakana: §5.1 resolves them to Jpan. */
    private static final String JAPANESE = "漢ひらカナ";

    /** Latin with U+4E2D, a Han character: Hntl from Unicode 18.0. */
    private static final String LATIN_HAN = "a中";

    /** Latin with U+3105 BOPOMOFO LETTER B, which §5.1 augments with Hanb. */
    private static final String LATIN_BOPOMOFO = "abㄅ";

    /** Latin with Cyrillic U+0430, the homograph of {@code admin}. */
    private static final String LATIN_CYRILLIC = "аdmin";

    private static final Unicode SIXTEEN = Unicode.ofVersion(UnicodeVersion.V16_0);

    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void anInheritedMarkContributesItsExtensionsAndNotEveryScript(UnicodeVersion version) {
        Unicode unicode = Unicode.ofVersion(version);
        assertFalse(unicode.admits(SINGLE_SCRIPT, LATIN_FATHATAN));
        assertTrue(unicode.admits(SINGLE_SCRIPT, "بً"), "Arabic with its own mark");
    }

    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void aCharacterSharedByScriptsJoinsEachOfThem(UnicodeVersion version) {
        assertTrue(Unicode.ofVersion(version).admits(SINGLE_SCRIPT, THAANA_DIGIT));
    }

    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void hanWithKanaIsSingleScript(UnicodeVersion version) {
        assertTrue(Unicode.ofVersion(version).admits(SINGLE_SCRIPT, JAPANESE));
        assertTrue(Unicode.ofVersion(version).admits(SINGLE_SCRIPT, "ねガ"), "Table 1a's hiragana with katakana");
    }

    /** U+0CE6 KANNADA DIGIT ZERO is {Knda, Nand} in 15.1 and gains Tutg in 16.0. */
    @Test
    void aForcedVersionJudgesByItsOwnScriptExtensions() {
        String tuluTigalari = "𑎀೦";
        assertFalse(Unicode.ofVersion(UnicodeVersion.V15_1).admits(SINGLE_SCRIPT, tuluTigalari));
        assertTrue(Unicode.ofVersion(UnicodeVersion.V16_0).admits(SINGLE_SCRIPT, tuluTigalari));
    }

    /** UTS #39 Revision 34, for 18.0, augments Latin and Han with Hntl; Revision 32, for 17.0, does not. */
    @Test
    void latinWithHanIsSingleScriptFromUnicode18() {
        assertFalse(Unicode.ofVersion(UnicodeVersion.V17_0).admits(SINGLE_SCRIPT, LATIN_HAN));
        assertTrue(Unicode.ofVersion(UnicodeVersion.V18_0).admits(SINGLE_SCRIPT, LATIN_HAN));
        assertTrue(Unicode.ofVersion(UnicodeVersion.V17_0).admits(HIGHLY_RESTRICTIVE, LATIN_HAN));
    }

    @Test
    void latinWithHanAtTheRuntimeVersionFollowsThatVersion() {
        Unicode runtime = Unicode.runtime();
        boolean hntl = runtime.version().compareTo(UnicodeVersion.V18_0) >= 0;
        assertEquals(hntl, runtime.admits(SINGLE_SCRIPT, LATIN_HAN), runtime.toString());
    }

    /**
     * Bopomofo is Recommended to 16.0 and Limited Use from 17.0 (UAX #31 Revision 43), and Latin with it is admitted
     * at both: §5.1 augments Bopomofo with Hanb, so Latn+Hanb covers it at Highly Restrictive already.
     */
    @Test
    void latinWithBopomofoIsHighlyRestrictiveInEveryVersion() {
        assertTrue(ScriptResolution.recommended(UnicodeVersion.V16_0).contains(UnicodeScript.BOPOMOFO));
        assertFalse(ScriptResolution.recommended(UnicodeVersion.V17_0).contains(UnicodeScript.BOPOMOFO));
        for (Unicode unicode : List.of(Unicode.ofVersion(UnicodeVersion.V16_0), Unicode.ofVersion(UnicodeVersion.V17_0),
                Unicode.runtime())) {
            assertFalse(unicode.admits(SINGLE_SCRIPT, LATIN_BOPOMOFO), unicode.toString());
            assertTrue(unicode.admits(HIGHLY_RESTRICTIVE, LATIN_BOPOMOFO), unicode.toString());
            assertTrue(unicode.admits(MODERATELY_RESTRICTIVE, LATIN_BOPOMOFO), unicode.toString());
        }
    }

    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void recommendedScriptsAreTable5(UnicodeVersion version) {
        Set<UnicodeScript> recommended = ScriptResolution.recommended(version);
        assertEquals(version.compareTo(UnicodeVersion.V17_0) < 0 ? 31 : 30, recommended.size());
        assertTrue(recommended.containsAll(Set.of(UnicodeScript.COMMON, UnicodeScript.INHERITED, UnicodeScript.LATIN,
                UnicodeScript.HAN, UnicodeScript.TIBETAN)));
        assertThrows(UnsupportedOperationException.class, () -> recommended.add(UnicodeScript.ADLAM));
    }

    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void highlyRestrictiveAdmitsLatinWithEachOfItsWritingSystems(UnicodeVersion version) {
        Unicode unicode = Unicode.ofVersion(version);
        for (String text : List.of("ab漢ひカ", "ab漢ㄅ", "ab漢한", "ab한",
                "abひ")) {
            assertFalse(unicode.admits(SINGLE_SCRIPT, text), text);
            assertTrue(unicode.admits(HIGHLY_RESTRICTIVE, text), text);
        }
        for (String text : List.of("abひ한", "abㄅひ", "ab한ㄅ", LATIN_CYRILLIC, "abक")) {
            assertFalse(unicode.admits(HIGHLY_RESTRICTIVE, text), text);
        }
    }

    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void moderatelyRestrictiveAdmitsLatinWithOneRecommendedScriptButCyrillicAndGreek(UnicodeVersion version) {
        Unicode unicode = Unicode.ofVersion(version);
        assertTrue(unicode.admits(MODERATELY_RESTRICTIVE, "abका"), "Devanagari");
        assertTrue(unicode.admits(MODERATELY_RESTRICTIVE, "abก"), "Thai");
        assertFalse(unicode.admits(MODERATELY_RESTRICTIVE, LATIN_CYRILLIC), "Cyrillic");
        assertFalse(unicode.admits(MODERATELY_RESTRICTIVE, "abα"), "Greek");
        assertFalse(unicode.admits(MODERATELY_RESTRICTIVE, "abकก"), "two others");
        assertFalse(unicode.admits(MODERATELY_RESTRICTIVE, "abᠠ"), "Mongolian, not Recommended");
        assertFalse(unicode.admits(MODERATELY_RESTRICTIVE, "कก"), "two others and no Latin");
    }

    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void theLevelsFromLeastToMostPermissive(UnicodeVersion version) {
        Unicode unicode = Unicode.ofVersion(version);
        assertTrue(unicode.admits(ASCII_ONLY, "admin_1"));
        assertFalse(unicode.admits(ASCII_ONLY, "café"));
        assertTrue(unicode.admits(SINGLE_SCRIPT, "café"));
        assertTrue(unicode.admits(SINGLE_SCRIPT, "имя_1"), "Cyrillic with Common");
        assertFalse(unicode.admits(SINGLE_SCRIPT, LATIN_CYRILLIC));
        for (RestrictionLevel level : List.of(MINIMALLY_RESTRICTIVE, UNRESTRICTED)) {
            assertTrue(unicode.admits(level, LATIN_CYRILLIC), level.toString());
            assertTrue(unicode.admits(level, "abकกα"), level.toString());
        }
    }

    /** §5.1 treats Zzzz as a script value like any other, and only Zyyy and Zinh as ALL. */
    @Test
    void anUnassignedCodePointIsInTheScriptUnknown() {
        assertFalse(SIXTEEN.admits(SINGLE_SCRIPT, "a͸"));
        assertTrue(SIXTEEN.admits(SINGLE_SCRIPT, "͸͹"));
    }

    @Test
    void alsoAdmittedIsJudgedByCoverage() {
        List<Set<UnicodeScript>> russian = List.of(Set.of(UnicodeScript.LATIN, UnicodeScript.CYRILLIC));
        assertTrue(SIXTEEN.admits(HIGHLY_RESTRICTIVE, LATIN_CYRILLIC, 0, LATIN_CYRILLIC.length(), russian));
        assertTrue(SIXTEEN.admits(SINGLE_SCRIPT, LATIN_CYRILLIC + "_1", 0, LATIN_CYRILLIC.length() + 2, russian));
        assertFalse(SIXTEEN.admits(HIGHLY_RESTRICTIVE, LATIN_CYRILLIC + "α", 0, LATIN_CYRILLIC.length() + 1,
                russian));
        assertTrue(SIXTEEN.admits(SINGLE_SCRIPT, LATIN_FATHATAN, 0, 2,
                List.of(Set.of(UnicodeScript.GREEK), Set.of(UnicodeScript.LATIN, UnicodeScript.SYRIAC))));
        assertFalse(SIXTEEN.admits(SINGLE_SCRIPT, LATIN_FATHATAN, 0, 2, List.of(Set.of(UnicodeScript.LATIN))));
        assertFalse(SIXTEEN.admits(ASCII_ONLY, LATIN_CYRILLIC, 0, LATIN_CYRILLIC.length(), russian));
    }

    @Test
    void aRangeIsJudgedAlone() {
        String name = "id_" + LATIN_CYRILLIC;
        assertTrue(SIXTEEN.admits(SINGLE_SCRIPT, name, 0, 2, List.of()));
        assertTrue(SIXTEEN.admits(SINGLE_SCRIPT, name, 4, name.length(), List.of()));
        assertFalse(SIXTEEN.admits(SINGLE_SCRIPT, name, 3, name.length(), List.of()));
    }

    @Test
    void theScriptsOfTextAreTheUnionOfItsExtensions() {
        assertEquals(Set.of(UnicodeScript.LATIN, UnicodeScript.ARABIC, UnicodeScript.SYRIAC),
                SIXTEEN.scripts(LATIN_FATHATAN, 0, 2));
        assertEquals(Set.of(UnicodeScript.LATIN, UnicodeScript.CYRILLIC),
                SIXTEEN.scripts(LATIN_CYRILLIC + " 1", 0, LATIN_CYRILLIC.length() + 2));
        assertEquals(Set.of(), SIXTEEN.scripts("1 _", 0, 3));
        assertEquals(Set.of(UnicodeScript.LATIN), SIXTEEN.scripts(LATIN_CYRILLIC, 1, LATIN_CYRILLIC.length()));
        assertThrows(UnsupportedOperationException.class,
                () -> SIXTEEN.scripts(LATIN_FATHATAN, 0, 2).add(UnicodeScript.GREEK));
    }
}
