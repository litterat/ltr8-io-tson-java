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

import io.ltr8.iregex.RegexNode.CategoryEscape;
import io.ltr8.iregex.RegexNode.CharClass;
import io.ltr8.iregex.RegexNode.ClassRange;
import io.ltr8.iregex.RegexNode.Literal;
import io.ltr8.iregex.RegexNode.Member;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.IntUnaryOperator;

import static java.util.Map.entry;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A character class is tested in its compiled form, {@link CodePointSet}: in time and stack independent of its
 * length, shared by every copy a quantifier makes, and agreeing with the class read member by member.
 */
class CodePointSetTest {

    /** 1,000 members repeated 99,999 times: one class among the copies, where one each would take gigabytes. */
    @Test
    void aClassRepeatedByAQuantifierIsCompiledOnce() {
        StringBuilder members = new StringBuilder();
        for (int i = 0; i < 1000; i++) {
            members.appendCodePoint(0x20000 + i);
        }
        IRegex regex = IRegex.parse("([" + members + "]?){99999}");
        assertTrue(regex.matches(Character.toString(0x20000).repeat(3) + Character.toString(0x203E7)));
        assertFalse(regex.matches(Character.toString(0x203E8)));
    }

    /** A million members, half a million ranges after merging, tested on a small stack. */
    @Test
    void aClassOfAMillionMembersMatchesOnASmallStack() {
        StringBuilder pattern = new StringBuilder("[");
        for (int i = 0; i < 1_000_000; i++) {
            pattern.appendCodePoint(0x10000 + 2 * (i % 500_000));
        }
        IRegex members = IRegex.parse(pattern + "]");
        IRegex others = IRegex.parse("[^" + pattern.substring(1) + "]");
        SmallStack.run(() -> {
            for (int cp : new int[] {0x10000, 0x10000 + 2 * 250_000, 0x10000 + 2 * 499_999}) {
                assertTrue(members.matches(Character.toString(cp)));
                assertFalse(members.matches(Character.toString(cp + 1)));
                assertFalse(others.matches(Character.toString(cp)));
                assertTrue(others.matches(Character.toString(cp + 1)));
            }
            assertFalse(members.matches("a"));
        });
    }

    /** The type each code point is given by {@link #source}: a pseudo-random constant, the same on every Java. */
    private static final int[] TYPES = {
        Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER, Character.MODIFIER_LETTER,
        Character.OTHER_LETTER, Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK,
        Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER,
        Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION,
        Character.END_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION,
        Character.OTHER_PUNCTUATION, Character.SPACE_SEPARATOR, Character.LINE_SEPARATOR,
        Character.PARAGRAPH_SEPARATOR, Character.MATH_SYMBOL, Character.CURRENCY_SYMBOL, Character.MODIFIER_SYMBOL,
        Character.OTHER_SYMBOL, Character.CONTROL, Character.FORMAT, Character.UNASSIGNED, Character.PRIVATE_USE};

    private static final Map<Integer, String> NAMES = Map.ofEntries(
            entry((int) Character.UPPERCASE_LETTER, "Lu"), entry((int) Character.LOWERCASE_LETTER, "Ll"),
            entry((int) Character.TITLECASE_LETTER, "Lt"), entry((int) Character.MODIFIER_LETTER, "Lm"),
            entry((int) Character.OTHER_LETTER, "Lo"), entry((int) Character.NON_SPACING_MARK, "Mn"),
            entry((int) Character.COMBINING_SPACING_MARK, "Mc"), entry((int) Character.ENCLOSING_MARK, "Me"),
            entry((int) Character.DECIMAL_DIGIT_NUMBER, "Nd"), entry((int) Character.LETTER_NUMBER, "Nl"),
            entry((int) Character.OTHER_NUMBER, "No"), entry((int) Character.CONNECTOR_PUNCTUATION, "Pc"),
            entry((int) Character.DASH_PUNCTUATION, "Pd"), entry((int) Character.START_PUNCTUATION, "Ps"),
            entry((int) Character.END_PUNCTUATION, "Pe"), entry((int) Character.INITIAL_QUOTE_PUNCTUATION, "Pi"),
            entry((int) Character.FINAL_QUOTE_PUNCTUATION, "Pf"), entry((int) Character.OTHER_PUNCTUATION, "Po"),
            entry((int) Character.SPACE_SEPARATOR, "Zs"), entry((int) Character.LINE_SEPARATOR, "Zl"),
            entry((int) Character.PARAGRAPH_SEPARATOR, "Zp"), entry((int) Character.MATH_SYMBOL, "Sm"),
            entry((int) Character.CURRENCY_SYMBOL, "Sc"), entry((int) Character.MODIFIER_SYMBOL, "Sk"),
            entry((int) Character.OTHER_SYMBOL, "So"), entry((int) Character.CONTROL, "Cc"),
            entry((int) Character.FORMAT, "Cf"), entry((int) Character.UNASSIGNED, "Cn"),
            entry((int) Character.PRIVATE_USE, "Co"));

