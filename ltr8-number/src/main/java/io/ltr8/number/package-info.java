/**
 * A number's text, read in full against a grammar of five switches, and its value.
 * {@link io.ltr8.number.NumberGrammar} states the grammar, {@link io.ltr8.number.NumberGrammar#JSON} being RFC 8259's,
 * and recognizes a text as a {@link io.ltr8.number.NumberForm}, a {@link io.ltr8.number.RationalForm} or a
 * {@link io.ltr8.number.ComplexForm}; {@link io.ltr8.number.NumberForms} reads a form to its exact value, and
 * {@link io.ltr8.number.NumberNarrowing} narrows that value to a Java numeric type. {@link io.ltr8.number.Rational}
 * and {@link io.ltr8.number.Complex} are an exact fraction and an exact complex number.
 */
package io.ltr8.number;
