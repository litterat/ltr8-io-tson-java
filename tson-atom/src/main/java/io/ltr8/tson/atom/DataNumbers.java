package io.ltr8.tson.atom;

import io.ltr8.number.NumberGrammar;

/**
 * [TSON-DATA] §7.6's number grammar: {@code ltr8-number}'s with every switch on. Held here, once, because no
 * published standard names it, so the library does not: its consumer builds it. Base type resolution, the schema
 * grammar and every numeric atom read through this one instance, so a text §4 calls a number is one the atoms read.
 */
public final class DataNumbers {

    public static final NumberGrammar GRAMMAR = NumberGrammar.builder()
            .allowPlusSign(true)
            .allowLeadingPoint(true)
            .allowSeparators(true)
            .allowRadixPrefixes(true)
            .allowSpecialValues(true)
            .build();

    private DataNumbers() {
    }
}
