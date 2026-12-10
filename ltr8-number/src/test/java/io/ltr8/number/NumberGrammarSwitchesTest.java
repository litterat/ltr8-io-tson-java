package io.ltr8.number;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Each switch admits its own construct and nothing else, in every entry point it reaches; and a switch only ever adds
 * texts, each read to the form every grammar admitting it reads it to.
 */
class NumberGrammarSwitchesTest {

    enum Switch { PLUS_SIGN, LEADING_POINT, SEPARATORS, RADIX_PREFIXES, SPECIAL_VALUES }

    enum EntryPoint {
        PARSE((g, t, b, e) -> g.tryParse(t, b, e)),
        HEX_FLOAT((g, t, b, e) -> g.isHexFloat(t, b, e) ? Optional.of(true) : Optional.empty()),
        RATIONAL((g, t, b, e) -> g.tryParseRational(t, b, e)),
        COMPLEX((g, t, b, e) -> g.tryParseComplex(t, b, e));

        private final Read read;

        EntryPoint(Read read) {
            this.read = read;
        }

        Optional<?> read(NumberGrammar grammar, String text) {
            return read.read(grammar, text, 0, text.length());
        }

        /** The read of every placement of {@code text}, which agree. */
        Optional<?> readPlaced(NumberGrammar grammar, String text) {
            Optional<?> whole = read(grammar, text);
            for (Placements at : Placements.of(text)) {
                assertEquals(whole, read.read(grammar, at.sequence(), at.begin(), at.end()),
                        () -> this + " \"" + text + "\" over a " + at.name());
            }
            return whole;
        }
    }

    @FunctionalInterface
    interface Read {
        Optional<?> read(NumberGrammar grammar, CharSequence text, int begin, int end);
    }

    record Case(EntryPoint entryPoint, String text, Set<Switch> needs) {
    }

    private static NumberGrammar grammar(Set<Switch> on) {
        return NumberGrammar.builder()
                .allowPlusSign(on.contains(Switch.PLUS_SIGN))
                .allowLeadingPoint(on.contains(Switch.LEADING_POINT))
                .allowSeparators(on.contains(Switch.SEPARATORS))
                .allowRadixPrefixes(on.contains(Switch.RADIX_PREFIXES))
                .allowSpecialValues(on.contains(Switch.SPECIAL_VALUES))
                .build();
    }

    private static Case of(EntryPoint entryPoint, String text, Switch... needs) {
        Set<Switch> set = EnumSet.noneOf(Switch.class);
        set.addAll(List.of(needs));
        return new Case(entryPoint, text, set);
    }

