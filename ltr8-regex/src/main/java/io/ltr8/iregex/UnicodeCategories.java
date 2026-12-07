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

import java.util.function.IntUnaryOperator;

/**
 * Judges a code point's membership in the RFC 9485 categories from its general category, as a caller's source answers
 * it in {@link Character#getType(int)}'s constants. A two-letter category is one constant; a one-letter category is
 * the group of its two-letter ones.
 * <p>A source is asked only about Unicode scalar values, an input holding a lone surrogate being refused before any
 * test, and no scalar value is a surrogate in any Unicode version. So {@link Character#SURROGATE} is refused as an
 * answer, as is any value that is no constant.
 */
final class UnicodeCategories {

    /** Indexed by {@code Character.getType} constant; 0 where the constant is no answer. */
    private static final long[] MEMBERSHIP = new long[Character.FINAL_QUOTE_PUNCTUATION + 1];

    static {
        for (RegexCategory category : RegexCategory.values()) {
            int type = exactType(category);
            if (type >= 0) {
                MEMBERSHIP[type] = bit(category) | bit(RegexCategory.valueOf(category.name().substring(0, 1)));
            }
        }
    }

    private UnicodeCategories() {
    }

    static long bit(RegexCategory category) {
        return 1L << category.ordinal();
    }

    /**
     * The categories holding {@code codePoint}, its own two-letter one and its group, as {@link #bit}s, asking
     * {@code generalCategory} once.
     */
    static long membership(int codePoint, IntUnaryOperator generalCategory) {
        int type = generalCategory.applyAsInt(codePoint);
        long membership = type >= 0 && type < MEMBERSHIP.length ? MEMBERSHIP[type] : 0;
        if (membership == 0) {
            throw new IllegalArgumentException(String.format(
                    "the general category source returned %d for U+%04X, which is not a Character.getType constant"
                            + " other than SURROGATE", type, codePoint));
        }
        return membership;
    }

    /** -1 for a one-letter group. */
    private static int exactType(RegexCategory category) {
        return switch (category) {
            case L, M, N, P, Z, S, C -> -1;
            case Lu -> Character.UPPERCASE_LETTER;
            case Ll -> Character.LOWERCASE_LETTER;
            case Lt -> Character.TITLECASE_LETTER;
            case Lm -> Character.MODIFIER_LETTER;
            case Lo -> Character.OTHER_LETTER;
            case Mn -> Character.NON_SPACING_MARK;
            case Mc -> Character.COMBINING_SPACING_MARK;
            case Me -> Character.ENCLOSING_MARK;
            case Nd -> Character.DECIMAL_DIGIT_NUMBER;
            case Nl -> Character.LETTER_NUMBER;
            case No -> Character.OTHER_NUMBER;
            case Pc -> Character.CONNECTOR_PUNCTUATION;
            case Pd -> Character.DASH_PUNCTUATION;
            case Ps -> Character.START_PUNCTUATION;
            case Pe -> Character.END_PUNCTUATION;
            case Pi -> Character.INITIAL_QUOTE_PUNCTUATION;
            case Pf -> Character.FINAL_QUOTE_PUNCTUATION;
            case Po -> Character.OTHER_PUNCTUATION;
            case Zs -> Character.SPACE_SEPARATOR;
            case Zl -> Character.LINE_SEPARATOR;
            case Zp -> Character.PARAGRAPH_SEPARATOR;
            case Sm -> Character.MATH_SYMBOL;
            case Sc -> Character.CURRENCY_SYMBOL;
            case Sk -> Character.MODIFIER_SYMBOL;
            case So -> Character.OTHER_SYMBOL;
            case Cc -> Character.CONTROL;
            case Cf -> Character.FORMAT;
            case Co -> Character.PRIVATE_USE;
            case Cn -> Character.UNASSIGNED;
        };
    }
}
