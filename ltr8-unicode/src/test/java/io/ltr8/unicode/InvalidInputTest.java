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

import io.ltr8.unicode.ConfusableScope.Collision;
import io.ltr8.unicode.IdentifierProfile.Base;
import io.ltr8.unicode.Violation.Rule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.Character.UnicodeScript;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The one rule for invalid input, over every public method of the package: input that is data never throws, and
 * where a rule cannot hold, the answer is the refusing one; a caller's error throws at once. Characters beyond ASCII
 * are escapes.
 */
class InvalidInputTest {

    private static final Unicode UNICODE = Unicode.ofVersion(UnicodeVersion.V16_0);

    private static final Idna IDNA = Unicode.idna();

    private static final IdentifierProfile PROFILE = Unicode.identifierProfile().build();

    /** One profile on each base, so that every branch of membership meets an {@code int} that is no code point. */
    private static final List<IdentifierProfile> PROFILES = List.of(PROFILE,
            Unicode.identifierProfile().base(Base.ID).exclude("_").build(),
            Unicode.identifierProfile().base(Base.ASCII).medial("-").build(),
            Unicode.identifierProfile().base(Base.NONE).startAdd("$").continueAdd("$0").medial(".").build());

    private static final int[] NO_CODE_POINTS = {Integer.MIN_VALUE, -1, Character.MAX_CODE_POINT + 1,
            Integer.MAX_VALUE};

    /** {@code ketab-ha}, Persian for "books": ZWNJ at index 4 breaks the cursive connection, as UTS #39 permits. */
    private static final String PERSIAN = "کتاب‌ها";

    private static Arguments call(String method, Executable call) {
        return Arguments.of(method, call);
    }

