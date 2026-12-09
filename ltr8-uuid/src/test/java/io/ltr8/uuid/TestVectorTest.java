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
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigInteger;
import java.time.Instant;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * The examples and test vectors of RFC 9562, each read by {@link Uuids#parse} and answered as the RFC states: the
 * example of its section 4, the version 4 examples of section 4.2, the test vectors of Appendix A and the version 8
 * examples of Appendix B.
 */
class TestVectorTest {

    /** Tuesday, February 22, 2022 2:22:22 PM GMT-05:00, the time every time-based vector of Appendix A carries. */
    private static final Instant VECTOR_TIME = Instant.parse("2022-02-22T19:22:22Z");

    static Stream<Arguments> vectors() {
        return Stream.of(
                // Section 4, Figure 1.
                arguments("f81d4fae-7dec-11d0-a765-00a0c91e6bf6", 1),
                // Section 6.6, the namespace ID for DNS that Appendix A's name-based vectors use.
                arguments("6ba7b810-9dad-11d1-80b4-00c04fd430c8", 1),
                // Appendix A.1 to A.6.
                arguments("C232AB00-9414-11EC-B3C8-9F6BDECED846", 1),
                arguments("5df41881-3aed-3515-88a7-2f4a814cf09e", 3),
                arguments("919108f7-52d1-4320-9bac-f847db4148a8", 4),
                arguments("2ed6657d-e927-568b-95e1-2665a8aea6a2", 5),
                arguments("1EC9414C-232A-6B00-B3C8-9F6BDECED846", 6),
                arguments("017F22E2-79B0-7CC3-98C4-DC0C0C07398F", 7),
                // Appendix B.1 and B.2.
                arguments("2489E9AD-2EE2-8E00-8EC9-32D5F69181C0", 8),
                arguments("5c146b14-3c52-8afd-938a-375d0df1fbf6", 8));
    }

    @ParameterizedTest
    @MethodSource("vectors")
    void eachVectorHasTheVersionTheRfcGivesIt(String text, int version) {
        assertEquals(OptionalInt.of(version), Uuids.version(Uuids.parse(text)));
    }

    @ParameterizedTest
    @MethodSource("vectors")
    void eachVectorIsOfTheRfcsOwnVariant(String text, int version) {
        assertEquals(UuidVariant.RFC_9562, Uuids.variant(Uuids.parse(text)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "C232AB00-9414-11EC-B3C8-9F6BDECED846",
            "1EC9414C-232A-6B00-B3C8-9F6BDECED846",
            "017F22E2-79B0-7CC3-98C4-DC0C0C07398F"})
    void theTimeBasedVectorsOfAppendixACarryTheTimeTheRfcStates(String text) {
        assertEquals(Optional.of(VECTOR_TIME), Uuids.timestamp(Uuids.parse(text)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "5df41881-3aed-3515-88a7-2f4a814cf09e",
            "919108f7-52d1-4320-9bac-f847db4148a8",
            "2ed6657d-e927-568b-95e1-2665a8aea6a2",
            "2489E9AD-2EE2-8E00-8EC9-32D5F69181C0",
            "5c146b14-3c52-8afd-938a-375d0df1fbf6"})
    void theVectorsOfOtherVersionsCarryNoTime(String text) {
        assertEquals(Optional.empty(), Uuids.timestamp(Uuids.parse(text)));
    }

    @Test
    void theVersionOneVectorsTimeIsTheSixtyBitCountTheRfcGives() {
        Instant counted = Instant.parse("1582-10-15T00:00:00Z")
                .plusSeconds(138648505420000000L / 10_000_000L)
                .plusNanos(138648505420000000L % 10_000_000L * 100L);
        assertEquals(Optional.of(counted), Uuids.timestamp(Uuids.parse("C232AB00-9414-11EC-B3C8-9F6BDECED846")));
    }

    @Test
    void theVersionSevenVectorsTimeIsTheMillisecondCountTheRfcGives() {
        assertEquals(Optional.of(Instant.ofEpochMilli(1645557742000L)),
                Uuids.timestamp(Uuids.parse("017F22E2-79B0-7CC3-98C4-DC0C0C07398F")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "00000000-0000-4000-8000-000000000000",
            "00000000-0000-4000-9000-000000000000",
            "00000000-0000-4000-A000-000000000000",
            "00000000-0000-4000-B000-000000000000"})
    void theFourVersionFourExamplesOfSection42AreVersionFourOfTheRfcsVariant(String text) {
        UUID uuid = Uuids.parse(text);
        assertEquals(OptionalInt.of(4) + " " + UuidVariant.RFC_9562, Uuids.version(uuid) + " " + Uuids.variant(uuid));
    }

    @Test
    void theOctetsOfTheSection4ExampleAreTheUnsignedIntegerTheRfcGives() {
        assertEquals(new BigInteger("329800735698586629295641978511506172918"),
                new BigInteger(1, Uuids.toBytes(Uuids.parse("f81d4fae-7dec-11d0-a765-00a0c91e6bf6"))));
    }
}
