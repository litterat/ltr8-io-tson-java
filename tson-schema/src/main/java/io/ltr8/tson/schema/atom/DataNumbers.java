package io.ltr8.tson.schema.atom;

import io.ltr8.number.NumberGrammar;
import io.ltr8.tson.base.policy.LimitsPolicy;

/**
 * [TSON-DATA] §7.6's number grammar: {@code ltr8-number}'s with every switch on. Held here, once, because no
 * published standard names it, so the library does not: its consumer builds it. Base type resolution, the schema
 * grammar and every numeric atom read through this one instance, so a text §4 calls a number is one the atoms read.
 *
 * <p>Its length limit is the most a {@link LimitsPolicy} may state, so the library refuses no number a policy admits:
 * a policy's own figure is counted where the token is read, before the text reaches it.
 */
public final class DataNumbers {

    public static final NumberGrammar GRAMMAR = NumberGrammar.builder()
            .allowPlusSign(true)
            .allowLeadingPoint(true)
            .allowSeparators(true)
            .allowRadixPrefixes(true)
            .allowSpecialValues(true)
            .maxLength(LimitsPolicy.MOST_NUMERIC_LITERAL_LENGTH)
            .build();

    private DataNumbers() {
    }

    /**
     * Whether {@code text} is a numeric literal whatever its length: a {@code number} read whole, which
     * {@link NumberGrammar#scan} judges with no limit, or a {@code rational} or {@code complex} within the grammar's.
     */
    public static boolean isNumeric(CharSequence text) {
        int length = text.length();
        return GRAMMAR.scan(text, 0, length) == length || GRAMMAR.isRational(text) || GRAMMAR.isComplex(text);
    }
}
