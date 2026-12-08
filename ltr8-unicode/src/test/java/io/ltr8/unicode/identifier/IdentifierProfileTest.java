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

import io.ltr8.unicode.identifier.IdentifierProfile.Base;
import io.ltr8.unicode.identifier.Violation.Rule;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * {@link IdentifierProfile}'s parameters -- UAX #31's R1 shape, {@code Start Continue* (Medial Continue+)*}, with
 * each set a base adjusted by additions and exclusions, and a required normalization form.
 *
 * <p><b>No literal invisible or compatibility character appears in this source</b>; each is an escape.
 */
class IdentifierProfileTest {

    /** {@code XID_Start}, {@code XID_Continue ∪ { - }}, NFC: a dash that continues, rather than joins. */
    private static final IdentifierProfile DASH_CONTINUES =
            Unicode.identifierProfile().continueAdd("-").build();

    private static void admits(IdentifierProfile profile, String... texts) {
        for (String text : texts) {
            assertTrue(profile.violation(text).isEmpty(), () -> "should admit " + text + ": "
                    + profile.violation(text));
        }
    }

    private static String refuses(IdentifierProfile profile, String text) {
        return refusal(profile, text).message();
    }

    private static Violation refusal(IdentifierProfile profile, String text) {
        return profile.violation(text).orElseGet(() -> fail("should refuse: " + text));
    }

    /** What a caller routes on: the rule, the {@code String} index and the code point. */
    private static List<Object> where(Violation violation) {
        return List.of(violation.rule(), violation.index(), violation.codePoint());
    }

    private static List<String> messages(List<Violation> violations) {
        return violations.stream().map(Violation::message).toList();
    }

    private static IdentifierProfile profile(Base start, Base cont, String startAdd, String continueAdd,
                                             String medial, String exclude, Normalization normalization) {
        return builder(start, cont, startAdd, continueAdd, medial, exclude, normalization).build();
    }

    private static IdentifierProfile.Builder builder(Base start, Base cont, String startAdd, String continueAdd,
                                                     String medial, String exclude, Normalization normalization) {
        return Unicode.identifierProfile().startBase(start).continueBase(cont).startAdd(startAdd)
                .continueAdd(continueAdd).medial(medial).exclude(exclude).normalization(normalization);
    }

    @Test
    void aProfileIsItsSetsHoweverTheyAreSpelled() {
        assertEquals(DASH_CONTINUES, profile(Base.XID, Base.XID, "", "--", "", "", Normalization.NFC));
        assertNotEquals(DASH_CONTINUES, profile(Base.XID, Base.XID, "", "", "-", "", Normalization.NFC));
    }

    @Test
    void aBuilderStartsAsTheDefaultIdentifierInNfc() {
        IdentifierProfile plain = Unicode.identifierProfile().build();
        assertEquals(profile(Base.XID, Base.XID, "", "", "", "", Normalization.NFC), plain);
        assertEquals(profile(Base.ASCII, Base.ASCII, "", "", "", "", Normalization.NFC),
                Unicode.identifierProfile().base(Base.ASCII).build());
    }

    /** A set method adds: calling it twice is calling it once with both. */
    @Test
    void eachCallAddsToItsSet() {
        assertEquals(Unicode.identifierProfile().startAdd("_$").continueAdd("$-").medial(".:").exclude("qz").build(),
                Unicode.identifierProfile().startAdd("_").startAdd("$").continueAdd("$").continueAdd("-")
                        .medial(".").medial(":").exclude("q").exclude("z").build());
        IdentifierProfile java = Unicode.identifierProfile().startAdd("_").startAdd("$").build();
        admits(java, "_x", "$x");
    }

    /** A profile built before a later call keeps the sets it was built with. */
    @Test
    void aBuiltProfileIsUnmovedByALaterCall() {
        IdentifierProfile.Builder builder = Unicode.identifierProfile().startAdd("_");
        IdentifierProfile before = builder.build();
        builder.startAdd("$");
        assertEquals("_", before.startAdd());
        assertEquals("$_", builder.build().startAdd());
    }

