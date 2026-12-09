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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Arrays;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * {@link Uuids#variant} is read from the top bits of the ninth octet, every one of the 16 values of its first
 * hexadecimal digit, and from no other bit. {@link Uuids#NIL} and {@link Uuids#MAX} are the RFC's.
 */
class FieldTest {

    static Stream<Arguments> variants() {
        return Stream.of(
                arguments('0', UuidVariant.NCS_COMPATIBLE),
                arguments('1', UuidVariant.NCS_COMPATIBLE),
                arguments('2', UuidVariant.NCS_COMPATIBLE),
                arguments('3', UuidVariant.NCS_COMPATIBLE),
                arguments('4', UuidVariant.NCS_COMPATIBLE),
                arguments('5', UuidVariant.NCS_COMPATIBLE),
                arguments('6', UuidVariant.NCS_COMPATIBLE),
                arguments('7', UuidVariant.NCS_COMPATIBLE),
                arguments('8', UuidVariant.RFC_9562),
                arguments('9', UuidVariant.RFC_9562),
                arguments('a', UuidVariant.RFC_9562),
                arguments('b', UuidVariant.RFC_9562),
                arguments('c', UuidVariant.MICROSOFT_COMPATIBLE),
                arguments('d', UuidVariant.MICROSOFT_COMPATIBLE),
                arguments('e', UuidVariant.RESERVED_FUTURE),
                arguments('f', UuidVariant.RESERVED_FUTURE));
    }

    @ParameterizedTest
    @MethodSource("variants")
    void theVariantIsReadFromTheFirstDigitOfTheFourthGroup(char digit, UuidVariant variant) {
        assertEquals(variant, Uuids.variant(Uuids.parse("00000000-0000-0000-" + digit + "000-000000000000")));
    }

    @ParameterizedTest
    @MethodSource("variants")
    void theVariantIgnoresEveryOtherBit(char digit, UuidVariant variant) {
        assertEquals(variant, Uuids.variant(Uuids.parse("ffffffff-ffff-ffff-" + digit + "fff-ffffffffffff")));
    }

    @Test
    void theVariantsAreTheFourRangesInOrder() {
        assertEquals("[NCS_COMPATIBLE, RFC_9562, MICROSOFT_COMPATIBLE, RESERVED_FUTURE]",
                Arrays.toString(UuidVariant.values()));
    }

    @Test
    void nilIsEveryBitZero() {
        assertEquals(0L + " " + 0L, Uuids.NIL.getMostSignificantBits() + " " + Uuids.NIL.getLeastSignificantBits());
    }

    @Test
    void maxIsEveryBitOne() {
        assertEquals(-1L + " " + -1L, Uuids.MAX.getMostSignificantBits() + " " + Uuids.MAX.getLeastSignificantBits());
    }

    @Test
    void nilIsOfTheNcsCompatibleVariant() {
        assertEquals(UuidVariant.NCS_COMPATIBLE, Uuids.variant(Uuids.NIL));
    }

    @Test
    void maxIsOfTheVariantReservedForTheFuture() {
        assertEquals(UuidVariant.RESERVED_FUTURE, Uuids.variant(Uuids.MAX));
    }

    @Test
    void theTextOfNilParsesToNil() {
        assertEquals(Uuids.NIL, Uuids.parse("00000000-0000-0000-0000-000000000000"));
    }

    @Test
    void theTextOfMaxParsesToMax() {
        assertEquals(Uuids.MAX, Uuids.parse("FFFFFFFF-FFFF-FFFF-FFFF-FFFFFFFFFFFF"));
    }
}
