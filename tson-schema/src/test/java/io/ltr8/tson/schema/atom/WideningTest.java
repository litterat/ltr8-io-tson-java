package io.ltr8.tson.schema.atom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/**
 * {@link Widening} over a table of handles keyed by type, in the order a refusal lists them. A read here takes
 * nothing and a write a sink alone, so the handle chosen shows in the value it answers or the text it writes; the
 * slice handles show that whatever a handle takes beside the value is kept.
 */
class WideningTest {

    private static int parse(CharSequence text, int begin, int end) {
        return Integer.parseInt(text, begin, end, 10);
    }

    private static void write(StringBuilder sink, long value) {
        sink.append(value);
    }

    private static void append(StringBuilder sink, String label, Object value) {
        sink.append(label).append(' ').append(value);
    }

    private static void appendClass(StringBuilder sink, Object value) {
        sink.append(value.getClass().getSimpleName()).append(' ').append(value);
    }

    private static final MethodHandle READ_INT;
    private static final MethodHandle WRITE_LONG;
    private static final MethodHandle APPEND;
    private static final MethodHandle APPEND_CLASS;

    static {
        try {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            READ_INT = lookup.findStatic(WideningTest.class, "parse",
                    MethodType.methodType(int.class, CharSequence.class, int.class, int.class));
            WRITE_LONG = lookup.findStatic(WideningTest.class, "write",
                    MethodType.methodType(void.class, StringBuilder.class, long.class));
            APPEND = lookup.findStatic(WideningTest.class, "append",
                    MethodType.methodType(void.class, StringBuilder.class, String.class, Object.class));
            APPEND_CLASS = lookup.findStatic(WideningTest.class, "appendClass",
                    MethodType.methodType(void.class, StringBuilder.class, Object.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static final Map<Class<?>, MethodHandle> SLICE_READS = Map.of(int.class, READ_INT);
    private static final Map<Class<?>, MethodHandle> SINK_WRITES = Map.of(long.class, WRITE_LONG);

    /** Reads answering a constant each, from pairs of a type and its value. */
    private static Map<Class<?>, MethodHandle> reads(Object... typesAndValues) {
        Map<Class<?>, MethodHandle> reads = new LinkedHashMap<>();
        for (int i = 0; i < typesAndValues.length; i += 2) {
            Class<?> type = (Class<?>) typesAndValues[i];
            reads.put(type, MethodHandles.constant(type, typesAndValues[i + 1]));
        }
        return reads;
    }

    /** Writes each naming its own type before the value, so the write chosen shows in the text. */
    private static Map<Class<?>, MethodHandle> writes(Class<?>... types) {
        Map<Class<?>, MethodHandle> writes = new LinkedHashMap<>();
        for (Class<?> type : types) {
            writes.put(type, MethodHandles.insertArguments(APPEND, 1, type.getSimpleName())
                    .asType(MethodType.methodType(void.class, StringBuilder.class, type)));
        }
        return writes;
    }

    private static Object read(Map<Class<?>, MethodHandle> reads, Class<?> target) throws Throwable {
        MethodHandle read = Widening.reader(reads, target);
        assertEquals(MethodType.methodType(target), read.type());
        return read.invoke();
    }

    private static String write(Map<Class<?>, MethodHandle> writes, Class<?> type, Object value) throws Throwable {
        MethodHandle write = Widening.writer(writes, type);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, type), write.type());
        StringBuilder sink = new StringBuilder();
        write.invoke(sink, value);
        return sink.toString();
    }

    private static String readRefusal(Map<Class<?>, MethodHandle> reads, Class<?> target) {
        return assertThrows(AtomBindException.class, () -> Widening.reader(reads, target)).getMessage();
    }

    private static String writeRefusal(Map<Class<?>, MethodHandle> writes, Class<?> type) {
        return assertThrows(AtomBindException.class, () -> Widening.writer(writes, type)).getMessage();
    }

    @Test
    void anOfferedReadIsItself() throws Throwable {
        assertSame(READ_INT, Widening.reader(SLICE_READS, int.class));
    }

    @Test
    void eachOfferedTypeReadsItselfOverEveryWidening() throws Throwable {
        Map<Class<?>, MethodHandle> all = reads(boolean.class, true, byte.class, (byte) 1, char.class, 'c',
                short.class, (short) 2, int.class, 3, long.class, 4L, float.class, 5f, double.class, 6d,
                BigInteger.class, BigInteger.TEN);
        for (Map.Entry<Class<?>, MethodHandle> read : all.entrySet()) {
            assertSame(read.getValue(), Widening.reader(all, read.getKey()));
        }
    }

    @Test
    void aWiderTargetKeepsTheReadsParameters() throws Throwable {
        MethodHandle wide = Widening.reader(SLICE_READS, long.class);
        assertEquals(MethodType.methodType(long.class, CharSequence.class, int.class, int.class), wide.type());
        assertEquals(42L, (long) wide.invokeExact((CharSequence) "[42]", 1, 3));
        assertEquals(BigInteger.valueOf(42),
                (BigInteger) Widening.reader(SLICE_READS, BigInteger.class).invokeExact((CharSequence) "42", 0, 2));
        assertEquals(new BigDecimal(42),
                (BigDecimal) Widening.reader(SLICE_READS, BigDecimal.class).invokeExact((CharSequence) "42", 0, 2));
    }

    @Test
    void eachLosslessPrimitiveWideningReachesTheWiderType() throws Throwable {
        assertEquals((short) 7, read(reads(byte.class, (byte) 7), short.class));
        assertEquals(300, read(reads(short.class, (short) 300), int.class));
        assertEquals(65, read(reads(char.class, 'A'), int.class));
        assertEquals(100_000L, read(reads(int.class, 100_000), long.class));
        assertEquals(16_777_217d, read(reads(int.class, 16_777_217), double.class));
        assertEquals(0.5d, read(reads(float.class, 0.5f), double.class));
        assertEquals(-3d, read(reads(byte.class, (byte) -3), double.class));
        assertEquals(65L, read(reads(char.class, 'A'), long.class));
    }

    @Test
    void aRoundingOrNarrowingReadIsRefused() {
        assertEquals("No reader reaches short: the format reads int", readRefusal(SLICE_READS, short.class));
        assertEquals("No reader reaches float: the format reads int", readRefusal(reads(int.class, 0), float.class));
        assertEquals("No reader reaches float: the format reads long",
                readRefusal(reads(long.class, 0L), float.class));
        assertEquals("No reader reaches double: the format reads long",
                readRefusal(reads(long.class, 0L), double.class));
        assertEquals("No reader reaches int: the format reads long", readRefusal(reads(long.class, 0L), int.class));
        assertEquals("No reader reaches char: the format reads short",
                readRefusal(reads(short.class, (short) 0), char.class));
        assertEquals("No reader reaches int: the format reads boolean",
                readRefusal(reads(boolean.class, true), int.class));
    }

    @Test
    void aPrimitiveReadWidensBoxesAndWidensAsAReference() throws Throwable {
        assertEquals(42, read(reads(int.class, 42), Integer.class));
        assertEquals(42L, read(reads(int.class, 42), Long.class));
        assertEquals(65, read(reads(char.class, 'A'), Number.class));
        assertEquals(42, read(reads(int.class, 42), Number.class));
    }

    @Test
    void aReferenceReadReachesItsSupertypesAlone() throws Throwable {
        assertEquals(BigInteger.TWO, read(reads(BigInteger.class, BigInteger.TWO), Number.class));
        assertEquals(BigInteger.TWO, read(reads(BigInteger.class, BigInteger.TWO), Comparable.class));
        assertEquals("No reader reaches java.math.BigInteger: the format reads java.lang.Number",
                readRefusal(reads(Number.class, BigInteger.TWO), BigInteger.class));
        assertEquals("No reader reaches int: the format reads java.lang.Integer",
                readRefusal(reads(Integer.class, 42), int.class));
    }

    @Test
    void anIntegralReadReachesBigIntegerAndBigDecimal() throws Throwable {
        assertEquals(BigInteger.valueOf(-7), read(reads(int.class, -7), BigInteger.class));
        assertEquals(BigInteger.valueOf(Long.MIN_VALUE), read(reads(long.class, Long.MIN_VALUE), BigInteger.class));
        assertEquals(BigInteger.valueOf(-128), read(reads(byte.class, (byte) -128), BigInteger.class));
        BigDecimal decimal = (BigDecimal) read(reads(BigInteger.class, new BigInteger("12345678901234567890")),
                BigDecimal.class);
        assertEquals(new BigDecimal("12345678901234567890"), decimal);
        assertEquals(0, decimal.scale());
        assertEquals(BigDecimal.valueOf(Long.MIN_VALUE), read(reads(long.class, Long.MIN_VALUE), BigDecimal.class));
        assertEquals(BigDecimal.valueOf(-7), read(reads(int.class, -7), BigDecimal.class));
    }

    @Test
    void noFloatingOrBoxedReadReachesBigIntegerOrBigDecimal() {
        Map<Class<?>, MethodHandle> floating = reads(double.class, 0d, float.class, 0f);
        assertEquals("No reader reaches java.math.BigDecimal: the format reads double, float",
                readRefusal(floating, BigDecimal.class));
        assertEquals("No reader reaches java.math.BigInteger: the format reads double, float",
                readRefusal(floating, BigInteger.class));
        assertEquals("No reader reaches java.math.BigDecimal: the format reads java.lang.Long",
                readRefusal(reads(Long.class, 0L), BigDecimal.class));
        assertEquals("No reader reaches java.math.BigInteger: the format reads java.lang.Long",
                readRefusal(reads(Long.class, 0L), BigInteger.class));
        assertEquals("No reader reaches java.math.BigInteger: the format reads java.math.BigDecimal",
                readRefusal(reads(BigDecimal.class, BigDecimal.ONE), BigInteger.class));
    }

    @Test
    void theNearestReadBelowTheTargetIsChosen() throws Throwable {
        assertEquals(3L, read(reads(byte.class, (byte) 1, short.class, (short) 2, int.class, 3), long.class));
        assertEquals(2L, read(reads(int.class, 1, long.class, 2L), Object.class));
        assertEquals(new BigDecimal("199.90"),
                read(reads(int.class, 1, long.class, 2L, BigDecimal.class, new BigDecimal("199.90")), Number.class));
        assertEquals(BigInteger.TEN,
                read(reads(int.class, 1, long.class, 2L, BigInteger.class, BigInteger.TEN), Number.class));
        assertEquals(BigDecimal.TEN,
                read(reads(int.class, 1, long.class, 2L, BigInteger.class, BigInteger.TEN), BigDecimal.class));
    }

    @Test
    void incomparableNearestReadsTie() {
        assertEquals("The readers of int, float tie for double: the format reads int, float",
                readRefusal(reads(int.class, 0, float.class, 0f), double.class));
        assertEquals("The readers of int, java.time.Duration tie for java.lang.Object: the format reads int, "
                + "java.time.Duration", readRefusal(reads(int.class, 0, Duration.class, Duration.ZERO), Object.class));
        assertEquals("The readers of long, java.util.concurrent.atomic.AtomicLong tie for java.lang.Number: the "
                + "format reads int, long, java.util.concurrent.atomic.AtomicLong",
                readRefusal(reads(int.class, 0, long.class, 0L, AtomicLong.class, new AtomicLong()), Number.class));
    }

    @Test
    void aReadRefusalNamesTheTargetAndEveryReadOffered() {
        assertEquals("No reader reaches int: the format reads long, double",
                readRefusal(reads(long.class, 0L, double.class, 0d), int.class));
        assertEquals("No reader reaches int: the format reads nothing", readRefusal(Map.of(), int.class));
    }

    @Test
    void eachOfferedTypeWritesItselfOverEveryWidening() throws Throwable {
        Map<Class<?>, MethodHandle> all = writes(boolean.class, byte.class, char.class, short.class, int.class,
                long.class, float.class, double.class, BigInteger.class);
        for (Map.Entry<Class<?>, MethodHandle> write : all.entrySet()) {
            assertSame(write.getValue(), Widening.writer(all, write.getKey()));
        }
    }

    @Test
    void aWriteTakesANarrowerTypeOrABoxKeepingItsSink() throws Throwable {
        StringBuilder sink = new StringBuilder();
        MethodHandle narrow = Widening.writer(SINK_WRITES, int.class);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, int.class), narrow.type());
        narrow.invokeExact(sink, 7);
        Widening.writer(SINK_WRITES, Long.class).invokeExact(sink.append(' '), (Long) 8L);
        assertEquals("7 8", sink.toString());
    }

