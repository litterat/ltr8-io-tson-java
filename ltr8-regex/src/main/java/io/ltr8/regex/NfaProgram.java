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

import io.ltr8.regex.RegexNode.Alternation;
import io.ltr8.regex.RegexNode.AnyChar;
import io.ltr8.regex.RegexNode.CategoryEscape;
import io.ltr8.regex.RegexNode.CharClass;
import io.ltr8.regex.RegexNode.ClassRange;
import io.ltr8.regex.RegexNode.Group;
import io.ltr8.regex.RegexNode.Literal;
import io.ltr8.regex.RegexNode.Member;
import io.ltr8.regex.RegexNode.Repeat;
import io.ltr8.regex.RegexNode.Sequence;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;

/**
 * A {@link RegexNode} AST compiled to a Thompson NFA and matched by a Pike-VM simulation -- a set of active
 * threads advanced in lockstep over the input, so matching is <b>O(input × program)</b> with no backtracking
 * and hence no catastrophic-backtracking (ReDoS) blow-up. This is the payoff of I-Regexp being a true regular
 * language (no back-references or lookaround): a pattern like {@code (a+)+b} that hangs a backtracking engine
 * runs in linear time here.
 *
 * <p>Matching is <b>full-match</b> (the whole input must be consumed reaching an accepting state), the one
 * operation RFC 9485 defines. Code-point addressed throughout.
 * <p>A bounded quantifier is compiled by copying its atom, so a program's size is judged from the tree before it is
 * built ({@link #size}), and a pattern over {@link #MAX_INSTRUCTIONS} is refused as a syntax error at the construct
 * that crosses the limit. {@link #size} and {@link Builder} must count alike, which {@link #compile} checks.
 */
final class NfaProgram {

    // Opcodes. CONSUME advances one input code point if its predicate holds (implicit fall-through to pc+1);
    // SPLIT/JUMP are epsilon transitions; MATCH accepts.
    private static final int CONSUME = 0;
    private static final int SPLIT = 1;
    private static final int JUMP = 2;
    private static final int MATCH = 3;

    /** Counts every instruction, the final {@code MATCH} included. */
    static final int MAX_INSTRUCTIONS = 200_000;

    private final int[] op;
    private final IntPredicate[] consume; // non-null only for CONSUME
    private final int[] x;
    private final int[] y;

    private NfaProgram(int[] op, IntPredicate[] consume, int[] x, int[] y) {
        this.op = op;
        this.consume = consume;
        this.x = x;
        this.y = y;
    }

    /**
     * @throws IRegexSyntaxException if the program would exceed {@link #MAX_INSTRUCTIONS}, at the position
     *         {@link #crossing} names
     */
    static NfaProgram compile(RegexNode tree, String pattern, IntUnaryOperator generalCategory) {
        long size = size(tree) + 1;
        if (size > MAX_INSTRUCTIONS) {
            throw new IRegexSyntaxException("pattern expands to too many states to compile", pattern,
                    crossing(tree, MAX_INSTRUCTIONS - 1));
        }
        Builder builder = new Builder(generalCategory);
        builder.node(tree);
        builder.emit(new Inst(MATCH, null));
        int n = builder.prog.size();
        if (n != size) {
            throw new IllegalStateException("built " + n + " instructions for \"" + pattern + "\", sized " + size);
        }
        int[] op = new int[n];
        IntPredicate[] consume = new IntPredicate[n];
        int[] x = new int[n];
        int[] y = new int[n];
        for (int i = 0; i < n; i++) {
            Inst inst = builder.prog.get(i);
            op[i] = inst.op;
            consume[i] = inst.consume;
            x[i] = inst.x;
            y[i] = inst.y;
        }
        return new NfaProgram(op, consume, x, y);
    }

    /** Whether the whole of {@code input} matches; never, where it holds a lone surrogate. */
    boolean matches(CharSequence input) {
        int n = op.length;
        int[] seen = new int[n];
        IntBag current = new IntBag(n);
        IntBag next = new IntBag(n);
        IntBag stack = new IntBag(n);
        int gen = 1;
        addThreads(current, 0, seen, gen, stack);
        int length = input.length();
        int i = 0;
        while (i < length) {
            // Decoded here rather than by codePoints(), which yields a lone surrogate as a code point: RFC 9485
            // matches scalar values, and a category source is never asked about a surrogate.
            char unit = input.charAt(i++);
            int ch = unit;
            if (Character.isSurrogate(unit)) {
                char low = i < length ? input.charAt(i) : 0;
                if (!Character.isHighSurrogate(unit) || !Character.isLowSurrogate(low)) {
                    return false;
                }
                ch = Character.toCodePoint(unit, low);
                i++;
            }
            if (current.isEmpty()) {
                return false; // no live threads and input remains -- cannot full-match
            }
            gen++;
            for (int k = 0; k < current.size(); k++) {
                int pc = current.get(k);
                if (op[pc] == CONSUME && consume[pc].test(ch)) {
                    addThreads(next, pc + 1, seen, gen, stack);
                }
            }
            IntBag swap = current;
            current = next;
            next = swap;
            next.clear();
        }
        for (int k = 0; k < current.size(); k++) {
            if (op[current.get(k)] == MATCH) {
                return true;
            }
        }
        return false;
    }

