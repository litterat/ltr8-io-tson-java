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

import static io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason.ENCODING;
import static io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason.ESCAPE;
import static io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason.START;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The pointer's text, §3: what it reads to, and what it refuses with which reason and index. */
class TextParseTest {

    @Test
    void theEmptyTextIsTheEmptyPointer() {
        assertSame(JsonPointer.EMPTY, JsonPointer.parse(""));
        assertEquals(0, JsonPointer.EMPTY.size());
        assertEquals("", JsonPointer.EMPTY.text());
    }

    @Test
    void tokensMayBeEmpty() {
        assertEquals(List.of(""), JsonPointer.parse("/").tokens());
        assertEquals(List.of("", ""), JsonPointer.parse("//").tokens());
        assertEquals(List.of("a", "", "b", ""), JsonPointer.parse("/a//b/").tokens());
    }

    @Test
    void escapesAreReadLeftToRightSoTildeZeroOneIsTildeOne() {
        assertEquals(List.of("~1"), JsonPointer.parse("/~01").tokens());
        assertEquals(List.of("/0"), JsonPointer.parse("/~10").tokens());
        assertEquals(List.of("~/~"), JsonPointer.parse("/~0~1~0").tokens());
    }

    @Test
    void everyOtherCodePointStandsForItself() {
        assertEquals(List.of("\u0000\u001F\u007Fé€😀 #%?\\\"0-"),
                JsonPointer.parse("/\u0000\u001F\u007Fé€😀 #%?\\\"0-").tokens());
    }

    @Test
    void aNonEmptyTextNotBeginningWithASlashIsRefusedAtItsFirstCharacter() {
        assertRefused("a", START, 0);
        assertRefused("a/b", START, 0);
        assertRefused("#/a", START, 0);
        assertRefused(" /a", START, 0);
        assertRefused("~0", START, 0);
    }

    @Test
    void aTildeNotFollowedByZeroOrOneIsRefusedAtTheTilde() {
        assertRefused("/~", ESCAPE, 1);
        assertRefused("/a~", ESCAPE, 2);
        assertRefused("/~2", ESCAPE, 1);
        assertRefused("/~a", ESCAPE, 1);
        assertRefused("/~/", ESCAPE, 1);
        assertRefused("/~~0", ESCAPE, 1);
        assertRefused("/a/~0~", ESCAPE, 5);
        assertRefused("/~😀", ESCAPE, 1);
    }

    @Test
    void aLoneSurrogateIsRefusedAtItselfWhereverItIs() {
        assertRefused("/\uD800", ENCODING, 1);
        assertRefused("/\uDC00", ENCODING, 1);
        assertRefused("/\uD800a", ENCODING, 1);
        assertRefused("/\uDC00\uD800", ENCODING, 1);
        assertRefused("/😀\uDE00", ENCODING, 3);
        assertRefused("\uD800", ENCODING, 0);
    }

    @Test
    void theEncodingIsJudgedBeforeThePointer() {
        assertRefused("a\uD800", ENCODING, 1);
        assertRefused("/~x\uDC00", ENCODING, 3);
    }

    @Test
    void theFirstRefusalOfThePointerIsGiven() {
        assertRefused("a~", START, 0);
        assertRefused("/~x/~y", ESCAPE, 1);
    }

    @Test
    void aRangeIsReadInPlaceAndItsIndicesAreIntoTheBuffer() {
        String buffer = "ref=/a~1b/c;";
        assertEquals(List.of("a/b", "c"), JsonPointer.parse(buffer, 4, 11).tokens());
        assertSame(JsonPointer.EMPTY, JsonPointer.parse(buffer, 4, 4));
        JsonPointerSyntaxException refused = assertThrows(JsonPointerSyntaxException.class,
                () -> JsonPointer.parse("xx/a~2", 2, 6));
        assertEquals(ESCAPE, refused.reason());
        assertEquals(4, refused.index());
        assertThrows(IndexOutOfBoundsException.class, () -> JsonPointer.parse(buffer, 4, 13));
        assertThrows(IndexOutOfBoundsException.class, () -> JsonPointer.isValid(buffer, 5, 4));
    }

    @Test
    void anyCharSequenceIsRead() {
        assertEquals(JsonPointer.of("a/b", "c"), JsonPointer.parse(new StringBuilder("/a~1b/c")));
        assertEquals(JsonPointer.of("x"), JsonPointer.parse(java.nio.CharBuffer.wrap("/x")));
    }