    private static final IntUnaryOperator SOURCE = cp -> TYPES[Math.floorMod(cp * 31 + (cp >> 3), TYPES.length)];

    /** Where random members are drawn from: each a run of class characters, so ranges overlap and adjoin often. */
    private static final int[][] WINDOWS = {{0x61, 0x7A}, {0x100, 0x17F}, {0x1F600, 0x1F64F}, {0x10FFF0, 0x10FFFF}};

    /**
     * Random classes of literals, overlapping, nested and adjacent ranges, categories and their complements, negated
     * or not, each tested at every member's edges and at random code points and compared with the class read member
     * by member.
     */
    @Test
    void theCompiledClassAgreesWithItsMembers() {
        Random random = new Random(9485);
        int members = 0;
        int matched = 0;
        int tested = 0;
        for (int c = 0; c < 2000; c++) {
            String pattern = randomClass(random);
            CharClass cc = (CharClass) new IRegexParser(pattern).parse();
            IRegex regex = IRegex.parse(pattern, SOURCE);
            List<Integer> probes = new ArrayList<>();
            for (Member member : cc.members()) {
                switch (member) {
                    case Literal lit -> addEdges(probes, lit.codePoint(), lit.codePoint());
                    case ClassRange range -> addEdges(probes, range.low(), range.high());
                    case CategoryEscape ignored -> { }
                }
            }
            for (int i = 0; i < 20; i++) {
                int[] window = WINDOWS[random.nextInt(WINDOWS.length)];
                probes.add(window[0] + random.nextInt(window[1] - window[0] + 1));
            }
            for (int cp : probes) {
                if (cp < 0 || cp > Character.MAX_CODE_POINT || Character.isSurrogate((char) cp) && cp <= 0xFFFF) {
                    continue;
                }
                boolean expected = naive(cc, cp);
                assertEquals(expected, regex.matches(Character.toString(cp)),
                        () -> pattern + " at U+" + Integer.toHexString(cp));
                matched += expected ? 1 : 0;
                tested++;
            }
            members += cc.members().size();
        }
        assertTrue(members > 10_000 && matched > tested / 5 && matched < tested * 4 / 5,
                members + " members, " + matched + " of " + tested + " matched");
    }

    private static void addEdges(List<Integer> probes, int low, int high) {
        probes.add(low - 1);
        probes.add(low);
        probes.add(high);
        probes.add(high + 1);
    }

    private static String randomClass(Random random) {
        StringBuilder out = new StringBuilder("[");
        if (random.nextBoolean()) {
            out.append('^');
        }
        int count = 1 + random.nextInt(random.nextInt(4) == 0 ? 60 : 8);
        for (int i = 0; i < count; i++) {
            switch (random.nextInt(5)) {
                case 0 -> out.append(random.nextBoolean() ? "\\p{" : "\\P{")
                        .append(RegexCategory.values()[random.nextInt(RegexCategory.values().length)]).append('}');
                case 1 -> out.appendCodePoint(member(random));
                default -> {
                    int low = member(random);
                    int high = Math.min(low + random.nextInt(random.nextBoolean() ? 4 : 40), window(low)[1]);
                    out.appendCodePoint(low).append('-').appendCodePoint(high);
                }
            }
        }
        return out.append(']').toString();
    }

    private static int member(Random random) {
        int[] window = WINDOWS[random.nextInt(WINDOWS.length)];
        return window[0] + random.nextInt(window[1] - window[0] + 1);
    }

    private static int[] window(int cp) {
        for (int[] window : WINDOWS) {
            if (cp >= window[0] && cp <= window[1]) {
                return window;
            }
        }
        throw new IllegalArgumentException(Integer.toHexString(cp));
    }

    /** Whether {@code cp} is in {@code cc}, judged one member at a time from {@link #SOURCE}'s two-letter names. */
    private static boolean naive(CharClass cc, int cp) {
        String name = NAMES.get(SOURCE.applyAsInt(cp));
        boolean any = false;
        for (Member member : cc.members()) {
            any |= switch (member) {
                case Literal lit -> lit.codePoint() == cp;
                case ClassRange range -> range.low() <= cp && cp <= range.high();
                case CategoryEscape cat -> cat.complement() != name.startsWith(cat.category().name());
            };
        }
        return any != cc.negated();
    }
}