    /** Adds a thread and its epsilon-closure to {@code list}, deduped by {@code seen}/{@code gen}. */
    private void addThreads(IntBag list, int start, int[] seen, int gen, IntBag stack) {
        stack.clear();
        stack.add(start);
        while (!stack.isEmpty()) {
            int pc = stack.removeLast();
            if (seen[pc] == gen) {
                continue;
            }
            seen[pc] = gen;
            switch (op[pc]) {
                case JUMP -> stack.add(x[pc]);
                case SPLIT -> {
                    stack.add(x[pc]);
                    stack.add(y[pc]);
                }
                default -> list.add(pc); // CONSUME or MATCH -- a stopping instruction
            }
        }
    }

    // ── Size, judged before construction ──────────────────────────────────────

    /**
     * The instructions {@link Builder} emits for {@code node}, capped at {@link #MAX_INSTRUCTIONS} {@code + 1} so that
     * nested repeats cannot overflow.
     */
    static long size(RegexNode node) {
        long size = switch (node) {
            case Literal ignored -> 1;
            case AnyChar ignored -> 1;
            case CategoryEscape ignored -> 1;
            case CharClass ignored -> 1;
            case Group group -> size(group.body());
            case Sequence seq -> seq.pieces().stream().mapToLong(NfaProgram::size).sum();
            case Alternation alt -> alt.alternatives().stream().mapToLong(NfaProgram::size).sum()
                    + 2L * (alt.alternatives().size() - 1);
            case Repeat rep -> {
                long atom = size(rep.atom());
                long optional = rep.max().isEmpty() ? atom + 2 : (rep.max().getAsInt() - rep.min()) * (atom + 1);
                yield rep.min() * atom + optional;
            }
        };
        return Math.min(size, MAX_INSTRUCTIONS + 1L);
    }

    /**
     * The position of the construct during whose emission the program passes {@code budget} instructions, walking
     * in {@link Builder}'s order: the quantifier when the excess comes from a copy of its atom after the first or
     * from its own {@code SPLIT}s and {@code JUMP}s, the {@code |} after a branch for that branch's {@code SPLIT}
     * and {@code JUMP}, and otherwise the atom or class itself. Requires {@code size(node) > budget}.
     */
    private static int crossing(RegexNode node, long budget) {
        switch (node) {
            case Literal lit -> {
                return lit.position();
            }
            case AnyChar any -> {
                return any.position();
            }
            case CategoryEscape cat -> {
                return cat.position();
            }
            case CharClass cc -> {
                return cc.position();
            }
            case Group group -> {
                return crossing(group.body(), budget);
            }
            case Sequence seq -> {
                for (RegexNode piece : seq.pieces()) {
                    long size = size(piece);
                    if (size > budget) {
                        return crossing(piece, budget);
                    }
                    budget -= size;
                }
            }
            case Alternation alt -> {
                List<RegexNode> branches = alt.alternatives();
                for (int i = 0; i < branches.size(); i++) {
                    boolean last = i == branches.size() - 1;
                    if (!last && budget-- == 0) {
                        return alt.bars().get(i);
                    }
                    long size = size(branches.get(i));
                    if (size > budget) {
                        return crossing(branches.get(i), budget);
                    }
                    budget -= size;
                    if (!last && budget-- == 0) {
                        return alt.bars().get(i);
                    }
                }
            }
            case Repeat rep -> {
                // The first copy is the atom's own: a crossing inside it is the atom's. Every later copy, and every
                // SPLIT and JUMP, is the quantifier's.
                long first = rep.min() > 0 ? budget : budget - 1;
                if (first >= 0 && size(rep.atom()) > first) {
                    return crossing(rep.atom(), first);
                }
                return rep.position();
            }
        }
        throw new IllegalStateException("no construct of " + node + " crosses " + budget);
    }

    // ── Thompson construction ─────────────────────────────────────────────────

    private static final class Builder {

        private final List<Inst> prog = new ArrayList<>();
        private final IntUnaryOperator generalCategory;

        Builder(IntUnaryOperator generalCategory) {
            this.generalCategory = generalCategory;
        }

        int emit(Inst inst) {
            if (prog.size() >= MAX_INSTRUCTIONS) {
                throw new IllegalStateException("a program sized within the limit grew past it");
            }
            prog.add(inst);
            return prog.size() - 1;
        }

