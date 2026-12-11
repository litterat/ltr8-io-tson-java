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
package io.ltr8.uuid;

import io.ltr8.uuid.UuidConstraintException.Constraint;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * {@link UuidParser}: its options, the order they are judged in, what each refuses, and the forms that do not throw
 * agreeing with {@link UuidParser#parse}, as {@link Uuids#tryParse} and {@link Uuids#isValid} agree with
 * {@link Uuids#parse}.
 */
class ConfigurableParserTest {

    private static final String NIL = "00000000-0000-0000-0000-000000000000";
    private static final String MAX = "ffffffff-ffff-ffff-ffff-ffffffffffff";
    private static final String V1 = "c232ab00-9414-11ec-b3c8-9f6bdeced846";
    private static final String V4 = "919108f7-52d1-4320-9bac-f847db4148a8";
    private static final String V6 = "1ec9414c-232a-6b00-b3c8-9f6bdeced846";
    private static final String V7 = "017f22e2-79b0-7cc3-98c4-dc0c0c07398f";
    /** Version digit 4 in each of the three other variants, where it is no version. */
    private static final String NCS = "919108f7-52d1-4320-1bac-f847db4148a8";
    private static final String MICROSOFT = "919108f7-52d1-4320-cbac-f847db4148a8";
    private static final String RESERVED = "919108f7-52d1-4320-ebac-f847db4148a8";
    /** Version 15, which RFC 9562 gives no meaning, in the IETF variant. */
    private static final String V15 = "919108f7-52d1-f320-9bac-f847db4148a8";

    private static final List<String> UUIDS = List.of(NIL, MAX, V1, V4, V6, V7, NCS, MICROSOFT, RESERVED, V15);

    private static final UuidParser IETF = Uuids.parser().variants(UuidVariant.IETF).build();
    private static final UuidParser TIME_BASED = Uuids.parser().versions(1, 6, 7).build();
    private static final UuidParser V7_ONLY = Uuids.parser().versions(7).build();
    private static final UuidParser MICROSOFT_ONLY = Uuids.parser().variants(UuidVariant.MICROSOFT_COMPATIBLE).build();

    /** What a developer writes, and the verdict on each UUID: null where it is admitted. */
    static Stream<Arguments> verdicts() {
        Constraint variant = Constraint.VARIANTS;
        Constraint version = Constraint.VERSIONS;
        return Stream.of(
                arguments("any", UuidParser.ANY, new Constraint[] {null, null, null, null, null, null, null, null,
                        null, null}),
                arguments("variants(IETF)", IETF, new Constraint[] {variant, variant, null, null, null, null,
                        variant, variant, variant, null}),
                arguments("versions(1, 6, 7)", TIME_BASED, new Constraint[] {version, version, null, version, null,
                        null, version, version, version, version}),
                arguments("versions(7)", V7_ONLY, new Constraint[] {version, version, version, version, version,
                        null, version, version, version, version}),
                arguments("variants(MICROSOFT_COMPATIBLE)", MICROSOFT_ONLY, new Constraint[] {variant, variant,
                        variant, variant, variant, variant, variant, null, variant, variant}));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("verdicts")
    void eachParserAdmitsAndRefusesAsWritten(String written, UuidParser parser, Constraint[] verdicts) {
        List<String> expected = new ArrayList<>();
        List<String> actual = new ArrayList<>();
        for (int i = 0; i < UUIDS.size(); i++) {
            String text = UUIDS.get(i);
            expected.add(text + " " + verdicts[i]);
            actual.add(text + " " + verdict(parser, text));
        }
        assertEquals(expected, actual);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("verdicts")
    void violationJudgesAValueAsParseJudgesItsText(String written, UuidParser parser, Constraint[] verdicts) {
        for (int i = 0; i < UUIDS.size(); i++) {
            assertEquals(Optional.ofNullable(verdicts[i]), parser.violation(Uuids.parse(UUIDS.get(i))), UUIDS.get(i));
        }
    }

    @Test
    void theVariantIsJudgedBeforeTheVersion() {
        UuidParser parser = Uuids.parser().variants(UuidVariant.IETF, UuidVariant.NCS_COMPATIBLE).versions(7).build();
        assertEquals(Optional.of(Constraint.VARIANTS), parser.violation(Uuids.parse(MICROSOFT)));
        assertEquals(Optional.of(Constraint.VERSIONS), parser.violation(Uuids.parse(NCS)), "variants admits it");
        assertEquals(Optional.of(Constraint.VERSIONS), parser.violation(Uuids.parse(V4)));
        assertEquals(Optional.empty(), parser.violation(Uuids.parse(V7)));
    }

    @Test
    void versionsIsWhatRefusesEveryOtherVariantWhetherOrNotVariantsIsSet() {
        UuidParser withVariants = Uuids.parser().variants(UuidVariant.values()).versions(4).build();
        for (String text : List.of(NIL, MAX, NCS, MICROSOFT, RESERVED)) {
            assertEquals(Optional.of(Constraint.VERSIONS), V7_ONLY.violation(Uuids.parse(text)), text);
            assertEquals(Optional.of(Constraint.VERSIONS), withVariants.violation(Uuids.parse(text)), text);
        }
        assertTrue(withVariants.isValid(V4));
    }

    @Test
    void anEmptyListAdmitsNoUuidAndBuildsNoParser() {
        assertEquals("variants is empty, so the parser would admit nothing",
                assertThrows(IllegalArgumentException.class, () -> Uuids.parser().variants(List.of()).build())
                        .getMessage());
        assertEquals("versions is empty, so the parser would admit nothing",
                assertThrows(IllegalArgumentException.class, () -> Uuids.parser().versions().build()).getMessage());
        assertThrows(IllegalArgumentException.class, () -> Uuids.parser().variants().build());
        assertThrows(IllegalArgumentException.class, () -> Uuids.parser().versions(List.of()).build());
    }

    @Test
    void anOptionGivenTwiceIsTheSecond() {
        UuidParser parser = Uuids.parser().versions(4).versions(7).variants(UuidVariant.NCS_COMPATIBLE)
                .variants(UuidVariant.IETF).build();
        assertEquals(List.of(7), parser.versions());
        assertEquals(List.of(UuidVariant.IETF), parser.variants());
    }

    @Test
    void theAccessorsAnswerTheOptionsAsGivenAndUnmodifiable() {
        assertEquals(List.of(1, 6, 7), TIME_BASED.versions());
        assertEquals(List.of(), TIME_BASED.variants());
        assertEquals(List.of(UuidVariant.IETF), IETF.variants());
        assertEquals(List.of(), IETF.versions());
        assertEquals(List.of(7, 1, 7), Uuids.parser().versions(List.of(7, 1, 7)).build().versions());
        assertThrows(UnsupportedOperationException.class, () -> TIME_BASED.versions().add(4));
        assertThrows(UnsupportedOperationException.class, () -> IETF.variants().clear());
    }

    @Test
    void theOptionsAreCopiedWhenGiven() {
        List<Integer> versions = new ArrayList<>(List.of(4));
        UuidParser.Builder builder = Uuids.parser().versions(versions);
        versions.add(7);
        UuidParser parser = builder.build();
        assertEquals(List.of(4), parser.versions());
        assertFalse(parser.isValid(V7));
    }

    @Test
    void anyIsAParserWithNoOptionSet() {
        assertEquals(List.of(), UuidParser.ANY.variants());
        assertEquals(List.of(), UuidParser.ANY.versions());
        for (String text : UUIDS) {
            assertEquals(Uuids.parse(text), UuidParser.ANY.parse(text));
        }
    }

    @Test
    void aVersionOutsideTheFieldIsRefusedNamingTheOption() {
        for (int version : new int[] {-1, 16, 99}) {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> Uuids.parser().versions(4, version).build());
            assertEquals("versions holds " + version + ", outside 0-15, the versions a UUID can have",
                    e.getMessage());
        }
        assertTrue(Uuids.parser().versions(0, 15).build().isValid("919108f7-52d1-0320-9bac-f847db4148a8"));
    }

    @Test
    void versionsWithVariantsThatLackIetfAreRefusedNamingBothOptions() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> Uuids.parser().variants(UuidVariant.NCS_COMPATIBLE).versions(4).build());
        assertEquals("versions is set and variants [NCS_COMPATIBLE] does not hold IETF, the only variant in which a "
                + "UUID has a version, so the parser would admit nothing", e.getMessage());
    }

    @Test
    void aNullOptionIsRefusedWhenGiven() {
        assertThrows(NullPointerException.class, () -> Uuids.parser().variants((List<UuidVariant>) null));
        assertThrows(NullPointerException.class, () -> Uuids.parser().variants(UuidVariant.IETF, null));
        assertThrows(NullPointerException.class, () -> Uuids.parser().versions((List<Integer>) null));
        assertThrows(NullPointerException.class, () -> Uuids.parser().versions(Arrays.asList(4, null)));
        assertEquals("uuid", assertThrows(NullPointerException.class, () -> IETF.violation(null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class, () -> IETF.parse(null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class, () -> IETF.tryParse(null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class, () -> IETF.isValid(null)).getMessage());
    }

    @Test
    void aRefusalCarriesTheConstraintAndTheUuid() {
        UuidConstraintException variant = assertThrows(UuidConstraintException.class, () -> IETF.parse(NIL));
        assertEquals(Constraint.VARIANTS + " " + Uuids.NIL, variant.constraint() + " " + variant.uuid());
        assertEquals(NIL + " is of the variant NCS_COMPATIBLE, which is not admitted", variant.getMessage());
        UuidConstraintException versionless = assertThrows(UuidConstraintException.class, () -> V7_ONLY.parse(NIL));
        assertEquals(Constraint.VERSIONS + " " + Uuids.NIL, versionless.constraint() + " " + versionless.uuid());
        assertEquals(NIL + " is of the variant NCS_COMPATIBLE, which has no version", versionless.getMessage());
        UuidConstraintException version = assertThrows(UuidConstraintException.class,
                () -> V7_ONLY.parse(V4.toUpperCase()));
        assertEquals(Constraint.VERSIONS + " " + Uuids.parse(V4), version.constraint() + " " + version.uuid());
        assertEquals(V4 + " is version 4, which is not admitted", version.getMessage());
        assertTrue(version instanceof IllegalArgumentException);
    }

    @Test
    void textNotOfTheFormIsASyntaxRefusalWhateverTheOptions() {
        UuidSyntaxException e = assertThrows(UuidSyntaxException.class, () -> V7_ONLY.parse("1-2-3-4-5"));
        assertEquals(UuidSyntaxException.Reason.DIGIT + " 1", e.reason() + " " + e.index());
    }

    /** The texts the non-throwing forms are held to {@code parse} over: each kind of refusal and of acceptance. */
    static Stream<String> texts() {
        return Stream.concat(UUIDS.stream(), ParseTest.refusals().map(arguments -> (String) arguments.get()[0]));
    }

    /** {@link Uuids}' forms first, then each configured parser's. */
    static Stream<Arguments> textsAndParsers() {
        return texts().flatMap(text -> Stream.concat(Stream.of(arguments(text, null)),
                verdicts().map(verdict -> arguments(text, verdict.get()[1]))));
    }

    @ParameterizedTest
    @MethodSource("textsAndParsers")
    void theFormsThatDoNotThrowAgreeWithParse(String text, UuidParser parser) {
        Optional<UUID> parsed = parsed(parser, text, 0, text.length());
        String buffer = "{" + text + "}";
        int to = text.length() + 1;
        if (parser == null) {
            assertEquals(parsed, Uuids.tryParse(text));
            assertEquals(parsed.isPresent(), Uuids.isValid(text));
            assertEquals(parsed, Uuids.tryParse(buffer, 1, to));
            assertEquals(parsed.isPresent(), Uuids.isValid(buffer, 1, to));
            assertEquals(parsed, parsed(null, buffer, 1, to));
        } else {
            assertEquals(parsed, parser.tryParse(text));
            assertEquals(parsed.isPresent(), parser.isValid(text));
            assertEquals(parsed, parser.tryParse(buffer, 1, to));
            assertEquals(parsed.isPresent(), parser.isValid(buffer, 1, to));
            assertEquals(parsed, parsed(parser, buffer, 1, to));
        }
    }

    @Test
    void aRangeOutsideTheTextIsRefusedAtEntryByEveryForm() {
        assertThrows(IndexOutOfBoundsException.class, () -> Uuids.tryParse(V4, 3, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> Uuids.isValid(V4, 0, V4.length() + 1));
        assertThrows(IndexOutOfBoundsException.class, () -> IETF.parse(V4, -1, 35));
        assertThrows(IndexOutOfBoundsException.class, () -> IETF.tryParse(V4, 3, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> IETF.isValid(V4, 0, V4.length() + 1));
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> Uuids.tryParse((CharSequence) null, 0, 0)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> Uuids.tryParse((byte[]) null, 0, 0)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class, () -> Uuids.isValid(null)).getMessage());
    }

    /** What the throwing form answers, as the non-throwing forms would: empty for either refusal. */
    private static Optional<UUID> parsed(UuidParser parser, CharSequence text, int from, int to) {
        try {
            return Optional.of(parser == null ? Uuids.parse(text, from, to) : parser.parse(text, from, to));
        } catch (UuidSyntaxException | UuidConstraintException e) {
            return Optional.empty();
        }
    }

    private static Constraint verdict(UuidParser parser, String text) {
        try {
            assertEquals(Uuids.parse(text), parser.parse(text));
            return null;
        } catch (UuidConstraintException e) {
            return e.constraint();
        }
    }
}
