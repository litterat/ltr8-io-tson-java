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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.lang.Character.UnicodeScript;
import java.util.List;
import java.util.Set;

import static io.ltr8.unicode.identifier.RestrictionLevel.ASCII_ONLY;
import static io.ltr8.unicode.identifier.RestrictionLevel.HIGHLY_RESTRICTIVE;
import static io.ltr8.unicode.identifier.RestrictionLevel.MINIMALLY_RESTRICTIVE;
import static io.ltr8.unicode.identifier.RestrictionLevel.MODERATELY_RESTRICTIVE;
import static io.ltr8.unicode.identifier.RestrictionLevel.SINGLE_SCRIPT;
import static io.ltr8.unicode.identifier.RestrictionLevel.UNRESTRICTED;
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

    /** Text beside every pair of adjacent levels, and the cases above. */
    private static final List<String> CORPUS = List.of("", "admin_1", " ", "caf\u00E9", "\u0438\u043C\u044F_1",
            LATIN_FATHATAN, "\u0628\u064B", THAANA_DIGIT, JAPANESE, "\u306D\u30AC", LATIN_HAN, LATIN_BOPOMOFO,
            LATIN_CYRILLIC, "ab\u6F22\u3072\u30AB", "ab\u6F22\u3105", "ab\u6F22\uD55C", "ab\uD55C", "ab\u3072",
            "ab\u3072\uD55C", "ab\u3105\u3072", "ab\uD55C\u3105", "ab\u0915", "ab\u0915\u093E", "ab\u0E01",
            "ab\u03B1", "ab\u0915\u0E01", "ab\u1820", "\u0915\u0E01", "ab\u0915\u0E01\u03B1", "a\u0378",
            "\u0378\u0379", "\uD800\uDF80\u0CE6", "\u0640", "a\u0640", "\u01C0", "1\u0660", "\uD83D\uDE00a",
            "\uD800", "a\uDC00", "\u05D0\u05D1c", "\u4E2D\u6587ABC", "\u0410\u0412\u0421");

    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void theRestrictionLevelIsTheTightestLevelAdmits(UnicodeVersion version) {
        Unicode unicode = Unicode.ofVersion(version);
        for (String text : CORPUS) {
            RestrictionLevel found = unicode.restrictionLevel(text);
            for (RestrictionLevel level : RestrictionLevel.values()) {
                assertEquals(unicode.admits(level, text), found.compareTo(level) <= 0, text + " at " + level);
            }
            for (int from = 0; from <= text.length(); from++) {
                RestrictionLevel range = unicode.restrictionLevel(text, from, text.length());
                for (RestrictionLevel level : RestrictionLevel.values()) {
                    assertEquals(unicode.admits(level, text, from, text.length(), List.of()),
                            range.compareTo(level) <= 0, text + " from " + from + " at " + level);
                }
            }
        }
    }

    /** Levels 5 and 6 differ only in the character condition, which no scan of scripts judges. */
    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void theRestrictionLevelNamesEachScriptLevelAndNeverUnrestricted(UnicodeVersion version) {
        Unicode unicode = Unicode.ofVersion(version);
        assertEquals(ASCII_ONLY, unicode.restrictionLevel(""));
        assertEquals(ASCII_ONLY, unicode.restrictionLevel("admin_1"));
        assertEquals(SINGLE_SCRIPT, unicode.restrictionLevel("caf\u00E9"));
        assertEquals(SINGLE_SCRIPT, unicode.restrictionLevel(JAPANESE));
        assertEquals(HIGHLY_RESTRICTIVE, unicode.restrictionLevel("ab\u6F22\u3072\u30AB"));
        assertEquals(MODERATELY_RESTRICTIVE, unicode.restrictionLevel("ab\u0915\u093E"));
        assertEquals(MINIMALLY_RESTRICTIVE, unicode.restrictionLevel(LATIN_CYRILLIC));
        String name = "id_" + LATIN_CYRILLIC;
        assertEquals(MINIMALLY_RESTRICTIVE, unicode.restrictionLevel(name, 0, name.length()));
        assertEquals(SINGLE_SCRIPT, unicode.restrictionLevel(name, 3, 4));
        assertEquals(ASCII_ONLY, unicode.restrictionLevel(name, 4, name.length()));
        for (String text : CORPUS) {
            assertTrue(unicode.restrictionLevel(text) != UNRESTRICTED, text);
        }
    }

    /** UTS #39 \u00A75.2's character condition is {@link Unicode#restrictedCharacter}'s, which levels 1 to 5 apply. */
    @Test
    void admitsJudgesScriptsAloneAndEveryLevelButTheLastRestrictsCharacters() {
        assertTrue(SIXTEEN.admits(SINGLE_SCRIPT, "abc\u01C0"));
        assertFalse(SIXTEEN.isIdentifierAllowed(0x01C0));
        assertEquals(SINGLE_SCRIPT, SIXTEEN.restrictionLevel("abc\u01C0"));
        for (RestrictionLevel level : RestrictionLevel.values()) {
            assertEquals(level != UNRESTRICTED, level.restrictsCharacters(), level.toString());
        }
    }

    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void aLevelEntireIsItsScriptsAndNoRestrictedCharacter(UnicodeVersion version) {
        Unicode unicode = Unicode.ofVersion(version);
        IdentifierProfile adding = Unicode.identifierProfile().continueAdd("\u01C0").build();
        for (IdentifierProfile profile : List.of(Unicode.identifierProfile().build(), adding)) {
            for (String text : CORPUS) {
                boolean restricted = unicode.restrictedCharacter(text, profile).isPresent();
                RestrictionLevel found = unicode.restrictionLevel(text, profile);
                assertEquals(restricted ? UNRESTRICTED : unicode.restrictionLevel(text), found, text);
                for (RestrictionLevel level : RestrictionLevel.values()) {
                    assertEquals(unicode.admits(level, text) && !(restricted && level.restrictsCharacters()),
                            unicode.admits(level, text, profile), text + " at " + level);
                    assertEquals(unicode.admits(level, text, profile), found.compareTo(level) <= 0,
                            text + " at " + level);
                }
            }
        }
    }

    /** U+01C0 LATIN LETTER DENTAL CLICK is Latin and not {@code Identifier_Status=Allowed}. */
    @Test
    void aRestrictedCharacterLeavesOnlyUnrestrictedUnlessTheProfileAddsIt() {
        IdentifierProfile plain = Unicode.identifierProfile().build();
        IdentifierProfile adding = Unicode.identifierProfile().continueAdd("\u01C0").build();
        assertFalse(SIXTEEN.admits(SINGLE_SCRIPT, "abc\u01C0", plain));
        assertFalse(SIXTEEN.admits(MINIMALLY_RESTRICTIVE, "abc\u01C0", plain));
        assertTrue(SIXTEEN.admits(UNRESTRICTED, "abc\u01C0", plain));
        assertEquals(UNRESTRICTED, SIXTEEN.restrictionLevel("abc\u01C0", plain));
        assertTrue(SIXTEEN.admits(SINGLE_SCRIPT, "abc\u01C0", adding));
        assertEquals(SINGLE_SCRIPT, SIXTEEN.restrictionLevel("abc\u01C0", adding));
        assertFalse(SIXTEEN.admits(ASCII_ONLY, "a b", plain));
        assertEquals(MINIMALLY_RESTRICTIVE, SIXTEEN.restrictionLevel(LATIN_CYRILLIC, plain));
    }

    @Test
    void aWholeTextIsTheRangeOfAllOfIt() {
        List<Set<UnicodeScript>> russian = List.of(Set.of(UnicodeScript.LATIN, UnicodeScript.CYRILLIC));
        assertTrue(SIXTEEN.admits(HIGHLY_RESTRICTIVE, LATIN_CYRILLIC, russian));
        assertFalse(SIXTEEN.admits(HIGHLY_RESTRICTIVE, LATIN_CYRILLIC, List.of()));
        assertFalse(SIXTEEN.admits(ASCII_ONLY, LATIN_CYRILLIC, russian));
        assertEquals(Set.of(UnicodeScript.LATIN, UnicodeScript.CYRILLIC), SIXTEEN.scripts(LATIN_CYRILLIC + " 1"));
        assertEquals(Set.of(), SIXTEEN.scripts("1 _"));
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
