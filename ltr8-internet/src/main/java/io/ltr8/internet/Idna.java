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

import java.util.Objects;
import java.util.Optional;

/**
 * IDNA2008 over one label of a domain name: which code points a U-label may hold (RFC 5892), the Bidi rule a name
 * with right-to-left text must meet (RFC 5893), and the Punycode an A-label carries its U-label in (RFC 3492).
 *
 * <p><b>These are the mechanisms and not the protocol.</b> RFC 5891's rules over a label -- the {@code xn--}
 * prefix, where a hyphen may stand, a label's length, the order the checks run in -- belong to the format that
 * reads a host name ({@link HostName}), and nothing here maps a name into its valid form.
 *
 * <p>Every answer reads the running JDK's Unicode properties, so a code point's {@link #property} is derived for
 * the JDK's Unicode version, whatever version a caller forces on {@code io.ltr8.unicode.identifier.Unicode}.
 */
public final class Idna {

    private Idna() {
    }

    /** RFC 5892's derived property value of a code point. */
    public enum Property {

        /** Protocol-valid: permitted in a U-label anywhere. */
        PVALID,

        /** A join control, permitted only where RFC 5892 Appendix A's rule for it holds ({@link Idna#permitted}). */
        CONTEXTJ,

        /** Permitted only where RFC 5892 Appendix A's rule for it holds ({@link Idna#permitted}). */
        CONTEXTO,

        /** Never permitted in a U-label. */
        DISALLOWED,

        /** Not assigned at the JDK's Unicode version, so not permitted until a version assigns it. */
        UNASSIGNED
    }

    /**
     * Why a check refused a label: the rule it broke, and where. {@link #characterViolation} and
     * {@link #bidiViolation} return one for a label they refuse.
     *
     * <p>{@code rule}, {@code index} and {@code codePoint} are the contract a caller routes on; {@code message} is not.
     *
     * @param rule      the rule broken
     * @param index     the {@code String} (UTF-16) index of the offending character in the label judged, or -1 where
     *                  the refusal has no place
     * @param codePoint the offending code point, or -1 where the refusal has none
     * @param message   the refusal in English, for a person: its words may change, and it is not a format to parse
     */
    public record Violation(Rule rule, int index, int codePoint, String message) {

        public Violation {
            Objects.requireNonNull(rule, "rule");
            Objects.requireNonNull(message, "message");
        }

        /** The rules a label breaks. */
        public enum Rule {

            /** A character's RFC 5892 property is {@code DISALLOWED}, so no U-label may hold it. */
            DISALLOWED_CHARACTER,

            /** A character is {@code UNASSIGNED} in the JDK's Unicode version, so no U-label may hold it yet. */
            UNASSIGNED_CHARACTER,

            /** A {@code CONTEXTJ} or {@code CONTEXTO} character stands where RFC 5892 Appendix A's rule for it fails. */
            CHARACTER_OUT_OF_CONTEXT,

            /** RFC 5893 \u00A72 rule 1: the label is empty, or its first character is not of Bidi_Class L, R or AL. */
            BIDI_RULE_1,

            /** RFC 5893 \u00A72 rule 2: a right-to-left label holds a character of a Bidi_Class it may not. */
            BIDI_RULE_2,

            /** RFC 5893 \u00A72 rule 3: a right-to-left label ends, before any NSM, in other than R, AL, EN or AN. */
            BIDI_RULE_3,

            /** RFC 5893 \u00A72 rule 4: a right-to-left label holds both EN and AN. */
            BIDI_RULE_4,

            /** RFC 5893 \u00A72 rule 5: a left-to-right label holds a character of a Bidi_Class it may not. */
            BIDI_RULE_5,

            /** RFC 5893 \u00A72 rule 6: a left-to-right label ends, before any NSM, in other than L or EN. */
            BIDI_RULE_6
        }
    }

    /**
     * RFC 5892's derived property of {@code codePoint}: whether it may stand in a U-label. A code point that is
     * {@code PVALID} stays so in every later Unicode version, and an {@code int} that is no code point is
     * {@code DISALLOWED}, since no version assigns it. It costs one {@code toNFKC_Casefold} of a code point beyond
     * ASCII and nothing for ASCII.
     */
    public static Property property(int codePoint) {
        return IdnaDerivation.of(codePoint);
    }

