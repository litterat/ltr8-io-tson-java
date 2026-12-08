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

import java.util.Objects;

/**
 * Why a check refused a text: the rule it broke, and where. {@link IdentifierProfile#violation},
 * {@link Unicode#restrictedCharacter}, {@link Idna#characterViolation} and {@link Idna#bidiViolation} return one for
 * text they refuse, and {@link IdentifierProfile.Builder#incoherence} one for each thing wrong with a profile.
 *
 * <p>{@code rule}, {@code index} and {@code codePoint} are the contract a caller routes on; {@code message} is not.
 *
 * @param rule      the rule broken
 * @param index     the {@code String} (UTF-16) index of the offending character in the text judged, or -1 where the
 *                  refusal has no place
 * @param codePoint the offending code point, or -1 where the refusal has none
 * @param message   the refusal in English, for a person: its words may change, and it is not a format to parse
 */
public record Violation(Rule rule, int index, int codePoint, String message) {

    public Violation {
        Objects.requireNonNull(rule, "rule");
        Objects.requireNonNull(message, "message");
    }

    /** The reasons a check refuses. */
    public enum Rule {

        /** The text is empty, and an identifier has a Start character. */
        EMPTY,

        /** The text is not in the normalization form its profile requires. */
        NOT_NORMALIZED,

        /** The first character is not in the profile's Start set. */
        NOT_START_CHARACTER,

        /** A ZWNJ or ZWJ stands outside the contexts UTS #39 §3.1.1.1 permits it in. */
        JOINER_OUT_OF_CONTEXT,

        /** A medial character follows another medial character. */
        MEDIAL_AFTER_MEDIAL,

        /** A character is in none of the profile's Start, Continue and medial sets. */
        NOT_IDENTIFIER_CHARACTER,

        /** The last character is medial. */
        MEDIAL_AT_END,

        /** A character is not {@code Identifier_Status=Allowed} (UTS #39 §3.1) and its profile did not add it. */
        RESTRICTED_CHARACTER,

        /** A character's RFC 5892 property is {@code DISALLOWED}, so no U-label may hold it. */
        DISALLOWED_CHARACTER,

        /** A character is {@code UNASSIGNED} in the JDK's Unicode version, so no U-label may hold it yet. */
        UNASSIGNED_CHARACTER,

        /** A {@code CONTEXTJ} or {@code CONTEXTO} character stands where RFC 5892 Appendix A's rule for it fails. */
        CHARACTER_OUT_OF_CONTEXT,

        /** RFC 5893 §2 rule 1: the label is empty, or its first character is not of Bidi_Class L, R or AL. */
        BIDI_RULE_1,

        /** RFC 5893 §2 rule 2: a right-to-left label holds a character of a Bidi_Class it may not. */
        BIDI_RULE_2,

        /** RFC 5893 §2 rule 3: a right-to-left label ends, before any NSM, in other than R, AL, EN or AN. */
        BIDI_RULE_3,

        /** RFC 5893 §2 rule 4: a right-to-left label holds both EN and AN. */
        BIDI_RULE_4,

        /** RFC 5893 §2 rule 5: a left-to-right label holds a character of a Bidi_Class it may not. */
        BIDI_RULE_5,

        /** RFC 5893 §2 rule 6: a left-to-right label ends, before any NSM, in other than L or EN. */
        BIDI_RULE_6,

        /** A profile's Start set is empty, so it admits no text. */
        EMPTY_START_SET,

        /** A profile's medial character is also Start or Continue. */
        MEDIAL_ALSO_START_OR_CONTINUE,

        /** A profile adds a character that renders as nothing, or as a character it is not. */
        INVISIBLE_ADDITION
    }
}
