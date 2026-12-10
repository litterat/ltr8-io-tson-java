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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * {@link Uuids#timestampField}, {@link Uuids#unixMillis} and {@link Uuids#timestampInstant} read each time-based
 * layout from its own bits, at both ends of its range and on both sides of each epoch, agree with one another, and
 * are empty for every other version and for every other variant.
 */
class TimestampTest {

    private static final Instant GREGORIAN = Instant.parse("1582-10-15T00:00:00Z");
    private static final Instant UNIX = Instant.parse("1970-01-01T00:00:00Z");

    /** {@link #GREGORIAN} in milliseconds since {@link #UNIX}: 141,427 days of 86,400 seconds before it. */
    private static final long GREGORIAN_MILLIS = -141_427L * 86_400_000L;

    /** 2^60 - 1 intervals of 100 nanoseconds after {@link #GREGORIAN}. */
    private static final Instant LATEST_GREGORIAN = Instant.parse("5236-03-31T21:21:00.684697500Z");

    /** {@link #LATEST_GREGORIAN} in milliseconds since {@link #UNIX}, its last 0.6975 of a millisecond dropped. */
    private static final long LATEST_GREGORIAN_MILLIS = 103_072_857_660_684L;

    private static final Instant LATEST_UNIX = Instant.parse("+10889-08-02T05:31:50.655Z");

    /** Each of the three forms of one UUID's time, so that one assertion holds all three. */
    private record Forms(OptionalLong field, OptionalLong unixMillis, Optional<Instant> instant) {
    }

    private static final Forms NONE = new Forms(OptionalLong.empty(), OptionalLong.empty(), Optional.empty());

    private static Forms forms(String text) {
        return forms(Uuids.parse(text));
    }

    private static Forms forms(UUID uuid) {
        return new Forms(Uuids.timestampField(uuid), Uuids.unixMillis(uuid), Uuids.timestampInstant(uuid));
    }

    private static Forms present(long field, long unixMillis, Instant instant) {
        return new Forms(OptionalLong.of(field), OptionalLong.of(unixMillis), Optional.of(instant));
    }

    private static Instant afterGregorian(long intervals) {
        return GREGORIAN.plusSeconds(intervals / 10_000_000L).plusNanos(intervals % 10_000_000L * 100L);
    }

    @Test
    void theGregorianStartIsTheMillisecondTheTimeCountsFrom() {
        assertEquals(GREGORIAN_MILLIS, GREGORIAN.toEpochMilli());
    }

    @Test
    void theLatestGregorianTimeIsTheLargestSixtyBitCount() {
        assertEquals(LATEST_GREGORIAN, afterGregorian((1L << 60) - 1));
    }

    @Test
    void theLatestVersionSevenTimeIsTheLargestFortyEightBitCount() {
        assertEquals(LATEST_UNIX, UNIX.plusMillis((1L << 48) - 1));
    }

    /** The agreement of {@link Uuids#unixMillis} with the instant rests on this: a time before 1970 is floored. */
    @Test
    void anInstantsMillisecondsAreFlooredBeforeTheUnixEpoch() {
        assertEquals(-1L, UNIX.minusNanos(100).toEpochMilli());
        assertEquals(-2L, UNIX.minusNanos(1_000_100).toEpochMilli());
        assertEquals(GREGORIAN_MILLIS, GREGORIAN.plusNanos(100).toEpochMilli());
    }

    static Stream<Arguments> edges() {
        return Stream.of(
                // The Gregorian start itself, and the intervals either side of its first millisecond's end.
                arguments("00000000-0000-1000-8000-000000000000",
                        present(0L, GREGORIAN_MILLIS, GREGORIAN)),
                arguments("00000000-0000-6000-8000-000000000000",
                        present(0L, GREGORIAN_MILLIS, GREGORIAN)),
                arguments("00000001-0000-1000-8000-000000000000",
                        present(1L, GREGORIAN_MILLIS, GREGORIAN.plusNanos(100))),
                arguments("0000270f-0000-1000-8000-000000000000",
                        present(9_999L, GREGORIAN_MILLIS, GREGORIAN.plusNanos(999_900))),
                arguments("00002710-0000-1000-8000-000000000000",
                        present(10_000L, GREGORIAN_MILLIS + 1, GREGORIAN.plusMillis(1))),
                // The Unix epoch is 0x1b21dd213814000 intervals after the Gregorian start: 141,427 days of
                // 864,000,000,000 intervals.
                arguments("13813fff-1dd2-11b2-8000-000000000000",
                        present(0x1b21dd213813fffL, -1L, UNIX.minusNanos(100))),
                arguments("13814000-1dd2-11b2-8000-000000000000",
                        present(0x1b21dd213814000L, 0L, UNIX)),
                arguments("13814001-1dd2-11b2-8000-000000000000",
                        present(0x1b21dd213814001L, 0L, UNIX.plusNanos(100))),
                arguments("1b21dd21-3813-6fff-8000-000000000000",
                        present(0x1b21dd213813fffL, -1L, UNIX.minusNanos(100))),
                arguments("1b21dd21-3814-6000-8000-000000000000",
                        present(0x1b21dd213814000L, 0L, UNIX)),
                arguments("1b21dd21-3814-6001-8000-000000000000",
                        present(0x1b21dd213814001L, 0L, UNIX.plusNanos(100))),
                // 10,001 intervals before the Unix epoch fall in the millisecond two before it.
                arguments("138118ef-1dd2-11b2-8000-000000000000",
                        present(0x1b21dd2138118efL, -2L, UNIX.minusNanos(1_000_100))),
                // The largest count of each layout.
                arguments("ffffffff-ffff-1fff-8000-000000000000",
                        present((1L << 60) - 1, LATEST_GREGORIAN_MILLIS, LATEST_GREGORIAN)),
                arguments("ffffffff-ffff-6fff-8000-000000000000",
                        present((1L << 60) - 1, LATEST_GREGORIAN_MILLIS, LATEST_GREGORIAN)),
                arguments("00000000-0000-7000-8000-000000000000", present(0L, 0L, UNIX)),
                arguments("ffffffff-ffff-7000-8000-000000000000",
                        present((1L << 48) - 1, 281_474_976_710_655L, LATEST_UNIX)));
    }

    @ParameterizedTest
    @MethodSource("edges")
    void eachLayoutAtTheEdgesOfItsRangeAndAroundEachEpoch(String text, Forms expected) {
        assertEquals(expected, forms(text));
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
        assertEquals(OptionalLong.of(intervals), forms(text).field());
        assertEquals(Optional.of(afterGregorian(intervals)), forms(text).instant());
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
        assertEquals(OptionalLong.of(intervals), forms(text).field());
        assertEquals(Optional.of(afterGregorian(intervals)), forms(text).instant());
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
        assertEquals(present(millis, millis, UNIX.plusMillis(millis)), forms(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "00000000-0000-1000-bfff-ffffffffffff",
            "00000000-0000-6000-bfff-ffffffffffff"})
    void theClockSequenceAndNodeAreNotPartOfTheGregorianTime(String text) {
        assertEquals(present(0L, GREGORIAN_MILLIS, GREGORIAN), forms(text));
    }

    @Test
    void theBitsAfterTheVersionSevenTimeAreNotRead() {
        assertEquals(present(0L, 0L, UNIX), forms("00000000-0000-7fff-bfff-ffffffffffff"));
    }

    @ParameterizedTest
    @ValueSource(chars = {'8', '9', 'a', 'b'})
    void eachDigitOfTheRfcsVariantCarriesTheTime(char digit) {
        assertEquals(present(0L, 0L, UNIX), forms("00000000-0000-7000-" + digit + "000-000000000000"));
    }

    /**
     * Every UUID of {@link #edges}, then random bits under each time-based version and the RFC's variant, from a
     * fixed seed so that a failure repeats. A tenth of the 60-bit range is before 1970, so the sample crosses it.
     */
    private static List<UUID> timed() {
        List<UUID> timed = new ArrayList<>(edges().map(edge -> Uuids.parse((String) edge.get()[0])).toList());
        Random random = new Random(9562);
        for (long version : new long[] {1, 6, 7}) {
            for (int i = 0; i < 1_000; i++) {
                long most = random.nextLong() & ~0xF000L | version << 12;
                long least = random.nextLong() & ~(0x3L << 62) | 0x2L << 62;
                timed.add(new UUID(most, least));
            }
        }
        return timed;
    }

    @Test
    void theInstantsMillisecondsAreTheUnixMilliseconds() {
        for (UUID uuid : timed()) {
            assertEquals(Uuids.unixMillis(uuid).getAsLong(),
                    Uuids.timestampInstant(uuid).orElseThrow().toEpochMilli(), uuid.toString());
        }
    }

    @Test
    void theFieldCountsToTheInstant() {
        for (UUID uuid : timed()) {
            long field = Uuids.timestampField(uuid).getAsLong();
            Instant counted = uuid.version() == 7 ? UNIX.plusMillis(field) : afterGregorian(field);
            assertEquals(counted, Uuids.timestampInstant(uuid).orElseThrow(), uuid.toString());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2, 3, 4, 5, 8, 9, 10, 11, 12, 13, 14, 15})
    void everyOtherVersionCarriesNoTime(int version) {
        assertEquals(NONE, forms("01234567-89ab-" + Integer.toHexString(version) + "def-8123-456789abcdef"));
    }

    @ParameterizedTest
    @ValueSource(chars = {'0', '1', '2', '3', '4', '5', '6', '7', 'c', 'd', 'e', 'f'})
    void noOtherVariantCarriesTheTime(char digit) {
        for (char version : new char[] {'1', '6', '7'}) {
            String text = "01234567-89ab-" + version + "def-" + digit + "123-456789abcdef";
            assertEquals(NONE, forms(text), text);
        }
    }

    @Test
    void nilCarriesNoTime() {
        assertEquals(NONE, forms(Uuids.NIL));
    }

    @Test
    void maxCarriesNoTime() {
        assertEquals(NONE, forms(Uuids.MAX));
    }
}