    static Stream<Arguments> nullArguments() {
        List<String> large = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            large.add("name" + i);
        }
        large.set(0, "payment");
        large.set(1, "payrnent");
        large.set(19, null);
        Stream<Arguments> calls = Stream.of(
                call("Unicode.ofVersion", () -> Unicode.ofVersion(null)),
                call("Unicode.nfc", () -> Unicode.nfc(null)),
                call("Unicode.nfkcCasefold", () -> Unicode.nfkcCasefold(null)),
                call("Unicode.joinerPermitted", () -> Unicode.joinerPermitted(null, 0)),
                call("Unicode.skeleton", () -> UNICODE.skeleton(null)),
                call("Unicode.firstCollision", () -> UNICODE.firstCollision(null)),
                call("Unicode.firstCollision, a null name", () -> UNICODE.firstCollision(Arrays.asList("a", null))),
                call("Unicode.firstCollision, one null name in a list",
                        () -> UNICODE.firstCollision(Collections.singletonList(null))),
                call("Unicode.firstCollision, one null name in a set",
                        () -> UNICODE.firstCollision(Collections.singleton(null))),
                call("Unicode.firstCollision, a null name after a collision",
                        () -> UNICODE.firstCollision(Arrays.asList("payment", "payrnent", null))),
                call("Unicode.firstCollision, a null name after a collision in a large set",
                        () -> UNICODE.firstCollision(large)),
                call("Unicode.restrictedCharacter, text", () -> UNICODE.restrictedCharacter(null, PROFILE)),
                call("Unicode.restrictedCharacter, profile", () -> UNICODE.restrictedCharacter("a", null)),
                call("UnicodeVersion.of", () -> UnicodeVersion.of(null)),
                call("IdentifierProfile.violation", () -> PROFILE.violation(null)),
                call("IdentifierProfile.Builder.base", () -> Unicode.identifierProfile().base(null)),
                call("IdentifierProfile.Builder.startBase", () -> Unicode.identifierProfile().startBase(null)),
                call("IdentifierProfile.Builder.continueBase", () -> Unicode.identifierProfile().continueBase(null)),
                call("IdentifierProfile.Builder.startAdd", () -> Unicode.identifierProfile().startAdd(null)),
                call("IdentifierProfile.Builder.continueAdd", () -> Unicode.identifierProfile().continueAdd(null)),
                call("IdentifierProfile.Builder.medial", () -> Unicode.identifierProfile().medial(null)),
                call("IdentifierProfile.Builder.exclude", () -> Unicode.identifierProfile().exclude(null)),
                call("IdentifierProfile.Builder.normalization",
                        () -> Unicode.identifierProfile().normalization(null)),
                call("ConfusableScope.add", () -> UNICODE.confusableScope().add(null)),
                call("ConfusableScope.Collision, first", () -> new Collision(null, "a")),
                call("ConfusableScope.Collision, second", () -> new Collision("a", null)),
                call("Unicode.scripts", () -> UNICODE.scripts(null, 0, 0)),
                call("Unicode.scripts, whole text", () -> UNICODE.scripts(null)),
                call("Unicode.admits, level", () -> UNICODE.admits(null, "a")),
                call("Unicode.admits over a range, level", () -> UNICODE.admits(null, "a", 0, 1, List.of())),
                call("Unicode.admits with alsoAdmitted, level", () -> UNICODE.admits(null, "a", List.of())),
                call("Unicode.restrictionLevel", () -> UNICODE.restrictionLevel(null)),
                call("Unicode.restrictionLevel over a range", () -> UNICODE.restrictionLevel(null, 0, 0)),
                call("Unicode.restrictionLevel with a profile, text", () -> UNICODE.restrictionLevel(null, PROFILE)),
                call("Unicode.restrictionLevel with a profile, profile", () -> UNICODE.restrictionLevel("a", null)),
                call("Unicode.admits with a profile, level", () -> UNICODE.admits(null, "a", PROFILE)),
                call("Unicode.confusable, first", () -> UNICODE.confusable(null, "a")),
                call("Unicode.confusable, second", () -> UNICODE.confusable("a", null)),
                call("Unicode.confusable, both", () -> UNICODE.confusable(null, null)),
                call("Idna.permitted", () -> IDNA.permitted(null, 0)),
                call("Idna.characterViolation", () -> IDNA.characterViolation(null)),
                call("Idna.hasRightToLeft", () -> IDNA.hasRightToLeft(null)),
                call("Idna.bidiViolation", () -> IDNA.bidiViolation(null)),
                call("Idna.encodePunycode", () -> IDNA.encodePunycode(null)),
                call("Idna.decodePunycode", () -> IDNA.decodePunycode(null)),
                call("Violation, rule", () -> new Violation(null, -1, -1, "refused")),
                call("Violation, message", () -> new Violation(Rule.EMPTY, -1, -1, null)));
        Stream<Arguments> normalizations = Arrays.stream(Normalization.values()).flatMap(form -> Stream.of(
                call("Normalization." + form + ".apply", () -> form.apply(null)),
                call("Normalization." + form + ".isNormalized", () -> form.isNormalized(null))));
        List<Set<UnicodeScript>> holdingNull = Arrays.asList(Set.of(UnicodeScript.LATIN), null);
        Stream<Arguments> levels = Arrays.stream(RestrictionLevel.values()).flatMap(level -> Stream.of(
                call("Unicode.admits at " + level + ", text", () -> UNICODE.admits(level, null)),
                call("Unicode.admits over a range at " + level + ", text",
                        () -> UNICODE.admits(level, null, 0, 0, List.of())),
                call("Unicode.admits at " + level + ", alsoAdmitted", () -> UNICODE.admits(level, "a", 0, 1, null)),
                call("Unicode.admits at " + level + ", a null combination",
                        () -> UNICODE.admits(level, "a", 0, 1, holdingNull)),
                call("Unicode.admits with alsoAdmitted at " + level + ", text",
                        () -> UNICODE.admits(level, null, List.of())),
                call("Unicode.admits with alsoAdmitted at " + level + ", alsoAdmitted",
                        () -> UNICODE.admits(level, "a", (List<Set<UnicodeScript>>) null)),
                call("Unicode.admits with a profile at " + level + ", text",
                        () -> UNICODE.admits(level, null, PROFILE)),
                call("Unicode.admits with a profile at " + level + ", profile",
                        () -> UNICODE.admits(level, "a", (IdentifierProfile) null)),
                call("Unicode.admits with alsoAdmitted at " + level + ", a null combination",
                        () -> UNICODE.admits(level, "a", holdingNull))));
        return Stream.of(calls, normalizations, levels).flatMap(s -> s);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("nullArguments")
    void nullIsANullPointerException(String method, Executable call) {
        assertThrows(NullPointerException.class, call);
    }

    @Test
    void aRefusedNullLeavesTheBuilderAsItWas() {
        IdentifierProfile.Builder builder = Unicode.identifierProfile().base(Base.ID).startAdd("$").medial("-");
        assertThrows(NullPointerException.class, () -> builder.base(null));
        assertThrows(NullPointerException.class, () -> builder.startAdd(null));
        assertThrows(NullPointerException.class, () -> builder.medial(null));
        assertThrows(NullPointerException.class, () -> builder.normalization(null));
        assertEquals(Unicode.identifierProfile().base(Base.ID).startAdd("$").medial("-").build(), builder.build());
    }