    @Test
    void eachLosslessPrimitiveWideningTakesTheWiderWrite() throws Throwable {
        assertEquals("short 7", write(writes(short.class), byte.class, (byte) 7));
        assertEquals("int 300", write(writes(int.class), short.class, (short) 300));
        assertEquals("int 65", write(writes(int.class), char.class, 'A'));
        assertEquals("long 100000", write(writes(long.class), int.class, 100_000));
        assertEquals("double 1.6777217E7", write(writes(double.class), int.class, 16_777_217));
        assertEquals("double 0.5", write(writes(double.class), float.class, 0.5f));
        assertEquals("double -3.0", write(writes(double.class), byte.class, (byte) -3));
        assertEquals("long 65", write(writes(long.class), char.class, 'A'));
    }

    @Test
    void aRoundingOrNarrowingWriteIsRefused() {
        assertEquals("No writer takes double: the format writes long", writeRefusal(SINK_WRITES, double.class));
        assertEquals("No writer takes int: the format writes float", writeRefusal(writes(float.class), int.class));
        assertEquals("No writer takes long: the format writes float", writeRefusal(writes(float.class), long.class));
        assertEquals("No writer takes long: the format writes double",
                writeRefusal(writes(double.class), long.class));
        assertEquals("No writer takes long: the format writes int", writeRefusal(writes(int.class), long.class));
        assertEquals("No writer takes short: the format writes char", writeRefusal(writes(char.class), short.class));
    }

