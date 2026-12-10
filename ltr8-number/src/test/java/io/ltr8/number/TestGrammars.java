package io.ltr8.number;

import java.util.ArrayList;
import java.util.List;

/** The grammar with every switch on, which the library does not name: the tests' oracle reads it. */
final class TestGrammars {

    static final NumberGrammar ALL_ON = NumberGrammar.builder()
            .allowPlusSign(true)
            .allowLeadingPoint(true)
            .allowSeparators(true)
            .allowRadixPrefixes(true)
            .allowSpecialValues(true)
            .build();

    private TestGrammars() {
    }

    /** The 32 grammars, grammar {@code g} having switch {@code b} on where bit {@code b} of {@code g} is set. */
    static List<NumberGrammar> all() {
        List<NumberGrammar> all = new ArrayList<>();
        for (int g = 0; g < 32; g++) {
            all.add(NumberGrammar.builder()
                    .allowPlusSign((g & 1) != 0)
                    .allowLeadingPoint((g & 2) != 0)
                    .allowSeparators((g & 4) != 0)
                    .allowRadixPrefixes((g & 8) != 0)
                    .allowSpecialValues((g & 16) != 0)
                    .build());
        }
        return all;
    }

    /** The switches {@code grammar} has on, for a failure's message. */
    static String describe(NumberGrammar grammar) {
        return "[" + (grammar.plusSign ? " plusSign" : "") + (grammar.leadingPoint ? " leadingPoint" : "")
                + (grammar.separators ? " separators" : "") + (grammar.radixPrefixes ? " radixPrefixes" : "")
                + (grammar.specialValues ? " specialValues" : "") + " ]";
    }
}
