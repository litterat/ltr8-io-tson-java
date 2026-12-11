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

import static io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason.CHARACTER;
import static io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason.ENCODING;
import static io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason.ESCAPE;
import static io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason.PERCENT;
import static io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason.START;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The URI fragment identifier form, §6: RFC 3986's {@code fragment}, then UTF-8, then the pointer's text. */
class FragmentParseTest {

    @Test
    void theEmptyFragmentIsTheEmptyPointer() {
        assertSame(JsonPointer.EMPTY, JsonPointer.parseFragment(""));
        assertEquals("", JsonPointer.EMPTY.fragment());
    }

    @Test
    void theHashIsNotPartOfTheFragment() {
        assertRefused("#/foo", CHARACTER, 0);
        assertRefused("#", CHARACTER, 0);
    }

    @Test
    void everyCharacterTheFragmentAdmitsIsReadAsItself() {
        String admitted = "/azAZ09-._!$&'()*+,;=:@?";
        assertEquals(List.of("azAZ09-._!$&'()*+,;=:@?"), JsonPointer.parseFragment(admitted).tokens());
    }

    @Test
    void percentEncodingIsReadInEitherCaseAndAnyOctetMayBeEncoded() {
        assertEquals(List.of("^"), JsonPointer.parseFragment("/%5e").tokens());
        assertEquals(List.of("^"), JsonPointer.parseFragment("/%5E").tokens());
        assertEquals(List.of("abc"), JsonPointer.parseFragment("%2F%61b%63").tokens());
    }

    @Test
    void anEncodedSlashIsASeparator() {
        assertEquals(List.of("a", "b"), JsonPointer.parseFragment("/a%2Fb").tokens());
        assertEquals(List.of("a", "b"), JsonPointer.parseFragment("%2fa/b").tokens());
        assertEquals(List.of("", ""), JsonPointer.parseFragment("%2F%2F").tokens());
    }

    @Test
    void escapesAreReadAfterDecoding() {
        assertEquals(List.of("~"), JsonPointer.parseFragment("/%7E0").tokens());
        assertEquals(List.of("/"), JsonPointer.parseFragment("/~%31").tokens());
        assertEquals(List.of("~1"), JsonPointer.parseFragment("/%7e%30%31").tokens());
        assertRefused("/%7E2", ESCAPE, 1);
        assertRefused("/a%7E", ESCAPE, 2);
        assertRefused("/~%32", ESCAPE, 1);
    }

    @Test
    void utf8IsDecodedFromThePercentEncodedOctets() {
        assertEquals(List.of("é€😀"),
                JsonPointer.parseFragment("/%C3%A9%E2%82%AC%F0%9F%98%80").tokens());
    }

    @Test
    void aCharacterTheFragmentDoesNotAdmitIsRefusedAtItself() {
        assertRefused("/ ", CHARACTER, 1);
        assertRefused("/a\"", CHARACTER, 2);
        assertRefused("/a#b", CHARACTER, 2);
        assertRefused("/a[", CHARACTER, 2);
        assertRefused("/é", CHARACTER, 1);
        assertRefused("/\uD800", CHARACTER, 1);
        assertRefused("/^", CHARACTER, 1);
    }

    @Test
    void aPercentNotFollowedByTwoHexadecimalDigitsIsRefusedAtThePercent() {
        assertRefused("/%", PERCENT, 1);
        assertRefused("/%2", PERCENT, 1);
        assertRefused("/%G0", PERCENT, 1);
        assertRefused("/%0G", PERCENT, 1);
        assertRefused("/a%%41", PERCENT, 2);
    }

    @Test
    void octetsThatAreNotUtf8AreRefusedAtTheCharacterHoldingTheFirstOctetOfTheSequence() {
        assertRefused("/%80", ENCODING, 1);
        assertRefused("/a%C3", ENCODING, 2);
        assertRefused("/%C3a", ENCODING, 1);
        assertRefused("/%E2%82%2F", ENCODING, 1);
        assertRefused("/%ED%A0%80", ENCODING, 1);
        assertRefused("/%C0%AF", ENCODING, 1);
        assertRefused("/%F4%90%80%80", ENCODING, 1);
    }

    @Test
    void theFragmentsGrammarIsJudgedFirstThenUtf8ThenThePointer() {
        assertRefused("a%80 ", CHARACTER, 4);
        assertRefused("a%80%", PERCENT, 4);
        assertRefused("a~2%80", ENCODING, 3);
        assertRefused("a~2", START, 0);
        assertRefused("%41", START, 0);
    }

    @Test
    void octetsAreReadAsAsciiAndAnOctetBeyondItIsACharacterRefused() {
        byte[] text = "#/a%2Fb~0".getBytes(StandardCharsets.US_ASCII);
        assertEquals(List.of("a", "b~"), JsonPointer.parseFragment(text, 1, text.length).tokens());
        byte[] beyond = {'/', (byte) 0xC3, (byte) 0xA9};
        JsonPointerSyntaxException refused = assertThrows(JsonPointerSyntaxException.class,
                () -> JsonPointer.parseFragment(beyond, 0, beyond.length));
        assertEquals(CHARACTER, refused.reason());
        assertEquals(1, refused.index());
        assertFalse(JsonPointer.isValidFragment(beyond, 0, beyond.length));
        assertTrue(JsonPointer.tryParseFragment(text, 1, text.length).isPresent());
    }

    @Test
    void aRangeIsReadInPlaceAndItsIndicesAreIntoTheBuffer() {
        String uri = "https://example.com/doc#/a%20b/~0";
        int hash = uri.indexOf('#');
        assertEquals(List.of("a b", "~"), JsonPointer.parseFragment(uri, hash + 1, uri.length()).tokens());
        JsonPointerSyntaxException refused = assertThrows(JsonPointerSyntaxException.class,
                () -> JsonPointer.parseFragment(uri, hash, uri.length()));
        assertEquals(CHARACTER, refused.reason());
        assertEquals(hash, refused.index());
    }

    @Test
    void theFragmentIsWrittenWithTheFewestEncodingsInUpperCase() {
        assertEquals("/a~1b/%25/%C3%A9/%F0%9F%98%80/~0/?:@!", JsonPointer.of("a/b", "%", "é", "😀",
                "~", "?:@!").fragment());
    }

    private static void assertRefused(String text, Reason reason, int index) {
        JsonPointerSyntaxException refused = assertThrows(JsonPointerSyntaxException.class,
                () -> JsonPointer.parseFragment(text));
        assertEquals(reason, refused.reason(), text);
        assertEquals(index, refused.index(), text);
        assertFalse(JsonPointer.isValidFragment(text));
    }
}
