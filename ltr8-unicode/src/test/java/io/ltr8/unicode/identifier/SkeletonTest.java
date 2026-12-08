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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * UTS #39 §4's {@code skeleton()}: two names are confusable exactly when their skeletons are equal.
 *
 * <p>The pairs below are built from code points rather than typed, because the whole point of a confusable
 * is that the two spellings are indistinguishable in an editor -- a test written with literals would be
 * unreviewable and one careless normalisation away from testing nothing.
 */
class SkeletonTest {

    private static final Unicode UNICODE = Unicode.ofVersion(UnicodeVersion.V16_0);

    private static String cp(int... points) {
        StringBuilder sb = new StringBuilder();
        for (int p : points) {
            sb.appendCodePoint(p);
        }
        return sb.toString();
    }

    private static void confusable(String a, String b) {
        assertEquals(UNICODE.skeleton(a), UNICODE.skeleton(b),
                () -> "expected confusable: " + a + " / " + b);
    }

    private static void distinct(String a, String b) {
        assertNotEquals(UNICODE.skeleton(a), UNICODE.skeleton(b),
                () -> "expected distinct: " + a + " / " + b);
    }

    /** The classic mixed-script homograph: Cyrillic а (U+0430) against Latin a. */
    @Test
    void aCyrillicHomographIsConfusableWithItsLatinSpelling() {
        confusable("admin", cp(0x0430) + "dmin");
        confusable("data", "d" + cp(0x0430) + "ta");
    }

    /** The whole-script case a restriction level cannot see: every character Cyrillic, reading as Latin. */
    @Test
    void aWholeScriptConfusableIsCaught() {
        confusable("aec", cp(0x0430, 0x0435, 0x0441));
    }

    /** Greek upsilon for Latin u, and the digit/letter pairs any font conflates. */
    @Test
    void otherClassicPairsAreCaught() {
        confusable("user", cp(0x03C5) + "ser");
        confusable("l", "I");
        confusable("O", "0");
        confusable("rn", "m");
    }

    /**
     * And the precision that makes this usable as a rule rather than a heuristic: names a real schema
     * declares together do not collide. A rule that fired on these would be switched off.
     */
    @Test
    void ordinaryNamesDeclaredTogetherDoNotCollide() {
        String[] names = {"order", "order_id", "customer", "customer_id", "total", "subtotal",
                          "created_at", "updated_at", "name", "email", "address", "addresses",
                          "price", "prices", "item", "items", "status", "state", "type", "kind",
                          "id_" + cp(0x043F, 0x043E, 0x043B), "url_" + cp(0x0430, 0x0434, 0x0440)};
        for (int i = 0; i < names.length; i++) {
            for (int j = i + 1; j < names.length; j++) {
                distinct(names[i], names[j]);
            }
        }
    }

    /**
     * The pairs that are confusable without leaving ASCII -- and the reason {@link Unicode#skeleton}
     * may never take a "pure ASCII, nothing to do" shortcut.
     *
     * <p>Eight ASCII code points carry a mapping, {@code m -> rn} and {@code 1 -> l} among them, so two
     * names a keyboard can type without any Unicode at all still read alike. An implementation that skipped
     * the table for ASCII would keep passing every other test here and stop catching exactly the attack
     * that needs no special input method to mount.
     */
    @Test
    void asciiAloneIsEnoughToBeConfusable() {
        confusable("payment", "payrnent");
        confusable("l1", "ll");
        confusable("IO", "l0");
        distinct("payment", "payments");
    }

    @Test
    void normalisationDoesNotAffectTheSkeleton() {
        confusable("caf" + cp(0x00E9), "cafe" + cp(0x0301));
    }
}
