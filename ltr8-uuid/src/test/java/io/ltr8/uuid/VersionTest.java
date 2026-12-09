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

import java.util.OptionalInt;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * {@link Uuids#version} is the version field, every one of its 16 values as it is, where the variant is the RFC's
 * own, and empty in every other variant, whatever the field holds.
 */
class VersionTest {

    /** Every value of the variant digit with every value of the version digit. */
    static Stream<Arguments> versionsAndVariants() {
        return IntStream.range(0, 16).boxed()
                .flatMap(variant -> IntStream.range(0, 16).mapToObj(version -> arguments(variant, version)));
    }

    @ParameterizedTest
    @MethodSource("versionsAndVariants")
    void theVersionIsPresentInTheRfcsVariantAloneAndIsTheFieldAsItIs(int variant, int version) {
        String text = "01234567-89ab-" + Integer.toHexString(version) + "def-" + Integer.toHexString(variant)
                + "123-456789abcdef";
        OptionalInt expected = variant >= 0x8 && variant <= 0xB ? OptionalInt.of(version) : OptionalInt.empty();
        assertEquals(expected, Uuids.version(Uuids.parse(text)));
    }

    @ParameterizedTest
    @MethodSource("versionsAndVariants")
    void noOtherBitIsRead(int variant, int version) {
        String text = "ffffffff-ffff-" + Integer.toHexString(version) + "fff-" + Integer.toHexString(variant)
                + "fff-ffffffffffff";
        OptionalInt expected = variant >= 0x8 && variant <= 0xB ? OptionalInt.of(version) : OptionalInt.empty();
        assertEquals(expected, Uuids.version(Uuids.parse(text)));
    }

    @Test
    void nilHasNoVersion() {
        assertEquals(OptionalInt.empty(), Uuids.version(Uuids.NIL));
    }

    @Test
    void maxHasNoVersion() {
        assertEquals(OptionalInt.empty(), Uuids.version(Uuids.MAX));
    }

    @Test
    void aVersionTheRfcGivesNoMeaningIsStillAnswered() {
        assertEquals(OptionalInt.of(15), Uuids.version(Uuids.parse("00000000-0000-f000-8000-000000000000")));
    }

    @Test
    void anotherFamilysFourBitsAreNotAVersion() {
        assertEquals(OptionalInt.empty(), Uuids.version(Uuids.parse("00000000-0000-4000-c000-000000000000")));
    }

    @Test
    void nullIsANullPointerExceptionNamingTheArgument() {
        assertEquals("uuid", assertThrows(NullPointerException.class, () -> Uuids.version(null)).getMessage());
    }
}
