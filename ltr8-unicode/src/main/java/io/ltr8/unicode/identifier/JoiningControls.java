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

import io.ltr8.unicode.identifier.data.JoiningTables;
import io.ltr8.unicode.identifier.data.RangeTable;

import java.lang.Character.UnicodeScript;

/**
 * UTS #39 §3.1.1.1, <i>Limited Contexts for Joining Controls</i>: the three contexts in which ZWNJ and ZWJ
 * are permitted in an identifier.
 *
 * <p><b>Why this exists rather than a flat exclusion.</b> Both joiners are
 * {@code Identifier_Status=Restricted}, so {@link Unicode#isIdentifierAllowed} refuses them everywhere and that is right
 * for the general case: dropped into Latin, {@code ad<ZWNJ>min} renders exactly as {@code admin} and is pure
 * spoofing surface. But they are not decoration in the scripts that use them -- ZWNJ breaks a cursive
 * connection and ZWJ forces one, so Persian {@code کتاب‌ها} ("books") is misspelled without it, and Indic
 * scripts use both to control conjunct formation. §3.1.1.1 is what tells the two apart, mechanically: a
 * joiner is admitted exactly where it has a shaping effect, and refused where it is invisible.
 *
 * <p>That is the whole argument for the contextual rule rather than an exclusion. An exclusion is not
 * neutral -- it makes a class of correct words unspellable as names -- and admitting the joiners everywhere
 * permits the attack.
 *
 * <p><b>The three contexts</b>, transcribed from §3.1.1.1's own regular expressions:
 *
 * <ul>
 *   <li><b>A1</b> {@code /$LJ $T* ZWNJ $T* $RJ/} -- ZWNJ breaking a cursive connection.
 *   <li><b>A2</b> {@code /$L $M* $V $M₁* ZWNJ $M₁* $L/} -- ZWNJ in a conjunct context.
 *   <li><b>B</b> {@code /$L $M* $V $M₁* ZWJ (?!$D)/} -- ZWJ in a conjunct context.
 * </ul>
 *
 * <p><b>Both of §3.1.1.1's global conditions apply to the matched sequence, not to the identifier.</b> The
 * script restriction is checked here, over each matched span. Normalization is not: {@link #permitted} requires
 * NFC text, so the caller checks it once over the whole identifier and a second check here could not fail.
 *
 * <p><b>All four properties are read from tables this module carries</b> ({@code Joining_Type},
 * {@code Canonical_Combining_Class}, {@code Indic_Syllabic_Category=Vowel_Dependent}, and the
 * {@code General_Category} default rule for Transparent) because the JDK exposes none of the first three. Only
 * {@code Joining_Type=Transparent} rides {@code Character.getType}: {@code ArabicShaping.txt} states the default in
 * prose -- unlisted {@code Mn}, {@code Me} or {@code Cf} is Transparent -- so what is stored is the ranges where an
 * explicit value disagrees with it, rather than the whole property.
 *
 * <p><b>A1 and the two conjunct rules are implemented together or not at all.</b> A1 alone admits Persian and
 * refuses Malayalam: a rule that is correct for the script its author happens to read.
 */
final class JoiningControls {

    private JoiningControls() {
    }

    /** {@link Unicode#joinerPermitted}. */
    static boolean permitted(String text, int index) {
        int cp = text.codePointAt(index);
        if (cp == Unicode.ZWNJ) {
            return breaksCursiveConnection(text, index) || inConjunct(text, index, true);
        }
        return cp == Unicode.ZWJ && inConjunct(text, index, false);
    }

    /** A1: {@code /$LJ $T* ZWNJ $T* $RJ/}. */
    private static boolean breaksCursiveConnection(String text, int index) {
        int left = index;
        while (left > 0) {
            int cp = text.codePointBefore(left);
            if (!isTransparent(cp)) {
                break;
            }
            left -= Character.charCount(cp);
        }
        if (left == 0 || !inTable(JoiningTables.LEFT_JOINING, text.codePointBefore(left))) {
            return false;
        }
        int start = left - Character.charCount(text.codePointBefore(left));
        int right = index + 1;
        while (right < text.length()) {
            int cp = text.codePointAt(right);
            if (!isTransparent(cp)) {
                break;
            }
            right += Character.charCount(cp);
        }
        if (right >= text.length() || !inTable(JoiningTables.RIGHT_JOINING, text.codePointAt(right))) {
            return false;
        }
        return singleScript(text, start, right + Character.charCount(text.codePointAt(right)));
    }

    /**
     * A2 ({@code requireLetterAfter}) and B. Both share the left context {@code $L $M* $V $M₁*}; they
     * differ only in what must follow -- A2 needs {@code $M₁* $L}, B needs anything that is not
     * {@code Indic_Syllabic_Category=Vowel_Dependent}.
     *
     * <p>The backwards walk tries every split of the {@code $M₁*} run rather than taking the longest, because
     * {@code $V} is itself an {@code $M₁} (a Virama is {@code Mn} with a non-zero combining class): a greedy
     * scan would consume the very character it then has to find. This is what the regular expression's own
     * backtracking does.
     */
    private static boolean inConjunct(String text, int index, boolean requireLetterAfter) {
        int at = index;
        while (at > 0) {
            int cp = text.codePointBefore(at);
            int before = at - Character.charCount(cp);
            if (inTable(JoiningTables.VIRAMA, cp)) {
                int start = letterRunStart(text, before);
                if (start >= 0 && followsConjunctRule(text, index, requireLetterAfter)
                        && singleScript(text, start, conjunctEnd(text, index, requireLetterAfter))) {
                    return true;
                }
            }
            if (!isCombiningMark(cp)) {
                return false;
            }
            at = before;
        }
        return false;
    }