        void node(RegexNode node) {
            switch (node) {
                case Literal lit -> emit(new Inst(CONSUME, cp -> cp == lit.codePoint()));
                case AnyChar ignored -> emit(new Inst(CONSUME, cp -> cp != '\n' && cp != '\r'));
                case CategoryEscape cat -> emit(new Inst(CONSUME, categoryPredicate(cat, generalCategory)));
                case CharClass cc -> emit(new Inst(CONSUME, charClassPredicate(cc, generalCategory)));
                case Group group -> node(group.body());
                case Sequence seq -> seq.pieces().forEach(this::node);
                case Alternation alt -> alternation(alt.alternatives());
                case Repeat rep -> repeat(rep);
            }
        }

        /** {@code a|b|c}: each non-final branch guarded by a SPLIT, each branch jumping to a shared end. */
        private void alternation(List<RegexNode> alternatives) {
            List<Integer> jumpsToEnd = new ArrayList<>();
            for (int i = 0; i < alternatives.size(); i++) {
                boolean last = i == alternatives.size() - 1;
                int split = last ? -1 : emit(new Inst(SPLIT, null));
                if (!last) {
                    prog.get(split).x = prog.size(); // branch body starts next
                }
                node(alternatives.get(i));
                if (!last) {
                    jumpsToEnd.add(emit(new Inst(JUMP, null)));
                    prog.get(split).y = prog.size(); // the "try the next branch" path
                }
            }
            int end = prog.size();
            for (int jump : jumpsToEnd) {
                prog.get(jump).x = end;
            }
        }

        private void repeat(Repeat rep) {
            for (int i = 0; i < rep.min(); i++) {
                node(rep.atom());
            }
            if (rep.max().isEmpty()) {
                star(rep.atom());
            } else {
                optional(rep.atom(), rep.max().getAsInt() - rep.min());
            }
        }

        /** {@code atom*}: {@code L: split BODY, END; BODY: <atom>; jmp L; END:} */
        private void star(RegexNode atom) {
            int split = emit(new Inst(SPLIT, null));
            prog.get(split).x = prog.size();
            node(atom);
            int jump = emit(new Inst(JUMP, null));
            prog.get(jump).x = split;
            prog.get(split).y = prog.size();
        }

        /** {@code count} optional copies of {@code atom}, each SPLIT skipping to a shared end ({@code {n,m}}). */
        private void optional(RegexNode atom, int count) {
            List<Integer> splits = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int split = emit(new Inst(SPLIT, null));
                splits.add(split);
                prog.get(split).x = prog.size();
                node(atom);
            }
            int end = prog.size();
            for (int split : splits) {
                prog.get(split).y = end;
            }
        }
    }

    // ── Predicates ─────────────────────────────────────────────────────────────

    private static IntPredicate categoryPredicate(CategoryEscape cat, IntUnaryOperator generalCategory) {
        IntPredicate base = cp -> UnicodeCategories.matches(cat.category(), cp, generalCategory);
        return cat.complement() ? base.negate() : base;
    }

    private static IntPredicate charClassPredicate(CharClass cc, IntUnaryOperator generalCategory) {
        IntPredicate union = cp -> false;
        for (Member member : cc.members()) {
            union = union.or(memberPredicate(member, generalCategory));
        }
        return cc.negated() ? union.negate() : union;
    }

    private static IntPredicate memberPredicate(Member member, IntUnaryOperator generalCategory) {
        return switch (member) {
            case Literal lit -> cp -> cp == lit.codePoint();
            case ClassRange range -> cp -> cp >= range.low() && cp <= range.high();
            case CategoryEscape cat -> categoryPredicate(cat, generalCategory);
        };
    }

    // ── Small helpers ──────────────────────────────────────────────────────────

    /** A mutable instruction during construction; targets {@code x}/{@code y} are patched as forward refs resolve. */
    private static final class Inst {
        final int op;
        final IntPredicate consume;
        int x = -1;
        int y = -1;

        Inst(int op, IntPredicate consume) {
            this.op = op;
            this.consume = consume;
        }
    }

    /**
     * An int list as long as the program, used both as a thread list and (LIFO) as the closure stack -- no boxing.
     * Neither outgrows the program: an instruction joins a step's thread list at most once, and in a closure only a
     * {@code SPLIT} first reached leaves the stack deeper than before, by one, so it never holds more than one entry
     * beyond the program's {@code SPLIT}s, and the program ends with a {@code MATCH}.
     */
    private static final class IntBag {
        private final int[] a;
        private int size;

        IntBag(int capacity) {
            a = new int[capacity];
        }

        void add(int value) {
            a[size++] = value;
        }

        int get(int i) {
            return a[i];
        }

        int removeLast() {
            return a[--size];
        }

        int size() {
            return size;
        }

        boolean isEmpty() {
            return size == 0;
        }

        void clear() {
            size = 0;
        }
    }
}
