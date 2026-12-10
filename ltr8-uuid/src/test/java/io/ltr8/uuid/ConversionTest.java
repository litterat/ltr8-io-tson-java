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

import java.util.Arrays;
import java.util.HexFormat;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * A UUID goes to and from its 16 octets without losing a bit, the octets in network order, and no array passed in or
 * handed out is shared.
 */
class ConversionTest {

    static Stream<String> samples() {
        return Stream.of(
                "00000000-0000-0000-0000-000000000000",
                "ffffffff-ffff-ffff-ffff-ffffffffffff",
                "f81d4fae-7dec-11d0-a765-00a0c91e6bf6",
                "017f22e2-79b0-7cc3-98c4-dc0c0c07398f",
                "80000000-0000-0000-8000-000000000000",
                "7fffffff-ffff-ffff-7fff-ffffffffffff",
                "00000000-0000-0001-0000-000000000001",
                "01234567-89ab-cdef-fedc-ba9876543210");
    }

    @ParameterizedTest
    @MethodSource("samples")
    void bytesRoundTrip(String text) {
        UUID uuid = Uuids.parse(text);
        assertEquals(uuid, Uuids.ofBytes(Uuids.toBytes(uuid)));
    }

    @ParameterizedTest
    @MethodSource("samples")
    void theOctetsAreTheDigitsOfTheTextInOrder(String text) {
        assertEquals(text.replace("-", ""), HexFormat.of().formatHex(Uuids.toBytes(Uuids.parse(text))));
    }

    @ParameterizedTest
    @MethodSource("samples")
    void theOctetsReadBackAreTheTextTheyCameFrom(String text) {
        assertEquals(Uuids.parse(text), Uuids.ofBytes(HexFormat.of().parseHex(text.replace("-", ""))));
    }

    @Test
    void theFirstOctetIsTheTopOfTheMostSignificantHalf() {
        byte[] octets = new byte[16];
        octets[0] = (byte) 0x80;
        octets[8] = 0x01;
        UUID uuid = Uuids.ofBytes(octets);
        assertEquals(Long.MIN_VALUE + " " + (1L << 56),
                uuid.getMostSignificantBits() + " " + uuid.getLeastSignificantBits());
    }

    @Test
    void ofBytesCopiesTheArrayItIsGiven() {
        byte[] octets = HexFormat.of().parseHex("f81d4fae7dec11d0a76500a0c91e6bf6");
        UUID uuid = Uuids.ofBytes(octets);
        Arrays.fill(octets, (byte) 0);
        assertEquals("f81d4fae-7dec-11d0-a765-00a0c91e6bf6", uuid.toString());
    }

    @Test
    void toBytesHandsOutANewArrayEachCall() {
        UUID uuid = Uuids.parse("f81d4fae-7dec-11d0-a765-00a0c91e6bf6");
        assertNotSame(Uuids.toBytes(uuid), Uuids.toBytes(uuid));
    }

    @Test
    void changingTheArrayHandedOutChangesNothing() {
        UUID uuid = Uuids.parse("f81d4fae-7dec-11d0-a765-00a0c91e6bf6");
        Arrays.fill(Uuids.toBytes(uuid), (byte) 0);
        assertArrayEquals(HexFormat.of().parseHex("f81d4fae7dec11d0a76500a0c91e6bf6"), Uuids.toBytes(uuid));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 15, 17, 32})
    void ofBytesRefusesAnythingButSixteenOctets(int length) {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> Uuids.ofBytes(new byte[length]));
        assertEquals("expected 16 octets, found " + length, e.getMessage());
    }

    @Test
    void ofBytesRefusesNull() {
        assertEquals("octets", assertThrows(NullPointerException.class, () -> Uuids.ofBytes(null)).getMessage());
    }

    @Test
    void toBytesRefusesNull() {
        assertEquals("uuid", assertThrows(NullPointerException.class, () -> Uuids.toBytes(null)).getMessage());
    }

    @Test
    void variantRefusesNull() {
        assertEquals("uuid", assertThrows(NullPointerException.class, () -> Uuids.variant(null)).getMessage());
    }

    @Test
    void timestampFieldRefusesNull() {
        assertEquals("uuid", assertThrows(NullPointerException.class, () -> Uuids.timestampField(null)).getMessage());
    }

    @Test
    void unixMillisRefusesNull() {
        assertEquals("uuid", assertThrows(NullPointerException.class, () -> Uuids.unixMillis(null)).getMessage());
    }

    @Test
    void timestampInstantRefusesNull() {
        assertEquals("uuid",
                assertThrows(NullPointerException.class, () -> Uuids.timestampInstant(null)).getMessage());
    }
}
