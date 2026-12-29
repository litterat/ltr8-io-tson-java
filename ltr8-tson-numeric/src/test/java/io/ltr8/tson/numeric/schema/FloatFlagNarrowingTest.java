package io.ltr8.tson.numeric.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** A {@code refuse_} flag narrows only from false to true ([TSON-SCHEMA] §5.7). */
class FloatFlagNarrowingTest {

    private static FloatType refusing(boolean nan, boolean infinity, boolean overflow, boolean subnormal,
            boolean negativeZero) {
        return new FloatType(FloatType.Format.BINARY64, Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), nan, infinity, overflow, subnormal, negativeZero);
    }

    @Test
    void settingARefuseFlagNarrows() {
        assertEquals(List.of(), FloatType.FLOAT64.constraintsCheck(refusing(true, true, true, true, true)));
        assertEquals(List.of(), refusing(true, false, false, false, false)
                .constraintsCheck(refusing(true, false, true, false, false)));
    }

    @Test
    void clearingARefuseFlagWidensAndIsRefusedByName() {
        FloatType all = refusing(true, true, true, true, true);
        assertEquals(List.of("refuse_nan re-enables what the source forbids",
                        "refuse_infinity re-enables what the source forbids",
                        "refuse_overflow re-enables what the source forbids",
                        "refuse_subnormal re-enables what the source forbids",
                        "refuse_negative_zero re-enables what the source forbids"),
                all.constraintsCheck(FloatType.FLOAT64));
        assertEquals(List.of("refuse_overflow re-enables what the source forbids"),
                refusing(false, false, true, false, false).constraintsCheck(FloatType.FLOAT64));
    }
}
