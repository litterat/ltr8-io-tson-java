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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.jsonpointer.JsonPointerSyntaxException.Reason;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The caller's value function, a fold over the tokens, and refusal function, per call and bound once. */
class CallerFunctionsTest {

    /** A token as its text, its range and the sequence it came in, so a test sees what was handed in place. */
    record Seen(String token, CharSequence in, int from, int to) {
    }

    private static final JsonPointerValue<List<Seen>> SEEN = (seen, token, from, to) -> {
        seen.add(new Seen(token.subSequence(from, to).toString(), token, from, to));
        return seen;
    };

    @Test
    void eachTokenIsHandedInOrderToTheValueOfTheTokensBeforeIt() {
        JsonPointerValue<String> join = (value, token, from, to) -> value + "[" + token.subSequence(from, to) + "]";
        assertEquals(">[a][b/c][]", JsonPointer.parse("/a/b~1c/", ">", join, JsonPointerRefusal.throwing()));
        assertEquals(">", JsonPointer.parse("", ">", join, JsonPointerRefusal.throwing()));
    }

    @Test
    void aTokenWrittenAsItReadsIsHandedInTheCallersOwnText() {
        String text = "x=/ab/c~0d/";
        List<Seen> seen = JsonPointer.parse(text, 2, text.length(), new ArrayList<>(), SEEN,
                JsonPointerRefusal.throwing());
        assertEquals(List.of("ab", "c~d", ""), seen.stream().map(Seen::token).toList());
        assertSame(text, seen.get(0).in());
        assertEquals(3, seen.get(0).from());
        assertEquals(5, seen.get(0).to());
        assertEquals("c~d", seen.get(1).in());
        assertSame(text, seen.get(2).in());
    }

    @Test
    void aFragmentTokenNeedingNoDecodingIsHandedInPlace() {
        String text = "/ab/%41/c~0";
        List<Seen> seen = JsonPointer.parseFragment(text, new ArrayList<>(), SEEN, JsonPointerRefusal.throwing());
        assertEquals(List.of("ab", "A", "c~"), seen.stream().map(Seen::token).toList());
        assertSame(text, seen.get(0).in());
        assertEquals("A", seen.get(1).in());
    }

    @Test
    void overOctetsAnAsciiTokenIsHandedAsAViewOfTheArray() {
        byte[] text = "/ab/é/c~1".getBytes(StandardCharsets.UTF_8);
        List<Seen> seen = JsonPointer.parse(text, 0, text.length, new ArrayList<>(), SEEN,
                JsonPointerRefusal.throwing());
        assertEquals(List.of("ab", "é", "c/"), seen.stream().map(Seen::token).toList());
        assertEquals(text.length, seen.get(0).in().length());
        assertEquals(1, seen.get(0).from());
        assertEquals("é", seen.get(1).in());
    }

    @Test
    void aRefusedTextIsNeverHandedAToken() {
        List<Seen> seen = new ArrayList<>();
        Object answer = JsonPointer.parse("/a/b/~2", seen, SEEN, (text, from, to, reason, index) -> null);
        assertEquals(null, answer);
        assertTrue(seen.isEmpty());
    }

    @Test
    void theRefusalReceivesTheTextTheRangeTheReasonAndTheIndex() {
        String text = "xx/a/%zz";
        String answer = JsonPointer.parseFragment(text, 2, text.length(), "", (value, token, from, to) -> value,
                (refused, from, to, reason, index) -> refused + " " + from + " " + to + " " + reason + " " + index);
        assertEquals(text + " 2 8 PERCENT 5", answer);
        byte[] octets = text.getBytes(StandardCharsets.US_ASCII);
        answer = JsonPointer.parseFragment(octets, 2, octets.length, "", (value, token, from, to) -> value,
                (refused, from, to, reason, index) -> refused + " " + reason + " " + index);
        assertEquals(text + " PERCENT 5", answer);
    }

    @Test
    void throwingThrowsWhatParseThrows() {
        JsonPointerSyntaxException refused = assertThrows(JsonPointerSyntaxException.class,
                () -> JsonPointer.parse("/~", "", (value, token, from, to) -> value, JsonPointerRefusal.throwing()));
        assertEquals(Reason.ESCAPE, refused.reason());
        assertEquals(1, refused.index());
    }

    @Test
    void aPointerIsEvaluatedAsItIsRead() {
        Map<String, Object> document = Map.of("foo", List.of("bar", "baz"), "a/b", 1);
        JsonPointerValue<Object> step = (node, token, from, to) -> {
            if (node instanceof Map<?, ?> map) {
                return map.get(token.subSequence(from, to).toString());
            }
            if (node instanceof List<?> list) {
                long index = JsonPointer.arrayIndex(token, from, to);
                return index >= 0 && index < list.size() ? list.get((int) index) : null;
            }
            return null;
        };
        JsonPointerReader<Object> reader = JsonPointer.reader(step, (text, from, to, reason, index) -> null);
        assertEquals("baz", reader.read("/foo/1", document));
        assertEquals(1, reader.read("/a~1b", document));
        assertEquals(null, reader.read("/foo/01", document));
        assertEquals(null, reader.read("/foo/~", document));
        assertSame(document, reader.read("", document));
        JsonPointerReader<Object> fragments = JsonPointer.fragmentReader(step, (text, from, to, reason, index) -> null);
        assertEquals("bar", fragments.read("/foo/%30", document));
        byte[] octets = "#/foo/0".getBytes(StandardCharsets.US_ASCII);
        assertEquals("bar", fragments.read(octets, 1, octets.length, document));
        assertEquals("bar", reader.read(octets, 1, octets.length, document));
        assertEquals("bar", reader.read("x/foo/0", 1, 7, document));
    }

    @Test
    void theFunctionsMustNotBeNull() {
        JsonPointerValue<Object> value = (v, token, from, to) -> v;
        assertThrows(NullPointerException.class, () -> JsonPointer.parse("/a", null, null,
                JsonPointerRefusal.throwing()));
        assertThrows(NullPointerException.class, () -> JsonPointer.parse("/a", null, value, null));
        assertThrows(NullPointerException.class, () -> JsonPointer.reader(value, null));
    }
}