    @Test
    void tryParseAndIsValidAgreeWithParse() {
        assertEquals(Optional.of(JsonPointer.of("a")), JsonPointer.tryParse("/a"));
        assertEquals(Optional.empty(), JsonPointer.tryParse("/~"));
        assertTrue(JsonPointer.isValid("/a~0"));
        assertFalse(JsonPointer.isValid("a"));
        assertTrue(JsonPointer.isValid(""));
    }

    @Test
    void octetsAreReadAsUtf8InPlace() {
        byte[] text = "ref=/é/€~0/😀;".getBytes(StandardCharsets.UTF_8);
        assertEquals(List.of("é", "€~", "😀"),
                JsonPointer.parse(text, 4, text.length - 1).tokens());
        assertTrue(JsonPointer.isValid(text, 4, text.length - 1));
        assertEquals(Optional.empty(), JsonPointer.tryParse(text, 0, text.length));
    }

    @Test
    void octetsThatAreNotUtf8AreRefusedAtTheFirstOctetOfTheSequence() {
        assertOctetsRefused(new byte[] {'/', (byte) 0x80}, ENCODING, 1);
        assertOctetsRefused(new byte[] {'/', 'a', (byte) 0xC0, (byte) 0x80}, ENCODING, 2);
        assertOctetsRefused(new byte[] {'/', (byte) 0xC1, (byte) 0xBF}, ENCODING, 1);
        assertOctetsRefused(new byte[] {'/', (byte) 0xE0, (byte) 0x80, (byte) 0x80}, ENCODING, 1);
        assertOctetsRefused(new byte[] {'/', (byte) 0xED, (byte) 0xA0, (byte) 0x80}, ENCODING, 1);
        assertOctetsRefused(new byte[] {'/', (byte) 0xF0, (byte) 0x80, (byte) 0x80, (byte) 0x80}, ENCODING, 1);
        assertOctetsRefused(new byte[] {'/', (byte) 0xF4, (byte) 0x90, (byte) 0x80, (byte) 0x80}, ENCODING, 1);
        assertOctetsRefused(new byte[] {'/', (byte) 0xF5, (byte) 0x80, (byte) 0x80, (byte) 0x80}, ENCODING, 1);
        assertOctetsRefused(new byte[] {'/', (byte) 0xE2, (byte) 0x82}, ENCODING, 1);
        assertOctetsRefused(new byte[] {'/', (byte) 0xE2, 'a', 'b'}, ENCODING, 1);
        assertOctetsRefused(new byte[] {'a', (byte) 0xFF}, ENCODING, 1);
        assertOctetsRefused(new byte[] {'/', '~', '2'}, ESCAPE, 1);
        assertOctetsRefused(new byte[] {(byte) 0xC3, (byte) 0xA9}, START, 0);
    }

    @Test
    void theRefusalOverOctetsCountsOctets() {
        byte[] text = "/€~".getBytes(StandardCharsets.UTF_8);
        assertOctetsRefused(text, ESCAPE, 4);
    }

    @Test
    void theMessageQuotesTheTextWithItsControlsEscaped() {
        JsonPointerSyntaxException refused = assertThrows(JsonPointerSyntaxException.class,
                () -> JsonPointer.parse("/a~\n"));
        assertEquals("expected '0' or '1' after '~' at index 2 in \"/a~\\u000A\"", refused.getMessage());
    }

    private static void assertRefused(String text, Reason reason, int index) {
        JsonPointerSyntaxException refused = assertThrows(JsonPointerSyntaxException.class,
                () -> JsonPointer.parse(text));
        assertEquals(reason, refused.reason(), text);
        assertEquals(index, refused.index(), text);
        assertFalse(JsonPointer.isValid(text));
        refused = assertThrows(JsonPointerSyntaxException.class, () -> JsonPointer.parse(new StringBuilder(text)));
        assertEquals(reason, refused.reason(), text);
        assertEquals(index, refused.index(), text);
    }

    private static void assertOctetsRefused(byte[] text, Reason reason, int index) {
        JsonPointerSyntaxException refused = assertThrows(JsonPointerSyntaxException.class,
                () -> JsonPointer.parse(text, 0, text.length));
        assertEquals(reason, refused.reason());
        assertEquals(index, refused.index());
        assertFalse(JsonPointer.isValid(text, 0, text.length));
    }
}