    @Test
    void aRefusedNullLeavesTheScopeAsItWas() {
        ConfusableScope scope = UNICODE.confusableScope();
        scope.add("payment");
        assertThrows(NullPointerException.class, () -> scope.add(null));
        assertEquals(Optional.of(new Collision("payment", "payrnent")), scope.add("payrnent"));
    }

    @Test
    void anIntThatIsNoCodePointHasNoProperty() {
        for (int cp : NO_CODE_POINTS) {
            String what = Integer.toString(cp);
            assertFalse(Unicode.isXidStart(cp), what);
            assertFalse(Unicode.isXidContinue(cp), what);
            assertFalse(Unicode.isIdStart(cp), what);
            assertFalse(Unicode.isIdContinue(cp), what);
            assertFalse(Unicode.isDefaultIgnorable(cp), what);
            assertFalse(Unicode.isWhitespace(cp), what);
            assertFalse(Unicode.isPatternWhitespace(cp), what);
            assertFalse(Unicode.isVirama(cp), what);
            assertEquals(JoiningType.NON_JOINING, Unicode.joiningType(cp), what);
            for (UnicodeVersion version : UnicodeVersion.values()) {
                assertFalse(Unicode.ofVersion(version).isIdentifierAllowed(cp), what + " in " + version);
            }
            for (IdentifierProfile profile : PROFILES) {
                assertFalse(profile.isIdentifierCharacter(cp), what + " under " + profile);
                assertFalse(profile.isStart(cp), what + " under " + profile);
                assertFalse(profile.isContinue(cp), what + " under " + profile);
                assertFalse(profile.isMedial(cp), what + " under " + profile);
                assertFalse(profile.adds(cp), what + " under " + profile);
            }
        }
    }

    /** {@code UNASSIGNED} would say a later version may assign it, which no version can. */
    @Test
    void anIntThatIsNoCodePointIsDisallowedInALabel() {
        for (int cp : NO_CODE_POINTS) {
            assertEquals(Idna.Property.DISALLOWED, IDNA.property(cp), Integer.toString(cp));
        }
    }

    @ParameterizedTest
    @EnumSource(UnicodeVersion.class)
    void anIntThatIsNoCodePointHasNoScripts(UnicodeVersion version) {
        for (int cp : NO_CODE_POINTS) {
            assertEquals(Set.of(), Unicode.ofVersion(version).scriptExtensions(cp), () -> Integer.toString(cp));
        }
    }

    @Test
    void emptyTextHasAnAnswer() {
        assertEquals("", Unicode.nfc(""));
        assertEquals("", Unicode.nfkcCasefold(""));
        assertEquals("", UNICODE.skeleton(""));
        assertEquals(Optional.empty(), UNICODE.restrictedCharacter("", PROFILE));
        assertEquals(Optional.empty(), UNICODE.firstCollision(List.of()));
        assertEquals(Optional.empty(), UNICODE.firstCollision(List.of("")));
        assertEquals(Optional.empty(), UNICODE.firstCollision(List.of("", "")));
        ConfusableScope scope = UNICODE.confusableScope();
        assertEquals(Optional.empty(), scope.add(""));
        assertEquals(Optional.empty(), scope.add(""));
        assertEquals(PROFILE, Unicode.identifierProfile().startAdd("").continueAdd("").medial("").exclude("").build());
        for (Normalization form : Normalization.values()) {
            assertEquals("", form.apply(""), form.toString());
            assertTrue(form.isNormalized(""), form.toString());
        }
        for (RestrictionLevel level : RestrictionLevel.values()) {
            assertTrue(UNICODE.admits(level, ""), level.toString());
            assertTrue(UNICODE.admits(level, "", List.of()), level.toString());
            assertTrue(UNICODE.admits(level, "", 0, 0, List.of()), level.toString());
            assertTrue(UNICODE.admits(level, "abc", 1, 1, List.of()), level.toString());
            assertTrue(UNICODE.admits(level, "", PROFILE), level.toString());
        }
        assertEquals(RestrictionLevel.ASCII_ONLY, UNICODE.restrictionLevel(""));
        assertEquals(RestrictionLevel.ASCII_ONLY, UNICODE.restrictionLevel("", PROFILE));
        assertEquals(RestrictionLevel.ASCII_ONLY, UNICODE.restrictionLevel("\u0430bc", 1, 1));
        assertFalse(UNICODE.confusable("", ""));
        assertEquals(Set.of(), UNICODE.scripts("", 0, 0));
        assertEquals(Set.of(), UNICODE.scripts(""));
        assertEquals(Optional.empty(), IDNA.characterViolation(""));
        assertFalse(IDNA.hasRightToLeft(""));
        assertEquals(Optional.of(""), IDNA.encodePunycode(""));
        assertEquals(Optional.of(""), IDNA.decodePunycode(""));
    }

