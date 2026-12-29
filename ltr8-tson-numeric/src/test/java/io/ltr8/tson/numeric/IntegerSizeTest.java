package io.ltr8.tson.numeric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.number.IntegerFormat;
import io.ltr8.tson.numeric.schema.IntegerSize;
import io.ltr8.tson.numeric.schema.IntegerType;
import io.ltr8.tson.schema.atom.AtomTypeException;
import java.lang.invoke.MethodHandle;
import java.math.BigInteger;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * A width as the format's size: what the size does and what is still judged beside the format, through the atom, and
 * what numeric.tn's coherence check refuses before the atom is built.
 */
class IntegerSizeTest {

    private static IntegerType bounded(IntegerSize size, Long min, Long exclusiveMin, Long max, Long exclusiveMax) {
        return new IntegerType(Optional.ofNullable(size), big(min), big(exclusiveMin), big(max), big(exclusiveMax),
                Optional.empty());
    }

    private static Optional<BigInteger> big(Long value) {
        return Optional.ofNullable(value).map(BigInteger::valueOf);
    }

    private static final IntegerSize INT8 = new IntegerSize(8, true);
    private static final IntegerSize UINT8 = new IntegerSize(8, false);

    /** What the atom makes of {@code text}: the value as text, or the refusal's message and constraint. */
    private static String read(IntegerType definition, String text) throws Throwable {
        MethodHandle read = TextReads.bind(TsonNumeric.LIBRARY.atoms().constructors().construct(definition), Object.class);
        return outcome(() -> read.invoke(text).toString());
    }

    @FunctionalInterface
    private interface Attempt {
        String get() throws Throwable;
    }

    private static String outcome(Attempt attempt) throws Throwable {
        try {
            return attempt.get();
        } catch (AtomTypeException refused) {
            return refused.getMessage() + " | " + refused.expected();
        }
    }

    @Test
    void aBoundTheSizeMakesRedundantIsCoherentAndTheHubRefusesItSoItIsNoOptionOfTheFormat() throws Throwable {
        List<IntegerType> redundant = List.of(bounded(INT8, null, null, 1_000L, null),
                bounded(INT8, -1_000L, null, null, null), bounded(UINT8, -5L, null, null, null),
                bounded(UINT8, null, -1L, null, null), bounded(INT8, null, null, null, 128L),
                bounded(INT8, -128L, null, 127L, null));
        String width = " is out of range for a signed 8-bit integer [-128, 127] | >= -128 and <= 127";
        for (IntegerType definition : redundant) {
            assertEquals(List.of(), definition.coherenceCheck(), definition.toString());
            IntegerSize size = definition.size().orElseThrow();
            if (definition.equals(redundant.getLast())) {
                continue;
            }
            IntegerFormat.Builder hub = IntegerFormat.builder()
                    .size(new io.ltr8.number.IntegerSize(size.bits().longValueExact(), size.signed()));
            definition.min().ifPresent(hub::min);
            definition.exclusiveMin().ifPresent(hub::exclusiveMin);
            definition.max().ifPresent(hub::max);
            definition.exclusiveMax().ifPresent(hub::exclusiveMax);
            assertThrows(IllegalArgumentException.class, hub::build, definition.toString());
        }
        assertEquals("\"128\"" + width, read(redundant.getFirst(), "128"));
        assertEquals("127", read(redundant.getFirst(), "127"));
        assertEquals("\"-129\"" + width, read(redundant.getLast(), "-129"));
        String unsigned = "\"-1\" is out of range for a unsigned 8-bit integer [0, 255] | >= 0 and <= 255";
        assertEquals(unsigned, read(redundant.get(3), "-1"));
    }

    @Test
    void aValuePastTheWidthAndAMinInsideItIsRefusedAsTheMinAndPastAnExclusiveOneAsTheWidth() throws Throwable {
        String min = "\"-200\" is less than the minimum -100 | >= -100";
        assertEquals(min, read(bounded(INT8, -100L, null, null, null), "-200"));
        String width = "\"-200\" is out of range for a signed 8-bit integer [-128, 127] | >= -128 and <= 127";
        assertEquals(width, read(bounded(INT8, null, -100L, null, null), "-200"));
        String exclusive = "\"-100\" must be strictly greater than -100 | > -100";
        assertEquals(exclusive, read(bounded(INT8, null, -100L, null, null), "-100"));
    }

    @Test
    void aWidthPastWhatASizeMayBeIsJudgedBesideTheFormat() throws Throwable {
        IntegerType vast = new IntegerType(new IntegerSize(BigInteger.valueOf(4_000), false));
        assertEquals(List.of(), vast.coherenceCheck());
        assertThrows(IllegalArgumentException.class, () -> IntegerFormat.builder()
                .size(new io.ltr8.number.IntegerSize(4_000, false)).build());
        String refused = "\"-1\" is out of range for a unsigned 4000-bit integer [0, 2^4000 - 1] | >= 0 and <= 2^4000 - 1";
        assertEquals(refused, read(vast, "-1"));
        IntegerType widest = new IntegerType(new IntegerSize(3_401, false));
        String sized = "\"-1\" is out of range for a unsigned 3401-bit integer [0, 2^3401 - 1] | >= 0 and <= 2^3401 - 1";
        assertEquals(sized, read(widest, "-1"));
    }

    @Test
    void boundsLeavingNoIntegerAreNotRefusedByCoherenceAndRefuseEveryValueByTheBoundBroken() throws Throwable {
        IntegerType between = bounded(null, null, 254L, null, 255L);
        assertEquals(List.of(), between.coherenceCheck());
        String low = "\"254\" must be strictly greater than 254 | > 254";
        assertEquals(low, read(between, "254"));
        String high = "\"255\" must be strictly less than 255 | < 255";
        assertEquals(high, read(between, "255"));
    }

    @Test
    void aSizeAndABoundLeavingNoValueAreRefusedByCoherence() {
        assertEquals(List.of("min 200 is above the signed 8-bit size's ceiling"),
                bounded(INT8, 200L, null, null, null).coherenceCheck());
    }

    @Test
    void theAtomsOfferOnlyTheirOwnMethodsAndNoUnsignedRead() {
        // The format's readUnsignedInt and readUnsignedLong share the signed reads' shapes; the atom is no format, so
        // only its own public methods are found, and a uint32 is a long and a uint64 a BigInteger.
        assertEquals(java.util.Set.of(Long.class, long.class, String.class), TsonNumeric.LIBRARY.atoms().constructors()
                .construct(new IntegerType(new IntegerSize(32, false))).readTypes());
        assertEquals(java.util.Set.of(BigInteger.class, String.class), TsonNumeric.LIBRARY.atoms().constructors()
                .construct(new IntegerType(new IntegerSize(64, false))).writeTypes());
        assertEquals(java.util.Set.of(Byte.class, byte.class, String.class), TsonNumeric.LIBRARY.atoms()
                .constructors().construct(new IntegerType(INT8)).readTypes());
    }
}
