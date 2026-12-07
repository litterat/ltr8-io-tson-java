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

import java.util.List;
import java.util.OptionalInt;

/**
 * The syntax tree of a parsed I-Regexp pattern, mirroring the productions of RFC 9485's grammar: built by
 * {@link IRegexParser}, compiled by {@link NfaProgram}. Not exported: exporting it later breaks no caller, and
 * withdrawing it would.
 * <p>A {@code position} is the code-point index in the pattern of the construct's first code point, held so that
 * {@link NfaProgram} can refuse the expansion limit at the construct that crosses it.
 */
sealed interface RegexNode {

    /** Two or more branches; {@code bars} holds the position of the {@code |} after each branch but the last. */
    record Alternation(List<RegexNode> alternatives, List<Integer> bars) implements RegexNode {
        public Alternation {
            alternatives = List.copyOf(alternatives);
            bars = List.copyOf(bars);
        }
    }

    /** A {@code branch}; an empty one matches the empty string. */
    record Sequence(List<RegexNode> pieces) implements RegexNode {
        public Sequence {
            pieces = List.copyOf(pieces);
        }
    }

    /** A quantified atom; an empty {@code max} is unbounded, and {@code position} is the quantifier's. */
    record Repeat(RegexNode atom, int min, OptionalInt max, int position) implements RegexNode {}

    record Group(RegexNode body) implements RegexNode {}

    record AnyChar(int position) implements RegexNode {}

    /** A {@code NormalChar} or a {@code SingleCharEsc}, as an atom or as a class member. */
    record Literal(int codePoint, int position) implements RegexNode, Member {}

    record CharClass(boolean negated, List<Member> members, int position) implements RegexNode {
        public CharClass {
            members = List.copyOf(members);
        }
    }

    /** {@code \p{..}}, or {@code \P{..}} when {@code complement}. */
    record CategoryEscape(RegexCategory category, boolean complement, int position) implements RegexNode, Member {}

    sealed interface Member permits Literal, ClassRange, CategoryEscape {}

    record ClassRange(int low, int high) implements Member {}
}
