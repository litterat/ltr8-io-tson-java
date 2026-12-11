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
package io.ltr8.jsonpointer;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Any tokens written in either form, by every writer, read back to the same tokens. */
class RoundTripFuzzTest {

    private static final int CASES = 20_000;

    /** Characters of every kind the writers treat apart: escaped, admitted, percent-encoded, and every UTF-8 length. */
    private static final int[] CODE_POINTS = {'a', 'Z', '0', '1', '-', '~', '/', '%', '#', ' ', '"', '\\', '?', ':',
            '@', '!', '[', '^', 0x00, 0x1F, 0x7F, 0x80, 0xE9, 0x7FF, 0x800, 0x20AC, 0xD7FF, 0xE000, 0xFFFD, 0xFFFF,
            0x10000, 0x1F600, 0x10FFFF};

    static String token(Random random) {
        StringBuilder token = new StringBuilder();
        for (int length = random.nextInt(6); length > 0; length--) {
            // Every surrogate has bit 11 set, so a code point drawn without it is never one.
            token.appendCodePoint(random.nextInt(4) == 0 ? random.nextInt(0x110000) & ~0x800
                    : CODE_POINTS[random.nextInt(CODE_POINTS.length)]);
        }
        return token.toString();
    }

    @Test
    void writtenThenReadIsTheSamePointer() {
        Random random = new Random(6901);
        for (int i = 0; i < CASES; i++) {
            List<String> tokens = new ArrayList<>();
            for (int count = random.nextInt(5); count > 0; count--) {
                tokens.add(token(random));
            }
            JsonPointer pointer = JsonPointer.of(tokens);
            String text = pointer.text();
            assertEquals(pointer, JsonPointer.parse(text), text);
            assertEquals(tokens, JsonPointer.parse(new StringBuilder(text)).tokens(), text);

            StringBuilder appended = new StringBuilder("x");
            pointer.writeText(appended);
            assertEquals("x" + text, appended.toString());

            byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
            assertEquals(utf8.length, pointer.textOctets(), text);
            byte[] written = new byte[utf8.length + 2];
            assertEquals(1 + utf8.length, pointer.writeText(written, 1));
            assertEquals(pointer, JsonPointer.parse(written, 1, 1 + utf8.length), text);
            byte[] roomy = new byte[9 * text.length() + 16];
            assertEquals(3 + utf8.length, pointer.writeText(roomy, 3));
            assertEquals(pointer, JsonPointer.parse(roomy, 3, 3 + utf8.length), text);
            assertEquals(3 + pointer.fragmentOctets(), pointer.writeFragment(roomy, 3));
            assertEquals(pointer, JsonPointer.parseFragment(roomy, 3, 3 + pointer.fragmentOctets()), text);

            String fragment = pointer.fragment();
            assertEquals(pointer, JsonPointer.parseFragment(fragment), fragment);
            assertEquals(fragment.length(), pointer.fragmentOctets());
            byte[] ascii = new byte[fragment.length() + 2];
            assertEquals(1 + fragment.length(), pointer.writeFragment(ascii, 1));
            assertEquals(fragment, new String(ascii, 1, fragment.length(), StandardCharsets.US_ASCII));
            assertEquals(pointer, JsonPointer.parseFragment(ascii, 1, 1 + fragment.length()), fragment);
        }
    }
}
