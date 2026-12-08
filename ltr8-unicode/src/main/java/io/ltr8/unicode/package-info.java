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
/**
 * Unicode Character Database properties and the algorithms over them, each to its Unicode standard: identifier
 * properties and profiles (UAX #31), normalization forms (UAX #15, NFKC_Casefold), and the security mechanisms of
 * UTS #39 -- identifier status, confusables, the limited contexts for joining controls and restriction levels.
 *
 * <ul>
 *   <li>{@link io.ltr8.unicode.Unicode} -- the properties and mappings of a code point or a string: UAX #31's
 *       {@code XID_Start} and {@code XID_Continue}, exactly, and {@code ID_Start} and {@code ID_Continue};
 *       {@code Default_Ignorable_Code_Point}, {@code White_Space}, {@code Pattern_White_Space}, Joining_Type and
 *       the viramas, which {@link java.lang.Character} lacks; UTS #39's limited contexts for ZWNJ and ZWJ;
 *       Normalization Form C, allocation-free on text already in it; the {@code NFKC_Casefold} mapping; and, from
 *       the Unicode version it is configured with, the JDK's or one forced, UTS #39's
 *       {@code Identifier_Status=Allowed} and {@code skeleton()}, which decides whether two strings are
 *       confusable, Script_Extensions (UAX #24), and which restriction levels' script conditions text meets.</li>
 *   <li>{@link io.ltr8.unicode.UnicodeVersion} -- the versions UTS #39's tables and Script_Extensions are carried
 *       for.</li>
 *   <li>{@link io.ltr8.unicode.JoiningType} -- the values of Joining_Type.</li>
 *   <li>{@link io.ltr8.unicode.Normalization} -- the text forms a string is judged and compared in.</li>
 *   <li>{@link io.ltr8.unicode.IdentifierProfile} -- a UAX #31 R1 identifier profile: its sets, its form, and
 *       which strings it admits.</li>
 *   <li>{@link io.ltr8.unicode.ConfusableScope} -- skeleton distinctness over a set of names.</li>
 *   <li>{@link io.ltr8.unicode.RestrictionLevel} -- UTS #39's restriction levels, which a {@code Unicode} applies
 *       to one run of text.</li>
 *   <li>{@link io.ltr8.unicode.Idna} -- IDNA2008 over a label of a domain name: RFC 5892's derived property and
 *       contextual rules, RFC 5893's Bidi rule and RFC 3492's Punycode.</li>
 *   <li>{@link io.ltr8.unicode.Violation} -- why a check refused a text: the rule broken, and the index and code
 *       point it broke at.</li>
 * </ul>
 *
 * <p><b>One Unicode version for every answer.</b> The JDK's own {@link java.lang.Character} data is read where it
 * has the property, a table carried at a newer version is read only at the code points the JDK assigns, where the
 * two versions agree, and UTS #39's two tables and Script_Extensions are carried for each version and answer from
 * the JDK's ({@link io.ltr8.unicode.Unicode#runtime()}), so a caller combining them never mixes two versions'
 * answers unless it forces one ({@link io.ltr8.unicode.Unicode#ofVersion}). The rule a restriction level applies is
 * its version's, as the tables are.
 *
 * <p><b>Data never throws; a caller's error does, at once.</b> Input that is data has an answer, and where a rule
 * cannot hold on it the answer is the refusing one: an {@code int} that is no code point has no property, and
 * empty text that a rule cannot judge is a {@link io.ltr8.unicode.Violation}. An index in bounds that is not at the
 * character a rule is about answers false. {@code null}, or a collection holding {@code null}, is a
 * {@link NullPointerException}, and an index outside the text an {@link IndexOutOfBoundsException}, each before any
 * other effect. Text not in the form a method requires is a stated precondition: the answer is unspecified, and
 * never an exception.
 *
 * <p><b>Nothing here is a policy.</b> Which profile a format names with, which form a type applies, and how
 * strictly a processor refuses look-alikes are the caller's decisions; this package states what the Unicode
 * standards say a code point or a string is, and decides what a caller's chosen profile or level admits.
 */
package io.ltr8.unicode;
