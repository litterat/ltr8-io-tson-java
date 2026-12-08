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
package io.ltr8.unicode.identifier;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Skeleton distinctness over one scope. A small scope is compared pairwise and a large one
 * through a {@link ConfusableScope}, so every rule here is asserted at both sizes: the two must answer
 * alike.
 *
 * <p>Confusable characters are written as escapes, never literally.
 */
class ConfusableScopeTest {

    private static final Unicode UNICODE = Unicode.ofVersion(UnicodeVersion.V16_0);

    /** Latin {@code pass}'s all-Cyrillic look-alike: U+0440 U+0430 U+0455 U+0455. */
    private static final String CYRILLIC_PASS = "раѕѕ";

    /** {@code names} after enough distinct filler to take the {@link ConfusableScope} path. */
    private static List<String> large(String... names) {
        List<String> padded = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            padded.add("filler" + (char) ('a' + i));
        }
        padded.addAll(List.of(names));
        return padded;
    }

    private static Optional<ConfusableScope.Collision> small(String... names) {
        return UNICODE.firstCollision(List.of(names));
    }

    @Test
    void aPairIsReportedEarlierNameFirst() {
        ConfusableScope.Collision expected = new ConfusableScope.Collision("pass", CYRILLIC_PASS);
        assertEquals(Optional.of(expected), small("id", "pass", "note", CYRILLIC_PASS));
        assertEquals(Optional.of(expected), UNICODE.firstCollision(large("pass", CYRILLIC_PASS)));
    }

    /** ASCII alone can collide: {@code m} reads as {@code rn}. */
    @Test
    void anAsciiPairCollidesToo() {
        assertEquals(Optional.of(new ConfusableScope.Collision("payment", "payrnent")), small("payment", "payrnent"));
        assertEquals(Optional.of(new ConfusableScope.Collision("payment", "payrnent")),
                UNICODE.firstCollision(large("payment", "payrnent")));
    }

    /** A repeat is a duplicate, which is another rule's; it collides with nothing. */
    @Test
    void aRepeatedNameCollidesWithNothing() {
        assertEquals(Optional.empty(), small("pass", "pass"));
        assertEquals(Optional.empty(), UNICODE.firstCollision(large("pass", "pass")));
        assertEquals(Optional.of(new ConfusableScope.Collision("pass", CYRILLIC_PASS)),
                small("pass", "pass", CYRILLIC_PASS));
    }

    @Test
    void aScopeAnswersAtTheSecondNameOfAPair() {
        ConfusableScope scope = UNICODE.confusableScope();
        assertEquals(Optional.empty(), scope.add("pass"));
        assertEquals(Optional.empty(), scope.add("note"));
        assertEquals(Optional.of(new ConfusableScope.Collision("pass", CYRILLIC_PASS)), scope.add(CYRILLIC_PASS));
        assertEquals(Optional.empty(), scope.add("pass"));
    }

    /** U+0CE6 KANNADA DIGIT ZERO maps to {@code o} in 16.0 and to {@code O} in 17.0. */
    @Test
    void aScopeJudgesByItsOwnVersionsSkeletons() {
        List<String> names = List.of("o", "\u0CE6");
        assertEquals(Optional.of(new ConfusableScope.Collision("o", "\u0CE6")),
                Unicode.ofVersion(UnicodeVersion.V16_0).firstCollision(names));
        assertEquals(Optional.empty(), Unicode.ofVersion(UnicodeVersion.V17_0).firstCollision(names));
        assertEquals(Optional.empty(), Unicode.ofVersion(UnicodeVersion.V17_0).confusableScope().add("o")
                .or(() -> Unicode.ofVersion(UnicodeVersion.V17_0).confusableScope().add("\u0CE6")));
    }

    /** The pair test answers as a scope of two does, a string with itself included. */
    @Test
    void twoStringsAreConfusableWhenTheyDifferAndShareASkeleton() {
        assertTrue(UNICODE.confusable("pass", CYRILLIC_PASS));
        assertTrue(UNICODE.confusable("payrnent", "payment"));
        assertFalse(UNICODE.confusable("pass", "pass"));
        assertFalse(UNICODE.confusable("", ""));
        assertFalse(UNICODE.confusable("pass", "note"));
        assertFalse(UNICODE.confusable("PayPal", "paypal"), "a skeleton keeps case");
        assertTrue(Unicode.ofVersion(UnicodeVersion.V16_0).confusable("o", "\u0CE6"));
        assertFalse(Unicode.ofVersion(UnicodeVersion.V17_0).confusable("o", "\u0CE6"));
        for (List<String> pair : List.of(List.of("pass", CYRILLIC_PASS), List.of("pass", "pass"),
                List.of("id", "note"))) {
            assertEquals(small(pair.get(0), pair.get(1)).isPresent(), UNICODE.confusable(pair.get(0), pair.get(1)),
                    pair.toString());
        }
    }

    @Test
    void distinguishableNamesAndTinyScopesPass() {
        assertEquals(Optional.empty(), small("id", "customer", "placed", "lines", "note"));
        assertEquals(Optional.empty(), UNICODE.firstCollision(large("id", "customer")));
        assertEquals(Optional.empty(), small());
        assertEquals(Optional.empty(), small("pass"));
    }
}
