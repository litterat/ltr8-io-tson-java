package io.ltr8.number;

import static io.ltr8.number.TestGrammars.ALL_ON;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.number.NumberSyntaxException.Reason;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;

class HexFloatAndBinary32Test {

    private static final NumberGrammar STRICT = NumberGrammar.JSON;

    private static String refusal(Runnable read) {
        NumberSyntaxException e = assertThrows(NumberSyntaxException.class, read::run);
        return e.reason() + " " + e.index();
    }

    private static String bits(float value) {
        return String.format("%08x", Float.floatToIntBits(value));
    }

    @Test
    void aHexFloatIsReadToTheNearestDoubleAndNeverRefusedForItsRange() {
        assertEquals(12.0, STRICT.parseHexFloat("0x1.8p3"));
        assertEquals(-0.0, STRICT.parseHexFloat("-0x1p-1075"));
        assertEquals(Double.MIN_VALUE, STRICT.parseHexFloat("0x1.0000000000001p-1075"));
        assertEquals(Double.POSITIVE_INFINITY, STRICT.parseHexFloat("0x1.fffffffffffff8p1023"));
        assertEquals(Double.POSITIVE_INFINITY, STRICT.parseHexFloat("0x1p99999999999999999999999"));
        assertEquals(0.0, STRICT.parseHexFloat("0x1p-99999999999999999999999"));
        assertEquals(32.0, ALL_ON.parseHexFloat("+0x1_0p1"));
    }

    /** The JDK reads each of these, so the grammar's verdict is what refuses them. */
    @Test
    void aTextTheGrammarRefusesIsRefusedAtItsIndexThoughTheHostReadsIt() {
        assertEquals("CHARACTER 5", refusal(() -> STRICT.parseHexFloat("0x1p0d")));
        assertEquals("CHARACTER 0", refusal(() -> STRICT.parseHexFloat(" 0x1p0")));
        assertEquals("CHARACTER 1", refusal(() -> STRICT.parseHexFloat("0X1p0")));
        assertEquals("CHARACTER 4", refusal(() -> STRICT.parseHexFloat("0x1.p0")));
        assertEquals("CHARACTER 0", refusal(() -> STRICT.parseHexFloat("+0x1p0")));
        assertEquals("END 4", refusal(() -> STRICT.parseHexFloat("0x1p")));
        assertEquals("CHARACTER 4", refusal(() -> STRICT.parseHexFloat("[0x1_0p0]", 1, 8)));
    }

    @Test
    void theQuietFormsAnswerWithoutThrowing() {
        assertEquals(OptionalDouble.of(12.0), STRICT.tryParseHexFloat("0x1.8p3"));
        assertEquals(OptionalDouble.of(1.0), STRICT.tryParseHexFloat("[0x1p0]", 1, 6));
        assertEquals(OptionalDouble.empty(), STRICT.tryParseHexFloat("0x1p0d"));
        Double held = Double.NaN;
        NumberRefusal<Double> sentinel = (text, begin, end, reason, index) -> held;
        assertTrue(Double.isNaN(STRICT.parseHexFloat("0x1p0d", 0, 6, sentinel)));
        Float heldFloat = Float.NaN;
        NumberRefusal<Float> floatSentinel = (text, begin, end, reason, index) -> heldFloat;
        assertTrue(Float.isNaN(STRICT.parseBinary32("1f", 0, 2, floatSentinel)));
    }

    /** Through a double first, each of these rounds twice and lands on the other neighbour. */
    @Test
    void aBinary32IsRoundedOnceFromTheExactValue() {
        assertEquals("3f800001", bits(STRICT.parseBinary32("0x1.000001000000001p0")));
        assertEquals("3f800001", bits(STRICT.parseBinary32("1.0000000596046447753906251")));
        assertEquals("3f800000", bits(STRICT.parseBinary32("1.0000000596046447753906249")));
        assertEquals("3dcccccd", bits(STRICT.parseBinary32("0.1")));
        assertEquals("7f800000", bits(STRICT.parseBinary32("1e39")));
        assertEquals("80000000", bits(STRICT.parseBinary32("-1e-46")));
        assertEquals("00000001", bits(STRICT.parseBinary32("0x1.0000000000001p-150")));
    }

    @Test
    void aBinary32ReadsWhatTheGrammarsSwitchesAdmit() {
        assertEquals("7fc00000", bits(ALL_ON.parseBinary32(".nan")));
        assertEquals("ff800000", bits(ALL_ON.parseBinary32("-.inf")));
        assertEquals("41f80000", bits(ALL_ON.parseBinary32("0x1F")));
        assertEquals("4d7fffff", bits(ALL_ON.parseBinary32("0xFFFFFF1")));
        assertEquals("3f800000", bits(ALL_ON.parseBinary32("0b1")));
        assertEquals("447a2000", bits(ALL_ON.parseBinary32("1_000.5")));
        assertEquals("3c800000", bits(ALL_ON.parseBinary32("0x1_0p-1_0")));
        assertEquals("3f000000", bits(ALL_ON.parseBinary32(".5")));
        assertEquals("3f800000", bits(ALL_ON.parseBinary32("+1")));
    }

    /** Refused at the end of the longer prefix that a number or a hex float begins with. */
    @Test
    void aBinary32IsRefusedWhereNeitherProductionContinues() {
        assertEquals("END 0", refusal(() -> STRICT.parseBinary32("")));
        assertEquals("END 2", refusal(() -> STRICT.parseBinary32("1.")));
        assertEquals("END 4", refusal(() -> STRICT.parseBinary32("0x1F")));
        assertEquals("CHARACTER 1", refusal(() -> STRICT.parseBinary32("1_0")));
        assertEquals("CHARACTER 1", refusal(() -> STRICT.parseBinary32("1f")));
        assertEquals("CHARACTER 5", refusal(() -> STRICT.parseBinary32("0x1p0f")));
        assertEquals("CHARACTER 0", refusal(() -> STRICT.parseBinary32(".nan")));
        assertEquals("CHARACTER 0", refusal(() -> ALL_ON.parseBinary32(" 1")));
        assertEquals(Reason.CHARACTER + " 2", refusal(() -> STRICT.parseBinary32("[1f]", 1, 3)));
    }
}
