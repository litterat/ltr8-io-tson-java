package io.ltr8.tson.numeric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.number.FloatFormat;
import io.ltr8.tson.numeric.FloatTypeConstructor.Float32Atom;
import io.ltr8.tson.numeric.FloatTypeConstructor.Float64Atom;
import io.ltr8.tson.numeric.FloatTypeConstructor.FloatAtom;
import io.ltr8.tson.numeric.schema.FloatType;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FloatTypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonNumeric.LIBRARY.atoms().constructors();

    @SuppressWarnings("unchecked")
    private static final RuntimeAtom<FloatType, Float> FLOAT32 =
            (RuntimeAtom<FloatType, Float>) ATOMS.instance("float32");

    @SuppressWarnings("unchecked")
    private static final RuntimeAtom<FloatType, Double> FLOAT64 =
            (RuntimeAtom<FloatType, Double>) ATOMS.instance("float64");

    private static final FloatType BOUNDED32 = new FloatType(FloatType.Format.BINARY32,
            Optional.of(new BigDecimal("-1")), Optional.empty(), Optional.empty(), Optional.of(new BigDecimal("2.5")),
            false, false, false, false, false);

    private static FloatType strict(FloatType.Format format) {
        return new FloatType(format, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), true,
                true, false, true, true);
    }

    private static String written(MethodHandle write, float value) throws Throwable {
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, value);
        return sink.toString();
    }

    @Test
    void float32IsFoundByNameAndReadIntoAFloat() throws Throwable {
        RuntimeAtom<?, ?> float32 = ATOMS.instance("float32");
        MethodHandle read = TextReads.bind(float32, float.class);
        assertEquals(MethodType.methodType(float.class, CharSequence.class), read.type());
        assertEquals(1.234f, (float) read.invokeExact((CharSequence) "1.234"));
        assertSame(FLOAT64, ATOMS.instance("float64"));
    }

    @Test
    void theNaturalReadIsTheObjectForm() {
        Float single = FLOAT32.read("1.234");
        Double wide = FLOAT64.read("1.234");
        assertEquals(Float.valueOf(1.234f), single);
        assertEquals(Double.valueOf(1.234), wide);
        assertSame(Float.class, FLOAT32.naturalType());
        assertSame(Double.class, ATOMS.construct(strict(FloatType.Format.BINARY64)).naturalType());
    }

    @Test
    void theNaturalWriteAppends() {
        StringBuilder sink = new StringBuilder("x=");
        FLOAT32.write(sink, 1.5f);
        assertEquals("x=1.5", sink.toString());
    }

    @Test
    void anObjectOrANumberTargetBindsTheNaturalReadAndWrite() throws Throwable {
        RuntimeAtom<FloatType, Float> float32 = FLOAT32;
        assertEquals(Float.valueOf(0.1f), (Object) TextReads.bind(float32, Object.class).invokeExact((CharSequence) "0.1"));
        assertEquals(Float.valueOf(0.1f), (Number) TextReads.bind(float32, Number.class).invokeExact((CharSequence) "0.1"));
        assertEquals(Double.valueOf(0.1),
                (Number) TextReads.bind(FLOAT64, Number.class).invokeExact((CharSequence) "0.1"));
        StringBuilder sink = new StringBuilder();
        float32.bindWriterTo(Object.class).invokeExact(sink, (Object) Float.valueOf(2.5f));
        assertEquals("2.5", sink.toString());
        MethodHandle number = float32.bindWriterTo(Number.class);
        assertThrows(ClassCastException.class, () -> { number.invokeExact(new StringBuilder(), (Number) 2.5); });
    }

    @Test
    void aBinary32AtomReadToADoubleStaysOnTheFloatGrid() throws Throwable {
        RuntimeAtom<FloatType, Float> float32 = FLOAT32;
        assertEquals((double) 0.1f, (double) TextReads.bind(float32, double.class).invokeExact((CharSequence) "0.1"));
        assertEquals(Double.valueOf(0.1f),
                (Double) TextReads.bind(float32, Double.class).invokeExact((CharSequence) "0.1"));
    }

    @Test
    void aBinary64AtomRefusesAFloatField() {
        RuntimeAtom<FloatType, Double> float64 = FLOAT64;
        assertThrows(AtomBindException.class, () -> TextReads.bind(float64, float.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(float64, Float.class));
        assertThrows(AtomBindException.class, () -> float64.bindWriterTo(Float.class));
    }

    @Test
    void aBinary32AtomRefusesToWriteADouble() {
        assertThrows(AtomBindException.class, () -> FLOAT32.bindWriterTo(double.class));
        assertThrows(AtomBindException.class, () -> FLOAT32.bindWriterTo(Double.class));
    }

    @Test
    void anIntIsNotRead() {
        assertThrows(AtomBindException.class, () -> TextReads.bind(FLOAT32, int.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(FLOAT64, Integer.class));
    }

    @Test
    void primitivesAndBoxesAreWritten() throws Throwable {
        RuntimeAtom<FloatType, Float> float32 = FLOAT32;
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, float.class),
                float32.bindWriterTo(float.class).type());
        assertEquals("1.5", written(float32.bindWriterTo(float.class), 1.5f));
        StringBuilder sink = new StringBuilder();
        float32.bindWriterTo(Float.class).invokeExact(sink, Float.valueOf(-2.0f));
        RuntimeAtom<FloatType, Double> float64 = FLOAT64;
        sink.append(' ');
        float64.bindWriterTo(double.class).invokeExact(sink, 0.25);
        sink.append(' ');
        float64.bindWriterTo(Double.class).invokeExact(sink, Double.valueOf(4.0));
        sink.append(' ');
        float64.bindWriterTo(float.class).invokeExact(sink, 0.5f);
        assertEquals("-2 0.25 4 0.5", sink.toString());
    }

    @Test
    void aBoundIsRefusedInTheFamilysWordsThroughAHandleAndTheNaturalRead() throws Throwable {
        RuntimeAtom<FloatType, ?> bounded = ATOMS.construct(BOUNDED32);
        MethodHandle read = TextReads.bind(bounded, float.class);
        assertEquals(2.0f, (float) read.invokeExact((CharSequence) "2"));
        AtomValidationException handle = assertThrows(AtomValidationException.class,
                () -> { float unused = (float) read.invokeExact((CharSequence) "2.5"); });
        assertEquals("< 2.5", handle.expected());
        assertEquals(assertThrows(AtomValidationException.class, () -> bounded.read("2.5")).getMessage(),
                handle.getMessage());
        AtomValidationException write = assertThrows(AtomValidationException.class,
                () -> written(bounded.bindWriterTo(float.class), 3.0f));
        assertEquals(assertThrows(AtomValidationException.class, () -> bounded.read("3")).getMessage(),
                write.getMessage());
    }

    @Test
    void aDecimalIsTheExactValueReadAndIsWrittenOnlyWhereTheWidthHoldsIt() throws Throwable {
        RuntimeAtom<FloatType, Float> float32 = FLOAT32;
        RuntimeAtom<FloatType, Double> float64 = FLOAT64;
        MethodHandle read32 = TextReads.bind(float32, BigDecimal.class);
        MethodHandle read64 = TextReads.bind(float64, BigDecimal.class);
        assertEquals(new BigDecimal(0.1f), (BigDecimal) read32.invokeExact((CharSequence) "0.1"));
        assertEquals(new BigDecimal(0.1), (BigDecimal) read64.invokeExact((CharSequence) "0.1"));
        MethodHandle write64 = float64.bindWriterTo(BigDecimal.class);
        StringBuilder sink = new StringBuilder("v=");
        write64.invokeExact(sink, new BigDecimal("0.50"));
        assertEquals("v=0.5", sink.toString());
        write64.invokeExact(sink, new BigDecimal(0.1));
        assertEquals("v=0.50.1", sink.toString());
        AtomValidationException refused = assertThrows(AtomValidationException.class,
                () -> { write64.invokeExact(sink, new BigDecimal("0.1")); });
        assertEquals("the decimal written is no float64 value, and a decimal is written only where a float64 holds it "
                + "exactly", refused.getMessage());
        assertEquals("v=0.50.1", sink.toString());
        MethodHandle bounded = ATOMS.construct(BOUNDED32).bindWriterTo(BigDecimal.class);
        AtomValidationException bound = assertThrows(AtomValidationException.class,
                () -> { bounded.invokeExact(new StringBuilder(), new BigDecimal("3")); });
        assertEquals("\"3\" must be strictly less than 2.5", bound.getMessage());
    }

    @Test
    void aSpecialValueTheTypeHoldsIsNoDecimalForTheTargetToHold() throws Throwable {
        MethodHandle read64 = TextReads.bind(FLOAT64, BigDecimal.class);
        for (String text : List.of(".nan", "-.inf", "1e999")) {
            assertEquals("\"" + text + "\" is no finite float64 value, and a BigDecimal holds only a finite one",
                    assertThrows(ArithmeticException.class,
                            () -> { BigDecimal read = (BigDecimal) read64.invokeExact((CharSequence) text); })
                            .getMessage());
        }
        MethodHandle read32 = TextReads.bind(FLOAT32, BigDecimal.class);
        assertEquals("\"1e39\" is no finite float32 value, and a BigDecimal holds only a finite one",
                assertThrows(ArithmeticException.class,
                        () -> { BigDecimal read = (BigDecimal) read32.invokeExact((CharSequence) "1e39"); })
                        .getMessage());
        MethodHandle strict = TextReads.bind(ATOMS.construct(strict(FloatType.Format.BINARY64)), BigDecimal.class);
        assertEquals("\".nan\" is NaN, not permitted (refuse_nan: true)", assertThrows(AtomValidationException.class,
                () -> { BigDecimal read = (BigDecimal) strict.invokeExact((CharSequence) ".nan"); }).getMessage());
    }

    @Test
    void aSpecialValueAndAFormAreRefusedInTheFamilysWords() throws Throwable {
        RuntimeAtom<FloatType, ?> strict = ATOMS.construct(strict(FloatType.Format.BINARY64));
        assertEquals("not NaN", assertThrows(AtomValidationException.class, () -> strict.read(".nan")).expected());
        for (String text : List.of(".inf", "-.inf", "+.infinity")) {
            assertEquals("\"" + text + "\" is infinite, not permitted (refuse_infinity: true)",
                    assertThrows(AtomValidationException.class, () -> strict.read(text)).getMessage());
        }
        MethodHandle write = strict.bindWriterTo(double.class);
        assertEquals("\".nan\" is NaN, not permitted (refuse_nan: true)", assertThrows(AtomValidationException.class,
                () -> { write.invokeExact(new StringBuilder(), Double.NaN); }).getMessage());
        assertEquals("\"-.inf\" is infinite, not permitted (refuse_infinity: true)",
                assertThrows(AtomValidationException.class,
                        () -> { write.invokeExact(new StringBuilder(), Double.NEGATIVE_INFINITY); }).getMessage());
        for (String text : List.of("0xFF", "0b101", "-0o17")) {
            assertTrue(assertThrows(AtomParseException.class, () -> strict.read(text)).getMessage()
                    .contains("based-integer"), text);
        }
        for (String text : List.of("-.nan", ".NaN", ".infx", "twelve")) {
            assertEquals("\"" + text + "\" does not match integer, float, hex-float, or special-value (§5.6)",
                    assertThrows(AtomParseException.class, () -> strict.read(text)).getMessage());
        }
    }

    @Test
    void aFiniteTextThatRoundsToAnInfinityIsRefusedWhereNoInfinityIsAdmitted() throws Throwable {
        for (FloatType.Format format : FloatType.Format.values()) {
            RuntimeAtom<FloatType, ?> strict = ATOMS.construct(strict(format));
            for (String text : List.of("1e999", "-1e999", "0x1p99999")) {
                AtomValidationException refused = assertThrows(AtomValidationException.class, () -> strict.read(text));
                assertEquals("\"" + text + "\" rounds to an infinity, not permitted (refuse_infinity: true)",
                        refused.getMessage());
                assertEquals("a finite value", refused.expected());
            }
        }
        assertEquals(Double.NEGATIVE_INFINITY,
                (double) TextReads.bind(FLOAT64, double.class).invokeExact((CharSequence) "-1e999"));
    }

    @Test
    void negativeZeroIsRefusedOnReadAndOnWriteLeavingTheSinkAsItWas() throws Throwable {
        RuntimeAtom<FloatType, ?> strict = ATOMS.construct(strict(FloatType.Format.BINARY32));
        AtomValidationException read = assertThrows(AtomValidationException.class, () -> strict.read("-0.0"));
        assertEquals("not negative zero", read.expected());
        MethodHandle write = strict.bindWriterTo(float.class);
        StringBuilder sink = new StringBuilder("v=");
        assertThrows(AtomValidationException.class, () -> { write.invokeExact(sink, -0.0f); });
        assertEquals("v=", sink.toString());
    }

    @Test
    void subnormalIsJudgedAtTheTypesPrecision() {
        RuntimeAtom<FloatType, ?> strict32 = ATOMS.construct(strict(FloatType.Format.BINARY32));
        RuntimeAtom<FloatType, ?> strict64 = ATOMS.construct(strict(FloatType.Format.BINARY64));
        assertEquals("not a subnormal value",
                assertThrows(AtomValidationException.class, () -> strict32.read("1e-40")).expected());
        assertEquals(1e-40, strict64.read("1e-40"));
        assertThrows(AtomValidationException.class, () -> strict64.read("1e-310"));
    }

    @Test
    void theFactsFollowTheDefinition() {
        assertSame(BOUNDED32, ATOMS.construct(BOUNDED32).definition());
        assertEquals(AtomCarriage.NUMBER_OR_STRING, FLOAT32.carriage());
        assertEquals(AtomCarriage.NUMBER_OR_STRING, ATOMS.construct(strict(FloatType.Format.BINARY32)).carriage());
    }

    @Test
    void theExactHostTypesAreListedByDirectionAndNamedInARefusal() {
        assertEquals(Set.of(float.class, Float.class, BigDecimal.class, String.class),
                FLOAT32.readTypes());
        assertEquals(Set.of(float.class, Float.class, BigDecimal.class, String.class),
                FLOAT32.writeTypes());
        assertEquals(Set.of(double.class, Double.class, BigDecimal.class, String.class),
                FLOAT64.readTypes());
        assertEquals(Set.of(double.class, Double.class, BigDecimal.class, String.class),
                FLOAT64.writeTypes());
        String refusal = assertThrows(AtomBindException.class,
                () -> TextReads.bind(FLOAT64, float.class)).getMessage();
        assertTrue(refusal.contains("double") && refusal.contains("java.lang.Double"), refusal);
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(FLOAT32, String.class);
        MethodHandle write = FLOAT32.bindWriterTo(String.class);
        assertEquals(MethodType.methodType(String.class, CharSequence.class), read.type());
        for (String text : List.of("+1_000.50", "1.00", "0x1.8p3", ".5", "-.inf", ".nan")) {
            String held = (String) read.invokeExact((CharSequence) text);
            assertEquals(text, held);
            StringBuilder sink = new StringBuilder();
            write.invokeExact(sink, held);
            assertEquals(text, sink.toString());
        }
        assertThrows(AtomParseException.class, () -> { String unused = (String) read.invokeExact((CharSequence) "0xFF"); });
    }

    @Test
    void aTextAndABoundAreJudgedAtTheTypesWidth() throws Throwable {
        TextRead strict32 = textRead(ATOMS.construct(strict(FloatType.Format.BINARY32)));
        assertEquals("not a subnormal value",
                assertThrows(AtomValidationException.class, () -> strict32.read("1e-40")).expected());
        assertEquals("1e-40", textRead(ATOMS.construct(strict(FloatType.Format.BINARY64))).read("1e-40"));
        FloatType atMostTenth = new FloatType(FloatType.Format.BINARY32, Optional.empty(), Optional.empty(),
                Optional.of(new BigDecimal("0.1")), Optional.empty(), false, false, false, false, false);
        @SuppressWarnings("unchecked")
        RuntimeAtom<FloatType, Float> tenth = (RuntimeAtom<FloatType, Float>) ATOMS.construct(atMostTenth);
        assertEquals("0.1", textRead(tenth).read("0.1"));
        assertTrue(tenth.contains(0.1f));
        assertFalse(tenth.contains(Math.nextUp(0.1f)));
    }

    @Test
    void aRefusedTextWriteQuotesTheTextAndLeavesTheSinkAsItWas() throws Throwable {
        RuntimeAtom<FloatType, ?> strict = ATOMS.construct(strict(FloatType.Format.BINARY32));
        MethodHandle write = strict.bindWriterTo(String.class);
        StringBuilder sink = new StringBuilder("v=");
        AtomValidationException zero = assertThrows(AtomValidationException.class,
                () -> { write.invokeExact(sink, "-0.0"); });
        assertEquals("\"-0.0\" is negative zero, not permitted (refuse_negative_zero: true)", zero.getMessage());
        AtomValidationException bound = assertThrows(AtomValidationException.class,
                () -> { ATOMS.construct(BOUNDED32).bindWriterTo(String.class).invokeExact(sink, "2.5"); });
        assertEquals("\"2.5\" must be strictly less than 2.5", bound.getMessage());
        assertEquals("v=", sink.toString());
    }

    /** A float atom's read of a text as a {@code String}, through the handle a {@code String} position binds. */
    private interface TextRead {
        String read(String text) throws Throwable;
    }

    private static TextRead textRead(RuntimeAtom<FloatType, ?> atom) throws AtomBindException {
        MethodHandle read = TextReads.bind(atom, String.class);
        return text -> (String) read.invokeExact((CharSequence) text);
    }

    // ── The value space: membership, equality, order, measures ───────────────────────────────────

    private static <T> List<T> distinct(RuntimeAtom<FloatType, T> atom, List<T> values) {
        List<T> kept = new java.util.ArrayList<>();
        for (T value : values) {
            if (kept.stream().noneMatch(other -> atom.identity(other).equals(atom.identity(value)))) {
                kept.add(value);
            }
        }
        return kept;
    }

    @Test
    void theFiveSpecialValuesAreFiveValuesEachEqualToItself() {
        RuntimeAtom<FloatType, Double> float64 = FLOAT64;
        List<Double> special = List.of(float64.read("0.0"), float64.read("-0.0"), float64.read(".inf"),
                float64.read("-.inf"), float64.read(".nan"));
        assertEquals(5, distinct(float64, special).size());
        for (Double value : special) {
            assertEquals(float64.identity(value), float64.identity(value));
            assertEquals(float64.identity(value).hashCode(), float64.identity(value).hashCode());
        }
        assertEquals(float64.identity(float64.read(".nan")),
                float64.identity(Double.longBitsToDouble(0x7ff0000000000123L)));
    }

    @Test
    void twoSpellingsOfOneValueAreOneValue() {
        RuntimeAtom<FloatType, Float> float32 = FLOAT32;
        assertEquals(float32.identity(float32.read("1.0")), float32.identity(float32.read("1.00")));
        assertEquals(float32.identity(float32.read("1")), float32.identity(float32.read("0x1p0")));
        assertNotEquals(float32.identity(float32.read("0.0")), float32.identity(float32.read("-0.0")));
    }

    @Test
    void membershipRefusesWhatTheFacetsExcludeWithTheDiagnosticOfARead() {
        RuntimeAtom<FloatType, ?> bounded = ATOMS.construct(BOUNDED32);
        @SuppressWarnings("unchecked")
        RuntimeAtom<FloatType, Float> float32 = (RuntimeAtom<FloatType, Float>) bounded;
        assertTrue(float32.contains(2.0f));
        assertFalse(float32.contains(2.5f));
        AtomValidationException value = assertThrows(AtomValidationException.class, () -> float32.validate(2.5f));
        AtomValidationException text = assertThrows(AtomValidationException.class, () -> float32.read("2.5"));
        assertEquals(text.getMessage(), value.getMessage());
        assertEquals(text.expected(), value.expected());
        assertFalse(float32.contains(Float.NaN));
    }

    @Test
    void membershipJudgesTheFacetsTheFormatHasNoOptionFor() {
        @SuppressWarnings("unchecked")
        RuntimeAtom<FloatType, Float> strict32 =
                (RuntimeAtom<FloatType, Float>) ATOMS.construct(strict(FloatType.Format.BINARY32));
        assertEquals("not negative zero",
                assertThrows(AtomValidationException.class, () -> strict32.validate(-0.0f)).expected());
        assertEquals("not a subnormal value",
                assertThrows(AtomValidationException.class, () -> strict32.validate(1e-40f)).expected());
        assertEquals("not NaN", assertThrows(AtomValidationException.class, () -> strict32.validate(Float.NaN))
                .expected());
        assertTrue(strict32.contains(0.0f));
        assertTrue(FLOAT32.contains(-0.0f));
    }

    @Test
    void anUpperBoundOfZeroAdmitsNegativeZeroAndAnExclusiveOneRefusesBoth() {
        FloatType atMostZero = new FloatType(FloatType.Format.BINARY64, Optional.empty(), Optional.empty(),
                Optional.of(BigDecimal.ZERO), Optional.empty(), false, false, false, false, false);
        FloatType belowZero = new FloatType(FloatType.Format.BINARY64, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.of(BigDecimal.ZERO), false, false, false, false, false);
        @SuppressWarnings("unchecked")
        RuntimeAtom<FloatType, Double> atMost = (RuntimeAtom<FloatType, Double>) ATOMS.construct(atMostZero);
        @SuppressWarnings("unchecked")
        RuntimeAtom<FloatType, Double> below = (RuntimeAtom<FloatType, Double>) ATOMS.construct(belowZero);
        assertTrue(atMost.contains(-0.0) && atMost.contains(0.0));
        assertFalse(below.contains(-0.0) || below.contains(0.0));
        assertFalse(atMost.contains(Double.NaN));
    }

    /**
     * The atom adds nothing to a read: {@code FloatFormat}'s own {@code readFloat} and {@code readDouble} allocate
     * (56 bytes a short text), so the measure is the same read of the atom's format.
     */
    @Test
    void aMillionPrimitiveReadsOfEitherWidthAllocateNoMoreThanTheFormatsOwnRead() throws Throwable {
        assumeTrue(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean
                && bean.isThreadAllocatedMemoryEnabled(), "the JVM counts no thread's allocation");
        MethodType read = MethodType.methodType(double.class, CharSequence.class);
        for (String name : List.of("float32", "float64")) {
            FloatAtom<?> atom = (FloatAtom<?>) ATOMS.instance(name);
            Class<?> primitive = name.equals("float32") ? float.class : double.class;
            MethodHandle bound = TextReads.bind(atom, primitive);
            assertEquals(MethodType.methodType(primitive, CharSequence.class), bound.type());
            MethodHandle direct = MethodHandles.lookup().findVirtual(FloatFormat.class,
                    name.equals("float32") ? "readFloat" : "readDouble",
                    MethodType.methodType(primitive, CharSequence.class)).bindTo(atom.format());
            assertEquals(allocated(direct.asType(read)), allocated(bound.asType(read)), name);
        }
    }

    private static RuntimeAtom<?, ?> x(TsonLibrary library, FloatType definition) {
        return library.atoms().constructors().construct(definition);
    }

    private static AtomTypeConstructor.Builder<FloatType, FloatAtom<?>> registering() {
        return TsonNumeric.builder().constructor(FloatTypeConstructor.class);
    }

    @Test
    void eachWidthIsItsOwnClassAndBindsItsPrimitiveExactly() throws Throwable {
        RuntimeAtom<?, ?> float32 = x(TsonNumeric.LIBRARY, FloatType.FLOAT32);
        RuntimeAtom<?, ?> float64 = x(TsonNumeric.LIBRARY, FloatType.FLOAT64);
        assertSame(Float32Atom.class, float32.getClass());
        assertSame(Float64Atom.class, float64.getClass());
        MethodHandle single = TextReads.bind(float32, float.class);
        assertEquals(MethodType.methodType(float.class, CharSequence.class), single.type());
        assertEquals(1.234f, (float) single.invokeExact((CharSequence) "1.234"));
        MethodHandle wide = TextReads.bind(float64, double.class);
        assertEquals(MethodType.methodType(double.class, CharSequence.class), wide.type());
        assertEquals(1.234, (double) wide.invokeExact((CharSequence) "1.234"));
        StringBuilder sink = new StringBuilder();
        float32.bindWriterTo(float.class).invokeExact(sink, 1.5f);
        float64.bindWriterTo(double.class).invokeExact(sink.append(' '), 0.25);
        assertEquals("1.5 0.25", sink.toString());
        // A float widens to a double on its own grid; a double is no float.
        assertEquals((double) 0.1f, (double) TextReads.bind(float32, double.class).invokeExact((CharSequence) "0.1"));
        assertThrows(AtomBindException.class, () -> TextReads.bind(float64, float.class));
    }

    /** Each width's table is its own: a slice of a longer text read through it, and no other width's primitive. */
    @Test
    void eachWidthReadsASliceThroughItsOwnTable() throws Throwable {
        RuntimeAtom<?, ?> float32 = x(TsonNumeric.LIBRARY, FloatType.FLOAT32);
        RuntimeAtom<?, ?> float64 = x(TsonNumeric.LIBRARY, FloatType.FLOAT64);
        assertEquals(Set.of(Float.class, float.class, String.class, BigDecimal.class), float32.readTypes());
        assertEquals(Set.of(Double.class, double.class, String.class, BigDecimal.class), float64.writeTypes());
        CharSequence text = "[1.5,0.25]";
        MethodHandle single = float32.bindReaderTo(float.class);
        assertEquals(MethodType.methodType(float.class, CharSequence.class, int.class, int.class), single.type());
        assertEquals(1.5f, (float) single.invokeExact(text, 1, 4));
        assertEquals(0.25, (double) float64.bindReaderTo(double.class).invokeExact(text, 5, 9));
        assertEquals("0.25", (String) float64.bindReaderTo(String.class).invokeExact(text, 5, 9));
        assertEquals(1.5, (Object) float64.bindReaderTo(Object.class).invokeExact(text, 1, 4));
        assertEquals(1.5f, float32.read("1.5"));
    }

    @Test
    void theSliceReadOfTheMiddleOfATextIsTheReadOfThatText() {
        String text = "[0x1.8p3,-.inf]";
        assertEquals(FLOAT32.read("0x1.8p3"), FLOAT32.read(text, 1, 8));
        assertEquals(FLOAT64.read("-.inf"), FLOAT64.read(text, 9, 14));
        RuntimeAtom<FloatType, ?> bounded = ATOMS.construct(BOUNDED32);
        assertEquals(assertThrows(AtomValidationException.class, () -> bounded.read("2.5")).getMessage(),
                assertThrows(AtomValidationException.class, () -> bounded.read("[2.5]", 1, 4)).getMessage());
    }

    private static long allocated(MethodHandle read) throws Throwable {
        com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        CharSequence text = "-1.2345678e-3";
        long allocated = 0;
        double total = 0;
        for (int round = 0; round < 2; round++) {
            long before = bean.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < 1_000_000; i++) {
                total += (double) read.invokeExact(text);
            }
            allocated = bean.getCurrentThreadAllocatedBytes() - before;
        }
        assertTrue(total < 0);
        return allocated / 1_000_000;
    }

    @Test
    void aCallersTypeRegisteredOnceIsBoundOnBothWidthsAndTheNamedAtoms() throws Throwable {
        TsonLibrary.Builder numeric = TsonNumeric.builder();
        numeric.constructor(FloatTypeConstructor.class)
                .reads(Held.class, (atom, text, begin, end) -> new Held(atom.format().readDouble(text, begin, end)))
                .writes(Held.class, (atom, sink, value) -> atom.format().write(sink, (double) value.value()));
        TsonLibrary library = numeric.build();
        for (String name : List.of("float32", "float64")) {
            RuntimeAtom<?, ?> named = library.atoms().constructors().instance(name);
            assertTrue(named.readTypes().contains(Held.class) && named.writeTypes().contains(Held.class), name);
            RuntimeAtom<?, ?> plain = ATOMS.instance(name);
            assertFalse(plain.readTypes().contains(Held.class) || plain.writeTypes().contains(Held.class), name);
        }
        RuntimeAtom<?, ?> float32 = library.atoms().constructors().instance("float32");
        assertEquals(new Held((double) 0.1f), (Held) TextReads.bind(float32, Held.class).invokeExact((CharSequence) "0.1"));
        StringBuilder sink = new StringBuilder();
        library.atoms().constructors().instance("float64").bindWriterTo(Held.class).invokeExact(sink, new Held(0.1));
        assertEquals("0.1", sink.toString());
    }

    private static String refusal(Runnable registration) {
        return assertThrows(IllegalArgumentException.class, registration::run).getMessage();
    }

    @Test
    void aRegistrationEitherWidthRefusesIsRefusedForBothAtTheCallNamingTheWidth() {
        MethodHandle doubleRead = MethodHandles.dropArguments(MethodHandles.constant(double.class, 0.0), 0,
                FloatAtom.class, CharSequence.class, int.class, int.class);
        assertEquals("Float64Atom refuses it: double is read already",
                refusal(() -> registering().reads(doubleRead)));
        assertEquals("Float32Atom refuses it: float is read already",
                refusal(() -> registering().reads(MethodHandles.dropArguments(MethodHandles.constant(float.class,
                        0f), 0, FloatAtom.class, CharSequence.class, int.class, int.class))));
        assertEquals("Float64Atom refuses it: java.lang.Double is read already",
                refusal(() -> registering().reads(Double.class, (atom, text, begin, end) -> 0.0)));
        assertEquals("java.math.BigDecimal is written already",
                refusal(() -> registering().writes(BigDecimal.class, (atom, sink, value) -> { })));
        assertEquals("java.lang.Number is a supertype of the natural type java.lang.Float of Float32Atom, whose "
                + "read and write a tree or an Object component asks for",
                refusal(() -> registering().reads(Number.class, (atom, text, begin, end) -> 0.0)));
        assertEquals("double is a primitive type, which an AtomRead would box: offer a handle of type "
                + "(FloatAtom,CharSequence,int,int)double instead",
                refusal(() -> registering().reads(double.class, (atom, text, begin, end) -> 0.0)));
        assertEquals("A read through FloatAtom is a handle of type (FloatAtom,CharSequence,int,int)V, for the type V "
                + "it reads; (Float64Atom,CharSequence,int,int)double is not",
                refusal(() -> registering().reads(MethodHandles.dropArguments(MethodHandles.constant(double.class,
                        0.0), 0, Float64Atom.class, CharSequence.class, int.class, int.class))));
        AtomTypeConstructor.Builder<FloatType, FloatAtom<?>> builder = registering()
                .reads(Held.class, (atom, text, begin, end) -> new Held(0.0));
        assertEquals("io.ltr8.tson.numeric.Held is read already",
                refusal(() -> builder.reads(Held.class, (atom, text, begin, end) -> new Held(1.0))));
        // A refused registration reaches neither width.
        assertThrows(IllegalArgumentException.class, () -> builder.reads(doubleRead));
        FloatAtom<?> built = builder.build().construct(FloatType.FLOAT32);
        assertEquals(x(TsonNumeric.LIBRARY, FloatType.FLOAT32).readTypes().size() + 1, built.readTypes().size());
    }

    private static final String JUST_ABOVE_TENTH = "0.10000000000000000001";
    private static final String JUST_BELOW_TENTH = "0.09999999999999999999";
    /** A float of either width away from the float nearest 0.1, on each side. */
    private static final String PAST_TENTH = "0.1000001";
    private static final String SHORT_OF_TENTH = "0.0999999";

    private static RuntimeAtom<FloatType, ?> bounded(FloatType.Format format, String min, String exclusiveMin,
            String max, String exclusiveMax) {
        return ATOMS.construct(new FloatType(format, decimal(min), decimal(exclusiveMin), decimal(max),
                decimal(exclusiveMax), false, false, false, false, false));
    }

    private static Optional<BigDecimal> decimal(String text) {
        return Optional.ofNullable(text).map(BigDecimal::new);
    }

    @Test
    void float32MaxAdmitsTheTextAtTheBoundAsBothRoundToOneFloat() {
        assertEquals(0.1f, bounded(FloatType.Format.BINARY32, null, null, "0.1", null).read("0.1"));
    }

    @Test
    void float64MaxAdmitsATextAboveItThatRoundsOntoIt() {
        assertEquals(0.1, bounded(FloatType.Format.BINARY64, null, null, "0.1", null).read(JUST_ABOVE_TENTH));
        AtomValidationException refused = assertThrows(AtomValidationException.class,
                () -> bounded(FloatType.Format.BINARY64, null, null, "0.1", null).read(PAST_TENTH));
        assertEquals("\"" + PAST_TENTH + "\" is greater than the maximum 0.1", refused.getMessage());
        assertEquals("<= 0.1", refused.expected());
    }

    @Test
    void theBoundsAreRoundedToTheGridForBothFormats() {
        for (FloatType.Format format : FloatType.Format.values()) {
            RuntimeAtom<FloatType, ?> max = bounded(format, null, null, "0.1", null);
            max.read("0.1");
            max.read(JUST_ABOVE_TENTH);
            assertThrows(AtomValidationException.class, () -> max.read(PAST_TENTH), format.typeName());

            RuntimeAtom<FloatType, ?> exclusiveMax = bounded(format, null, null, null, "0.1");
            assertEquals("\"0.1\" must be strictly less than 0.1",
                    assertThrows(AtomValidationException.class, () -> exclusiveMax.read("0.1")).getMessage());
            assertEquals("\"" + JUST_BELOW_TENTH + "\" must be strictly less than 0.1",
                    assertThrows(AtomValidationException.class, () -> exclusiveMax.read(JUST_BELOW_TENTH))
                            .getMessage());
            exclusiveMax.read(SHORT_OF_TENTH);

            RuntimeAtom<FloatType, ?> min = bounded(format, "0.1", null, null, null);
            min.read("0.1");
            min.read(JUST_BELOW_TENTH);
            assertEquals("\"" + SHORT_OF_TENTH + "\" is less than the minimum 0.1",
                    assertThrows(AtomValidationException.class, () -> min.read(SHORT_OF_TENTH)).getMessage());

            RuntimeAtom<FloatType, ?> exclusiveMin = bounded(format, null, "0.1", null, null);
            assertThrows(AtomValidationException.class, () -> exclusiveMin.read("0.1"), format.typeName());
            assertThrows(AtomValidationException.class, () -> exclusiveMin.read(JUST_ABOVE_TENTH), format.typeName());
            exclusiveMin.read(PAST_TENTH);
        }
    }

    @Test
    void aHexFloatIsJudgedOnTheValueItRoundsTo() {
        RuntimeAtom<FloatType, ?> max = bounded(FloatType.Format.BINARY64, null, null, "1", null);
        assertEquals(1.0, max.read("0x1p0"));
        assertThrows(AtomValidationException.class, () -> max.read("0x1.0000000000001p0"));
        assertEquals(1.0, max.read("0x1.000000000000001p0"));
    }

    @Test
    void positiveInfinityIsAboveEveryUpperBound() {
        assertThrows(AtomValidationException.class,
                () -> bounded(FloatType.Format.BINARY64, null, null, "1e300", null).read("+.inf"));
        assertThrows(AtomValidationException.class,
                () -> bounded(FloatType.Format.BINARY32, null, null, "3e38", null).read(".inf"));
    }

    @Test
    void theSpecialValuesAreWrittenInTheGrammarsSpelling() {
        StringBuilder sink = new StringBuilder();
        for (double value : List.of(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            FLOAT64.write(sink.append(' '), value);
        }
        assertEquals(" .nan .inf -.inf", sink.toString());
    }

    // ── the forms a float reads, its special values, its flags and its bounds ──

    private static FloatType flags(FloatType.Format format, Optional<BigDecimal> min, boolean refuseNan,
            boolean refuseInfinity, boolean refuseOverflow, boolean refuseSubnormal, boolean refuseNegativeZero) {
        return new FloatType(format, min, Optional.empty(), Optional.empty(), Optional.empty(), refuseNan,
                refuseInfinity, refuseOverflow, refuseSubnormal, refuseNegativeZero);
    }

    private static double readDouble(RuntimeAtom<FloatType, ?> atom, String text) throws Throwable {
        return (double) TextReads.bind(atom, double.class).invokeExact((CharSequence) text);
    }

    @Test
    void aFloatIsAnIntegerAFloatOrAHexFloatForm() throws Throwable {
        assertEquals(42.0, readDouble(FLOAT64, "42"));
        assertEquals(199.90, readDouble(FLOAT64, "199.90"), 0.0001);
        // 1.5 * 2^3, 0.5 * 2^1, and hex 18 * 2^0.
        assertEquals(12.0, readDouble(FLOAT64, "0x1.8p3"), 0.0);
        assertEquals(1.0, readDouble(FLOAT64, "0x.8p1"), 0.0);
        assertEquals(24.0, readDouble(FLOAT64, "0x1_8.0p0"), 0.0);
        // §5.6: a float atom accepts integer, float, hex-float and special-value, not based-integer.
        for (String text : List.of("0xFF", "twelve", "0b101")) {
            assertThrows(AtomParseException.class, () -> FLOAT64.read(text), text);
        }
        assertThrows(AtomParseException.class, () -> bounded(FloatType.Format.BINARY64, null, null, "10", null)
                .read("0xFF"));
    }

    @Test
    void theSpecialValuesReadWithTheirIeeeMeaning() throws Throwable {
        assertTrue(Double.isNaN(readDouble(FLOAT64, ".nan")));
        assertTrue(Double.isNaN(FLOAT64.read(".nan")));
        assertEquals(Double.POSITIVE_INFINITY, readDouble(FLOAT64, ".inf"));
        assertEquals(Double.NEGATIVE_INFINITY, readDouble(FLOAT64, "-.inf"));
    }

    @Test
    void eachFlagRefusesItsValueAlone() throws Throwable {
        Optional<BigDecimal> none = Optional.empty();
        RuntimeAtom<FloatType, ?> noNan = ATOMS.construct(flags(FloatType.Format.BINARY64, none, true, false, false,
                false, false));
        assertEquals("\".nan\" is NaN, not permitted (refuse_nan: true)",
                assertThrows(AtomValidationException.class, () -> noNan.read(".nan")).getMessage());
        RuntimeAtom<FloatType, ?> noInfinity = ATOMS.construct(flags(FloatType.Format.BINARY64, none, false, true,
                false, false, false));
        assertThrows(AtomValidationException.class, () -> noInfinity.read(".inf"));
        assertEquals("\"+.inf\" is infinite, not permitted (refuse_infinity: true)",
                assertThrows(AtomValidationException.class, () -> noInfinity.read("+.inf")).getMessage());
        assertThrows(AtomValidationException.class, () -> ATOMS.construct(flags(FloatType.Format.BINARY64, none,
                false, false, false, true, false)).read("4.9e-324"));
        RuntimeAtom<FloatType, ?> noNegativeZero = ATOMS.construct(flags(FloatType.Format.BINARY64, none, false,
                false, false, false, true));
        assertThrows(AtomValidationException.class, () -> noNegativeZero.read("-0.0"));
        assertEquals(0.0, readDouble(noNegativeZero, "0.0"));
    }

    @Test
    void aFiniteTextRoundingToAnInfinityIsRefusedWhereOnlyTheInfinitiesAre() {
        for (FloatType.Format format : FloatType.Format.values()) {
            RuntimeAtom<FloatType, ?> refusing = ATOMS.construct(flags(format, Optional.empty(), false, true, false,
                    false, false));
            for (String text : List.of("1e999", "-1e999", "0x1p99999")) {
                assertEquals("\"" + text + "\" rounds to an infinity, not permitted (refuse_infinity: true)",
                        assertThrows(AtomValidationException.class, () -> refusing.read(text)).getMessage());
            }
        }
    }

    @Test
    void refuseOverflowRefusesAFiniteTextRoundingToAnInfinityAndReadsTheInfinities() throws Throwable {
        for (FloatType.Format format : FloatType.Format.values()) {
            RuntimeAtom<FloatType, ?> refusing = ATOMS.construct(flags(format, Optional.empty(), false, false, true,
                    false, false));
            for (String text : List.of("1e999", "-1e999", "0x1p99999")) {
                AtomValidationException refused = assertThrows(AtomValidationException.class,
                        () -> refusing.read(text));
                assertEquals("\"" + text + "\" rounds to an infinity, not permitted (refuse_overflow: true)",
                        refused.getMessage());
                assertEquals("a finite value", refused.expected());
            }
            assertEquals(Double.POSITIVE_INFINITY, readDouble(refusing, ".inf"));
            assertEquals(Double.NEGATIVE_INFINITY, readDouble(refusing, "-.inf"));
        }
        assertEquals(Double.POSITIVE_INFINITY, readDouble(FLOAT64, "1e999"));
    }

    @Test
    void refuseInfinityStillRefusesAnInfinityTheBoundAdmits() {
        assertThrows(AtomValidationException.class, () -> ATOMS.construct(flags(FloatType.Format.BINARY64,
                Optional.of(BigDecimal.ZERO), false, true, false, false, false)).read(".inf"));
    }

    @Test
    void nanIsOutsideEveryBoundWhateverRefuseNanSays() {
        assertEquals(">= 0", assertThrows(AtomValidationException.class,
                () -> bounded(FloatType.Format.BINARY64, "0", null, null, null).read(".nan")).expected());
        assertThrows(AtomValidationException.class,
                () -> bounded(FloatType.Format.BINARY64, null, null, null, "1").read(".nan"));
        assertThrows(AtomValidationException.class,
                () -> bounded(FloatType.Format.BINARY32, null, "0", null, null).read(".nan"));
    }

    @Test
    void negativeInfinityIsBelowEveryLowerBoundAndEachInfinityMeetsTheBoundOnItsOtherSide() {
        assertThrows(AtomValidationException.class,
                () -> bounded(FloatType.Format.BINARY64, "0", null, null, null).read("-.inf"));
        assertThrows(AtomValidationException.class,
                () -> bounded(FloatType.Format.BINARY64, null, "-1e300", null, null).read("-.inf"));
        assertEquals(Double.POSITIVE_INFINITY, bounded(FloatType.Format.BINARY64, "0", null, null, null).read(".inf"));
        assertEquals(Double.NEGATIVE_INFINITY, bounded(FloatType.Format.BINARY64, null, null, "0", null).read("-.inf"));
    }

    @Test
    void eachWidthReadsAtItsOwnPrecision() {
        // A float32 is read at its own precision, not by way of a double.
        Float single = FLOAT32.read("3.14");
        assertEquals(3.14f, single);
        assertInstanceOf(Double.class, FLOAT64.read("3.14"));
    }

    @Test
    void aWriteFormatsAtTheWidthsOwnPrecision() throws Throwable {
        // From the float itself: a float widened to a double first can gain noise digits, as 0.1f does.
        float tenth = (float) TextReads.bind(FLOAT32, float.class).invokeExact((CharSequence) "0.1");
        StringBuilder sink = new StringBuilder();
        FLOAT32.write(sink, tenth);
        assertEquals(Float.toString(tenth), sink.toString());
        assertEquals("0.1", sink.toString());
        StringBuilder wide = new StringBuilder();
        FLOAT64.write(wide, readDouble(FLOAT64, "12.5"));
        assertEquals("12.5", wide.toString());
    }
}