    @Test
    void aPrimitiveWidensBoxesAndWidensToAReferenceWrite() throws Throwable {
        assertEquals("Integer 42", write(writes(Integer.class), int.class, 42));
        assertEquals("Long 42", write(writes(Long.class), int.class, 42));
        Map<Class<?>, MethodHandle> number = Map.of(Number.class,
                APPEND_CLASS.asType(MethodType.methodType(void.class, StringBuilder.class, Number.class)));
        assertEquals("Integer 42", write(number, int.class, 42));
    }

    @Test
    void aReferenceTakesASupertypesWriteAlone() throws Throwable {
        assertEquals("Number 2", write(writes(Number.class), BigInteger.class, BigInteger.TWO));
        assertEquals("Object 2", write(writes(Object.class), BigInteger.class, BigInteger.TWO));
        assertEquals("No writer takes java.lang.Number: the format writes java.math.BigInteger",
                writeRefusal(writes(BigInteger.class), Number.class));
    }

    @Test
    void aBoxUnboxesToItsOwnPrimitiveOnlyWhereNoWriteIsReachedByWidening() throws Throwable {
        assertEquals("int 42", write(writes(int.class), Integer.class, 42));
        assertEquals("Number 42", write(writes(int.class, Number.class), Integer.class, 42));
        assertEquals("No writer takes java.lang.Integer: the format writes long",
                writeRefusal(writes(long.class), Integer.class));
    }

