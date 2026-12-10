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

import io.ltr8.uuid.UuidSyntaxException.Reason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * {@link Uuids#parse} accepts the 36-character form and nothing else, and refuses everything else with the reason and
 * index of the first character out of place, or the length where every character up to the 36th is as required.
 */
class ParseTest {

    private static final String VALID = "f81d4fae-7dec-11d0-a765-00a0c91e6bf6";

    @Test
    void readsTheBitsOfEachGroupInOrder() {
        UUID uuid = Uuids.parse("01234567-89ab-cdef-0123-456789abcdef");
        assertEquals(0x0123456789abcdefL + " " + 0x0123456789abcdefL,
                uuid.getMostSignificantBits() + " " + uuid.getLeastSignificantBits());
    }

    @Test
    void acceptsUpperCaseDigits() {
        assertEquals(Uuids.parse(VALID), Uuids.parse("F81D4FAE-7DEC-11D0-A765-00A0C91E6BF6"));
    }

    @Test
    void acceptsMixedCaseDigits() {
        assertEquals(Uuids.parse(VALID), Uuids.parse("F81d4FAE-7dEc-11D0-a765-00A0c91E6bF6"));
    }

    @Test
    void acceptsEveryHexadecimalDigitInEitherCase() {
        assertEquals(Uuids.parse("01234567-89ab-cdef-abcd-ef0123456789"),
                Uuids.parse("01234567-89AB-CDEF-ABCD-EF0123456789"));
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                // Length, judged once every character there is up to the 36th is as the form requires: at the end
                // of a text that is short, at the 37th character of one that is long.
                arguments("", Reason.LENGTH, 0),
                arguments("f81d4fae", Reason.LENGTH, 8),
                arguments("f81d4fae-7dec-11d0-a765-00a0c91e6bf", Reason.LENGTH, 35),
                arguments(VALID + "0", Reason.LENGTH, 36),
                arguments(VALID + "-", Reason.LENGTH, 36),
                arguments(VALID + " ", Reason.LENGTH, 36),
                arguments(VALID + "\n", Reason.LENGTH, 36),
                arguments("f81d4fae-", Reason.LENGTH, 9),
                // A hyphen missing or elsewhere.
                arguments("f81d4fae7dec-11d0-a765-00a0c91e6bf6", Reason.SEPARATOR, 8),
                arguments("f81d4fae-7dec11d0-a765-00a0c91e6bf6", Reason.SEPARATOR, 13),
                arguments("f81d4fae-7dec-11d0a765-00a0c91e6bf6", Reason.SEPARATOR, 18),
                arguments("f81d4fae-7dec-11d0-a76500a0c91e6bf6", Reason.SEPARATOR, 23),
                arguments("f81d4fae_7dec_11d0_a765_00a0c91e6bf6", Reason.SEPARATOR, 8),
                arguments("f81d4fae‐7dec-11d0-a765-00a0c91e6bf6", Reason.SEPARATOR, 8),
                arguments("f81d4fae--7dec-11d0-a765-00a0c91e6bf6", Reason.DIGIT, 9),
                // A group short or long: the hyphen or digit found where the other belongs.
                arguments("f81d4fa-7dec-11d0-a765-00a0c91e6bf6", Reason.DIGIT, 7),
                arguments("f81d4faee-7dec-11d0-a765-00a0c91e6bf6", Reason.SEPARATOR, 8),
                arguments("f81d4fae-7de-11d0-a765-00a0c91e6bf6", Reason.DIGIT, 12),
                arguments("f81d4fae-7dec-11d0-a765-00a0c91e6bf66", Reason.LENGTH, 36),
                arguments("f81d4fae-7dec-11d0-a765-00a0c91e6b-f6", Reason.DIGIT, 34),
                // Forms other software writes.
                arguments("{" + VALID + "}", Reason.DIGIT, 0),
                arguments("urn:uuid:" + VALID, Reason.DIGIT, 0),
                arguments("f81d4fae7dec11d0a76500a0c91e6bf6", Reason.SEPARATOR, 8),
                arguments(" " + VALID, Reason.DIGIT, 0),
                arguments("0x1d4fae-7dec-11d0-a765-00a0c91e6bf6", Reason.DIGIT, 1),
                arguments("1-2-3-4-5", Reason.DIGIT, 1),
                // Not hexadecimal.
                arguments("g81d4fae-7dec-11d0-a765-00a0c91e6bf6", Reason.DIGIT, 0),
                arguments("f81d4fae-7dec-11d0-a765-00a0c91e6bfG", Reason.DIGIT, 35),
                arguments("f81d4fae-7dec-11d0-a765-00a0c91e6bf+", Reason.DIGIT, 35),
                // The digits of other scripts, which Character.digit takes: FULLWIDTH DIGIT ONE, ARABIC-INDIC DIGIT
                // ONE, FULLWIDTH LATIN SMALL LETTER A.
                arguments("１" + VALID.substring(1), Reason.DIGIT, 0),
                arguments("f81d4fae-7dec-11d0-a765-00a0c91e6bf١", Reason.DIGIT, 35),
                arguments("f81d4fae-7dec-11d0-ａ765-00a0c91e6bf6", Reason.DIGIT, 19),
                // A character outside the Basic Multilingual Plane is two Java chars; refused at the first.
                arguments("f81d4fae-7dec-11d0-a765-00a0c91e6b𝟏", Reason.DIGIT, 34),
                arguments("f81d4fae-7dec-11d0-a765-00a0c91e6𝟏", Reason.DIGIT, 33),
                arguments("\u0000" + VALID.substring(1), Reason.DIGIT, 0));
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void refusesWithTheReasonAndIndexOfTheFirstFault(String text, Reason reason, int index) {
        UuidSyntaxException e = assertThrows(UuidSyntaxException.class, () -> Uuids.parse(text));
        assertEquals(reason + " " + index, e.reason() + " " + e.index());
    }

    @Test
    void refusesTheShortGroupsJavaUtilUuidAccepts() {
        assertEquals("00000001-0002-0003-0004-000000000005", UUID.fromString("1-2-3-4-5").toString());
        assertThrows(UuidSyntaxException.class, () -> Uuids.parse("1-2-3-4-5"));
    }

    @Test
    void aRefusalIsAnIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> Uuids.parse("not a uuid"));
    }

    @Test
    void nullIsANullPointerExceptionNamingTheArgument() {
        NullPointerException e = assertThrows(NullPointerException.class, () -> Uuids.parse(null));
        assertEquals("text", e.getMessage());
    }
}
