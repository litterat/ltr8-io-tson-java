package io.ltr8.tson.numeric;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.number.Rational;
import io.ltr8.tson.numeric.schema.DecimalType;
import io.ltr8.tson.numeric.schema.IntegerSize;
import io.ltr8.tson.numeric.schema.IntegerType;
import io.ltr8.tson.numeric.schema.RationalType;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.meta.Atom;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * An exclusive bound reaches each exact family's atom as a strict comparison by value. {@code float32}'s and
 * {@code float64}'s are {@link FloatTypeConstructorTest}'s, each bound rounded onto the format's grid.
 */
class ExclusiveBoundTest {

    /** A family bounded at one value from below and from above, that value respelled, and a value either side. */
    private record Family(RuntimeAtom<?, ?> lower, RuntimeAtom<?, ?> upper, String bound, String above,
            String below) {
    }

    private static RuntimeAtom<?, ?> atom(Atom definition) {
        return TsonNumeric.LIBRARY.atoms().constructors().construct(definition);
    }

    private static RuntimeAtom<?, ?> int32(Optional<BigInteger> exclusiveMin, Optional<BigInteger> exclusiveMax) {
        return atom(new IntegerType(Optional.of(new IntegerSize(32, true)), Optional.empty(), exclusiveMin,
                Optional.empty(), exclusiveMax, Optional.empty()));
    }

    private static RuntimeAtom<?, ?> number(Optional<BigDecimal> exclusiveMin, Optional<BigDecimal> exclusiveMax) {
        return atom(new DecimalType(Optional.empty(), exclusiveMin, Optional.empty(), exclusiveMax, Optional.empty(),
                Optional.empty(), Optional.empty()));
    }

    private static RuntimeAtom<?, ?> rational(Optional<Rational> exclusiveMin, Optional<Rational> exclusiveMax) {
        return atom(new RationalType(Optional.empty(), exclusiveMin, Optional.empty(), exclusiveMax,
                Optional.empty()));
    }

    private static final Optional<BigInteger> TEN = Optional.of(BigInteger.TEN);
    private static final Optional<BigDecimal> TWO_AND_A_HALF = Optional.of(new BigDecimal("2.5"));
    private static final Optional<Rational> HALF = Optional.of(new Rational(BigInteger.ONE, BigInteger.TWO));

    private static final List<Family> FAMILIES = List.of(
            new Family(int32(TEN, Optional.empty()), int32(Optional.empty(), TEN), "0xA", "11", "9"),
            new Family(number(TWO_AND_A_HALF, Optional.empty()), number(Optional.empty(), TWO_AND_A_HALF), "2.50",
                    "2.5000001", "2.4999999"),
            new Family(rational(HALF, Optional.empty()), rational(Optional.empty(), HALF), "2/4", "2/3", "1/3"));

    @Test
    void anExclusiveBoundRefusesItsOwnValueAndAdmitsOneStrictlyInside() {
        for (Family family : FAMILIES) {
            assertThrows(AtomValidationException.class, () -> family.lower().read(family.bound()), family.bound());
            assertThrows(AtomValidationException.class, () -> family.upper().read(family.bound()), family.bound());
            assertDoesNotThrow(() -> family.lower().read(family.above()), family.above());
            assertDoesNotThrow(() -> family.upper().read(family.below()), family.below());
        }
    }
}
