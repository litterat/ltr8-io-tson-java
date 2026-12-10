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

import io.ltr8.internet.Idna.Violation;

import java.util.Optional;

/**
 * RFC 5893's Bidi rule ({@link Idna#hasRightToLeft}, {@link Idna#bidiViolation}). Bidi classes are the Unicode
 * Bidi_Class property at the JDK's Unicode version ({@link Character#getDirectionality}).
 */
final class BidiRule {

    private BidiRule() {
    }

    static boolean hasRightToLeft(String label) {
        for (int i = 0; i < label.length(); ) {
            int cp = label.codePointAt(i);
            byte d = Character.getDirectionality(cp);
            if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
                    || d == Character.DIRECTIONALITY_ARABIC_NUMBER) {
                return true;
            }
            i += Character.charCount(cp);
        }
        return false;
    }

    static Optional<Violation> violation(String label) {
        if (label.isEmpty()) {
            return Optional.of(new Violation(Violation.Rule.BIDI_RULE_1, -1, -1,
                    "it is empty, and a label of a name holding right-to-left text must begin with a left-to-right "
                            + "or right-to-left character (RFC 5893 \u00A72 rule 1)"));
        }
        byte first = Character.getDirectionality(label.codePointAt(0));
        boolean rtl;
        if (first == Character.DIRECTIONALITY_RIGHT_TO_LEFT
                || first == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) {
            rtl = true;
        } else if (first == Character.DIRECTIONALITY_LEFT_TO_RIGHT) {
            rtl = false;
        } else {
            return Optional.of(new Violation(Violation.Rule.BIDI_RULE_1, 0, label.codePointAt(0),
                    "its first character is neither left-to-right nor right-to-left, which a label of a name "
                            + "holding right-to-left text must begin with (RFC 5893 §2 rule 1)"));
        }
        boolean europeanNumber = false;
        boolean arabicNumber = false;
        byte lastNonMark = first;
        for (int i = 0; i < label.length(); ) {
            int cp = label.codePointAt(i);
            byte d = Character.getDirectionality(cp);
            if (!(rtl ? allowedRightToLeft(d) : allowedLeftToRight(d))) {
                return Optional.of(new Violation(rtl ? Violation.Rule.BIDI_RULE_2 : Violation.Rule.BIDI_RULE_5, i, cp,
                        "U+%04X has a bidi class a %s label cannot hold (RFC 5893 §2 rule %d)"
                                .formatted(cp, rtl ? "right-to-left" : "left-to-right", rtl ? 2 : 5)));
            }
            europeanNumber |= d == Character.DIRECTIONALITY_EUROPEAN_NUMBER;
            arabicNumber |= d == Character.DIRECTIONALITY_ARABIC_NUMBER;
            if (d != Character.DIRECTIONALITY_NONSPACING_MARK) {
                lastNonMark = d;
            }
            i += Character.charCount(cp);
        }
        if (rtl) {
            if (!(lastNonMark == Character.DIRECTIONALITY_RIGHT_TO_LEFT
                    || lastNonMark == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
                    || lastNonMark == Character.DIRECTIONALITY_EUROPEAN_NUMBER
                    || lastNonMark == Character.DIRECTIONALITY_ARABIC_NUMBER)) {
                return atLastNonMark(Violation.Rule.BIDI_RULE_3, label,
                        "a right-to-left label must end in a right-to-left character or a digit (RFC 5893 §2 rule 3)");
            }
            if (europeanNumber && arabicNumber) {
                return Optional.of(new Violation(Violation.Rule.BIDI_RULE_4, -1, -1,
                        "a right-to-left label cannot mix European and Arabic-Indic digits (RFC 5893 §2 rule 4)"));
            }
        } else if (!(lastNonMark == Character.DIRECTIONALITY_LEFT_TO_RIGHT
                || lastNonMark == Character.DIRECTIONALITY_EUROPEAN_NUMBER)) {
            return atLastNonMark(Violation.Rule.BIDI_RULE_6, label,
                    "a left-to-right label must end in a left-to-right character or a digit (RFC 5893 §2 rule 6)");
        }
        return Optional.empty();
    }

    /**
     * Rules 3 and 6 judge the last character that is not NSM, found again here rather than tracked by the scan, so
     * a label that passes pays nothing for where a refusal would point.
     */
    private static Optional<Violation> atLastNonMark(Violation.Rule rule, String label, String message) {
        int index = label.length();
        int cp;
        do {
            cp = label.codePointBefore(index);
            index -= Character.charCount(cp);
        } while (index > 0 && Character.getDirectionality(cp) == Character.DIRECTIONALITY_NONSPACING_MARK);
        return Optional.of(new Violation(rule, index, cp, message));
    }

    /** Rule 2: R, AL, AN, EN, ES, CS, ET, ON, BN and NSM. */
    private static boolean allowedRightToLeft(byte d) {
        return d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
                || d == Character.DIRECTIONALITY_ARABIC_NUMBER || neutralOrNumber(d);
    }

    /** Rule 5: L, EN, ES, CS, ET, ON, BN and NSM. */
    private static boolean allowedLeftToRight(byte d) {
        return d == Character.DIRECTIONALITY_LEFT_TO_RIGHT || neutralOrNumber(d);
    }

    private static boolean neutralOrNumber(byte d) {
        return d == Character.DIRECTIONALITY_EUROPEAN_NUMBER || d == Character.DIRECTIONALITY_EUROPEAN_NUMBER_SEPARATOR
                || d == Character.DIRECTIONALITY_COMMON_NUMBER_SEPARATOR
                || d == Character.DIRECTIONALITY_EUROPEAN_NUMBER_TERMINATOR
                || d == Character.DIRECTIONALITY_OTHER_NEUTRALS || d == Character.DIRECTIONALITY_BOUNDARY_NEUTRAL
                || d == Character.DIRECTIONALITY_NONSPACING_MARK;
    }
}