    private static final List<Case> CASES = List.of(
            // Read under every grammar: no switch reaches them.
            of(EntryPoint.PARSE, "0"), of(EntryPoint.PARSE, "-0"), of(EntryPoint.PARSE, "1.5"),
            of(EntryPoint.PARSE, "1e5"), of(EntryPoint.PARSE, "1E+5"), of(EntryPoint.PARSE, "-1.5e-3"),
            of(EntryPoint.HEX_FLOAT, "0x1p3"), of(EntryPoint.HEX_FLOAT, "-0x1.8p-3"), of(EntryPoint.HEX_FLOAT, "0x1p+3"),
            of(EntryPoint.HEX_FLOAT, "0x.8p1"),
            of(EntryPoint.RATIONAL, "1/2"), of(EntryPoint.RATIONAL, "-1/2"), of(EntryPoint.RATIONAL, "0/5"),
            of(EntryPoint.COMPLEX, "3+4i"), of(EntryPoint.COMPLEX, "-3-4j"), of(EntryPoint.COMPLEX, "4i"),
            of(EntryPoint.COMPLEX, "1e+5i"), of(EntryPoint.COMPLEX, "1.5-2e1j"),

            of(EntryPoint.PARSE, "+1", Switch.PLUS_SIGN), of(EntryPoint.PARSE, "+1.5", Switch.PLUS_SIGN),
            of(EntryPoint.PARSE, "+1e5", Switch.PLUS_SIGN), of(EntryPoint.PARSE, "+0", Switch.PLUS_SIGN),
            of(EntryPoint.HEX_FLOAT, "+0x1p3", Switch.PLUS_SIGN),
            of(EntryPoint.RATIONAL, "+1/2", Switch.PLUS_SIGN),
            of(EntryPoint.COMPLEX, "+3+4i", Switch.PLUS_SIGN), of(EntryPoint.COMPLEX, "+4i", Switch.PLUS_SIGN),

            of(EntryPoint.PARSE, ".5", Switch.LEADING_POINT), of(EntryPoint.PARSE, "-.5", Switch.LEADING_POINT),
            of(EntryPoint.PARSE, ".5e3", Switch.LEADING_POINT),
            of(EntryPoint.COMPLEX, ".5i", Switch.LEADING_POINT), of(EntryPoint.COMPLEX, "3+.5i", Switch.LEADING_POINT),
            of(EntryPoint.COMPLEX, "-.5-.5j", Switch.LEADING_POINT),

            of(EntryPoint.PARSE, "1_000", Switch.SEPARATORS), of(EntryPoint.PARSE, "1.0_5", Switch.SEPARATORS),
            of(EntryPoint.PARSE, "1e1_0", Switch.SEPARATORS),
            of(EntryPoint.HEX_FLOAT, "0x1_0p3", Switch.SEPARATORS), of(EntryPoint.HEX_FLOAT, "0x1p1_0", Switch.SEPARATORS),
            of(EntryPoint.RATIONAL, "1_0/3", Switch.SEPARATORS), of(EntryPoint.RATIONAL, "1/1_000", Switch.SEPARATORS),
            of(EntryPoint.COMPLEX, "1_0+2i", Switch.SEPARATORS), of(EntryPoint.COMPLEX, "3+4_0i", Switch.SEPARATORS),

            of(EntryPoint.PARSE, "0x1F", Switch.RADIX_PREFIXES), of(EntryPoint.PARSE, "0o17", Switch.RADIX_PREFIXES),
            of(EntryPoint.PARSE, "0b101", Switch.RADIX_PREFIXES), of(EntryPoint.PARSE, "-0x1F", Switch.RADIX_PREFIXES),

            of(EntryPoint.PARSE, ".nan", Switch.SPECIAL_VALUES), of(EntryPoint.PARSE, ".inf", Switch.SPECIAL_VALUES),
            of(EntryPoint.PARSE, ".infinity", Switch.SPECIAL_VALUES),
            of(EntryPoint.PARSE, "-.inf", Switch.SPECIAL_VALUES),

            // Two constructs in one text need both switches.
            of(EntryPoint.PARSE, "+.inf", Switch.PLUS_SIGN, Switch.SPECIAL_VALUES),
            of(EntryPoint.PARSE, "+0x1F", Switch.PLUS_SIGN, Switch.RADIX_PREFIXES),
            of(EntryPoint.PARSE, "0x1_F", Switch.RADIX_PREFIXES, Switch.SEPARATORS),
            of(EntryPoint.PARSE, ".5_0", Switch.LEADING_POINT, Switch.SEPARATORS),
            of(EntryPoint.PARSE, "+.5", Switch.PLUS_SIGN, Switch.LEADING_POINT),
            of(EntryPoint.COMPLEX, "+.5i", Switch.PLUS_SIGN, Switch.LEADING_POINT));

    /** Every one of the 32 grammars reads a case exactly where it has the switches the case needs. */
    @Test
    void eachSwitchAdmitsItsOwnConstructAndNothingElse() {
        for (Set<Switch> on : allCombinations()) {
            NumberGrammar grammar = grammar(on);
            for (Case c : CASES) {
                boolean expected = on.containsAll(c.needs());
                assertEquals(expected, c.entryPoint().readPlaced(grammar, c.text()).isPresent(),
                        () -> c.entryPoint() + " \"" + c.text() + "\" under " + on);
            }
        }
    }

    /**
     * Over fuzzed texts and every pair of grammars one switch apart: the one with the switch reads everything the
     * other reads, to the same form. Grammar {@code g} of {@link #allCombinations} has switch {@code b} on where bit
     * {@code b} of {@code g} is set.
     */
    @Test
    void aSwitchOnlyAddsTextsAndNeverChangesAForm() {
        List<Set<Switch>> combinations = allCombinations();
        List<NumberGrammar> grammars = combinations.stream().map(NumberGrammarSwitchesTest::grammar).toList();
        Random random = new Random(20261210L);
        for (int i = 0; i < 20_000; i++) {
            String text = NumberFragments.fuzz(random);
            for (EntryPoint entryPoint : EntryPoint.values()) {
                List<Optional<?>> reads = grammars.stream().<Optional<?>>map(g -> entryPoint.read(g, text)).toList();
                for (int g = 0; g < reads.size(); g++) {
                    if (reads.get(g).isEmpty()) {
                        continue;
                    }
                    for (int b = 0; b < Switch.values().length; b++) {
                        int from = g;
                        int to = g | 1 << b;
                        assertEquals(reads.get(from), reads.get(to), () -> entryPoint + " \"" + text + "\" under "
                                + combinations.get(from) + " and " + combinations.get(to));
                    }
                }
            }
        }
    }

    private static List<Set<Switch>> allCombinations() {
        List<Set<Switch>> all = new ArrayList<>();
        Switch[] switches = Switch.values();
        for (int mask = 0; mask < 1 << switches.length; mask++) {
            Set<Switch> on = EnumSet.noneOf(Switch.class);
            for (int b = 0; b < switches.length; b++) {
                if ((mask & 1 << b) != 0) {
                    on.add(switches[b]);
                }
            }
            all.add(on);
        }
        return all;
    }
}
