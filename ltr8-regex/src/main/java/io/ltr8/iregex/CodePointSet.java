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
package io.ltr8.iregex;

import io.ltr8.iregex.RegexNode.CategoryEscape;
import io.ltr8.iregex.RegexNode.CharClass;
import io.ltr8.iregex.RegexNode.ClassRange;
import io.ltr8.iregex.RegexNode.Literal;
import io.ltr8.iregex.RegexNode.Member;

import java.util.Arrays;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;

/**
 * A character class or category escape in the form a match tests: its characters and ranges as sorted, disjoint,
 * non-adjacent ranges, its categories as one set of bits for {@code \p{..}} and one for {@code \P{..}}. A test is a
 * binary search and at most one question to the category source, whatever the class's length, and a class repeated by
 * a quantifier shares one instance among its copies.
 */
final class CodePointSet implements IntPredicate {

    private final int[] lows;
    private final int[] highs;
    private final long within;
    private final long outside;
    private final boolean negated;
    private final IntUnaryOperator generalCategory;

    private CodePointSet(int[] lows, int[] highs, long within, long outside, boolean negated,
            IntUnaryOperator generalCategory) {
        this.lows = lows;
        this.highs = highs;
        this.within = within;
        this.outside = outside;
        this.negated = negated;
        this.generalCategory = generalCategory;
    }

    static CodePointSet of(CategoryEscape cat, IntUnaryOperator generalCategory) {
        long bit = UnicodeCategories.bit(cat.category());
        return new CodePointSet(new int[0], new int[0], cat.complement() ? 0 : bit, cat.complement() ? bit : 0, false,
                generalCategory);
    }

    static CodePointSet of(CharClass cc, IntUnaryOperator generalCategory) {
        // A range packed as low * 2^21 + high sorts by its low end; a code point needs 21 bits.
        long[] packed = new long[cc.members().size()];
        int count = 0;
        long within = 0;
        long outside = 0;
        for (Member member : cc.members()) {
            switch (member) {
                case Literal lit -> packed[count++] = (long) lit.codePoint() << 21 | lit.codePoint();
                case ClassRange range -> packed[count++] = (long) range.low() << 21 | range.high();
                case CategoryEscape cat -> {
                    if (cat.complement()) {
                        outside |= UnicodeCategories.bit(cat.category());
                    } else {
                        within |= UnicodeCategories.bit(cat.category());
                    }
                }
            }
        }
        Arrays.sort(packed, 0, count);
        int[] lows = new int[count];
        int[] highs = new int[count];
        int ranges = 0;
        for (int i = 0; i < count; i++) {
            int low = (int) (packed[i] >>> 21);
            int high = (int) (packed[i] & 0x1F_FFFF);
            if (ranges > 0 && low <= highs[ranges - 1] + 1) {
                highs[ranges - 1] = Math.max(highs[ranges - 1], high);
            } else {
                lows[ranges] = low;
                highs[ranges] = high;
                ranges++;
            }
        }
        return new CodePointSet(Arrays.copyOf(lows, ranges), Arrays.copyOf(highs, ranges), within, outside,
                cc.negated(), generalCategory);
    }

    @Override
    public boolean test(int codePoint) {
        return negated != (inRanges(codePoint) || inCategories(codePoint));
    }

    private boolean inRanges(int codePoint) {
        int low = 0;
        int high = lows.length - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (codePoint < lows[mid]) {
                high = mid - 1;
            } else if (codePoint > highs[mid]) {
                low = mid + 1;
            } else {
                return true;
            }
        }
        return false;
    }

    private boolean inCategories(int codePoint) {
        if ((within | outside) == 0) {
            return false;
        }
        long membership = UnicodeCategories.membership(codePoint, generalCategory);
        return (within & membership) != 0 || (outside & ~membership) != 0;
    }
}
