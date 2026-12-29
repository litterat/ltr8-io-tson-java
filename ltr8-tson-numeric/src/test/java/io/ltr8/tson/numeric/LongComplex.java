package io.ltr8.tson.numeric;

import io.ltr8.number.ComplexValue;
import java.math.BigDecimal;

/** A caller's complex number of integer parts held as {@code long}s, which a write hands the format as they are. */
record LongComplex(long real, long imaginary) {

    /** Built from a {@code long} pair where the format hands one, and from exact parts otherwise. */
    static final ComplexValue<LongComplex> VALUE = new ComplexValue<>() {
        @Override
        public LongComplex of(BigDecimal real, BigDecimal imaginary) {
            return new LongComplex(real.longValueExact(), imaginary.longValueExact());
        }

        @Override
        public LongComplex of(long real, long imaginary) {
            return new LongComplex(real, imaginary);
        }
    };
}
