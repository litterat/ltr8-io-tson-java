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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** §4's {@code array-index} and its {@code -}, over a decoded token. */
class ArrayIndexTest {

    @Test
    void zeroOrDigitsNotLedByZeroAreAnArrayIndex() {
        for (String index : new String[] {"0", "1", "9", "10", "123456789", "99999999999999999999999"}) {
            assertTrue(JsonPointer.isArrayIndex(index), index);
        }
    }

    @Test
    void anythingElseIsNot() {
        for (String token : new String[] {"", "00", "01", "-", "-1", "+1", "1.0", "1e3", " 1", "1 ", "0x1", "a",
                "١", "１", "1a"}) {
            assertFalse(JsonPointer.isArrayIndex(token), token);
            assertEquals(-1, JsonPointer.arrayIndex(token), token);
        }
    }

    @Test
    void theValueIsFromZeroToTwoToTheFiftyThreeLessOne() {
        assertEquals(0, JsonPointer.arrayIndex("0"));
        assertEquals(42, JsonPointer.arrayIndex("42"));
        assertEquals(9_007_199_254_740_991L, JsonPointer.arrayIndex("9007199254740991"));
        assertEquals(-1, JsonPointer.arrayIndex("9007199254740992"));
        assertEquals(-1, JsonPointer.arrayIndex("99999999999999999"));
        assertEquals(-1, JsonPointer.arrayIndex("9223372036854775808"));
        assertTrue(JsonPointer.isArrayIndex("9007199254740992"));
    }

    @Test
    void aDashIsTheElementAfterTheLast() {
        assertTrue(JsonPointer.isAfterLast("-"));
        assertFalse(JsonPointer.isAfterLast("--"));
        assertFalse(JsonPointer.isAfterLast(""));
        assertFalse(JsonPointer.isAfterLast("~"));
        assertFalse(JsonPointer.isArrayIndex("-"));
    }

    @Test
    void aRangeIsReadInPlace() {
        String text = "/items/12/-";
        assertTrue(JsonPointer.isArrayIndex(text, 7, 9));
        assertEquals(12, JsonPointer.arrayIndex(text, 7, 9));
        assertTrue(JsonPointer.isAfterLast(text, 10, 11));
        assertFalse(JsonPointer.isArrayIndex(text, 1, 6));
        assertThrows(IndexOutOfBoundsException.class, () -> JsonPointer.arrayIndex(text, 10, 12));
    }

    @Test
    void anIndexPercentEncodedInAFragmentIsReadOnceDecoded() {
        assertEquals(1, JsonPointer.arrayIndex(JsonPointer.parseFragment("/%31").token(0)));
    }
}
