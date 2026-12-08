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
package io.ltr8.unicode.identifier.data;

import java.util.Arrays;

/**
 * A set of code points as inclusive ranges, ascending and disjoint. A lookup is a binary search and allocates
 * nothing.
 */
public final class RangeTable {

    /** Flattened: {@code [lo0, hi0, lo1, hi1, ...]}. */
    private final int[] ranges;

    /**
     * A guard before the search: most of what is looked up is ASCII, which is below the lowest member of most
     * tables.
     */
    private final int lowest;

    RangeTable(int[] ranges) {
        this.ranges = ranges;
        this.lowest = ranges.length == 0 ? Integer.MAX_VALUE : ranges[0];
    }

    /** Whether {@code codePoint} is in a range; an {@code int} that is no code point is in none. */
    public boolean contains(int codePoint) {
        if (codePoint < lowest) {
            return false;
        }
        int i = Arrays.binarySearch(ranges, codePoint);
        // An exact hit is a range boundary -- a start at an even index, an end at an odd one -- and both are
        // inside. Otherwise the insertion point counts the entries below codePoint: inside a range it has passed
        // that range's start but not its end, so the count is odd; between ranges it is even.
        return i >= 0 || ((-(i + 1)) % 2 == 1);
    }

    /** The number of ranges. */
    public int rangeCount() {
        return ranges.length / 2;
    }

    /** The first code point of range {@code range}, counted from 0. */
    public int low(int range) {
        return ranges[2 * range];
    }

    /** The last code point of range {@code range}, counted from 0. */
    public int high(int range) {
        return ranges[2 * range + 1];
    }
}
