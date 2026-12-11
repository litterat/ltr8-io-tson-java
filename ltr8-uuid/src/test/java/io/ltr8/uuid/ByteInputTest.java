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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.uuid.UuidConstraintException.Constraint;
import io.ltr8.uuid.UuidSyntaxException.Reason;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;

/**
 * Text held as UTF-8 octets reads as the {@code String} it encodes, its refusal indexed into the caller's array, and a
 * caller's refusal is handed the octets as a sequence of the characters of their values.
 */
class ByteInputTest {

    private static final String V1 = "c232ab00-9414-11ec-b3c8-9f6bdeced846";
    private static final UuidParser V7_ONLY = Uuids.parser().versions(7).build();

    @ParameterizedTest
    @MethodSource("io.ltr8.uuid.CharSequenceInputTest#texts")
    void octetsInABufferReadAsTheStringTheyEncode(String text) {
        byte[] buffer = ("{\"id\":\"" + text + "\"}").getBytes(StandardCharsets.UTF_8);
        int from = 7;
        int to = from + text.getBytes(StandardCharsets.UTF_8).length;
        String expected = outcome(() -> Uuids.parse(text), 0);
        assertEquals(expected, outcome(() -> Uuids.parse(buffer, from, to), -from));
        UuidReader<UUID> reader = V7_ONLY.reader(UUID::new, UuidRefusal.throwing());
        assertEquals(outcome(() -> V7_ONLY.parse(text), 0), outcome(() -> reader.read(buffer, from, to), -from));
        assertEquals(!expected.startsWith("syntax"), Uuids.isValid(buffer, from, to));
        assertEquals(!expected.startsWith("syntax"), Uuids.tryParse(buffer, from, to).isPresent());
    }

    @Test
    void theLengthIsRefusedAtTheEndOfAShortTextOrThe37thOctetOfALongOne() {
        byte[] buffer = ("[" + V1 + "00]").getBytes(StandardCharsets.US_ASCII);
        assertEquals(Reason.LENGTH + " 10", syntax(() -> Uuids.parse(buffer, 1, 10)));
        assertEquals(Reason.LENGTH + " 37", syntax(() -> Uuids.parse(buffer, 1, 38)));
        assertEquals(Reason.LENGTH + " 4", syntax(() -> Uuids.parse(buffer, 4, 4)));
    }

    @Test
    void aCallersRefusalIsHandedTheOctetsAsCharactersOfTheirValues() {
        byte[] buffer = ("\u00e9=" + V1.replace('9', '\u00e9') + ";").getBytes(StandardCharsets.UTF_8);
        List<String> calls = new ArrayList<>();
        UuidRefusal<UUID> recording = (text, from, to, reason, index) -> {
            calls.add(text.length() + " " + text.subSequence(from, to) + " " + reason + " " + index + " "
                    + (int) text.charAt(index) + " " + text.toString().equals(new String(buffer,
                    StandardCharsets.ISO_8859_1)));
            return Uuids.NIL;
        };
        assertEquals(Uuids.NIL, Uuids.parse(buffer, 3, buffer.length - 1, UUID::new, recording));
        assertEquals(List.of(buffer.length + " c232ab00-\u00c3\u00a9414-11ec-b3c8-\u00c3\u00a9f6bdeced846 "
                + Reason.DIGIT + " 12 195 true"), calls);
    }

    @Test
    void aConstraintRefusalOfOctetsIsHandedTheirTextAndTheHalves() {
        byte[] buffer = ("=" + V1).getBytes(StandardCharsets.US_ASCII);
        UUID v1 = UUID.fromString(V1);
        List<String> calls = new ArrayList<>();
        UuidRefusal<UUID> recording = new UuidRefusal<>() {
            @Override
            public UUID syntax(CharSequence text, int from, int to, Reason reason, int index) {
                throw new AssertionError("syntax");
            }

            @Override
            public UUID constraint(CharSequence text, int from, int to, Constraint constraint, long most, long least) {
                calls.add(text.subSequence(from, to) + " " + constraint + " " + new UUID(most, least));
                return Uuids.MAX;
            }
        };
        assertEquals(Uuids.MAX, V7_ONLY.reader(UUID::new, recording).read(buffer, 1, 37));
        assertEquals(List.of(V1 + " " + Constraint.VERSIONS + " " + v1), calls);
        assertEquals(v1, assertThrows(UuidConstraintException.class, () -> V7_ONLY.parse(buffer, 1, 37)).uuid());
    }

    @Test
    void aRangeOutsideTheArrayOrANullArrayIsRefusedAtEntry() {
        byte[] buffer = V1.getBytes(StandardCharsets.US_ASCII);
        assertThrows(IndexOutOfBoundsException.class, () -> Uuids.parse(buffer, 3, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> Uuids.isValid(buffer, 0, 37));
        assertThrows(IndexOutOfBoundsException.class, () -> V7_ONLY.tryParse(buffer, -1, 35));
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> Uuids.parse((byte[]) null, 0, 0)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> Uuids.isValid((byte[]) null, 0, 0)).getMessage());
    }

    /** What a throwing parse came to, a refusal's index moved by {@code by}. */
    private static String outcome(Supplier<UUID> parse, int by) {
        try {
            return "value " + parse.get();
        } catch (UuidSyntaxException e) {
            return "syntax " + e.reason() + " " + (e.index() + by);
        } catch (UuidConstraintException e) {
            return "constraint " + e.constraint() + " " + e.uuid();
        }
    }

    private static String syntax(Supplier<UUID> parse) {
        UuidSyntaxException e = assertThrows(UuidSyntaxException.class, parse::get);
        return e.reason() + " " + e.index();
    }
}