    /** {@code $L $M*} ending at {@code end}: the index the {@code $L} starts at, or -1. */
    private static int letterRunStart(String text, int end) {
        int at = end;
        while (at > 0) {
            int cp = text.codePointBefore(at);
            int before = at - Character.charCount(cp);
            if (Character.isLetter(cp)) {
                return before;
            }
            if (Character.getType(cp) != Character.NON_SPACING_MARK) {
                return -1;
            }
            at = before;
        }
        return -1;
    }

    /** A2's trailing {@code $M₁* $L}, or B's "not followed by {@code $D}". */
    private static boolean followsConjunctRule(String text, int index, boolean requireLetterAfter) {
        int at = index + 1;
        if (!requireLetterAfter) {
            return at >= text.length() || !inTable(JoiningTables.VOWEL_DEPENDENT, text.codePointAt(at));
        }
        while (at < text.length()) {
            int cp = text.codePointAt(at);
            if (!isCombiningMark(cp)) {
                return Character.isLetter(cp);
            }
            at += Character.charCount(cp);
        }
        return false;
    }

    /** Where the matched sequence ends, for the script check. */
    private static int conjunctEnd(String text, int index, boolean requireLetterAfter) {
        int at = index + 1;
        if (!requireLetterAfter) {
            return at;
        }
        while (at < text.length()) {
            int cp = text.codePointAt(at);
            at += Character.charCount(cp);
            if (!isCombiningMark(cp)) {
                return at;
            }
        }
        return text.length();
    }

    /**
     * §3.1.1.1's script restriction, over one matched sequence: one script, ignoring Common and Inherited. By the
     * Script property and not §5.1's Script_Extensions, which are a version's, so that the rule reads no version's
     * table and stays static.
     */
    private static boolean singleScript(String text, int from, int to) {
        UnicodeScript only = null;
        for (int i = from; i < to; ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            UnicodeScript script = UnicodeScript.of(cp);
            if (script == UnicodeScript.COMMON || script == UnicodeScript.INHERITED) {
                continue;
            }
            if (only == null) {
                only = script;
            } else if (only != script) {
                return false;
            }
        }
        return true;
    }

    /** {@code $M₁}: {@code Mn} with a non-zero combining class. */
    private static boolean isCombiningMark(int cp) {
        return Character.getType(cp) == Character.NON_SPACING_MARK && inTable(JoiningTables.NONZERO_COMBINING, cp);
    }

    /**
     * {@code Joining_Type=Transparent}. {@code ArabicShaping.txt}'s default rule with its exceptions applied:
     * an explicit value in the file always wins over the {@code General_Category} default.
     */
    static boolean isTransparent(int cp) {
        if (inTable(JoiningTables.TRANSPARENT_ADDED, cp)) {
            return true;
        }
        if (inTable(JoiningTables.TRANSPARENT_REMOVED, cp)) {
            return false;
        }
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK
                || type == Character.FORMAT;
    }

    static JoiningType joiningType(int cp) {
        boolean left = isLeftJoining(cp);
        boolean right = isRightJoining(cp);
        if (left || right) {
            return !right ? JoiningType.LEFT_JOINING : left ? JoiningType.DUAL_JOINING : JoiningType.RIGHT_JOINING;
        }
        if (inTable(JoiningTables.JOIN_CAUSING, cp)) {
            return JoiningType.JOIN_CAUSING;
        }
        return isTransparent(cp) ? JoiningType.TRANSPARENT : JoiningType.NON_JOINING;
    }

    /** {@code Joining_Type} Dual_Joining or Left_Joining. */
    static boolean isLeftJoining(int cp) {
        return inTable(JoiningTables.LEFT_JOINING, cp);
    }

    /** {@code Joining_Type} Dual_Joining or Right_Joining. */
    static boolean isRightJoining(int cp) {
        return inTable(JoiningTables.RIGHT_JOINING, cp);
    }

    /** {@code Canonical_Combining_Class=9}, Virama. */
    static boolean isVirama(int cp) {
        return inTable(JoiningTables.VIRAMA, cp);
    }

    /** {@code Canonical_Combining_Class} other than 0. */
    static boolean isNonzeroCombining(int cp) {
        return inTable(JoiningTables.NONZERO_COMBINING, cp);
    }

    /** {@code Indic_Syllabic_Category=Vowel_Dependent}. */
    static boolean isVowelDependent(int cp) {
        return inTable(JoiningTables.VOWEL_DEPENDENT, cp);
    }

    /**
     * The tables are the newest Unicode version's, so a code point the JDK leaves unassigned is in none of them: in
     * the JDK's version it has each property's default.
     */
    private static boolean inTable(RangeTable table, int cp) {
        return table.contains(cp) && Character.getType(cp) != Character.UNASSIGNED;
    }
}
