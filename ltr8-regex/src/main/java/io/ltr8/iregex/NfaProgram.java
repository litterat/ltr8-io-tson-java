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

import io.ltr8.iregex.RegexNode.Alternation;
import io.ltr8.iregex.RegexNode.AnyChar;
import io.ltr8.iregex.RegexNode.CategoryEscape;
import io.ltr8.iregex.RegexNode.CharClass;
import io.ltr8.iregex.RegexNode.Group;
import io.ltr8.iregex.RegexNode.Literal;
import io.ltr8.iregex.RegexNode.Repeat;
import io.ltr8.iregex.RegexNode.Sequence;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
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
 * built ({@link Sizes}), and a pattern over {@link #MAX_INSTRUCTIONS} is refused as a syntax error at the construct
 * that crosses the limit. {@link Sizes} and {@link Builder} must count alike, which {@link #compile} checks.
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

    private static final IntPredicate ANY_CHAR = cp -> cp != '\n' && cp != '\r';

    private final int[] op;
    private final IntPredicate[] consume; // non-null only for CONSUME
    private final int[] x;
    private final int[] y;
    /** Null where {@link Bits#of} declines the program. */
    private final Bits bits;

    private NfaProgram(int[] op, IntPredicate[] consume, int[] x, int[] y) {
        this.op = op;
        this.consume = consume;
        this.x = x;
        this.y = y;
        this.bits = Bits.of(this);
    }

    /**
     * @throws IRegexSyntaxException if the program would exceed {@link #MAX_INSTRUCTIONS}, at the position
     *         {@link Sizes#crossing} names
     */
    static NfaProgram compile(RegexNode tree, String pattern, IntUnaryOperator generalCategory) {
        long size = Sizes.ofRoot().of(tree) + 1;
        if (size > MAX_INSTRUCTIONS) {
            throw new IRegexSyntaxException("pattern expands to too many states to compile", pattern,
                    Sizes.remembered().crossing(tree, MAX_INSTRUCTIONS - 1));
        }
        Builder builder = new Builder((int) size, generalCategory);
        builder.build(tree);
        builder.emit(MATCH, null);
        if (builder.length != size) {
            throw new IllegalStateException("built " + builder.length + " instructions, sized " + size);
        }
        return new NfaProgram(builder.op, builder.consume, builder.x, builder.y);
    }

    /** The instructions {@link Builder} emits for {@code node}, capped at {@link #MAX_INSTRUCTIONS} {@code + 1}. */
    static long size(RegexNode node) {
        return Sizes.ofRoot().of(node);
    }

    /** Whether the whole of {@code input} matches; never, where it holds a lone surrogate. */
    boolean matches(CharSequence input) {
        if (bits != null) {
            return bits.matches(input);
        }
        int n = op.length;
        // One allocation: the seen marks, then the two thread lists, then the closure stack, each as long as the
        // program, which none outgrows (see addThreads).
        int[] work = new int[4 * n];
        int current = n;
        int next = 2 * n;
        int gen = 1;
        int currentSize = addThreads(work, current, 0, 0, gen);
        int length = input.length();
        int i = 0;
        while (i < length) {
            int ch = scalarAt(input, i);
            if (ch < 0) {
                return false;
            }
            i += Character.charCount(ch);
            if (currentSize == 0) {
                return false; // no live threads and input remains -- cannot full-match
            }
            gen++;
            int nextSize = 0;
            for (int k = 0; k < currentSize; k++) {
                int pc = work[current + k];
                if (op[pc] == CONSUME && consume[pc].test(ch)) {
                    nextSize = addThreads(work, next, nextSize, pc + 1, gen);
                }
            }
            int swap = current;
            current = next;
            next = swap;
            currentSize = nextSize;
        }
        for (int k = 0; k < currentSize; k++) {
            if (op[work[current + k]] == MATCH) {
                return true;
            }
        }
        return false;
    }

    /**
     * Adds a thread and its epsilon-closure to the list at {@code list} in {@code work}, holding {@code size}, deduped
     * by the marks at the front of {@code work}; returns the list's new size. Neither a list nor the stack outgrows
     * the program: an instruction joins a step's list at most once, and in a closure only a {@code SPLIT} first
     * reached leaves the stack deeper than before, by one, so it never holds more than one entry beyond the
     * program's {@code SPLIT}s, and the program ends with a {@code MATCH}.
     */
    private int addThreads(int[] work, int list, int size, int start, int gen) {
        int bottom = 3 * op.length;
        int top = bottom;
        work[top++] = start;
        while (top > bottom) {
            int pc = work[--top];
            if (work[pc] == gen) {
                continue;
            }
            work[pc] = gen;
            switch (op[pc]) {
                case JUMP -> work[top++] = x[pc];
                case SPLIT -> {
                    work[top++] = x[pc];
                    work[top++] = y[pc];
                }
                default -> work[list + size++] = pc; // CONSUME or MATCH -- a stopping instruction
            }
        }
        return size;
    }

    /**
     * The code point at {@code i}, or -1 where a lone surrogate stands: RFC 9485 matches scalar values, and a category
     * source is never asked about a surrogate.
     */
    private static int scalarAt(CharSequence input, int i) {
        int ch = Character.codePointAt(input, i);
        return ch >= Character.MIN_SURROGATE && ch <= Character.MAX_SURROGATE ? -1 : ch;
    }

    /**
     * A program of at most 256 stopping instructions ({@code CONSUME} and {@code MATCH}) matched as sets of them, one
     * bit each in up to four words, with every epsilon closure taken once, when the program is built: a step is a
     * test of each live thread and the union of the closures of those that pass. A match of one word allocates
     * nothing, and of more, one array of two sets. It asks each predicate exactly what the thread lists would ask,
     * the live threads being the same set.
     */
    private static final class Bits {

        private static final int MAX_WORDS = 4;
        private static final int MAX_PROGRAM = 1024;

        private final int words;
        private final long[] start;
        private final int accept;
        /** By bit, {@link #words} each: the closure after the {@code CONSUME}; the {@code MATCH}'s is unused. */
        private final long[] follow;
        private final IntPredicate[] tests;

        private Bits(int words, long[] start, int accept, long[] follow, IntPredicate[] tests) {
            this.words = words;
            this.start = start;
            this.accept = accept;
            this.follow = follow;
            this.tests = tests;
        }

        static Bits of(NfaProgram program) {
            int[] op = program.op;
            int n = op.length;
            // Each closure is a walk of up to the whole program, so a long program of few stopping instructions
            // would make building cost their product.
            if (n > MAX_PROGRAM) {
                return null;
            }
            int[] bit = new int[n];
            int m = 0;
            for (int pc = 0; pc < n; pc++) {
                if (op[pc] == CONSUME || op[pc] == MATCH) {
                    if (m == MAX_WORDS * Long.SIZE) {
                        return null;
                    }
                    bit[pc] = m++;
                }
            }
            int words = (m + Long.SIZE - 1) / Long.SIZE;
            long[] follow = new long[m * words];
            IntPredicate[] tests = new IntPredicate[m];
            int[] work = new int[4 * n];
            int gen = 1;
            for (int pc = 0; pc < n; pc++) {
                if (op[pc] == CONSUME) {
                    tests[bit[pc]] = program.consume[pc];
                    closure(program, pc + 1, bit, work, gen++, follow, bit[pc] * words);
                }
            }
            long[] start = new long[words];
            closure(program, 0, bit, work, gen, start, 0);
            return new Bits(words, start, bit[n - 1], follow, tests);
        }

        private static void closure(NfaProgram program, int pc, int[] bit, int[] work, int gen, long[] into, int at) {
            int list = program.op.length;
            int size = program.addThreads(work, list, 0, pc, gen);
            for (int k = 0; k < size; k++) {
                int b = bit[work[list + k]];
                into[at + b / Long.SIZE] |= 1L << b;
            }
        }

        boolean matches(CharSequence input) {
            return words == 1 ? matchesOneWord(input) : matchesWords(input);
        }

        private boolean matchesWords(CharSequence input) {
            long[] sets = new long[2 * words];
            System.arraycopy(start, 0, sets, 0, words);
            int current = 0;
            int next = words;
            int length = input.length();
            int i = 0;
            while (i < length) {
                int ch = scalarAt(input, i);
                if (ch < 0) {
                    return false;
                }
                i += Character.charCount(ch);
                boolean live = false;
                for (int w = 0; w < words; w++) {
                    live |= sets[current + w] != 0;
                    sets[next + w] = 0;
                }
                if (!live) {
                    return false;
                }
                for (int w = 0; w < words; w++) {
                    for (long rest = sets[current + w]; rest != 0; rest &= rest - 1) {
                        int b = w * Long.SIZE + Long.numberOfTrailingZeros(rest);
                        if (b != accept && tests[b].test(ch)) {
                            for (int v = 0, f = b * words; v < words; v++) {
                                sets[next + v] |= follow[f + v];
                            }
                        }
                    }
                }
                int swap = current;
                current = next;
                next = swap;
            }
            return (sets[current + accept / Long.SIZE] & 1L << accept) != 0;
        }

        private boolean matchesOneWord(CharSequence input) {
            long accept = 1L << this.accept;
            long current = start[0];
            int length = input.length();
            int i = 0;
            while (i < length) {
                int ch = scalarAt(input, i);
                if (ch < 0) {
                    return false;
                }
                i += Character.charCount(ch);
                if (current == 0) {
                    return false;
                }
                long next = 0;
                for (long live = current & ~accept; live != 0; live &= live - 1) {
                    int b = Long.numberOfTrailingZeros(live);
                    if (tests[b].test(ch)) {
                        next |= follow[b];
                    }
                }
                current = next;
            }
            return (current & accept) != 0;
        }
    }

    // ── Size, judged before construction ──────────────────────────────────────

    /**
     * The instructions {@link Builder} emits for each node, capped at {@link #MAX_INSTRUCTIONS} {@code + 1} so that
     * nested repeats cannot overflow, summed on a stack of its own. Only a refused pattern needs the size of any node
     * but the root, for {@link #crossing}, so only then are sizes remembered, by identity, the tree's records being
     * equal by value.
     */
    private static final class Sizes {

        private final Map<RegexNode, Long> known;

        private Sizes(Map<RegexNode, Long> known) {
            this.known = known;
        }

        static Sizes ofRoot() {
            return new Sizes(null);
        }

        static Sizes remembered() {
            return new Sizes(new IdentityHashMap<>());
        }

        long of(RegexNode root) {
            Long size = remembered(root);
            if (size != null) {
                return size;
            }
            Deque<Sum> sums = new ArrayDeque<>();
            sums.push(new Sum(root));
            while (true) {
                Sum sum = sums.peek();
                if (sum.next < sum.children.size()) {
                    RegexNode child = sum.children.get(sum.next++);
                    Long childSize = remembered(child);
                    if (childSize != null) {
                        sum.total += childSize;
                    } else {
                        sums.push(new Sum(child));
                    }
                    continue;
                }
                sums.pop();
                long total = Math.min(sum.size(), MAX_INSTRUCTIONS + 1L);
                if (known != null) {
                    known.put(sum.node, total);
                }
                if (sums.isEmpty()) {
                    return total;
                }
                sums.peek().total += total;
            }
        }

        /** A leaf's size, or a compound node's when remembered; otherwise null. */
        private Long remembered(RegexNode node) {
            if (node instanceof Literal || node instanceof AnyChar || node instanceof CategoryEscape
                    || node instanceof CharClass) {
                return 1L;
            }
            return known == null ? null : known.get(node);
        }

        /** A compound node being sized: the children summed so far. */
        private static final class Sum {

            final RegexNode node;
            final List<RegexNode> children;
            int next;
            long total;

            Sum(RegexNode node) {
                this.node = node;
                this.children = switch (node) {
                    case Group group -> List.of(group.body());
                    case Sequence seq -> seq.pieces();
                    case Alternation alt -> alt.alternatives();
                    case Repeat rep -> List.of(rep.atom());
                    case Literal ignored -> throw new IllegalStateException("a literal is sized without a sum");
                    case AnyChar ignored -> throw new IllegalStateException("'.' is sized without a sum");
                    case CategoryEscape ignored -> throw new IllegalStateException("a category is sized without a sum");
                    case CharClass ignored -> throw new IllegalStateException("a class is sized without a sum");
                };
            }

            /** The node's size from its children's, uncapped. */
            long size() {
                return switch (node) {
                    case Alternation alt -> total + 2L * (alt.alternatives().size() - 1);
                    case Repeat rep -> rep.min() * total + (rep.max().isEmpty()
                            ? total + 2
                            : (rep.max().getAsInt() - rep.min()) * (total + 1));
                    default -> total;
                };
            }
        }

        /**
         * The position of the construct during whose emission the program passes {@code budget} instructions,
         * walking in {@link Builder}'s order: the quantifier when the excess comes from a copy of its atom after the
         * first or from its own {@code SPLIT}s and {@code JUMP}s, the {@code |} after a branch for that branch's
         * {@code SPLIT} and {@code JUMP}, and otherwise the atom or class itself. Requires {@code of(root) > budget},
         * and so descends into one child at most at each node.
         */
        int crossing(RegexNode root, long budget) {
            RegexNode node = root;
            while (true) {
                RegexNode into = null;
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
                    case Group group -> into = group.body();
                    case Sequence seq -> {
                        for (RegexNode piece : seq.pieces()) {
                            long size = of(piece);
                            if (size > budget) {
                                into = piece;
                                break;
                            }
                            budget -= size;
                        }
                    }
                    case Alternation alt -> {
                        List<RegexNode> branches = alt.alternatives();
                        for (int i = 0; i < branches.size() && into == null; i++) {
                            boolean last = i == branches.size() - 1;
                            if (!last && budget-- == 0) {
                                return alt.bars().get(i);
                            }
                            long size = of(branches.get(i));
                            if (size > budget) {
                                into = branches.get(i);
                            } else {
                                budget -= size;
                                if (!last && budget-- == 0) {
                                    return alt.bars().get(i);
                                }
                            }
                        }
                    }
                    case Repeat rep -> {
                        // The first copy is the atom's own: a crossing inside it is the atom's. Every later copy, and
                        // every SPLIT and JUMP, is the quantifier's.
                        long first = rep.min() > 0 ? budget : budget - 1;
                        if (first < 0 || of(rep.atom()) <= first) {
                            return rep.position();
                        }
                        into = rep.atom();
                        budget = first;
                    }
                }
                if (into == null) {
                    throw new IllegalStateException("no construct crosses " + budget);
                }
                node = into;
            }
        }
    }

    // ── Thompson construction ─────────────────────────────────────────────────

    /**
     * Emits into arrays of the size judged, walking the tree on a stack of its own. Each node is walked once: the
     * first copy of a repeated atom is emitted by walking it and every later one is the first's instructions moved,
     * which shares the first's predicates and makes the work of a copy that of the instructions it adds.
     */
    private static final class Builder {

        private final int[] op;
        private final IntPredicate[] consume;
        private final int[] x;
        private final int[] y;
        private final IntUnaryOperator generalCategory;
        private int length;

        Builder(int capacity, IntUnaryOperator generalCategory) {
            this.op = new int[capacity];
            this.consume = new IntPredicate[capacity];
            this.x = new int[capacity];
            this.y = new int[capacity];
            this.generalCategory = generalCategory;
        }

        int emit(int opcode, IntPredicate test) {
            if (length == op.length) {
                throw new IllegalStateException("a program sized within the limit grew past it");
            }
            op[length] = opcode;
            consume[length] = test;
            x[length] = -1;
            y[length] = -1;
            return length++;
        }

        void build(RegexNode root) {
            Deque<Step> steps = new ArrayDeque<>();
            steps.push(new Step(root));
            while (!steps.isEmpty()) {
                RegexNode child = next(steps.peek());
                if (child == null) {
                    steps.pop();
                } else {
                    steps.push(new Step(child));
                }
            }
        }

        /** Emits what {@code step}'s node emits before its next child, and returns that child, or null when done. */
        private RegexNode next(Step step) {
            switch (step.node) {
                case Literal lit -> {
                    int codePoint = lit.codePoint();
                    emit(CONSUME, cp -> cp == codePoint);
                    return null;
                }
                case AnyChar ignored -> {
                    emit(CONSUME, ANY_CHAR);
                    return null;
                }
                case CategoryEscape cat -> {
                    emit(CONSUME, CodePointSet.of(cat, generalCategory));
                    return null;
                }
                case CharClass cc -> {
                    emit(CONSUME, CodePointSet.of(cc, generalCategory));
                    return null;
                }
                case Group group -> {
                    return step.phase++ == 0 ? group.body() : null;
                }
                case Sequence seq -> {
                    return step.phase < seq.pieces().size() ? seq.pieces().get(step.phase++) : null;
                }
                case Alternation alt -> {
                    return alternation(step, alt.alternatives());
                }
                case Repeat rep -> {
                    return repeat(step, rep);
                }
            }
        }

        /**
         * {@code a|b|c}: each non-final branch guarded by a SPLIT, each branch jumping to a shared end. The phase is
         * the number of branches begun.
         */
        private RegexNode alternation(Step step, List<RegexNode> branches) {
            int last = branches.size() - 1;
            if (step.phase == 0) {
                step.jumps = new int[last];
            } else if (step.phase <= last) {
                step.jumps[step.phase - 1] = emit(JUMP, null);
                y[step.mark] = length; // the "try the next branch" path
            }
            if (step.phase <= last) {
                if (step.phase < last) {
                    step.mark = emit(SPLIT, null);
                    x[step.mark] = length; // branch body starts next
                }
                return branches.get(step.phase++);
            }
            for (int jump : step.jumps) {
                x[jump] = length;
            }
            return null;
        }

        private static final int BEGIN = 0;
        private static final int MIN_WALKED = 1;
        private static final int TAIL = 2;
        private static final int STAR_WALKED = 3;
        private static final int STAR_END = 4;
        private static final int OPTIONAL_WALKED = 5;
        private static final int OPTIONAL_REST = 6;

        /**
         * {@code min} copies of the atom, then for {@code atom*} {@code L: split BODY, END; BODY: <atom>; jmp L; END:}
         * or for {@code {n,m}} {@code m - n} optional copies, each behind a SPLIT skipping to a shared end. The atom
         * is walked for its first copy, wherever that falls, and every other copy is {@link #copy}.
         */
        private RegexNode repeat(Step step, Repeat rep) {
            while (true) {
                switch (step.phase) {
                    case BEGIN -> {
                        if (rep.min() > 0) {
                            step.start = length;
                            step.phase = MIN_WALKED;
                            return rep.atom();
                        }
                        step.phase = TAIL;
                    }
                    case MIN_WALKED -> {
                        step.end = length;
                        // An atom that compiles to nothing has nothing to copy, however large the quantity.
                        for (int i = 1; i < rep.min() && step.end > step.start; i++) {
                            copy(step);
                        }
                        step.phase = TAIL;
                    }
                    case TAIL -> {
                        if (rep.max().isPresent() && rep.max().getAsInt() == rep.min()) {
                            return null;
                        }
                        step.mark = emit(SPLIT, null);
                        x[step.mark] = length;
                        boolean star = rep.max().isEmpty();
                        if (step.start < 0) {
                            step.start = length;
                            step.phase = star ? STAR_WALKED : OPTIONAL_WALKED;
                            return rep.atom();
                        }
                        copy(step);
                        step.phase = star ? STAR_END : OPTIONAL_REST;
                    }
                    case STAR_WALKED -> {
                        step.end = length;
                        step.phase = STAR_END;
                    }
                    case STAR_END -> {
                        int jump = emit(JUMP, null);
                        x[jump] = step.mark;
                        y[step.mark] = length;
                        return null;
                    }
                    case OPTIONAL_WALKED -> {
                        step.end = length;
                        step.phase = OPTIONAL_REST;
                    }
                    case OPTIONAL_REST -> {
                        int count = rep.max().getAsInt() - rep.min();
                        for (int i = 1; i < count; i++) {
                            int split = emit(SPLIT, null);
                            x[split] = length;
                            copy(step);
                        }
                        // Every copy is as long as the first, so the SPLITs stand at a fixed stride.
                        int stride = step.end - step.start + 1;
                        for (int split = step.mark; split < length; split += stride) {
                            y[split] = length;
                        }
                        return null;
                    }
                    default -> throw new IllegalStateException("no phase " + step.phase);
                }
            }
        }

        /**
         * Emits the instructions of the first copy of {@code step}'s atom again. Its jumps all land within it or just
         * past its end, so moving one is adding the distance moved.
         */
        private void copy(Step step) {
            int distance = length - step.start;
            for (int pc = step.start; pc < step.end; pc++) {
                int at = emit(op[pc], consume[pc]);
                x[at] = x[pc] < 0 ? -1 : x[pc] + distance;
                y[at] = y[pc] < 0 ? -1 : y[pc] + distance;
            }
        }

        /** A node being emitted, and how far: its phase, and the positions its later instructions patch. */
        private static final class Step {

            final RegexNode node;
            int phase;
            /** An alternation's or a star's pending SPLIT, or the first SPLIT of a bounded repeat's optional copies. */
            int mark = -1;
            /** A repeat's first copy of its atom, {@code [start, end)}. */
            int start = -1;
            int end = -1;
            int[] jumps;

            Step(RegexNode node) {
                this.node = node;
            }
        }
    }
}
