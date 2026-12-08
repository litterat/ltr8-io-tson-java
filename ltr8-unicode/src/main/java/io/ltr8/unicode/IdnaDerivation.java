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
package io.ltr8.unicode;

import java.text.Normalizer;
import java.util.Optional;

/**
 * RFC 5892's derived property ({@link Idna#property}) and Appendix A's contextual rules ({@link Idna#permitted}),
 * computed by the RFC's own derivation (§3) from the running JDK's Unicode properties.
 *
 * <p><b>Computed, because there is no table to read.</b> IANA published the derived values per Unicode version up
 * to Unicode 12.0 and no further; RFC 5892 §5.1 defines the property as the rules applied to a version's data, so
 * the rules are the authority and a table is a cache of them. {@code IdnaDerivationTest} checks this against
 * IANA's 12.0 table for every code point that version assigns.
 *
 * <p><b>Built so a valid code point stays valid.</b> The derivation reads properties Unicode keeps stable --
 * General_Category for letters and digits, normalization, case folding -- and RFC 5892 §2.7's
 * BackwardCompatible category exists to pin a value should one move. A newly assigned code point can become
 * PVALID in a later version; one that is PVALID does not stop being so. That is what lets a content-addressed
 * name rest on it.
 */
final class IdnaDerivation {

    private IdnaDerivation() {
    }

    /** RFC 5892 §3's derivation, in its order: the first category {@code cp} falls in decides. */
    static Idna.Property of(int cp) {
        if (cp < 0x80) {
            return isLdh(cp) ? Idna.Property.PVALID : Idna.Property.DISALLOWED;
        }
        if (cp > Character.MAX_CODE_POINT) {
            return Idna.Property.DISALLOWED;
        }
        Idna.Property exception = exception(cp);
        if (exception != null) {
            return exception;
        }
        if (isUnassigned(cp)) {
            return Idna.Property.UNASSIGNED;
        }
        if (cp == Unicode.ZWNJ || cp == Unicode.ZWJ) {
            return Idna.Property.CONTEXTJ;
        }
        if (isUnstable(cp) || isIgnorableProperty(cp) || isIgnorableBlock(cp) || isOldHangulJamo(cp)) {
            return Idna.Property.DISALLOWED;
        }
        return isLetterDigit(cp) ? Idna.Property.PVALID : Idna.Property.DISALLOWED;
    }

    /** Whether the code point at {@code index} may stand there: its property, and Appendix A's rule where it has one. */
    static boolean permitted(String label, int index) {
        int cp = label.codePointAt(index);
        return switch (of(cp)) {
            case PVALID -> true;
            case CONTEXTJ, CONTEXTO -> contextHolds(label, index, cp);
            case DISALLOWED, UNASSIGNED -> false;
        };
    }

    /** The first code point of {@code label} that may not stand where it does, or empty. */
    static Optional<Violation> characterViolation(String label) {
        for (int i = 0; i < label.length(); ) {
            int cp = label.codePointAt(i);
            Violation.Rule broken = switch (of(cp)) {
                case PVALID -> null;
                case CONTEXTJ, CONTEXTO -> contextHolds(label, i, cp) ? null : Violation.Rule.CHARACTER_OUT_OF_CONTEXT;
                case DISALLOWED -> Violation.Rule.DISALLOWED_CHARACTER;
                case UNASSIGNED -> Violation.Rule.UNASSIGNED_CHARACTER;
            };
            if (broken != null) {
                return Optional.of(new Violation(broken, i, cp, "U+%04X at index %d ".formatted(cp, i)
                        + switch (broken) {
                            case CHARACTER_OUT_OF_CONTEXT -> "stands where RFC 5892 Appendix A's rule for it does "
                                    + "not hold";
                            case UNASSIGNED_CHARACTER -> "is not assigned in the JDK's Unicode version, so a U-label "
                                    + "may not hold it until a version assigns it (RFC 5892 \u00A72.8)";
                            default -> "is DISALLOWED, never permitted in a U-label (RFC 5892)";
                        }));
            }
            i += Character.charCount(cp);
        }
        return Optional.empty();
    }

    /** RFC 5892 Appendix A's rule for the code point at {@code index}, false for a code point with none. */
    private static boolean contextHolds(String label, int index, int cp) {
        return switch (cp) {
            case 0x200C -> afterVirama(label, index) || joinsAcross(label, index);
            case 0x200D -> afterVirama(label, index);
            case 0x00B7 -> index > 0 && label.charAt(index - 1) == 'l'
                    && index + 1 < label.length() && label.charAt(index + 1) == 'l';
            case 0x0375 -> index + 1 < label.length()
                    && Character.UnicodeScript.of(label.codePointAt(index + 1)) == Character.UnicodeScript.GREEK;
            case 0x05F3, 0x05F4 -> index > 0
                    && Character.UnicodeScript.of(label.codePointBefore(index)) == Character.UnicodeScript.HEBREW;
            case 0x30FB -> hasKanaOrHan(label);
            default -> {
                if (cp >= 0x0660 && cp <= 0x0669) {
                    yield !hasAny(label, 0x06F0, 0x06F9);
                }
                if (cp >= 0x06F0 && cp <= 0x06F9) {
                    yield !hasAny(label, 0x0660, 0x0669);
                }
                yield false;
            }
        };
    }

