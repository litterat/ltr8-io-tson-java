package io.ltr8.tson.schema.atom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A decimal's integral reading is the caller's option: refused without it, exact with it. */
class NumberNarrowingTest {

    private static final List<Class<?>> INTEGRAL = List.of(byte.class, Byte.class, short.class, Short.class,
            int.class, Integer.class, long.class, Long.class, BigInteger.class);

    @Test
    void withoutTheOptionADecimalHasNoIntegralReading() {
        for (Class<?> target : INTEGRAL) {
            assertFalse(NumberNarrowing.narrowsDecimal(target, false), target::toString);
            assertThrows(IllegalArgumentException.class,
                    () -> NumberNarrowing.narrowDecimal(new BigDecimal("1.0"), target, false), target::toString);
        }
        assertEquals(new BigDecimal("1.0"), NumberNarrowing.narrowDecimal(new BigDecimal("1.0"), BigDecimal.class,
                false));
        assertEquals(1.5, NumberNarrowing.narrowDecimal(new BigDecimal("1.5"), double.class, false));
    }

    @Test
    void withItAnIntegralDecimalReadsExactlyAndAFractionIsRefused() {
        for (Class<?> target : INTEGRAL) {
            assertTrue(NumberNarrowing.narrowsDecimal(target, true), target::toString);
            assertEquals(100L, ((Number) NumberNarrowing.narrowDecimal(new BigDecimal("1e2"), target, true))
                    .longValue(), target::toString);
            assertThrows(ArithmeticException.class,
                    () -> NumberNarrowing.narrowDecimal(new BigDecimal("1.5"), target, true), target::toString);
        }
        assertEquals((byte) 127, NumberNarrowing.narrowDecimal(new BigDecimal("127.00"), byte.class, true));
        assertThrows(ArithmeticException.class,
                () -> NumberNarrowing.narrowDecimal(new BigDecimal("1.28e2"), byte.class, true));
        assertThrows(ArithmeticException.class,
                () -> NumberNarrowing.narrowDecimal(new BigDecimal("1e19"), long.class, true));
        assertEquals(BigInteger.TEN.pow(30), NumberNarrowing.narrowDecimal(new BigDecimal("1e30"), BigInteger.class,
                true));
        assertEquals(new BigDecimal("1e2"), NumberNarrowing.narrowDecimal(new BigDecimal("1e2"), BigDecimal.class,
                true));
        assertFalse(NumberNarrowing.narrowsDecimal(String.class, true));
    }
}
