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
package io.ltr8.regex;

import java.util.function.IntUnaryOperator;

/**
 * Judges a code point's membership in an RFC 9485 category from its general category, as a caller's source answers
 * it in {@link Character#getType(int)}'s constants. A two-letter category is one constant; a one-letter category is
 * the group of its two-letter ones.
 * <p>A source is asked only about Unicode scalar values, an input holding a lone surrogate being refused before any
 * test, and no scalar value is a surrogate in any Unicode version. So {@link Character#SURROGATE} is refused as an
 * answer, as is any value that is no constant.
 */
final class UnicodeCategories {

    private UnicodeCategories() {
    }

    static boolean matches(RegexCategory category, int codePoint, IntUnaryOperator generalCategory) {
        int type = generalCategory.applyAsInt(codePoint);
        char group = groupLetter(type, codePoint);
        int exact = exactType(category);
        return exact >= 0 ? type == exact : group == category.name().charAt(0);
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

    private static char groupLetter(int type, int codePoint) {
        return switch (type) {
            case Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER,
                 Character.MODIFIER_LETTER, Character.OTHER_LETTER -> 'L';
            case Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> 'M';
            case Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER -> 'N';
            case Character.SPACE_SEPARATOR, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> 'Z';
            case Character.DASH_PUNCTUATION, Character.START_PUNCTUATION, Character.END_PUNCTUATION,
                 Character.CONNECTOR_PUNCTUATION, Character.OTHER_PUNCTUATION,
                 Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION -> 'P';
            case Character.MATH_SYMBOL, Character.CURRENCY_SYMBOL, Character.MODIFIER_SYMBOL,
                 Character.OTHER_SYMBOL -> 'S';
            case Character.CONTROL, Character.FORMAT, Character.PRIVATE_USE, Character.UNASSIGNED -> 'C';
            default -> throw new IllegalArgumentException(String.format(
                    "the general category source returned %d for U+%04X, which is not a Character.getType constant"
                            + " other than SURROGATE", type, codePoint));
        };
    }
}
