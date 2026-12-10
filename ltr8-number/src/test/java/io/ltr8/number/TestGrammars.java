package io.ltr8.number;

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
}
