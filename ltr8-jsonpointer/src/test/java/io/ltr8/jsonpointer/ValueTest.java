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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The value: its tokens, equality, parent and child, and its two forms written. */
class ValueTest {

    @Test
    void aPointerIsEqualByItsTokensWhateverItWasReadFrom() {
        JsonPointer pointer = JsonPointer.of("a/b", "~", "");
        assertEquals(pointer, JsonPointer.parse("/a~1b/~0/"));
        assertEquals(pointer, JsonPointer.parseFragment("/a~1b/%7E0/"));
        assertEquals(pointer.hashCode(), JsonPointer.parse("/a~1b/~0/").hashCode());
        assertNotEquals(JsonPointer.of("a"), JsonPointer.of("a", ""));
        assertNotEquals(JsonPointer.EMPTY, JsonPointer.of(""));
    }

    @Test
    void theTokensAreHeldNotShared() {
        String[] tokens = {"a", "b"};
        JsonPointer pointer = JsonPointer.of(tokens);
        tokens[0] = "x";
        assertEquals("a", pointer.token(0));
        List<String> list = new ArrayList<>(List.of("a"));
        JsonPointer fromList = JsonPointer.of(list);
        list.set(0, "x");
        assertEquals(List.of("a"), fromList.tokens());
        assertThrows(UnsupportedOperationException.class, () -> pointer.tokens().set(0, "y"));
    }

    @Test
    void theTokensAreCountedAndReachedByIndex() {
        JsonPointer pointer = JsonPointer.parse("/a/b/c");
        assertEquals(3, pointer.size());
        assertEquals("b", pointer.token(1));
        assertThrows(IndexOutOfBoundsException.class, () -> pointer.token(3));
        assertThrows(IndexOutOfBoundsException.class, () -> pointer.token(-1));
    }

    @Test
    void aTokenMustBeAStringOfCodePoints() {
        assertThrows(IllegalArgumentException.class, () -> JsonPointer.of("a\uD800"));
        assertThrows(IllegalArgumentException.class, () -> JsonPointer.of("\uDC00"));
        assertThrows(IllegalArgumentException.class, () -> JsonPointer.EMPTY.child("\uD800"));
        assertThrows(NullPointerException.class, () -> JsonPointer.of("a", null));
        assertEquals(1, JsonPointer.of("😀").size());
    }

    @Test
    void theParentDropsTheLastTokenAndTheChildAddsOne() {
        JsonPointer pointer = JsonPointer.parse("/a/b");
        assertEquals(JsonPointer.of("a"), pointer.parent());
        assertSame(JsonPointer.EMPTY, pointer.parent().parent());
        assertThrows(IllegalStateException.class, JsonPointer.EMPTY::parent);
        assertEquals(JsonPointer.parse("/a/b/c~1d"), pointer.child("c/d"));
        assertEquals("/a/b", pointer.text());
        assertEquals(JsonPointer.of(""), JsonPointer.EMPTY.child(""));
    }

    @Test
    void theTextEscapesTildeBeforeSlash() {
        assertEquals("/~01", JsonPointer.of("~1").text());
        assertEquals("/~10", JsonPointer.of("/0").text());
        assertEquals("/~0~1", JsonPointer.of("~/").text());
        assertEquals("/~0~1", JsonPointer.of("~/").toString());
    }

    @Test
    void aWholeStringParsedIsHeldAsTheText() {
        String text = "/a/b";
        assertSame(text, JsonPointer.parse(text).text());
    }

    @Test
    void theTextIsWrittenIntoTheCallersArrayAsUtf8() {
        JsonPointer pointer = JsonPointer.of("a/b", "é€😀", "~");
        byte[] expected = pointer.text().getBytes(StandardCharsets.UTF_8);
        assertEquals(expected.length, pointer.textOctets());
        byte[] out = new byte[expected.length + 4];
        assertEquals(2 + expected.length, pointer.writeText(out, 2));
        assertArrayEquals(expected, Arrays.copyOfRange(out, 2, 2 + expected.length));
    }

    @Test
    void theFragmentIsWrittenIntoTheCallersArrayAsAscii() {
        JsonPointer pointer = JsonPointer.of("a b", "é", "~/");
        assertEquals("/a%20b/%C3%A9/~0~1", pointer.fragment());
        byte[] out = new byte[pointer.fragmentOctets() + 1];
        assertEquals(out.length, pointer.writeFragment(out, 1));
        assertEquals(pointer.fragment(), new String(out, 1, out.length - 1, StandardCharsets.US_ASCII));
    }

    @Test
    void aWriterRefusesAnArrayTooShortBeforeWritingAnything() {
        JsonPointer pointer = JsonPointer.of("abc");
        byte[] out = new byte[4];
        assertThrows(IndexOutOfBoundsException.class, () -> pointer.writeText(out, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> pointer.writeFragment(out, 1));
        assertArrayEquals(new byte[4], out);
        assertEquals(4, pointer.writeText(out, 0));
    }

    @Test
    void theTextIsAppendedToABuilder() {
        StringBuilder out = new StringBuilder("ref=");
        JsonPointer.of("a/b", "", "~").writeText(out);
        assertEquals("ref=/a~1b//~0", out.toString());
    }
}
