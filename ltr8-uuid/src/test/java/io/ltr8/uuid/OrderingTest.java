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

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Uuids#OCTET_ORDER} orders by the 16 octets, unsigned, the first most significant, which is the order of the
 * lower-case text and not the natural order of {@link UUID}, and is consistent with {@link UUID#equals}.
 */
class OrderingTest {

    /** Each differs from its neighbours at a bit where a signed comparison of the halves would go wrong. */
    private static final List<String> ASCENDING = List.of(
            "00000000-0000-0000-0000-000000000000",
            "00000000-0000-0000-0000-000000000001",
            "00000000-0000-0000-7fff-ffffffffffff",
            "00000000-0000-0000-8000-000000000000",
            "00000000-0000-0000-ffff-ffffffffffff",
            "00000000-0000-0001-0000-000000000000",
            "00000000-0000-7fff-ffff-ffffffffffff",
            "00000000-0000-8000-0000-000000000000",
            "017f22e2-79b0-7cc3-98c4-dc0c0c07398f",
            "1ec9414c-232a-6b00-b3c8-9f6bdeced846",
            "7fffffff-ffff-ffff-ffff-ffffffffffff",
            "80000000-0000-0000-0000-000000000000",
            "c232ab00-9414-11ec-b3c8-9f6bdeced846",
            "f81d4fae-7dec-11d0-a765-00a0c91e6bf6",
            "ffffffff-ffff-ffff-0000-000000000000",
            "ffffffff-ffff-ffff-ffff-ffffffffffff");

    private static List<UUID> parsed(List<String> texts) {
        List<UUID> out = new ArrayList<>();
        texts.forEach(text -> out.add(Uuids.parse(text)));
        return out;
    }

    @Test
    void theTableIsInTheOrderOfItsText() {
        List<String> sorted = new ArrayList<>(ASCENDING);
        Collections.sort(sorted);
        assertEquals(ASCENDING, sorted);
    }

    @Test
    void sortingByOctetOrderGivesTheOrderOfTheText() {
        List<UUID> shuffled = parsed(ASCENDING);
        Collections.reverse(shuffled);
        Collections.swap(shuffled, 0, 7);
        shuffled.sort(Uuids.OCTET_ORDER);
        assertEquals(parsed(ASCENDING), shuffled);
    }

    @Test
    void aTreeSetInOctetOrderIteratesInTheOrderOfTheText() {
        TreeSet<UUID> set = new TreeSet<>(Uuids.OCTET_ORDER);
        set.addAll(parsed(ASCENDING));
        assertEquals(parsed(ASCENDING), new ArrayList<>(set));
    }

    @Test
    void everyPairComparesAsItsTextDoes() {
        for (String a : ASCENDING) {
            for (String b : ASCENDING) {
                assertEquals(Integer.signum(a.compareTo(b)),
                        Integer.signum(Uuids.OCTET_ORDER.compare(Uuids.parse(a), Uuids.parse(b))), a + " to " + b);
            }
        }
    }

    @Test
    void aTopBitSetInTheFirstHalfOrdersAfterOneClear() {
        UUID high = Uuids.parse("80000000-0000-0000-0000-000000000000");
        UUID low = Uuids.parse("7fffffff-ffff-ffff-ffff-ffffffffffff");
        assertTrue(Uuids.OCTET_ORDER.compare(high, low) > 0);
    }

    @Test
    void theNaturalOrderPutsThatPairTheOtherWay() {
        UUID high = Uuids.parse("80000000-0000-0000-0000-000000000000");
        UUID low = Uuids.parse("7fffffff-ffff-ffff-ffff-ffffffffffff");
        assertTrue(high.compareTo(low) < 0);
    }

    @Test
    void aTopBitSetInTheSecondHalfOrdersAfterOneClear() {
        UUID high = Uuids.parse("00000000-0000-0000-8000-000000000000");
        UUID low = Uuids.parse("00000000-0000-0000-7fff-ffffffffffff");
        assertTrue(Uuids.OCTET_ORDER.compare(high, low) > 0);
    }

    @Test
    void sortingTheTableByTheNaturalOrderDoesNotGiveTheOrderOfTheText() {
        List<UUID> natural = parsed(ASCENDING);
        Collections.sort(natural);
        assertNotEquals(parsed(ASCENDING), natural);
    }

    @Test
    void nilIsTheLeastAndMaxTheGreatest() {
        List<UUID> all = parsed(ASCENDING);
        assertEquals(Uuids.NIL + " " + Uuids.MAX,
                Collections.min(all, Uuids.OCTET_ORDER) + " " + Collections.max(all, Uuids.OCTET_ORDER));
    }

    @Test
    void octetOrderAgreesWithEqualsOverTheTable() {
        List<UUID> all = parsed(ASCENDING);
        for (UUID a : all) {
            for (UUID b : all) {
                assertEquals(Uuids.OCTET_ORDER.compare(a, b) == 0, a.equals(b), a + " and " + b);
            }
        }
    }

    @Test
    void octetOrderRefusesNullNamingTheArgument() {
        NullPointerException e = assertThrows(NullPointerException.class,
                () -> Uuids.OCTET_ORDER.compare(Uuids.NIL, null));
        assertEquals("o2", e.getMessage());
    }
}
