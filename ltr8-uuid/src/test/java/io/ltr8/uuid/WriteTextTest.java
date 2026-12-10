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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The text written from the two halves into the caller's buffer is {@link UUID#toString()}'s, lower case and
 * hyphenated, reads back to the same UUID, and touches nothing outside its 36 places.
 */
class WriteTextTest {

    static Stream<UUID> uuids() {
        Random random = new Random(9562);
        return Stream.concat(Stream.of(Uuids.NIL, Uuids.MAX, Uuids.parse("01234567-89AB-CDEF-FEDC-BA9876543210")),
                Stream.generate(() -> new UUID(random.nextLong(), random.nextLong())).limit(200));
    }

    @ParameterizedTest
    @MethodSource("uuids")
    void theOctetsWrittenAreTheTextOfUuidToStringAndNothingElseChanges(UUID uuid) {
        byte[] buffer = new byte[44];
        Arrays.fill(buffer, (byte) '*');
        assertEquals(41, Uuids.writeText(uuid.getMostSignificantBits(), uuid.getLeastSignificantBits(), buffer, 5));
        assertEquals("*****" + uuid + "***", new String(buffer, StandardCharsets.US_ASCII));
        assertEquals(uuid, Uuids.parse(buffer, 5, 41));
    }

    @ParameterizedTest
    @MethodSource("uuids")
    void theTextAppendedIsTheTextOfUuidToString(UUID uuid) {
        StringBuilder builder = new StringBuilder("id=");
        Uuids.writeText(uuid.getMostSignificantBits(), uuid.getLeastSignificantBits(), builder);
        assertEquals("id=" + uuid, builder.toString());
        assertEquals(uuid, Uuids.parse(builder, 3, 39));
    }

    @Test
    void aBufferTooShortFromTheOffsetIsRefusedBeforeAnythingIsWritten() {
        byte[] buffer = new byte[40];
        assertThrows(IndexOutOfBoundsException.class, () -> Uuids.writeText(-1L, -1L, buffer, 5));
        assertThrows(IndexOutOfBoundsException.class, () -> Uuids.writeText(-1L, -1L, buffer, -1));
        assertThrows(IndexOutOfBoundsException.class, () -> Uuids.writeText(-1L, -1L, new byte[35], 0));
        assertArrayEquals(new byte[40], buffer);
        assertEquals(40, Uuids.writeText(-1L, -1L, buffer, 4));
    }

    @Test
    void aNullDestinationIsRefusedNamingIt() {
        assertEquals("destination", assertThrows(NullPointerException.class,
                () -> Uuids.writeText(0L, 0L, (byte[]) null, 0)).getMessage());
        assertEquals("destination", assertThrows(NullPointerException.class,
                () -> Uuids.writeText(0L, 0L, (StringBuilder) null)).getMessage());
    }
}
