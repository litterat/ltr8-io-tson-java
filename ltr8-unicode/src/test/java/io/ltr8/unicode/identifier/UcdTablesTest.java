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

import io.ltr8.unicode.identifier.data.CoreProperties;
import io.ltr8.unicode.identifier.tables.UcdFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.lang.Character.UnicodeScript;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Every carried table against the Unicode data files it is written from, the generator's resources in
 * {@code ucd/<version>/}, over every code point but the surrogates.
 *
 * <p>A data file is carried for a version only where what this library reads from it changes, for a character
 * that already existed, against the next copy carried. So the oldest copy at or after the running JDK's Unicode
 * version, usually the newest, agrees with that version's own file at every code point the JDK assigns, and that
 * is where a predicate reading the JDK ({@link Xid}, {@link NfkcCasefold}, {@link JoiningControls}) is held to it;
 * at a code point the JDK leaves unassigned, the predicate answers the default every version's file gives one. A
 * table read whatever the JDK (UTS #39's, Script_Extensions) is held to each version's file through
 * {@link Unicode#ofVersion}.
 */
class UcdTablesTest {

    private static final String NEWEST = "18.0.0";

    /**
     * U+2E2F VERTICAL TILDE, in both {@link CoreProperties#NOT_XID_START} and {@link CoreProperties#NOT_XID_CONTINUE}
     * and in neither {@code ID_Start \ XID_Start} nor
     * {@code ID_Continue \ XID_Continue}: {@link Character#isUnicodeIdentifierStart} and {@code Part} are
     * documented as the properties plus this one character, and the lists are what {@link Xid} subtracts from them.
     */
    private static final int JDK_IDENTIFIER_EXTRA = 0x2E2F;

    @Test
    void xidStartIsTheProperty() throws IOException {
        String version = runtimeCopy("DerivedCoreProperties.txt");
        assertSameAssigned("XID_Start " + version, file(version, "DerivedCoreProperties.txt").where(1, "XID_Start"),
                Unicode::isXidStart);
        assertNoneUnassigned("XID_Start", Unicode::isXidStart);
    }

    @Test
    void xidContinueIsTheProperty() throws IOException {
        String version = runtimeCopy("DerivedCoreProperties.txt");
        BitSet expected = file(version, "DerivedCoreProperties.txt").where(1, "XID_Continue");
        // 15.0's file lacks the joiners, members from 15.1, and they are answered as members on every JDK.
        expected.set(Unicode.ZWNJ);
        expected.set(Unicode.ZWJ);
        assertSameAssigned("XID_Continue " + version, expected, Unicode::isXidContinue);
        assertNoneUnassigned("XID_Continue", Unicode::isXidContinue);
    }

    @ParameterizedTest
    @MethodSource("coreCopies")
    void constantListsHoldInEveryVersion(String version) throws IOException {
        UcdFile core = file(version, "DerivedCoreProperties.txt");
        BitSet notXidStart = difference(core.where(1, "ID_Start"), core.where(1, "XID_Start"));
        notXidStart.set(JDK_IDENTIFIER_EXTRA);
        assertSameSet("ID_Start \\ XID_Start, and U+2E2F, " + version, notXidStart,
                CoreProperties.NOT_XID_START::contains);
        BitSet notXidContinue = difference(core.where(1, "ID_Continue"), core.where(1, "XID_Continue"));
        notXidContinue.set(JDK_IDENTIFIER_EXTRA);
        assertSameSet("ID_Continue \\ XID_Continue, and U+2E2F, " + version, notXidContinue,
                CoreProperties.NOT_XID_CONTINUE::contains);
        assertSameSet("Default_Ignorable_Code_Point " + version, core.where(1, "Default_Ignorable_Code_Point"),
                Unicode::isDefaultIgnorable);
    }

    /**
     * A code point the file does not list maps to itself, and one this JDK leaves unassigned maps to itself, or to
     * nothing where it is Default_Ignorable_Code_Point.
     */
    @Test
    void nfkcCasefoldIsNfkcCf() throws IOException {
        String version = runtimeCopy("DerivedNormalizationProps.txt");
        Map<Integer, String> nfkcCf = file(version, "DerivedNormalizationProps.txt").mapping(1, "NFKC_CF", 2);
        BitSet ignorable = file(runtimeCopy("DerivedCoreProperties.txt"), "DerivedCoreProperties.txt")
                .where(1, "Default_Ignorable_Code_Point");
        List<String> differences = new ArrayList<>();
        int count = 0;
        for (int cp = 0; cp <= Character.MAX_CODE_POINT; cp++) {
            if (isSurrogate(cp)) {
                continue;
            }
            String expected;
            if (Character.getType(cp) == Character.UNASSIGNED) {
                expected = ignorable.get(cp) ? "" : Character.toString(cp);
            } else {
                expected = Normalizer.normalize(nfkcCf.getOrDefault(cp, Character.toString(cp)), Normalizer.Form.NFC);
            }
            String actual = Unicode.nfkcCasefold(Character.toString(cp));
            if (!actual.equals(expected) && count++ < 10) {
                differences.add(hex(cp) + " is " + hex(actual) + ", file " + hex(expected));
            }
        }
        assertEquals(0, count, "NFKC_CF " + version + ": " + count + " code points differ, first " + differences);
    }

    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void eachVersionsAllowedIsItsFile(UnicodeVersion version) throws IOException {
        assertSameSet("Identifier_Status=Allowed " + version,
                file(directory(version), "IdentifierStatus.txt").where(1, "Allowed"),
                Unicode.ofVersion(version)::isIdentifierAllowed);
    }

    /** UTS #39 §4's skeleton, computed from the file's mapping, of each code point alone. */
    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void eachVersionsSkeletonIsItsFile(UnicodeVersion version) throws IOException {
        Map<Integer, String> mapping = file(directory(version), "confusables.txt").mapping(0, null, 1);
        Unicode unicode = Unicode.ofVersion(version);
        List<String> differences = new ArrayList<>();
        int count = 0;
        for (int cp = 0; cp <= Character.MAX_CODE_POINT; cp++) {
            if (isSurrogate(cp)) {
                continue;
            }
            StringBuilder mapped = new StringBuilder();
            Normalizer.normalize(Character.toString(cp), Normalizer.Form.NFD).codePoints()
                    .forEach(c -> mapped.append(mapping.getOrDefault(c, Character.toString(c))));
            String expected = Normalizer.normalize(mapped, Normalizer.Form.NFD);
            String actual = unicode.skeleton(Character.toString(cp));
            if (!actual.equals(expected) && count++ < 10) {
                differences.add(hex(cp) + " is " + hex(actual) + ", file " + hex(expected));
            }
        }
        assertEquals(0, count, "skeleton, confusables.txt " + version + ": " + count + " code points differ, first "
                + differences);
    }

    /**
     * Every code point, the surrogates included: a listed one has its scripts that this JDK names, and an unlisted
     * one, or one whose scripts this JDK names none of, the property's default, its Script value.
     */
    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void eachVersionsScriptExtensionsIsItsFile(UnicodeVersion version) throws IOException {
        Map<Integer, String> listed = file(directory(version), "ScriptExtensions.txt").values(1);
        Unicode unicode = Unicode.ofVersion(version);
        List<String> differences = new ArrayList<>();
        int count = 0;
        for (int cp = 0; cp <= Character.MAX_CODE_POINT; cp++) {
            Set<UnicodeScript> expected = EnumSet.noneOf(UnicodeScript.class);
            for (String code : listed.getOrDefault(cp, "").split("\\s+")) {
                try {
                    expected.add(UnicodeScript.forName(code));
                } catch (IllegalArgumentException unknownToThisJdk) {
                    continue;
                }
            }
            if (expected.isEmpty()) {
                expected.add(UnicodeScript.of(cp));
            }
            Set<UnicodeScript> actual = unicode.scriptExtensions(cp);
            if (!actual.equals(expected) && count++ < 10) {
                differences.add(hex(cp) + " is " + actual + ", file " + expected);
            }
        }
        assertEquals(0, count, "Script_Extensions, ScriptExtensions.txt " + version + ": " + count
                + " code points differ, first " + differences);
    }

    @Test
    void joiningTypesAreTheNewestFile() throws IOException {
        UcdFile shaping = file(NEWEST, "ArabicShaping.txt");
        BitSet dual = shaping.where(2, "D");
        assertSameAssigned("Joining_Type D or L", union(dual, shaping.where(2, "L")), JoiningControls::isLeftJoining);
        assertSameAssigned("Joining_Type D or R", union(dual, shaping.where(2, "R")),
                JoiningControls::isRightJoining);
        // ArabicShaping.txt's default, stated in its header: an unlisted Mn, Me or Cf is Transparent. General_Category
        // changes for existing characters (U+1171E is Mn in 15.0, Mc from 16.0), so it is the running JDK's.
        UcdFile category = file(runtimeCopy("DerivedGeneralCategory.txt"), "DerivedGeneralCategory.txt");
        BitSet transparent = union(category.where(1, "Mn"), category.where(1, "Me"), category.where(1, "Cf"));
        transparent.andNot(shaping.listed());
        transparent.or(shaping.where(2, "T"));
        assertSameAssigned("Joining_Type T", transparent, JoiningControls::isTransparent);
        Map<String, JoiningType> listed = Map.of("D", JoiningType.DUAL_JOINING, "L", JoiningType.LEFT_JOINING,
                "R", JoiningType.RIGHT_JOINING, "C", JoiningType.JOIN_CAUSING);
        BitSet joining = (BitSet) transparent.clone();
        listed.forEach((value, type) -> {
            assertSameAssigned("Joining_Type " + value, shaping.where(2, value), cp -> Unicode.joiningType(cp) == type);
            joining.or(shaping.where(2, value));
        });
        assertSameAssigned("Joining_Type T, as joiningType", transparent,
                cp -> Unicode.joiningType(cp) == JoiningType.TRANSPARENT);
        // U is the value of every code point the file gives no other, so it is held as the complement.
        assertSameAssigned("Joining_Type other than U", joining,
                cp -> Unicode.joiningType(cp) != JoiningType.NON_JOINING);
    }

    @Test
    void conjunctPropertiesAreTheNewestFiles() throws IOException {
        UcdFile combining = file(NEWEST, "DerivedCombiningClass.txt");
        assertSameAssigned("Canonical_Combining_Class=9", combining.where(1, "9"), Unicode::isVirama);
        assertSameAssigned("Canonical_Combining_Class other than 0",
                difference(combining.listed(), combining.where(1, "0")), JoiningControls::isNonzeroCombining);
        assertSameAssigned("Indic_Syllabic_Category=Vowel_Dependent",
                file(NEWEST, "IndicSyllabicCategory.txt").where(1, "Vowel_Dependent"),
                JoiningControls::isVowelDependent);
    }

    @Test
    void aCodePointThisJdkLeavesUnassignedHasNoJoiningProperty() {
        Map<String, IntPredicate> properties = Map.of(
                "Joining_Type D or L", JoiningControls::isLeftJoining,
                "Joining_Type D or R", JoiningControls::isRightJoining,
                "Joining_Type T", JoiningControls::isTransparent,
                "Canonical_Combining_Class=9", Unicode::isVirama,
                "Joining_Type other than U", cp -> Unicode.joiningType(cp) != JoiningType.NON_JOINING,
                "Canonical_Combining_Class other than 0", JoiningControls::isNonzeroCombining,
                "Indic_Syllabic_Category=Vowel_Dependent", JoiningControls::isVowelDependent);
        properties.forEach(UcdTablesTest::assertNoneUnassigned);
    }

    @Test
    void whitespaceIsTheFile() throws IOException {
        assertSameSet("White_Space", file(NEWEST, "PropList.txt").where(1, "White_Space"), Unicode::isWhitespace);
    }

    @Test
    void patternWhitespaceIsTheFile() throws IOException {
        assertSameSet("Pattern_White_Space", file(NEWEST, "PropList.txt").where(1, "Pattern_White_Space"),
                Unicode::isPatternWhitespace);
    }

    /** The directory of {@code version}'s files: {@code 16.0.0} for {@code 16.0}. */
    static String directory(UnicodeVersion version) {
        return version + ".0";
    }

    private static List<String> coreCopies() throws IOException {
        return copies("DerivedCoreProperties.txt");
    }

    /** The directories holding a copy of {@code name}, oldest first. */
    private static List<String> copies(String name) throws IOException {
        URL url = UcdTablesTest.class.getResource("ucd");
        assertNotNull(url, "no ucd directory in the generator's resources");
        try (Stream<Path> dirs = Files.list(Path.of(url.toURI()))) {
            return dirs.filter(dir -> Files.isRegularFile(dir.resolve(name))).map(dir -> dir.getFileName().toString())
                    .sorted(Comparator.comparing(UcdTablesTest::numeric, Arrays::compare)).toList();
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The copy of {@code name} that holds for the running JDK: the oldest at or after its Unicode version, or the
     * newest if every copy is older.
     */
    private static String runtimeCopy(String name) throws IOException {
        int[] jdk = numeric(directory(Unicode.runtime().version()));
        List<String> copies = copies(name);
        return copies.stream().filter(version -> Arrays.compare(numeric(version), jdk) >= 0).findFirst()
                .orElse(copies.getLast());
    }

    private static int[] numeric(String version) {
        return Arrays.stream(version.split("\\.")).mapToInt(Integer::parseInt).toArray();
    }

    static UcdFile file(String version, String name) throws IOException {
        URL url = UcdTablesTest.class.getResource("ucd/" + version + "/" + name);
        assertNotNull(url, "no ucd/" + version + "/" + name + " in the generator's resources");
        try {
            return UcdFile.read(Path.of(url.toURI()));
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void assertSameSet(String property, BitSet expected, IntPredicate carried) {
        assertSameSet(property, expected, carried, cp -> true);
    }

    private static void assertSameAssigned(String property, BitSet expected, IntPredicate carried) {
        assertSameSet(property + ", over the code points this JDK assigns", expected, carried,
                cp -> Character.getType(cp) != Character.UNASSIGNED);
    }

    private static void assertNoneUnassigned(String property, IntPredicate carried) {
        assertSameSet(property + ", over the code points this JDK leaves unassigned", new BitSet(), carried,
                cp -> Character.getType(cp) == Character.UNASSIGNED);
    }

    private static void assertSameSet(String property, BitSet expected, IntPredicate carried, IntPredicate over) {
        List<String> differences = new ArrayList<>();
        int count = 0;
        for (int cp = 0; cp <= Character.MAX_CODE_POINT; cp++) {
            if (isSurrogate(cp) || !over.test(cp)) {
                continue;
            }
            boolean answer = carried.test(cp);
            if (answer != expected.get(cp) && count++ < 10) {
                differences.add(hex(cp) + (answer ? " carried, not in the file" : " in the file, not carried"));
            }
        }
        assertEquals(0, count, property + ": " + count + " code points differ, first " + differences);
    }

    private static boolean isSurrogate(int cp) {
        return cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE;
    }

    private static BitSet union(BitSet... sets) {
        BitSet out = new BitSet();
        for (BitSet set : sets) {
            out.or(set);
        }
        return out;
    }

    private static BitSet difference(BitSet a, BitSet b) {
        BitSet out = (BitSet) a.clone();
        out.andNot(b);
        return out;
    }

    private static String hex(int cp) {
        return String.format("U+%04X", cp);
    }

    private static String hex(String text) {
        StringBuilder out = new StringBuilder("<");
        text.codePoints().forEach(cp -> out.append(out.length() > 1 ? " " : "").append(String.format("%04X", cp)));
        return out.append('>').toString();
    }
}
