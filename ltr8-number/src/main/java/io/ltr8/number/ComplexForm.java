package io.ltr8.number;

import java.util.Optional;

/**
 * {@code complex = [lead-sign] magnitude sign magnitude imag-unit / [lead-sign] magnitude imag-unit}
 * -- an extended form, recognised only through {@link NumberGrammar#tryParseComplex}.
 * {@code realMagnitude} is absent for the second (imaginary-only) alternative, e.g. {@code 4i} or
 * {@code -2.5j}, where the real part is implicitly zero; when present, it's always paired with the
 * first alternative's mandatory (never optional, unlike every other sign in this grammar) separator
 * sign before the imaginary part -- {@code 3 4i} (space, no explicit {@code +}/{@code -} between the
 * parts) does not match the grammar at all. {@code magnitude} substrings are raw and unsigned (the
 * grammar gives {@code magnitude} no sign of its own): each one is exactly what the same grammar's {@link
 * NumberGrammar#tryParse} recognizes as an {@code integer} or {@code float} shape (a
 * bare natural number, or anything a decimal float allows), so a caller decomposes them by
 * re-parsing rather than this record extracting further structure itself.
 */
public record ComplexForm(
        Optional<NumberForm.Sign> realSign,
        Optional<String> realMagnitude,
        Optional<NumberForm.Sign> imaginarySign,
        String imaginaryMagnitude) {
}
