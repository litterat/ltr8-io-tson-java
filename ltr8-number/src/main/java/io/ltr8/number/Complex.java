package io.ltr8.number;

import java.math.BigDecimal;

/**
 * A real/imaginary pair, each part an exact {@link BigDecimal}.
 *
 * <p>Unlike {@link Rational}, this uses the record default equality (field-based, {@code BigDecimal.equals}, which
 * is itself scale-sensitive) -- each part is its own exact value, preserved as written, not normalized across
 * instances.
 */
public record Complex(BigDecimal real, BigDecimal imaginary) {
}