    /**
     * Whether the code point at {@code index} in {@code label} may stand there in a U-label (RFC 5892): true for
     * {@code PVALID}, RFC 5892 Appendix A's rule for {@code CONTEXTJ} and {@code CONTEXTO}, and false for
     * {@code DISALLOWED} and {@code UNASSIGNED}. An index inside a surrogate pair is at no code point, and is
     * false. {@code label} is one label, in NFC, which this does not check: on other text the answer is
     * unspecified, and it is never an exception.
     *
     * @throws IndexOutOfBoundsException if {@code index} is not an index of {@code label}
     */
    public static boolean permitted(String label, int index) {
        Objects.checkIndex(index, label.length());
        return IdnaDerivation.permitted(label, index);
    }

    /**
     * The first code point of {@code label} that is not {@link #permitted} where it stands, as a violation, or
     * empty: {@code DISALLOWED_CHARACTER}, {@code UNASSIGNED_CHARACTER} or {@code CHARACTER_OUT_OF_CONTEXT}, by its
     * {@link #property}. An empty label holds no such code point and passes.
     *
     * <p>It judges characters alone, RFC 5891 \u00A74.2.2's rule and \u00A74.2.3.3's contextual rules. The rest of
     * \u00A74.2.3 is not checked here: that a label has no {@code --} in its third and fourth places and no
     * hyphen at its start or end (\u00A74.2.3.1), does not begin with a combining mark (\u00A74.2.3.2), and,
     * in a name holding right-to-left text, meets the Bidi rule (\u00A74.2.3.4, {@link #bidiViolation}). NFC,
     * which RFC 5891 also requires, is this method's precondition, as {@link #permitted}'s. A label's length, the
     * empty label's among them, is the protocol's.
     */
    public static Optional<Violation> characterViolation(String label) {
        return IdnaDerivation.characterViolation(label);
    }

    /**
     * Whether {@code label} holds a character of Bidi_Class R, AL or AN, which makes the name it is in a bidi
     * domain name (RFC 5893 \u00A71.4), every label of which {@link #bidiViolation} then judges.
     */
    public static boolean hasRightToLeft(String label) {
        return BidiRule.hasRightToLeft(label);
    }

    /**
     * RFC 5893 \u00A72's six conditions over one label of a bidi domain name: the violation, {@code BIDI_RULE_1} to
     * {@code BIDI_RULE_6} by the condition broken, or empty. An empty label breaks rule 1, having no first character
     * to begin with, and its violation has neither index nor code point.
     * The rule applies to every label of such a name, its ASCII labels included, so {@code 1abc} is refused beside an
     * Arabic label, its first character being a European number. A caller judges the whole name first
     * ({@link #hasRightToLeft}) and applies this to each label only when the name is a bidi one.
     */
    public static Optional<Violation> bidiViolation(String label) {
        return BidiRule.violation(label);
    }

    /**
     * {@code text}'s Punycode (RFC 3492, with \u00A75's parameters), or empty where the arithmetic overflows (\u00A76.4):
     * given a U-label, the part of its A-label after the {@code xn--} prefix, which the caller adds. Basic code
     * points are copied as given, in whatever case, and {@code text} is encoded whole, so an {@code xn--} in it is
     * encoded as four more basic code points.
     *
     * <p>Text all ASCII encodes to itself and the delimiter, {@code abc} to {@code abc-}, as RFC 3492 \u00A76.3 has it.
     * That is no A-label's rest: an A-label is the form of a U-label, which holds a character beyond ASCII (RFC 5890
     * \u00A72.3.2.1), so a caller encodes only a label that does.
     */
    public static Optional<String> encodePunycode(String text) {
        return Optional.ofNullable(Punycode.encode(text));
    }

    /**
     * The text {@code encoded} decodes to, or empty where it is not Punycode: a non-basic code point before the
     * last delimiter, a character that is not a digit after it, a truncated integer, or overflow. {@code encoded} is
     * the part of an A-label after its {@code xn--} prefix, and the answer the U-label. Given the whole A-label it
     * decodes the prefix as basic code points like any other, so {@code xn--bcher-kva} answers {@code xn--b},
     * U+00CA, {@code cher}: present, and another text. Text with no delimiter is read as digits alone, so
     * {@code abc} decodes to U+0082 U+0081 U+0080.
     */
    public static Optional<String> decodePunycode(String encoded) {
        return Optional.ofNullable(Punycode.decode(encoded));
    }
}