    /** An incoherent profile is never built; the builder reports what is wrong without throwing. */
    @Test
    void anIncoherentProfileIsNotBuilt() {
        IdentifierProfile.Builder snake = Unicode.identifierProfile().base(Base.ASCII).medial("_");
        assertEquals(List.of("U+005F is medial and also Start or Continue"), messages(snake.incoherence()));
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class, snake::build);
        assertEquals("an incoherent identifier profile: U+005F is medial and also Start or Continue",
                thrown.getMessage());
        IllegalArgumentException both = assertThrows(IllegalArgumentException.class,
                builder(Base.NONE, Base.XID, "", "­", "", "", Normalization.NFC)::build);
        assertTrue(both.getMessage().contains("the Start set is empty"), both.getMessage());
        assertTrue(both.getMessage().contains("U+00AD is Default_Ignorable_Code_Point"), both.getMessage());
        IdentifierProfile fixed = snake.exclude("_").build();
        admits(fixed, "a_b");
        assertTrue(refuses(fixed, "a__b").contains("follows another medial"));
    }

    /**
     * Start, Continue and medial are the profile's character classes, a medial character being neither of the
     * other two, and an identifier character is in one of them.
     */
    @Test
    void aProfileAnswersItsCharacterClasses() {
        IdentifierProfile kebab = profile(Base.ASCII, Base.ASCII, "$", "+", "-", "q", Normalization.NFC);
        assertEquals(List.of(true, true, false), classes(kebab, 'a'));
        assertEquals(List.of(false, true, false), classes(kebab, '7'));
        assertEquals(List.of(true, false, false), classes(kebab, '$'));
        assertEquals(List.of(false, true, false), classes(kebab, '+'));
        assertEquals(List.of(false, false, true), classes(kebab, '-'));
        assertEquals(List.of(false, false, false), classes(kebab, 'q'));
        assertEquals(List.of(false, false, false), classes(kebab, 'é'));
        assertTrue(kebab.isIdentifierCharacter('-'));
        assertFalse(kebab.isIdentifierCharacter('q'));
    }

    private static List<Boolean> classes(IdentifierProfile profile, int codePoint) {
        return List.of(profile.isStart(codePoint), profile.isContinue(codePoint), profile.isMedial(codePoint));
    }

    @Test
    void aProfileAnswersWhatItWasBuiltFrom() {
        IdentifierProfile built = Unicode.identifierProfile().startBase(Base.ID).continueBase(Base.ASCII)
                .startAdd("_$_").continueAdd("\u00B7-").medial(".").exclude("q")
                .normalization(Normalization.NFKC).build();
        assertEquals(Base.ID, built.startBase());
        assertEquals(Base.ASCII, built.continueBase());
        assertEquals("$_", built.startAdd());
        assertEquals("-\u00B7", built.continueAdd());
        assertEquals(".", built.medial());
        assertEquals("q", built.exclude());
        assertEquals(Normalization.NFKC, built.normalization());
        assertEquals("IdentifierProfile[startBase=ID, startAdd={$ _}, continueBase=ASCII, continueAdd={- U+00B7}, "
                + "medial={.}, exclude={q}, normalization=NFKC]", built.toString());
        assertEquals(built, Unicode.identifierProfile().startBase(built.startBase())
                .continueBase(built.continueBase()).startAdd(built.startAdd()).continueAdd(built.continueAdd())
                .medial(built.medial()).exclude(built.exclude()).normalization(built.normalization()).build());
    }

    @Test
    void aHashReadsEverySetEqualsCompares() {
        int plain = Unicode.identifierProfile().build().hashCode();
        assertNotEquals(plain, Unicode.identifierProfile().startAdd("$").build().hashCode());
        assertNotEquals(plain, Unicode.identifierProfile().continueAdd("$").build().hashCode());
        assertNotEquals(plain, Unicode.identifierProfile().medial("$").build().hashCode());
        assertNotEquals(plain, Unicode.identifierProfile().exclude("$").build().hashCode());
        assertEquals(DASH_CONTINUES.hashCode(), Unicode.identifierProfile().continueAdd("--").build().hashCode());
    }

    /** JavaScript's IdentifierName: {@code ID_Start ∪ {$ _}}, {@code ID_Continue ∪ {$}}. */
    /** A character stands somewhere in a name when it is Start, Continue or medial, an exclusion removing it. */
    @Test
    void aCharacterIsAdmittedAnywhereItMayStand() {
        assertTrue(profile(Base.XID, Base.XID, ".", "", "", "", Normalization.NFC).isIdentifierCharacter('.'));
        assertTrue(profile(Base.XID, Base.XID, "", ".", "", "", Normalization.NFC).isIdentifierCharacter('.'));
        assertTrue(profile(Base.XID, Base.XID, "", "", ".", "", Normalization.NFC).isIdentifierCharacter('.'));
        assertFalse(profile(Base.XID, Base.XID, "", ".-", "", ".", Normalization.NFC).isIdentifierCharacter('.'));
        assertFalse(DASH_CONTINUES.isIdentifierCharacter('.'));
        assertTrue(DASH_CONTINUES.isIdentifierCharacter('-'));
    }

    @Test
    void additionsExtendTheBase() {
        IdentifierProfile js = profile(Base.ID, Base.ID, "$_", "$", "", "", Normalization.NFC);
        admits(js, "$scope", "_private", "a$b", "camelCase");
        assertTrue(refuses(js, "2d").contains("cannot start"));
        assertTrue(refuses(js, "a-b").contains("cannot appear"));
    }

    /**
     * A refused first character is explained in the profile's own terms: the base's reason where the profile is
     * its base alone, and its Start set where the profile adds to it or has no base -- never the base's reason for a
     * profile whose names are not the base's.
     */
    @Test
    void aRefusedStartNamesThisProfilesStartSet() {
        assertTrue(refuses(DASH_CONTINUES, "2d").contains("never begins with a digit or a sign"));
        String js = refuses(profile(Base.ID, Base.ID, "$_", "$", "", "", Normalization.NFC), "2d");
        assertTrue(js.endsWith("cannot start an identifier -- its Start characters are ID_Start and '$_'"), js);
        String abc = refuses(profile(Base.NONE, Base.NONE, "abc", "", "", "", Normalization.NFC), "1x");
        assertTrue(abc.endsWith("its Start characters are 'abc'"), abc);
        assertTrue(!abc.contains("digit or a sign"), abc);
        String excluded = refuses(profile(Base.XID, Base.XID, "", "", "", "q", Normalization.NFC), "qa");
        assertTrue(excluded.endsWith("this profile excludes it"), excluded);
    }

    /**
     * The ASCII base is XID's ASCII members -- a letter to start, then letters, digits and {@code _} -- so an HTTP
     * field name is the base and a medial {@code -}, with no alphabet listed.
     */
    @Test
    void theAsciiBaseIsXidsAsciiMembers() {
        IdentifierProfile header = profile(Base.ASCII, Base.ASCII, "", "", "-", "", Normalization.NFC);
        admits(header, "Content-Type", "x-request-id", "a_b", "h2");
        assertTrue(refuses(header, "caf\u00e9").contains("cannot appear"));
        assertTrue(refuses(header, "\u00e9t\u00e9").endsWith("its Start characters are the ASCII letters"));
        refuses(header, "_a");
        refuses(header, "2a");
    }

    /** An ASCII-only name: no base at all, every character listed. */
    @Test
    void aNoneBaseAdmitsOnlyItsAdditions() {
        String lower = "abcdefghijklmnopqrstuvwxyz";
        IdentifierProfile ascii = profile(Base.NONE, Base.NONE, lower, lower + "0123456789_", "", "",
                Normalization.NONE);
        admits(ascii, "order_id", "v2");
        refuses(ascii, "Order");
        refuses(ascii, "café");
    }

    @Test
    void exclusionsRemoveFromBothSets() {
        IdentifierProfile noUnderscore = profile(Base.XID, Base.XID, "", "", "", "_", Normalization.NFC);
        admits(noUnderscore, "orderId");
        assertTrue(refuses(noUnderscore, "order_id").contains("U+005F"));
    }

    /** Kebab case: `-` joins two words, never leads, trails or doubles. */
    @Test
    void aMedialStandsOnlyBetweenTwoOthers() {
        IdentifierProfile kebab = profile(Base.XID, Base.XID, "", "", "-", "", Normalization.NFC);
        admits(kebab, "a", "a-b", "content-type", "x-request-id");
        assertTrue(refuses(kebab, "a-").contains("cannot end"));
        assertTrue(refuses(kebab, "a--b").contains("follows another medial"));
        assertTrue(refuses(kebab, "-a").contains("cannot start"));
    }

    /** A `-` added to Continue rather than Medial admits what kebab refuses. */
    @Test
    void aContinueDashMayTrailAndDouble() {
        admits(DASH_CONTINUES, "a-", "a--b");
    }

    @Test
    void theNormalizationFormIsRequiredNotApplied() {
        String decomposed = "café";
        String fullWidthA = "ａbc";
        assertTrue(refuses(DASH_CONTINUES, decomposed).contains("NFC"));
        admits(profile(Base.XID, Base.XID, "", "", "", "", Normalization.NONE), decomposed);
        IdentifierProfile nfkc = profile(Base.ID, Base.ID, "", "", "", "", Normalization.NFKC);
        assertTrue(refuses(nfkc, fullWidthA).contains("NFKC"));
        admits(profile(Base.ID, Base.ID, "", "", "", "", Normalization.NFC), fullWidthA);
    }

    /** An invisible joiner is refused under every profile. */
    @Test
    void theJoinerRuleHoldsUnderEveryProfile() {
        String zwnj = "ab‌c";
        assertTrue(refuses(profile(Base.ID, Base.ID, "", "", "", "", Normalization.NONE), zwnj)
                .contains("§3.1.1.1"));
    }

    @Test
    void anEmptyStartSetIsIncoherent() {
        assertEquals(List.of("the Start set is empty, so no text is an identifier"),
                messages(builder(Base.NONE, Base.XID, "", "", "", "", Normalization.NFC).incoherence()));
        assertEquals(1, builder(Base.NONE, Base.XID, "a", "", "", "a", Normalization.NFC).incoherence().size());
        assertEquals(List.of(), builder(Base.NONE, Base.XID, "a", "", "", "", Normalization.NFC).incoherence());
    }

    @Test
    void aMedialThatIsAlsoContinueIsIncoherent() {
        assertEquals(List.of("U+002D is medial and also Start or Continue"),
                messages(builder(Base.XID, Base.XID, "", "-", "-", "", Normalization.NFC).incoherence()));
        assertEquals(List.of("U+005F is medial and also Start or Continue"),
                messages(builder(Base.XID, Base.XID, "", "", "_", "", Normalization.NFC).incoherence()));
        assertEquals(List.of(), builder(Base.XID, Base.XID, "", "", "_", "_", Normalization.NFC).incoherence());
    }

    /** Each of the seven reasons a text is refused, with the place it names; -1 where a refusal has none. */
    @Test
    void aRefusalNamesItsRuleIndexAndCodePoint() {
        IdentifierProfile kebab = profile(Base.XID, Base.XID, "", "", "-", "", Normalization.NFC);
        IdentifierProfile js = profile(Base.ID, Base.ID, "$_", "$", "", "", Normalization.NFC);
        assertEquals(List.of(Rule.EMPTY, -1, -1), where(refusal(DASH_CONTINUES, "")));
        assertEquals(List.of(Rule.NOT_NORMALIZED, -1, -1), where(refusal(DASH_CONTINUES, "cafe\u0301")));
        assertEquals(List.of(Rule.NOT_START_CHARACTER, 0, (int) '2'), where(refusal(DASH_CONTINUES, "2d")));
        assertEquals(List.of(Rule.JOINER_OUT_OF_CONTEXT, 2, Unicode.ZWNJ),
                where(refusal(DASH_CONTINUES, "ab\u200Cc")));
        assertEquals(List.of(Rule.MEDIAL_AFTER_MEDIAL, 2, (int) '-'), where(refusal(kebab, "a--b")));
        assertEquals(List.of(Rule.NOT_IDENTIFIER_CHARACTER, 1, (int) '-'), where(refusal(js, "a-b")));
        assertEquals(List.of(Rule.MEDIAL_AT_END, 1, (int) '-'), where(refusal(kebab, "a-")));
        assertEquals("'2d': U+0032 at index 0 cannot start an identifier -- an identifier never begins with a digit "
                + "or a sign", refuses(DASH_CONTINUES, "2d"));
    }

    /** The index is a {@code String} index: a supplementary character before the offender counts two. */
    @Test
    void theIndexCountsUtf16Units() {
        Violation after = refusal(DASH_CONTINUES, "a\uD835\uDC00!");
        assertEquals(List.of(Rule.NOT_IDENTIFIER_CHARACTER, 3, (int) '!'), where(after));
        assertTrue(after.message().contains("at index 3"), after.message());
    }

    @Test
    void eachIncoherenceNamesItsRuleAndCodePoint() {
        assertEquals(List.of(List.of(Rule.EMPTY_START_SET, -1, -1)),
                builder(Base.NONE, Base.XID, "", "", "", "", Normalization.NFC).incoherence().stream()
                        .map(IdentifierProfileTest::where).toList());
        assertEquals(List.of(List.of(Rule.MEDIAL_ALSO_START_OR_CONTINUE, -1, (int) '-')),
                builder(Base.XID, Base.XID, "", "-", "-", "", Normalization.NFC).incoherence().stream()
                        .map(IdentifierProfileTest::where).toList());
        List<Violation> softHyphen = builder(Base.XID, Base.XID, "", "\u00AD", "", "", Normalization.NFC)
                .incoherence();
        assertEquals(List.of(List.of(Rule.INVISIBLE_ADDITION, -1, 0x00AD)),
                softHyphen.stream().map(IdentifierProfileTest::where).toList());
        assertTrue(softHyphen.getFirst().message().startsWith("U+00AD is Default_Ignorable_Code_Point"),
                softHyphen.getFirst().message());
    }

    /** An addition is a character a profile lists, in any of its three added sets; its base and exclusions are not. */
    @Test
    void aProfileAddsWhatItsAdditionsList() {
        IdentifierProfile added = profile(Base.XID, Base.XID, "$", "-", ".", "q", Normalization.NFC);
        assertTrue(added.adds('$'));
        assertTrue(added.adds('-'));
        assertTrue(added.adds('.'));
        assertFalse(added.adds('a'));
        assertFalse(added.adds('q'));
        assertFalse(DASH_CONTINUES.adds('_'));
    }

    /**
     * ID contains XID, and differs from it by exactly the characters {@link Xid}'s exclusion tables name: the two
     * bases agree everywhere else, over every code point.
     */
    @Test
    void theIdBaseIsXidPlusItsNfkcExclusions() {
        int startOnly = 0;
        int continueOnly = 0;
        for (int cp = 0; cp <= Character.MAX_CODE_POINT; cp++) {
            if (Unicode.isXidStart(cp)) {
                assertTrue(Unicode.isIdStart(cp), () -> "XID_Start outside ID_Start");
            } else if (Unicode.isIdStart(cp)) {
                startOnly++;
            }
            if (Unicode.isXidContinue(cp)) {
                assertTrue(Unicode.isIdContinue(cp), () -> "XID_Continue outside ID_Continue");
            } else if (Unicode.isIdContinue(cp)) {
                continueOnly++;
            }
        }
        assertEquals(24, startOnly);
        assertEquals(20, continueOnly);
    }
}
