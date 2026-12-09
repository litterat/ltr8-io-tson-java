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
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Locale;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The answers of {@link java.util.UUID} that this library tells its callers to rely on rather than offering its own:
 * {@link UUID#toString()} as the text, and the two halves. And the ones it tells them not to rely on, each as the
 * documentation describes it: {@link UUID#version()}, the raw four bits whatever the variant, {@link UUID#timestamp()},
 * {@link UUID#variant()} and {@link UUID#fromString}. A JDK that answered any of them otherwise fails here, and the
 * library's documentation with it.
 */
class JdkAnswersTest {

    static Stream<String> vectors() {
        return Stream.of(
                "f81d4fae-7dec-11d0-a765-00a0c91e6bf6",
                "6ba7b810-9dad-11d1-80b4-00c04fd430c8",
                "C232AB00-9414-11EC-B3C8-9F6BDECED846",
                "5df41881-3aed-3515-88a7-2f4a814cf09e",
                "919108f7-52d1-4320-9bac-f847db4148a8",
                "2ed6657d-e927-568b-95e1-2665a8aea6a2",
                "1EC9414C-232A-6B00-B3C8-9F6BDECED846",
                "017F22E2-79B0-7CC3-98C4-DC0C0C07398F",
                "2489E9AD-2EE2-8E00-8EC9-32D5F69181C0",
                "5c146b14-3c52-8afd-938a-375d0df1fbf6");
    }

    @ParameterizedTest
    @MethodSource("vectors")
    void toStringWritesEachVectorInLowerCase(String text) {
        assertEquals(text.toLowerCase(Locale.ROOT), Uuids.parse(text).toString());
    }

    @Test
    void toStringWritesNil() {
        assertEquals("00000000-0000-0000-0000-000000000000", Uuids.NIL.toString());
    }

    @Test
    void toStringWritesMax() {
        assertEquals("ffffffff-ffff-ffff-ffff-ffffffffffff", Uuids.MAX.toString());
    }

    @Test
    void toStringWritesEveryUpperCaseDigitInLowerCase() {
        assertEquals("abcdefab-cdef-abcd-efab-cdefabcdefab", Uuids.parse("ABCDEFAB-CDEF-ABCD-EFAB-CDEFABCDEFAB").toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "01234567-89ab-cdef-fedc-ba9876543210",
            "80000000-0000-0000-8000-000000000000",
            "7fffffff-ffff-ffff-7fff-ffffffffffff",
            "00000000-0000-0001-0000-000000000001"})
    void toStringWritesBackTheTextParsed(String text) {
        assertEquals(text, Uuids.parse(text).toString());
    }

    static IntStream nibbles() {
        return IntStream.range(0, 16);
    }

    @ParameterizedTest
    @MethodSource("nibbles")
    void versionIsTheRawFirstDigitOfTheThirdGroup(int version) {
        String text = "00000000-0000-" + Integer.toHexString(version) + "000-8000-000000000000";
        assertEquals(version, Uuids.parse(text).version());
    }

    @ParameterizedTest
    @MethodSource("nibbles")
    void versionIgnoresEveryOtherBit(int version) {
        String text = "ffffffff-ffff-" + Integer.toHexString(version) + "fff-ffff-ffffffffffff";
        assertEquals(version, Uuids.parse(text).version());
    }

    @ParameterizedTest
    @MethodSource("nibbles")
    void versionAnswersTheFourBitsInEveryVariantNotOnlyTheRfcs(int nibble) {
        String text = "00000000-0000-7000-" + Integer.toHexString(nibble) + "000-000000000000";
        assertEquals(7, Uuids.parse(text).version());
    }

    @Test
    void theHalvesAreTheFirstAndLastEightOctets() {
        UUID uuid = Uuids.parse("01234567-89ab-cdef-fedc-ba9876543210");
        assertEquals(0x0123456789abcdefL + " " + 0xfedcba9876543210L,
                uuid.getMostSignificantBits() + " " + uuid.getLeastSignificantBits());
    }

    @Test
    void theConstructorTakesTheHalvesInThatOrder() {
        assertEquals(Uuids.parse("01234567-89ab-cdef-fedc-ba9876543210"),
                new UUID(0x0123456789abcdefL, 0xfedcba9876543210L));
    }

    @Test
    void timestampThrowsForVersionSeven() {
        UUID v7 = Uuids.parse("017F22E2-79B0-7CC3-98C4-DC0C0C07398F");
        assertThrows(UnsupportedOperationException.class, v7::timestamp);
    }

    @Test
    void timestampThrowsForVersionSix() {
        UUID v6 = Uuids.parse("1EC9414C-232A-6B00-B3C8-9F6BDECED846");
        assertThrows(UnsupportedOperationException.class, v6::timestamp);
    }

    @Test
    void timestampOfVersionOneIsTheRawCount() {
        assertEquals(138648505420000000L, Uuids.parse("C232AB00-9414-11EC-B3C8-9F6BDECED846").timestamp());
    }

    @Test
    void variantIsANumber() {
        assertEquals(2, Uuids.parse("017F22E2-79B0-7CC3-98C4-DC0C0C07398F").variant());
    }

    @Test
    void fromStringTakesShortGroups() {
        assertEquals("00000001-0002-0003-0004-000000000005", UUID.fromString("1-2-3-4-5").toString());
    }
}
