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

/**
 * UTS #39 §5.2's restriction levels, loosest last: which script combinations one run of text may contain.
 * {@link Unicode#admits} judges text by one, by the rules of that {@code Unicode}'s version, and
 * {@link Unicode#restrictionLevel} names the tightest a text meets. Both judge scripts alone: the character condition
 * levels 1 to 5 add is {@link Unicode#restrictedCharacter}'s ({@link #restrictsCharacters}), and the form of each
 * that takes an {@link IdentifierProfile} judges the level entire.
 *
 * <p><b>A level judges text alone</b>, with no set to compare against, which is what makes it the rule where
 * there is none -- one identifier judged on its own, a value, a domain name a browser shows. Where the names of a
 * closed set are known, {@link ConfusableScope} is the sharper rule: it refuses only a real collision, where a
 * level refuses every mixed-script name it does not admit.
 *
 * <p>A caller may admit combinations beyond a level's own ({@link Unicode#admits}'s {@code alsoAdmitted}), the
 * device §5.2 itself uses for Latn+Jpan and its siblings: a system that knows it is Russian admits Latin+Cyrillic
 * rather than dropping a level and losing the rule everywhere else.
 */
public enum RestrictionLevel {

    /** Every character in the ASCII range. */
    ASCII_ONLY,

    /**
     * ASCII-only, or single-script by §5.1: the characters' augmented script sets share a script, a Common or
     * Inherited character sharing every one. Han with kana shares Jpan, and from Unicode 18.0 Latin with Han shares
     * Hntl.
     */
    SINGLE_SCRIPT,

    /** Single Script, or covered by Latin+Jpan, Latin+Hanb or Latin+Kore. */
    HIGHLY_RESTRICTIVE,

    /**
     * Highly Restrictive, or covered by Latin and one other Recommended script (UAX #31 Table 5, as it stands for the
     * version) except Cyrillic and Greek.
     */
    MODERATELY_RESTRICTIVE,

    /** No script restriction. Characters must still be {@code Identifier_Status=Allowed} -- see {@link #UNRESTRICTED}. */
    MINIMALLY_RESTRICTIVE,

    /**
     * No script restriction, and characters need not be in the identifier profile either -- §5.2 is explicit that
     * this level alone drops it, which means {@link Unicode#isIdentifierAllowed} and with it the obsolete and technical
     * characters and the joiner exclusion. A caller that means "stop checking scripts" wants
     * {@link #MINIMALLY_RESTRICTIVE}; §5.2 calls this one a diagnostic tool.
     *
     * <p>On text that has no identifier profile -- an ordinary value, which is not a name -- §5.2 makes this and
     * {@code MINIMALLY_RESTRICTIVE} identical.
     */
    UNRESTRICTED;

    /** Whether this level restricts scripts at all -- levels 5 and 6 do not. */
    public boolean restrictsScripts() {
        return this != MINIMALLY_RESTRICTIVE && this != UNRESTRICTED;
    }

    /**
     * Whether \u00A75.2 also asks that every character be {@code Identifier_Status=Allowed} -- every level but 6. The
     * script conditions are {@link Unicode#admits}'s and this one is {@link Unicode#restrictedCharacter}'s.
     */
    public boolean restrictsCharacters() {
        return this != UNRESTRICTED;
    }
}
