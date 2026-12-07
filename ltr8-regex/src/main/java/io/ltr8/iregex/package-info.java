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
 * An implementation of I-Regexp, the interoperable regular expression format of RFC 9485: a small regular
 * expression language, chosen so that the common engines can all run a pattern alike.
 * {@link io.ltr8.iregex.IRegex#parse} checks a pattern against the RFC's grammar and compiles it, and
 * {@link io.ltr8.iregex.IRegex#matches} tests a whole input against it in time linear in the input.
 *
 * <h2>Conformance to RFC 9485</h2>
 *
 * <p><b>Every pattern is checked.</b> The RFC calls an implementation <em>checking</em> when it reports a pattern
 * that is not an I-Regexp, where a non-checking one passes the pattern to an existing engine and takes what that
 * engine makes of it, and it asks each implementation to say which it is. This one is checking: a pattern outside
 * the RFC's grammar is refused with {@link io.ltr8.iregex.IRegexSyntaxException}, never reinterpreted. Among what is
 * refused: the shorthand classes {@code \d}/{@code \w}/{@code \s}, character-class subtraction
 * ({@code [a-z-[aeiou]]}), back-references, lookaround, and Unicode block properties ({@code \p{IsGreek}}). The
 * names admitted in {@code \p{...}} and {@code \P{...}} are the Unicode general categories the grammar lists: the
 * seven one-letter groups and their two-letter subcategories, without {@code Cs}, the surrogates.
 *
 * <p><b>The format is implemented here, not translated for another engine.</b> {@code java.util.regex} is a
 * Perl-derived superset that accepts patterns I-Regexp excludes and matches shared constructs differently, so a
 * pattern passed to it could mean something other than the RFC says.
 *
 * <p><b>A match is a yes or no about the whole input.</b> The RFC defines one operation, whether a string matches a
 * pattern, with the meaning XML Schema gives its regular expressions: a pattern accepts the entire input or does
 * not, and is never searched for within it. So {@code ^} and {@code $} are ordinary literal characters, and
 * {@code .} matches any character except line feed and carriage return. A character is a Unicode scalar value, so
 * {@code .} matches one supplementary character rather than half of a surrogate pair, and an input holding a lone
 * surrogate, which is no sequence of scalar values, matches no pattern.
 *
 * <p><b>Matching runs in time linear in the input.</b> The RFC leaves out the constructs that need backtracking so
 * that this is possible, and a Thompson-NFA simulation has none: no pattern makes matching worse than linear. The
 * cost of each character is bounded by the size of the compiled automaton, which can be large, so a caller taking
 * both patterns and inputs from untrusted sources bounds the length of the input too; {@link io.ltr8.iregex.IRegex}
 * gives a measured figure.
 *
 * <p><b>A pattern that expands too far is refused.</b> A bounded quantifier such as {@code a{2,4}} repeats its atom
 * when compiled, so {@code a{0,1000000}} or the nested {@code (a{1000}){1000}} would compile to an enormous
 * automaton. The RFC allows an implementation to limit such quantifiers, and {@link io.ltr8.iregex.IRegex#parse}
 * refuses a pattern whose compiled form passes a fixed size, and one whose groups nest more than a fixed depth.
 *
 * <h3>The Unicode version is the caller's choice</h3>
 *
 * RFC 9485 has {@code \p{...}} follow the Unicode general categories and names no Unicode version. A category is
 * answered by {@link java.lang.Character#getType(int)}, so by the Unicode version of the running JDK, unless the
 * caller supplies a source of general categories through
 * {@link io.ltr8.iregex.IRegex#parse(String, java.util.function.IntUnaryOperator)}.
 *
 * <p>For a code point assigned or recategorised between two Unicode versions, two conforming implementations can
 * therefore disagree about {@code \p{L}} while both follow the RFC exactly. A caller relying on category
 * membership at the edge of a recent Unicode release supplies the table of the version it means.
 */
package io.ltr8.iregex;
