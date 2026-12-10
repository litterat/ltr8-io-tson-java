/**
 * A number's text, read in full against a grammar of five switches, and its value.
 * {@link io.ltr8.number.NumberGrammar} states the grammar, {@link io.ltr8.number.NumberGrammar#JSON} being RFC 8259's,
 * and recognizes a text as a {@link io.ltr8.number.NumberForm}, a {@link io.ltr8.number.RationalForm} or a
 * {@link io.ltr8.number.ComplexForm}; {@link io.ltr8.number.NumberForms} reads a form to its exact value, and
 * {@link io.ltr8.number.NumberNarrowing} narrows that value to a Java numeric type.
 * {@link io.ltr8.number.NumberParser} reads a text straight to a {@code long}, a {@code double}, a
 * {@link java.math.BigInteger} or a {@link java.math.BigDecimal}, refusing what its target does not hold and judging
 * the value against bounds and a step; a refusal is a {@link io.ltr8.number.NumberSyntaxException} or a
 * {@link io.ltr8.number.NumberConstraintException}, or the caller's {@link io.ltr8.number.NumberRefusal}'s answer.
 * {@link io.ltr8.number.Rational}
 * and {@link io.ltr8.number.Complex} are an exact fraction and an exact complex number.
 */
package io.ltr8.number;
