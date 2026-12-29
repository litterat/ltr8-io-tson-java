package io.ltr8.tson.numeric;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * A caller's own complex number, which the library has never heard of: registered on a constructor, it is what a
 * read builds and a write takes apart. Its parts are exact decimals held at the scale they were read or built with.
 *
 * <p>Equal where its parts are equal in value, whatever their scales, unlike {@code ltr8-number}'s record, so a test
 * can tell an equality the atom gives from one a host class brings.
 *
 * @param real the real part
 * @param imaginary the imaginary part
 */
record TsonComplex(BigDecimal real, BigDecimal imaginary) {

    TsonComplex {
        Objects.requireNonNull(real, "real");
        Objects.requireNonNull(imaginary, "imaginary");
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof TsonComplex that && real.compareTo(that.real) == 0
                && imaginary.compareTo(that.imaginary) == 0;
    }

    @Override
    public int hashCode() {
        return 31 * real.stripTrailingZeros().hashCode() + imaginary.stripTrailingZeros().hashCode();
    }
}
