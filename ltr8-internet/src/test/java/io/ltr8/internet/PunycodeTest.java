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
package io.ltr8.internet;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** RFC 3492's Punycode, against §7.1's sample strings. A literal's characters beyond ASCII are escapes. */
class PunycodeTest {

    private static void roundTrips(String unicode, String encoded) {
        assertEquals(encoded, Idna.encodePunycode(unicode).orElseThrow());
        assertEquals(unicode, Idna.decodePunycode(encoded).orElseThrow());
    }

    /** §7.1 (A), Arabic (Egyptian). */
    @Test
    void arabic() {
        roundTrips("\u0644\u064A\u0647\u0645\u0627\u0628\u062A\u0643\u0644\u0645\u0648\u0634\u0639\u0631\u0628"
                + "\u064A\u061F", "egbpdaj6bu4bxfgehfvwxn");
    }

    /** §7.1 (B), Chinese (simplified). */
    @Test
    void chinese() {
        roundTrips("\u4ED6\u4EEC\u4E3A\u4EC0\u4E48\u4E0D\u8BF4\u4E2D\u6587", "ihqwcrb4cv8a8dqg056pqjye");
    }

    /** §7.1 (L), mixing basic and non-basic code points, with uppercase basic ones kept as given. */
    @Test
    void mixedBasicAndNonBasic() {
        roundTrips("3\u5E74B\u7D44\u91D1\u516B\u5148\u751F", "3B-ww4c5e180e575a65lsy2b");
    }

    /** §7.1 (Q), a code point beyond the BMP-free samples: the Japanese "そのスピードで". */
    @Test
    void japanese() {
        roundTrips("\u305D\u306E\u30B9\u30D4\u30FC\u30C9\u3067", "d9juau41awczczp");
    }

    @Test
    void theCommonCase() {
        roundTrips("b\u00FCcher", "bcher-kva");
        roundTrips("\u00FC", "tda");
    }

    @Test
    void codePointsBeyondTheBmp() {
        String s = "a" + Character.toString(0x1F600) + "b";
        assertEquals(s, Idna.decodePunycode(Idna.encodePunycode(s).orElseThrow()).orElseThrow());
    }

    /** RFC 3492 \u00A76.3 writes the delimiter after any basic code points, so all-ASCII text gains one. */
    @Test
    void asciiTextEncodesToItselfAndTheDelimiter() {
        roundTrips("abc", "abc-");
    }

    /** The {@code xn--} prefix is no part of Punycode: passed in, it is four basic code points like any other. */
    @Test
    void thePrefixIsTextLikeAnyOther() {
        assertEquals("xn--b\u00CAcher", Idna.decodePunycode("xn--bcher-kva").orElseThrow());
        assertEquals("xn--bcher-u9a", Idna.encodePunycode("xn--b\u00FCcher").orElseThrow());
    }

    /**
     * RFC 3492 \u00A76.3 fails where an increment of delta passes maxint, here 2^31 - 1: 1,999 basic code points ahead
     * of one that brings delta to 2^31 - 1,647 before they are counted, and one code point less, which stays within.
     */
    @Test
    void anEncodingWhoseDeltaPassesMaxintFails() {
        String basic = "a".repeat(1999);
        assertEquals(basic + "-ts06146o", Idna.encodePunycode(basic + Character.toString(0x1062CC)).orElseThrow());
        assertTrue(Idna.encodePunycode(basic + Character.toString(0x1062CD)).isEmpty());
    }

    @Test
    void notPunycodeDecodesToNull() {
        assertTrue(Idna.decodePunycode("bcher-kv!").isEmpty());
        assertTrue(Idna.decodePunycode("b\u00FCcher-kva").isEmpty());
        assertTrue(Idna.decodePunycode("99999999999").isEmpty());
    }
}