    @Test
    void anIntegralTakesABigIntegerOrBigDecimalWrite() throws Throwable {
        assertEquals("BigInteger " + Long.MAX_VALUE, write(writes(BigInteger.class), long.class, Long.MAX_VALUE));
        assertEquals("BigInteger -3", write(writes(BigInteger.class), int.class, -3));
        assertEquals("BigDecimal 12345678901234567890",
                write(writes(BigDecimal.class), BigInteger.class, new BigInteger("12345678901234567890")));
        assertEquals("BigDecimal " + Long.MIN_VALUE, write(writes(BigDecimal.class), long.class, Long.MIN_VALUE));
        assertEquals("BigDecimal -3", write(writes(BigDecimal.class), int.class, -3));
    }

    @Test
    void noFloatingOrBoxedValueTakesABigIntegerOrBigDecimalWrite() {
        assertEquals("No writer takes double: the format writes java.math.BigDecimal",
                writeRefusal(writes(BigDecimal.class), double.class));
        assertEquals("No writer takes java.lang.Long: the format writes java.math.BigDecimal",
                writeRefusal(writes(BigDecimal.class), Long.class));
        assertEquals("No writer takes double: the format writes java.math.BigInteger",
                writeRefusal(writes(BigInteger.class), double.class));
    }

    @Test
    void theNearestWriteAboveTheTypeIsChosen() throws Throwable {
        assertEquals("short 7", write(writes(short.class, int.class, long.class), byte.class, (byte) 7));
        assertEquals("BigInteger 5", write(writes(BigInteger.class, BigDecimal.class), long.class, 5L));
    }

    @Test
    void incomparableNearestWritesTie() {
        assertEquals("The writers of long, double tie for int: the format writes long, double",
                writeRefusal(writes(long.class, double.class), int.class));
        assertEquals("The writers of java.lang.Integer, long tie for int: the format writes java.lang.Integer, long",
                writeRefusal(writes(Integer.class, long.class), int.class));
    }

    @Test
    void aWriteRefusalNamesTheTypeAndEveryWriteOffered() {
        assertEquals("No writer takes long: the format writes int, float",
                writeRefusal(writes(int.class, float.class), long.class));
        assertEquals("No writer takes int: the format writes nothing", writeRefusal(Map.of(), int.class));
    }
}