    @Test
    void anEmptyIdentifierIsRefusedWithNoPlace() {
        Violation violation = PROFILE.violation("").orElseThrow();
        assertEquals(List.of(Rule.EMPTY, -1, -1), List.of(violation.rule(), violation.index(), violation.codePoint()));
    }

    /** Rule 1 is about the first character, which an empty label lacks, so the refusal points at nothing. */
    @Test
    void anEmptyLabelBreaksBidiRuleOneWithNoPlace() {
        Violation violation = IDNA.bidiViolation("").orElseThrow();
        assertEquals(List.of(Rule.BIDI_RULE_1, -1, -1),
                List.of(violation.rule(), violation.index(), violation.codePoint()));
        assertTrue(violation.message().contains("RFC 5893 §2 rule 1"), violation.message());
    }

    static Stream<Arguments> indicesOutOfBounds() {
        String text = "a‌b";
        Stream<Arguments> indices = Stream.of(-1, text.length(), Integer.MIN_VALUE, Integer.MAX_VALUE)
                .flatMap(index -> Stream.of(
                        call("Unicode.joinerPermitted at " + index, () -> Unicode.joinerPermitted(text, index)),
                        call("Idna.permitted at " + index, () -> IDNA.permitted(text, index))));
        Stream<Arguments> empty = Stream.of(
                call("Unicode.joinerPermitted on empty text", () -> Unicode.joinerPermitted("", 0)),
                call("Idna.permitted on an empty label", () -> IDNA.permitted("", 0)));
        int[][] ranges = {{-1, 1}, {0, text.length() + 1}, {2, 1}, {text.length() + 1, text.length() + 1}};
        Stream<Arguments> levels = Arrays.stream(ranges).flatMap(range -> Stream.concat(
                Stream.of(call("Unicode.scripts [" + range[0] + ", " + range[1] + ")",
                                () -> UNICODE.scripts(text, range[0], range[1])),
                        call("Unicode.restrictionLevel [" + range[0] + ", " + range[1] + ")",
                                () -> UNICODE.restrictionLevel(text, range[0], range[1]))),
                Arrays.stream(RestrictionLevel.values()).map(level -> call(
                        "Unicode.admits at " + level + " [" + range[0] + ", " + range[1] + ")",
                        () -> UNICODE.admits(level, text, range[0], range[1], List.of())))));
        return Stream.of(indices, empty, levels).flatMap(s -> s);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("indicesOutOfBounds")
    void anIndexOutOfBoundsIsAnIndexOutOfBoundsException(String method, Executable call) {
        assertThrows(IndexOutOfBoundsException.class, call);
    }

    @Test
    void aJoinerRuleOffAJoinerAnswersFalse() {
        assertTrue(Unicode.joinerPermitted(PERSIAN, 4));
        for (int i = 0; i < PERSIAN.length(); i++) {
            if (i != 4) {
                assertFalse(Unicode.joinerPermitted(PERSIAN, i), "index " + i);
            }
        }
        assertFalse(Unicode.joinerPermitted("abc", 1));
        // Index 2 is the low surrogate of U+1F600.
        assertFalse(Unicode.joinerPermitted("a😀", 1));
        assertFalse(Unicode.joinerPermitted("a😀", 2));
    }

    /** The low half of a surrogate pair is at no code point; read alone, it is a surrogate, which is DISALLOWED. */
    @Test
    void aLabelIndexInsideASurrogatePairAnswersFalse() {
        assertTrue(IDNA.permitted("a\uD83D\uDE00", 0));
        assertFalse(IDNA.permitted("a😀", 2));
        assertFalse(IDNA.permitted("\u00E9\uD800\uDF80", 2));
    }

    /**
     * Each text is not in NFC -- a decomposed letter, marks out of canonical order, conjoining jamo, a lone
     * surrogate -- with a joiner or a contextual code point in it. The answer is unspecified; it is no exception.
     */
    @Test
    void textNotInNfcGetsAnAnswerAndNoException() {
        List<String> texts = List.of("é‌x", "á̖‍", "가‌가",
                "क्‌ष̖́", "ĺ·l", "͵ά", "\uDC00‌\uD800",
                "・́ア", "٠۰́", "‌", "‍́");
        for (String text : texts) {
            for (int i = 0; i < text.length(); i++) {
                int index = i;
                assertDoesNotThrow(() -> Unicode.joinerPermitted(text, index));
                assertDoesNotThrow(() -> IDNA.permitted(text, index));
            }
        }
    }
}