    /** §2.6's Exceptions, which override every derived category. */
    private static Idna.Property exception(int cp) {
        return switch (cp) {
            case 0x00DF, 0x03C2, 0x06FD, 0x06FE, 0x0F0B, 0x3007 -> Idna.Property.PVALID;
            case 0x00B7, 0x0375, 0x05F3, 0x05F4, 0x30FB -> Idna.Property.CONTEXTO;
            case 0x0640, 0x07FA, 0x302E, 0x302F, 0x3031, 0x3032, 0x3033, 0x3034, 0x3035, 0x303B ->
                    Idna.Property.DISALLOWED;
            default -> (cp >= 0x0660 && cp <= 0x0669) || (cp >= 0x06F0 && cp <= 0x06F9)
                    ? Idna.Property.CONTEXTO : null;
        };
    }

    /** §2.5's LDH: the letters, digits and hyphen a host name has always been written in. */
    private static boolean isLdh(int cp) {
        return (cp >= 'a' && cp <= 'z') || (cp >= '0' && cp <= '9') || cp == '-';
    }

    /** §2.8's Unassigned: General_Category Cn and not a noncharacter. */
    private static boolean isUnassigned(int cp) {
        return Character.getType(cp) == Character.UNASSIGNED && !isNoncharacter(cp);
    }

    /**
     * §2.2's Unstable: a code point that NFKC, a case fold and NFKC again would change. The fold is
     * {@code CaseFolding.txt}'s full fold, as {@link NfkcCasefold} computes it.
     */
    private static boolean isUnstable(int cp) {
        String s = Character.toString(cp);
        String nfkc = Normalizer.normalize(s, Normalizer.Form.NFKC);
        return !Normalizer.normalize(NfkcCasefold.fold(nfkc), Normalizer.Form.NFKC).equals(s);
    }

    /** §2.3's IgnorableProperties: Default_Ignorable_Code_Point, White_Space or Noncharacter_Code_Point. */
    private static boolean isIgnorableProperty(int cp) {
        return NfkcCasefold.isDefaultIgnorable(cp) || isWhitespace(cp) || isNoncharacter(cp);
    }

    /** {@code PropList.txt}'s White_Space, a fixed set. */
    static boolean isWhitespace(int cp) {
        return (cp >= 0x0009 && cp <= 0x000D) || cp == 0x0020 || cp == 0x0085 || cp == 0x00A0 || cp == 0x1680
                || (cp >= 0x2000 && cp <= 0x200A) || cp == 0x2028 || cp == 0x2029 || cp == 0x202F || cp == 0x205F
                || cp == 0x3000;
    }

    /** Noncharacter_Code_Point: U+FDD0..FDEF and the last two code points of every plane. */
    private static boolean isNoncharacter(int cp) {
        return (cp >= 0xFDD0 && cp <= 0xFDEF) || (cp & 0xFFFE) == 0xFFFE;
    }

    /**
     * §2.4's IgnorableBlocks: Combining Diacritical Marks for Symbols, Musical Symbols and Ancient Greek Musical
     * Notation.
     */
    private static boolean isIgnorableBlock(int cp) {
        return (cp >= 0x20D0 && cp <= 0x20FF) || (cp >= 0x1D100 && cp <= 0x1D1FF) || (cp >= 0x1D200 && cp <= 0x1D24F);
    }

    /** §2.9's OldHangulJamo: Hangul_Syllable_Type L, V or T, the conjoining jamo. */
    private static boolean isOldHangulJamo(int cp) {
        return (cp >= 0x1100 && cp <= 0x11FF) || (cp >= 0xA960 && cp <= 0xA97C) || (cp >= 0xD7B0 && cp <= 0xD7C6)
                || (cp >= 0xD7CB && cp <= 0xD7FB);
    }

    /** §2.1's LetterDigits: General_Category Ll, Lu, Lo, Nd, Lm, Mn or Mc. */
    private static boolean isLetterDigit(int cp) {
        return switch (Character.getType(cp)) {
            case Character.LOWERCASE_LETTER, Character.UPPERCASE_LETTER, Character.OTHER_LETTER,
                 Character.DECIMAL_DIGIT_NUMBER, Character.MODIFIER_LETTER, Character.NON_SPACING_MARK,
                 Character.COMBINING_SPACING_MARK -> true;
            default -> false;
        };
    }

    /** Appendix A.1 and A.2's first rule: the code point before is a virama. */
    private static boolean afterVirama(String label, int index) {
        return index > 0 && JoiningControls.isVirama(label.codePointBefore(index));
    }

    /**
     * Appendix A.1's second rule: ZWNJ between a left-joining and a right-joining character, with transparent ones
     * between -- {@code (Joining_Type:{L,D})(Joining_Type:T)* ZWNJ (Joining_Type:T)*(Joining_Type:{R,D})}.
     */
    private static boolean joinsAcross(String label, int index) {
        int i = index;
        int before;
        do {
            if (i == 0) {
                return false;
            }
            before = label.codePointBefore(i);
            i -= Character.charCount(before);
        } while (JoiningControls.isTransparent(before));
        if (!JoiningControls.isLeftJoining(before)) {
            return false;
        }
        int j = index + 1;
        while (j < label.length()) {
            int after = label.codePointAt(j);
            if (!JoiningControls.isTransparent(after)) {
                return JoiningControls.isRightJoining(after);
            }
            j += Character.charCount(after);
        }
        return false;
    }

    /** Appendix A.7: the label holds a Hiragana, Katakana or Han character. */
    private static boolean hasKanaOrHan(String label) {
        for (int i = 0; i < label.length(); ) {
            int cp = label.codePointAt(i);
            Character.UnicodeScript script = Character.UnicodeScript.of(cp);
            if (script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA
                    || script == Character.UnicodeScript.HAN) {
                return true;
            }
            i += Character.charCount(cp);
        }
        return false;
    }

    private static boolean hasAny(String label, int from, int to) {
        for (int i = 0; i < label.length(); i++) {
            char c = label.charAt(i);
            if (c >= from && c <= to) {
                return true;
            }
        }
        return false;
    }
}
