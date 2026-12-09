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

import java.time.Instant;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * {@link Uuids#timestamp} reads each time-based layout from its own bits, at both ends of its range, and is empty
 * for every other version and for every other variant.
 */
class TimestampTest {

    private static final Instant GREGORIAN = Instant.parse("1582-10-15T00:00:00Z");
    private static final Instant UNIX = Instant.parse("1970-01-01T00:00:00Z");

    /** 2^60 - 1 intervals of 100 nanoseconds after {@link #GREGORIAN}. */
    private static final Instant LATEST_GREGORIAN = Instant.parse("5236-03-31T21:21:00.684697500Z");

    private static Optional<Instant> timestamp(String text) {
        return Uuids.timestamp(Uuids.parse(text));
    }

    private static Instant afterGregorian(long intervals) {
        return GREGORIAN.plusSeconds(intervals / 10_000_000L).plusNanos(intervals % 10_000_000L * 100L);
    }

    @Test
    void theGregorianStartIsTheEpochSecondTheTimeCountsFrom() {
        assertEquals(-12_219_292_800L, GREGORIAN.getEpochSecond());
    }

    @Test
    void theLatestGregorianTimeIsTheLargestSixtyBitCount() {
        assertEquals(LATEST_GREGORIAN, afterGregorian((1L << 60) - 1));
    }

    @Test
    void versionOneCountsFromTheGregorianStart() {
        assertEquals(Optional.of(GREGORIAN), timestamp("00000000-0000-1000-8000-000000000000"));
    }

    @Test
    void versionOneHoldsTheLargestCount() {
        assertEquals(Optional.of(LATEST_GREGORIAN), timestamp("ffffffff-ffff-1fff-8000-000000000000"));
    }

    @Test
    void versionSixCountsFromTheGregorianStart() {
        assertEquals(Optional.of(GREGORIAN), timestamp("00000000-0000-6000-8000-000000000000"));
    }

    @Test
    void versionSixHoldsTheLargestCount() {
        assertEquals(Optional.of(LATEST_GREGORIAN), timestamp("ffffffff-ffff-6fff-8000-000000000000"));
    }

    @Test
    void versionSevenCountsFromTheUnixEpoch() {
        assertEquals(Optional.of(UNIX), timestamp("00000000-0000-7000-8000-000000000000"));
    }

    @Test
    void versionSevenHoldsTheLargestCount() {
        assertEquals(Optional.of(Instant.parse("+10889-08-02T05:31:50.655Z")),
                timestamp("ffffffff-ffff-7000-8000-000000000000"));
    }

    @Test
    void theLatestVersionSevenTimeIsTheLargestFortyEightBitCount() {
        assertEquals(Instant.parse("+10889-08-02T05:31:50.655Z"), UNIX.plusMillis((1L << 48) - 1));
    }

    static Stream<Arguments> versionOneFields() {
        return Stream.of(
                arguments("00000001-0000-1000-8000-000000000000", 1L),
                arguments("80000000-0000-1000-8000-000000000000", 1L << 31),
                arguments("00000000-0001-1000-8000-000000000000", 1L << 32),
                arguments("00000000-8000-1000-8000-000000000000", 1L << 47),
                arguments("00000000-0000-1001-8000-000000000000", 1L << 48),
                arguments("00000000-0000-1800-8000-000000000000", 1L << 59));
    }

    @ParameterizedTest
    @MethodSource("versionOneFields")
    void versionOneHoldsTheLowestBitsFirstThenTheMiddleThenTheHighest(String text, long intervals) {
        assertEquals(Optional.of(afterGregorian(intervals)), timestamp(text));
    }

    static Stream<Arguments> versionSixFields() {
        return Stream.of(
                arguments("00000000-0000-6001-8000-000000000000", 1L),
                arguments("00000000-0000-6800-8000-000000000000", 1L << 11),
                arguments("00000000-0001-6000-8000-000000000000", 1L << 12),
                arguments("00000001-0000-6000-8000-000000000000", 1L << 28),
                arguments("80000000-0000-6000-8000-000000000000", 1L << 59));
    }

    @ParameterizedTest
    @MethodSource("versionSixFields")
    void versionSixHoldsTheHighestBitsFirst(String text, long intervals) {
        assertEquals(Optional.of(afterGregorian(intervals)), timestamp(text));
    }

    static Stream<Arguments> versionSevenFields() {
        return Stream.of(
                arguments("00000000-0001-7000-8000-000000000000", 1L),
                arguments("00000001-0000-7000-8000-000000000000", 1L << 16),
                arguments("80000000-0000-7000-8000-000000000000", 1L << 47));
    }

    @ParameterizedTest
    @MethodSource("versionSevenFields")
    void versionSevenHoldsMillisecondsInItsFirstFortyEightBits(String text, long millis) {
        assertEquals(Optional.of(UNIX.plusMillis(millis)), timestamp(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "00000000-0000-1000-bfff-ffffffffffff",
            "00000000-0000-6000-bfff-ffffffffffff"})
    void theClockSequenceAndNodeAreNotPartOfTheGregorianTime(String text) {
        assertEquals(Optional.of(GREGORIAN), timestamp(text));
    }

    @Test
    void theBitsAfterTheVersionSevenTimeAreNotRead() {
        assertEquals(Optional.of(UNIX), timestamp("00000000-0000-7fff-bfff-ffffffffffff"));
    }

    @ParameterizedTest
    @ValueSource(chars = {'8', '9', 'a', 'b'})
    void eachDigitOfTheRfcsVariantCarriesTheTime(char digit) {
        assertEquals(Optional.of(UNIX), timestamp("00000000-0000-7000-" + digit + "000-000000000000"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2, 3, 4, 5, 8, 9, 10, 11, 12, 13, 14, 15})
    void everyOtherVersionCarriesNoTime(int version) {
        String text = "01234567-89ab-" + Integer.toHexString(version) + "def-8123-456789abcdef";
        assertEquals(Optional.empty(), timestamp(text));
    }

    @ParameterizedTest
    @ValueSource(chars = {'0', '1', '2', '3', '4', '5', '6', '7', 'c', 'd', 'e', 'f'})
    void noOtherVariantCarriesTheTime(char digit) {
        for (char version : new char[] {'1', '6', '7'}) {
            String text = "01234567-89ab-" + version + "def-" + digit + "123-456789abcdef";
            assertTrue(timestamp(text).isEmpty(), text);
        }
    }

    @Test
    void maxCarriesNoTime() {
        assertEquals(Optional.empty(), Uuids.timestamp(Uuids.MAX));
    }
}
