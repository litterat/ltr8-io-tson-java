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
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.numeric.IntegerTypeConstructor.BigAtom;
import io.ltr8.tson.numeric.IntegerTypeConstructor.Int16Atom;
import io.ltr8.tson.numeric.IntegerTypeConstructor.Int32Atom;
import io.ltr8.tson.numeric.IntegerTypeConstructor.Int64Atom;
import io.ltr8.tson.numeric.IntegerTypeConstructor.Int8Atom;
import io.ltr8.tson.numeric.IntegerTypeConstructor.IntegerAtom;
import io.ltr8.tson.numeric.schema.IntegerSize;
import io.ltr8.tson.numeric.schema.IntegerType;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomLibrary;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomRead;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.AtomWrite;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class IntegerTypeConstructorTest {

    /** A read through the atom's own judged range read, and a write through its own judgement then the format. */
    private static final AtomRead<IntegerAtom<?>, WrappedInteger> JUDGED_READ =
            (atom, text, begin, end) -> new WrappedInteger(atom.readBigInteger(text, begin, end));

    private static final AtomWrite<IntegerAtom<?>, WrappedInteger> JUDGED_WRITE = (atom, sink, value) -> {
        atom.validateBigInteger(value.value());
        atom.format().write(sink, value.value());
    };

    /** The same through the format alone, which judges neither {@code members} nor a width past its bound. */
    private static final AtomRead<IntegerAtom<?>, WrappedInteger> FORMAT_READ =
            (atom, text, begin, end) -> new WrappedInteger(atom.format().readBigInteger(text, begin, end));

    private static final AtomWrite<IntegerAtom<?>, WrappedInteger> FORMAT_WRITE =
            (atom, sink, value) -> atom.format().write(sink, value.value());

    private static final TsonLibrary JUDGED = library(JUDGED_READ, JUDGED_WRITE);

    private static TsonLibrary library(AtomRead<IntegerAtom<?>, WrappedInteger> read,
            AtomWrite<IntegerAtom<?>, WrappedInteger> write) {
        var numeric = TsonNumeric.builder();
        numeric.constructor(IntegerTypeConstructor.class).reads(WrappedInteger.class, read)
                .writes(WrappedInteger.class, write);
        return numeric.build();
    }

    private static AtomTypeConstructor.Builder<IntegerType, IntegerAtom<?>> registering() {
        return TsonNumeric.builder().constructor(IntegerTypeConstructor.class);
    }

    private static IntegerType sized(int bits, boolean signed) {
        return new IntegerType(new IntegerSize(bits, signed));
    }

    private static IntegerType facets(IntegerSize size, BigInteger min, BigInteger exclusiveMin, BigInteger max,
            BigInteger exclusiveMax, BigInteger multipleOf, List<BigInteger> members) {
        return new IntegerType(Optional.ofNullable(size), Optional.ofNullable(min), Optional.ofNullable(exclusiveMin),
                Optional.ofNullable(max), Optional.ofNullable(exclusiveMax), Optional.ofNullable(multipleOf),
                Optional.ofNullable(members));
    }

    private static BigInteger big(long value) {
        return BigInteger.valueOf(value);
    }

    /** {@code uint16 ^ { members: [80 443 8080] } }. */
    private static final IntegerType PORTS = facets(new IntegerSize(16, false), null, null, null, null, null,
            List.of(big(80), big(443), big(8080)));

    /** A width too wide to fold into the format's bounds, judged beside it. */
    private static final IntegerType VAST_UNSIGNED = new IntegerType(new IntegerSize(BigInteger.valueOf(4_000),
            false));

    private static final IntegerType VAST_SIGNED = new IntegerType(new IntegerSize(BigInteger.valueOf(4_000), true));

    /** Those whose bounds and members leave the width's atom class. */
    private static final List<IntegerType> UNNARROWED = Stream.concat(
            Stream.of(8, 16, 32, 64, 128, 256).flatMap(bits -> Stream.of(sized(bits, true), sized(bits, false))),
            Stream.of(IntegerType.UNCONSTRAINED, VAST_UNSIGNED, VAST_SIGNED,
                    facets(new IntegerSize(8, true), null, null, null, null, null, List.of(big(-1), big(7))),
                    facets(null, null, null, null, null, null, List.of(BigInteger.ONE,
                            new BigInteger("99999999999999999999"))),
                    facets(null, big(-3), null, null, null, big(3), null))).toList();

    /** Those whose bounds or members narrow the atom class below the width's. */
    private static final List<IntegerType> NARROWED = List.of(PORTS,
            facets(new IntegerSize(32, true), BigInteger.ZERO, null, BigInteger.TEN, null, null, null),
            facets(new IntegerSize(64, true), null, big(-5), null, big(100), big(5), null));

    private static final List<IntegerType> DEFINITIONS = Stream.concat(UNNARROWED.stream(), NARROWED.stream())
            .toList();

    private static final List<String> TEXTS = List.of("0", "-1", "1", "5", "7", "10", "11", "-5", "95", "100", "80",
            "0x50", "81", "443", "8080", "+5", "1_000", "127", "128", "-128", "-129", "255", "256", "32767", "32768",
            "65535", "65536", "2147483647", "2147483648", "-2147483649", "4294967295", "4294967296",
            "9223372036854775807", "9223372036854775808", "-9223372036854775809", "18446744073709551615",
            "18446744073709551616", "99999999999999999999", "1" + "0".repeat(100), "-1" + "0".repeat(80), "abc", "",
            "1.5", "0b101", "--1");

    private static final List<BigInteger> VALUES = Stream.concat(Stream.of(0L, 1L, -1L, 3L, 5L, 7L, 10L, 11L, -6L,
            80L, 81L, 443L, 8080L, 127L, 128L, -128L, -129L, 255L, 256L, 32_767L, 32_768L, 65_535L, 65_536L,
            Integer.MAX_VALUE + 1L, (long) Integer.MIN_VALUE, 4_294_967_295L, Long.MAX_VALUE, Long.MIN_VALUE)
            .map(BigInteger::valueOf), Stream.of(BigInteger.ONE.shiftLeft(63), BigInteger.ONE.shiftLeft(64),
            BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE), new BigInteger("99999999999999999999"),
            BigInteger.TEN.pow(100), BigInteger.TEN.pow(80).negate())).toList();

    @FunctionalInterface
    private interface Attempt {
        Object get() throws Throwable;
    }

    /** What an attempt gives, or the refusal's class, message and, for an atom's refusal, its constraint. */
    private static Object outcome(Attempt attempt) {
        try {
            return attempt.get();
        } catch (AtomTypeException e) {
            return List.of(e.getClass(), e.getMessage(), e.expected());
        } catch (LimitExceededException e) {
            return List.of(e.getClass(), e.getMessage(), e.expected());
        } catch (Throwable e) {
            return List.of(e.getClass(), String.valueOf(e.getMessage()));
        }
    }

    @SuppressWarnings("unchecked")
    private static RuntimeAtom<IntegerType, Object> x(TsonLibrary library, IntegerType definition) {
        return (RuntimeAtom<IntegerType, Object>) library.atoms().constructors().construct(definition);
    }

    private static RuntimeAtom<IntegerType, Object> x(IntegerType definition) {
        return x(TsonNumeric.LIBRARY, definition);
    }

    /** {@code value} as {@code type}, where it holds it exactly, else nothing. */
    private static Optional<Object> as(BigInteger value, Class<?> type) {
        try {
            return Optional.of(switch (type.getSimpleName()) {
                case "Byte" -> value.byteValueExact();
                case "Short" -> value.shortValueExact();
                case "Integer" -> value.intValueExact();
                case "Long" -> value.longValueExact();
                default -> value;
            });
        } catch (ArithmeticException e) {
            return Optional.empty();
        }
    }

    @Test
    void eachWidthIsItsOwnAtomClassAndBindsItsPrimitiveExactly() throws Throwable {
        Map<IntegerType, Class<?>> classes = Map.of(sized(8, true), Int8Atom.class, sized(8, false),
                Int16Atom.class, sized(32, true), Int32Atom.class, sized(64, true), Int64Atom.class,
                sized(64, false), BigAtom.class, IntegerType.UNCONSTRAINED, BigAtom.class);
        classes.forEach((definition, type) -> assertSame(type, x(definition).getClass(), definition.toString()));
        assertEquals((byte) -128, (byte) TextReads.bind(x(sized(8, true)), byte.class).invokeExact((CharSequence) "-128"));
        assertEquals((short) 255, (short) TextReads.bind(x(sized(8, false)), short.class)
                .invokeExact((CharSequence) "255"));
        assertEquals(-7, (int) TextReads.bind(x(sized(32, true)), int.class).invokeExact((CharSequence) "-7"));
        assertEquals(Long.MIN_VALUE, (long) TextReads.bind(x(sized(64, true)), long.class)
                .invokeExact((CharSequence) "-9223372036854775808"));
        assertEquals(BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE), (BigInteger) TextReads.bind(x(sized(64, false)),
                BigInteger.class).invokeExact((CharSequence) "18446744073709551615"));
        StringBuilder sink = new StringBuilder();
        x(sized(16, true)).bindWriterTo(short.class).invokeExact(sink, (short) -2);
        assertEquals("-2", sink.toString());
    }

    @Test
    void aWiderTargetIsReachedByLosslessWidening() throws Throwable {
        RuntimeAtom<IntegerType, Object> int32 = x(sized(32, true));
        MethodHandle read = TextReads.bind(int32, long.class);
        assertEquals(MethodType.methodType(long.class, CharSequence.class), read.type());
        assertEquals(2_147_483_647L, (long) read.invokeExact((CharSequence) "2147483647"));
        assertThrows(AtomBindException.class, () -> TextReads.bind(int32, short.class));
        MethodHandle write = int32.bindWriterTo(short.class);
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, (short) 12);
        assertEquals("12", sink.toString());
    }

    @Test
    void aMillionLongReadsAndWritesOnAnInt64AtomAllocateNothing() throws Throwable {
        assumeTrue(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean
                && bean.isThreadAllocatedMemoryEnabled(), "the JVM counts no thread's allocation");
        com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        RuntimeAtom<IntegerType, Object> atom = x(JUDGED, sized(64, true));
        MethodHandle read = TextReads.bind(atom, long.class);
        MethodHandle write = atom.bindWriterTo(long.class);
        CharSequence text = "-9223372036854775807";
        StringBuilder sink = new StringBuilder(32);
        long total = 0;
        for (int round = 0; round < 2; round++) {
            long before = bean.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < 1_000_000; i++) {
                sink.setLength(0);
                long value = (long) read.invokeExact(text);
                write.invokeExact(sink, value);
                total += value & 1;
            }
            long allocated = bean.getCurrentThreadAllocatedBytes() - before;
            if (round == 1) {
                assertEquals(0, allocated / 1_024, allocated + " bytes over a million calls");
            }
        }
        assertEquals(2_000_000L, total);
        assertEquals(text.toString(), sink.toString());
    }

    @Test
    void aCallersTypeRegisteredOnceIsBoundOnEveryWidthAndTheNamedAtoms() throws Throwable {
        for (String name : List.of("integer", "int8", "int32", "int64", "uint64", "int128")) {
            RuntimeAtom<?, ?> named = JUDGED.atoms().constructors().instance(name);
            assertTrue(named.readTypes().contains(WrappedInteger.class), name);
            assertTrue(named.writeTypes().contains(WrappedInteger.class), name);
            assertTrue(!TsonNumeric.LIBRARY.atoms().constructors().instance(name).readTypes()
                    .contains(WrappedInteger.class), name);
        }
        for (IntegerType definition : DEFINITIONS) {
            RuntimeAtom<IntegerType, Object> atom = x(JUDGED, definition);
            MethodHandle read = TextReads.bind(atom, WrappedInteger.class);
            MethodHandle write = atom.bindWriterTo(WrappedInteger.class);
            MethodHandle natural = TextReads.bind(atom, Object.class);
            for (String text : TEXTS) {
                Object expected = outcome(() -> new WrappedInteger(new BigInteger(natural.invoke(text).toString())));
                Object got = outcome(() -> (WrappedInteger) read.invokeExact((CharSequence) text));
                assertEquals(expected, got, definition + " " + text);
                if (got instanceof WrappedInteger value) {
                    StringBuilder sink = new StringBuilder();
                    write.invokeExact(sink, value);
                    assertEquals(value.value(), new BigInteger(sink.toString()), definition + " " + text);
                }
            }
        }
    }

    @Test
    void aRegistrationAnyWidthRefusesIsRefusedForAllAtTheCall() throws Throwable {
        assertEquals("Int64Atom refuses it: long is read already",
                assertThrows(IllegalArgumentException.class, () -> registering().reads(MethodHandles.dropArguments(
                        MethodHandles.constant(long.class, 0L), 0, IntegerAtom.class, CharSequence.class,
                        int.class, int.class))).getMessage());
        assertEquals("Int32Atom refuses it: java.lang.Integer is read already", assertThrows(
                IllegalArgumentException.class, () -> registering().reads(Integer.class,
                        (atom, text, begin, end) -> 0)).getMessage());
        assertEquals("BigAtom refuses it: java.math.BigInteger is written already", assertThrows(
                IllegalArgumentException.class, () -> registering().writes(BigInteger.class,
                        (atom, sink, value) -> sink.append(value))).getMessage());
        assertEquals("java.lang.String is read already", assertThrows(IllegalArgumentException.class,
                () -> registering().reads(String.class, (atom, text, begin, end) -> "")).getMessage());
        assertEquals("java.lang.Number is a supertype of the natural type java.lang.Byte of Int8Atom, whose read "
                + "and write a tree or an Object component asks for", assertThrows(IllegalArgumentException.class,
                () -> registering().reads(Number.class, (atom, text, begin, end) -> 0)).getMessage());
        assertEquals("java.lang.Comparable is a supertype of the natural type java.lang.Byte of Int8Atom, whose "
                + "read and write a tree or an Object component asks for", assertThrows(
                IllegalArgumentException.class, () -> registering().writes(Comparable.class,
                        (atom, sink, value) -> { })).getMessage());
        assertEquals("long is a primitive type, which an AtomRead would box: offer a handle of type "
                + "(IntegerAtom,CharSequence,int,int)long instead", assertThrows(IllegalArgumentException.class,
                () -> registering().reads(long.class, (atom, text, begin, end) -> 0L)).getMessage());
        assertEquals("A read through IntegerAtom is a handle of type (IntegerAtom,CharSequence,int,int)V, for the "
                + "type V it reads; (Int64Atom,CharSequence,int,int)long is not", assertThrows(
                IllegalArgumentException.class, () -> registering().reads(MethodHandles.dropArguments(
                        MethodHandles.constant(long.class, 0L), 0, Int64Atom.class, CharSequence.class, int.class,
                        int.class))).getMessage());
        AtomTypeConstructor.Builder<IntegerType, IntegerAtom<?>> builder = registering()
                .reads(WrappedInteger.class, JUDGED_READ);
        assertEquals("io.ltr8.tson.numeric.WrappedInteger is read already", assertThrows(
                IllegalArgumentException.class, () -> builder.reads(WrappedInteger.class, FORMAT_READ)).getMessage());
    }

    @Test
    void aRefusedRegistrationReachesNoWidthAndNothingIsRefusedAtConstruct() {
        AtomTypeConstructor.Builder<IntegerType, IntegerAtom<?>> builder = IntegerTypeConstructor.builder();
        assertThrows(IllegalArgumentException.class, () -> builder.reads(MethodHandles.dropArguments(
                MethodHandles.constant(long.class, 0L), 0, IntegerAtom.class, CharSequence.class, int.class,
                int.class)));
        AtomTypeConstructor<IntegerType, IntegerAtom<?>> built = builder.reads(WrappedInteger.class, JUDGED_READ)
                .build();
        for (IntegerType definition : DEFINITIONS) {
            IntegerAtom<?> atom = built.construct(definition);
            assertEquals(x(definition).readTypes().size() + 1, atom.readTypes().size(), definition.toString());
            assertTrue(atom.readTypes().contains(WrappedInteger.class));
        }
    }

    @Test
    void aRegisteredReadThroughTheFormatSkipsMembersAndAWideWidthAndThroughTheAtomItDoesNot() throws Throwable {
        TsonLibrary unjudged = library(FORMAT_READ, FORMAT_WRITE);
        Function<IntegerType, Object[]> paths = definition -> new Object[] {x(JUDGED, definition),
            x(unjudged, definition)};
        // A signed width past the fold admits every text short enough to read, so only its sign can be refused.
        for (Object[] row : List.of(new Object[] {PORTS, "81", big(81)}, new Object[] {VAST_UNSIGNED, "-1", big(-1)},
                new Object[] {VAST_UNSIGNED, "-0x7f", big(-127)})) {
            IntegerType definition = (IntegerType) row[0];
            String text = (String) row[1];
            BigInteger value = (BigInteger) row[2];
            Object[] atoms = paths.apply(definition);
            RuntimeAtom<?, ?> judged = (RuntimeAtom<?, ?>) atoms[0];
            RuntimeAtom<?, ?> skipping = (RuntimeAtom<?, ?>) atoms[1];
            Object refused = outcome(() -> TextReads.bind(judged, Object.class).invoke(text));
            assertTrue(refused instanceof List<?>, definition + " admits " + text);
            assertEquals(refused, outcome(() -> (WrappedInteger) TextReads.bind(judged, WrappedInteger.class)
                    .invokeExact((CharSequence) text)));
            assertEquals(new WrappedInteger(value), (WrappedInteger) TextReads.bind(skipping, WrappedInteger.class)
                    .invokeExact((CharSequence) text));
            // A write quotes the value, where a read quotes the text.
            RuntimeAtom<IntegerType, Object> natural = x(JUDGED, definition);
            assertEquals(outcome(() -> {
                natural.validate(as(value, natural.naturalType()).orElseThrow());
                return "valid";
            }), outcome(() -> {
                judged.bindWriterTo(WrappedInteger.class).invokeExact(new StringBuilder(), new WrappedInteger(value));
                return "written";
            }));
            StringBuilder sink = new StringBuilder();
            skipping.bindWriterTo(WrappedInteger.class).invokeExact(sink, new WrappedInteger(value));
            assertEquals(value, new BigInteger(sink.toString()));
        }
    }

    private static IntegerType bounded(IntegerSize size, BigInteger min, BigInteger exclusiveMin, BigInteger max,
            BigInteger exclusiveMax) {
        return facets(size, min, exclusiveMin, max, exclusiveMax, null, null);
    }

    private static final IntegerSize UINT64 = new IntegerSize(64, false);
    private static final IntegerSize INT64 = new IntegerSize(64, true);

    @Test
    void theAtomClassIsTheNarrowestWhoseRangeHoldsEveryValueTheTypeAdmits() {
        BigInteger longMax = big(Long.MAX_VALUE);
        BigInteger longMin = big(Long.MIN_VALUE);
        Map<IntegerType, Class<?>> classes = new java.util.LinkedHashMap<>();
        classes.put(sized(64, false), BigAtom.class);
        classes.put(bounded(UINT64, null, null, big(1_000), null), Int16Atom.class);
        classes.put(bounded(UINT64, null, null, longMax, null), Int64Atom.class);
        classes.put(bounded(UINT64, null, null, longMax.add(BigInteger.ONE), null), BigAtom.class);
        classes.put(bounded(null, BigInteger.ZERO, null, big(255), null), Int16Atom.class);
        classes.put(bounded(null, BigInteger.ZERO, null, null, null), BigAtom.class);
        classes.put(bounded(null, null, null, BigInteger.ZERO, null), BigAtom.class);
        classes.put(bounded(INT64, big(-128), null, big(127), null), Int8Atom.class);
        classes.put(bounded(INT64, null, big(-129), null, big(128)), Int8Atom.class);
        classes.put(bounded(INT64, null, big(-130), null, big(128)), Int16Atom.class);
        classes.put(bounded(INT64, null, big(-129), null, big(129)), Int16Atom.class);
        classes.put(bounded(null, null, longMin.subtract(BigInteger.ONE), null, longMax.add(BigInteger.ONE)),
                Int64Atom.class);
        classes.put(bounded(null, null, longMin.subtract(BigInteger.ONE), null, longMax.add(BigInteger.TWO)),
                BigAtom.class);
        classes.put(bounded(null, null, big(Integer.MIN_VALUE - 1L), null, big(Integer.MAX_VALUE + 1L)),
                Int32Atom.class);
        classes.put(facets(null, null, null, null, null, null, List.of(big(3), big(200))), Int16Atom.class);
        classes.put(facets(null, null, null, null, null, null, List.of(big(-1), big(7))), Int8Atom.class);
        classes.put(facets(null, null, null, null, null, null, List.of(big(1), BigInteger.ONE.shiftLeft(64))),
                BigAtom.class);
        classes.put(facets(VAST_UNSIGNED.size().orElseThrow(), null, null, big(70_000), null, null, null),
                Int32Atom.class);
        classes.put(facets(new IntegerSize(32, true), null, null, null, null, big(1_000_000), null), Int32Atom.class);
        classes.forEach((definition, type) -> assertSame(type, x(definition).getClass(), definition.toString()));
    }

    @Test
    void uint64IsABigIntegerAndRefusesALongTargetAtBind() throws Throwable {
        RuntimeAtom<IntegerType, Object> uint64 = x(sized(64, false));
        assertSame(BigInteger.class, uint64.naturalType());
        assertThrows(AtomBindException.class, () -> TextReads.bind(uint64, long.class));
        MethodHandle write = uint64.bindWriterTo(long.class);
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, Long.MAX_VALUE);
        assertEquals(Long.toString(Long.MAX_VALUE), sink.toString());
        assertThrows(AtomValidationException.class, () -> { write.invokeExact(new StringBuilder(), -1L); });
    }

    @Test
    void aBoundedUint64IsAShortThatWidensToALongAndRefusesPastItsBounds() throws Throwable {
        RuntimeAtom<IntegerType, Object> port = x(bounded(UINT64, null, null, big(1_000), null));
        assertSame(Short.class, port.naturalType());
        MethodHandle exact = TextReads.bind(port, short.class);
        assertEquals(MethodType.methodType(short.class, CharSequence.class), exact.type());
        assertEquals((short) 1_000, (short) exact.invokeExact((CharSequence) "1000"));
        MethodHandle wide = TextReads.bind(port, long.class);
        assertEquals(MethodType.methodType(long.class, CharSequence.class), wide.type());
        assertEquals(999L, (long) wide.invokeExact((CharSequence) "999"));
        assertEquals("\"1001\" is greater than the maximum 1000", assertThrows(AtomTypeException.class,
                () -> {
                    long refused = (long) wide.invokeExact((CharSequence) "1001");
                }).getMessage());
        assertEquals("\"-1\" is out of range for a unsigned 64-bit integer [0, 18446744073709551615]",
                assertThrows(AtomTypeException.class, () -> {
                    short refused = (short) exact.invokeExact((CharSequence) "-1");
                }).getMessage());
        assertThrows(AtomBindException.class, () -> TextReads.bind(port, byte.class));
        // A write is the other way about: a byte widens to the short write, and an int would narrow.
        assertThrows(AtomBindException.class, () -> port.bindWriterTo(int.class));
    }

    @Test
    void anInt8StillWidensToALongField() throws Throwable {
        MethodHandle read = TextReads.bind(x(sized(8, true)), long.class);
        assertEquals(MethodType.methodType(long.class, CharSequence.class), read.type());
        assertEquals(-128L, (long) read.invokeExact((CharSequence) "-128"));
    }

    @Test
    void anEmptyRangeIsRefusedByTheFormatBeforeAnyClassIsPicked() {
        assertEquals("an integer's facets reached a reader without their coherence check", assertThrows(
                IllegalStateException.class, () -> x(bounded(INT64, big(5), null, big(3), null))).getMessage());
    }

    private static final List<String> NAMES = List.of("integer", "int8", "int16", "int32", "int64", "int128", "int256",
            "uint8", "uint16", "uint32", "uint64", "uint128", "uint256");

    @SuppressWarnings("unchecked")
    private static <T> RuntimeAtom<IntegerType, T> named(String name) {
        return (RuntimeAtom<IntegerType, T>) TsonNumeric.LIBRARY.atoms().constructors().instance(name);
    }

    @SuppressWarnings("unchecked")
    private static <T> RuntimeAtom<IntegerType, T> atom(IntegerType definition) {
        return (RuntimeAtom<IntegerType, T>) TsonNumeric.LIBRARY.atoms().constructors().construct(definition);
    }

    /** {@code int32 ^ { min: 0  max: 10 } }. */
    private static final IntegerType SMALL = new IntegerType(Optional.of(new IntegerSize(32, true)),
            Optional.of(BigInteger.ZERO), Optional.empty(), Optional.of(BigInteger.TEN), Optional.empty(),
            Optional.empty());

    /** {@code int64 ^ { exclusive_min: -5  exclusive_max: 100  multiple_of: 5 } }. */
    private static final IntegerType STEPPED = new IntegerType(Optional.of(new IntegerSize(64, true)),
            Optional.empty(), Optional.of(BigInteger.valueOf(-5)), Optional.empty(), Optional.of(BigInteger.valueOf(100)),
            Optional.of(BigInteger.valueOf(5)));

    /** {@code !integer ^ { members: [1 99999999999999999999] } }: a member no {@code long} holds. */
    private static final IntegerType HUGE_MEMBERS = new IntegerType(Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.of(List.of(BigInteger.ONE, new BigInteger("99999999999999999999"))));

    /** A width far past any the format sizes, judged beside it. */
    private static final IntegerType VASTER_UNSIGNED =
            new IntegerType(new IntegerSize(BigInteger.valueOf(3_000_000_000L), false));

    private static String written(MethodHandle write, int value) throws Throwable {
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, value);
        return sink.toString();
    }

    @Test
    void everyNamedIntegerIsFoundByNameAndItsTypeByTheRecord() {
        assertSame(IntegerType.class, IntegerTypeConstructor.builder().build().definitionClass());
        for (String name : NAMES) {
            assertSame(named(name), named(name), name);
            IntegerType expected = name.equals("integer") ? IntegerType.UNCONSTRAINED
                    : sized(Integer.parseInt(name.replaceAll("\\D", "")), name.startsWith("int"));
            assertEquals(expected, named(name).definition(), name);
        }
        assertSame(IntegerType.UNCONSTRAINED, named("integer").definition());
        assertSame(SMALL, atom(SMALL).definition());
    }

    @Test
    void theNaturalTypeIsTheNarrowestBoxHoldingTheWidth() {
        Map<String, Class<?>> expected = Map.of("int8", Byte.class, "uint8", Short.class, "int16", Short.class,
                "uint16", Integer.class, "int32", Integer.class, "uint32", Long.class, "int64", Long.class,
                "uint64", BigInteger.class, "int128", BigInteger.class, "integer", BigInteger.class);
        expected.forEach((name, type) -> assertSame(type, named(name).naturalType(), name));
        assertSame(BigInteger.class, atom(IntegerType.ofMin(BigInteger.ONE)).naturalType());
        assertSame(Integer.class, atom(sized(24, true)).naturalType());
        assertSame(Byte.class, atom(sized(1, false)).naturalType());
    }

    @Test
    void theNaturalReadTakesTheBasedSpellingsAndSeparators() {
        RuntimeAtom<IntegerType, Integer> int32 = named("int32");
        assertEquals(Integer.valueOf(255), int32.read("0b1111_1111"));
        assertEquals(new BigInteger("-99999999999999999999"), named("integer").read("-99999999999999999999"));
    }

    @Test
    void theNaturalWriteAppends() {
        StringBuilder sink = new StringBuilder("x=");
        RuntimeAtom<IntegerType, Integer> int32 = named("int32");
        int32.write(sink, -42);
        sink.append(' ');
        RuntimeAtom<IntegerType, BigInteger> integer = named("integer");
        integer.write(sink, new BigInteger("123456789012345678901234567890"));
        assertEquals("x=-42 123456789012345678901234567890", sink.toString());
    }

    @Test
    void eachWidthOffersItsPrimitiveItsBoxAndTheText() {
        Map<String, Set<Class<?>>> offered = Map.of(
                "int8", Set.of(byte.class, Byte.class, String.class),
                "uint8", Set.of(short.class, Short.class, String.class),
                "int16", Set.of(short.class, Short.class, String.class),
                "uint16", Set.of(int.class, Integer.class, String.class),
                "int32", Set.of(int.class, Integer.class, String.class),
                "uint32", Set.of(long.class, Long.class, String.class),
                "int64", Set.of(long.class, Long.class, String.class),
                "uint64", Set.of(BigInteger.class, String.class),
                "int256", Set.of(BigInteger.class, String.class),
                "integer", Set.of(BigInteger.class, String.class));
        offered.forEach((name, types) -> {
            assertEquals(types, named(name).readTypes(), name);
            assertEquals(types, named(name).writeTypes(), name);
        });
    }

    @Test
    void eachOfferedTypeIsReadThroughItsHandle() throws Throwable {
        MethodHandle int8 = TextReads.bind(named("int8"), byte.class);
        assertEquals(MethodType.methodType(byte.class, CharSequence.class), int8.type());
        assertEquals((byte) -128, (byte) int8.invokeExact((CharSequence) "-0x80"));
        assertEquals((short) 255, (short) TextReads.bind(named("uint8"), short.class).invokeExact((CharSequence) "255"));
        assertEquals(65_535, (int) TextReads.bind(named("uint16"), int.class).invokeExact((CharSequence) "0xFFFF"));
        assertEquals(Integer.MIN_VALUE,
                (int) TextReads.bind(named("int32"), int.class).invokeExact((CharSequence) "-2147483648"));
        assertEquals(4_294_967_295L,
                (long) TextReads.bind(named("uint32"), long.class).invokeExact((CharSequence) "4_294_967_295"));
        assertEquals(Long.MAX_VALUE,
                (long) TextReads.bind(named("int64"), long.class).invokeExact((CharSequence) "9223372036854775807"));
        MethodHandle uint64 = TextReads.bind(named("uint64"), BigInteger.class);
        assertEquals(new BigInteger("18446744073709551615"),
                (BigInteger) uint64.invokeExact((CharSequence) "0xFFFF_FFFF_FFFF_FFFF"));
        assertEquals(Integer.valueOf(7),
                (Integer) TextReads.bind(named("int32"), Integer.class).invokeExact((CharSequence) "7"));
        assertEquals(Long.valueOf(7),
                (Object) TextReads.bind(named("int64"), Object.class).invokeExact((CharSequence) "7"));
        assertEquals(Short.valueOf((short) 7),
                (Number) TextReads.bind(named("uint8"), Number.class).invokeExact((CharSequence) "7"));
    }

    @Test
    void eachOfferedTypeIsWrittenThroughItsHandle() throws Throwable {
        StringBuilder sink = new StringBuilder();
        named("int8").bindWriterTo(byte.class).invokeExact(sink, (byte) -1);
        sink.append(' ');
        named("uint8").bindWriterTo(short.class).invokeExact(sink, (short) 255);
        sink.append(' ');
        named("int32").bindWriterTo(int.class).invokeExact(sink, 42);
        sink.append(' ');
        named("int32").bindWriterTo(Integer.class).invokeExact(sink, Integer.valueOf(43));
        sink.append(' ');
        named("int64").bindWriterTo(long.class).invokeExact(sink, Long.MIN_VALUE);
        sink.append(' ');
        named("uint64").bindWriterTo(BigInteger.class).invokeExact(sink, new BigInteger("18446744073709551615"));
        sink.append(' ');
        named("int16").bindWriterTo(Object.class).invokeExact(sink, (Object) Short.valueOf((short) 9));
        assertEquals("-1 255 42 43 -9223372036854775808 18446744073709551615 9", sink.toString());
        MethodHandle number = named("int32").bindWriterTo(Number.class);
        assertThrows(ClassCastException.class, () -> { number.invokeExact(new StringBuilder(), (Number) 2L); });
    }

    @Test
    void aWiderTargetIsReachedByWideningAndANarrowerOneIsRefused() throws Throwable {
        RuntimeAtom<IntegerType, Integer> int32 = named("int32");
        MethodHandle asLong = TextReads.bind(int32, long.class);
        assertEquals(MethodType.methodType(long.class, CharSequence.class), asLong.type());
        assertEquals(5L, (long) asLong.invokeExact((CharSequence) "5"));
        assertEquals(Long.valueOf(5), (Long) TextReads.bind(int32, Long.class).invokeExact((CharSequence) "5"));
        assertEquals(5.0, (double) TextReads.bind(int32, double.class).invokeExact((CharSequence) "5"));
        assertEquals(-3, (int) TextReads.bind(named("int8"), int.class).invokeExact((CharSequence) "-3"));
        assertEquals(200L, (long) TextReads.bind(named("uint8"), long.class).invokeExact((CharSequence) "200"));
        assertThrows(AtomBindException.class, () -> TextReads.bind(int32, short.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(int32, Short.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(int32, float.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(named("uint8"), byte.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(named("int64"), double.class));
        assertEquals(BigInteger.valueOf(Long.MIN_VALUE), (BigInteger) TextReads.bind(named("int64"), BigInteger.class)
                .invokeExact((CharSequence) "-9223372036854775808"));
    }

    @Test
    void aWriteTakesANarrowerHostAndRefusesAWiderOne() throws Throwable {
        StringBuilder sink = new StringBuilder();
        named("int64").bindWriterTo(int.class).invokeExact(sink, 12);
        named("int32").bindWriterTo(short.class).invokeExact(sink, (short) 3);
        assertEquals("123", sink.toString());
        assertEquals("-7", written(named("int64").bindWriterTo(int.class), -7));
        assertThrows(AtomBindException.class, () -> named("int32").bindWriterTo(long.class));
        assertThrows(AtomBindException.class, () -> named("int32").bindWriterTo(Long.class));
        assertThrows(AtomBindException.class, () -> named("int8").bindWriterTo(int.class));
    }

    @Test
    void anUnsignedSixtyFourBitIntegerIsABigIntegerAndNoLong() {
        RuntimeAtom<IntegerType, BigInteger> uint64 = named("uint64");
        assertEquals("reads as java.math.BigInteger, which long cannot hold: declare a type whose range fits long, "
                + "or bind java.math.BigInteger",
                assertThrows(AtomBindException.class, () -> TextReads.bind(uint64, long.class)).getMessage());
        assertEquals(new BigInteger("18446744073709551615"), uint64.read("18446744073709551615"));
        assertEquals("\"18446744073709551616\" is out of range for a unsigned 64-bit integer [0, 18446744073709551615]",
                assertThrows(AtomValidationException.class, () -> uint64.read("18446744073709551616")).getMessage());
    }

    @Test
    void aTargetNotOfferedIsRefusedNamingTheOfferedTypes() {
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(named("int32"), Character.class))
                .getMessage();
        assertTrue(refusal.contains("int") && refusal.contains("java.lang.Integer") && refusal.contains("java.lang.String"),
                refusal);
        assertThrows(AtomBindException.class, () -> TextReads.bind(named("int32"), float.class));
        assertThrows(AtomBindException.class, () -> named("integer").bindWriterTo(double.class));
    }

    /** Every integer is exactly a decimal, so each width binds a {@code BigDecimal}, at scale zero. */
    @Test
    void anIntegerIsReadToABigDecimalAtScaleZero() throws Throwable {
        for (String name : List.of("int8", "int32", "uint64", "integer")) {
            BigDecimal read = (BigDecimal) TextReads.bind(named(name), BigDecimal.class).invoke((CharSequence) "0x7F");
            assertEquals(new BigDecimal("127"), read, name);
        }
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        for (RuntimeAtom<IntegerType, ?> atom : List.of(named("int32"), named("uint64"), atom(PORTS),
                atom(VASTER_UNSIGNED))) {
            MethodHandle read = TextReads.bind(atom, String.class);
            MethodHandle write = atom.bindWriterTo(String.class);
            for (String text : List.of("+80", "0x50", "0b101_0000", "8_0")) {
                String held = (String) read.invokeExact((CharSequence) text);
                assertEquals(text, held);
                StringBuilder sink = new StringBuilder();
                write.invokeExact(sink, held);
                assertEquals(text, sink.toString());
            }
        }
        MethodHandle ports = TextReads.bind(atom(PORTS), String.class);
        AtomValidationException member = assertThrows(AtomValidationException.class,
                () -> { String unused = (String) ports.invokeExact((CharSequence) "0x16"); });
        assertEquals("one of (80, 443, 8080)", member.expected());
        MethodHandle write = named("uint8").bindWriterTo(String.class);
        StringBuilder sink = new StringBuilder("v=");
        assertThrows(AtomParseException.class, () -> { write.invokeExact(sink, "twelve"); });
        assertThrows(AtomValidationException.class, () -> { write.invokeExact(sink, "256"); });
        MethodHandle writePorts = atom(PORTS).bindWriterTo(String.class);
        assertThrows(AtomValidationException.class, () -> { writePorts.invokeExact(sink, "81"); });
        assertEquals("v=", sink.toString());
    }

    @Test
    void aRefusedValueWriteIsWordedAsAReadOfItsCanonicalText() throws Throwable {
        RuntimeAtom<IntegerType, Byte> small = atom(SMALL);
        MethodHandle write = small.bindWriterTo(byte.class);
        StringBuilder sink = new StringBuilder("v=");
        AtomValidationException above = assertThrows(AtomValidationException.class,
                () -> { write.invokeExact(sink, (byte) 11); });
        AtomValidationException read = assertThrows(AtomValidationException.class, () -> small.read("11"));
        assertEquals(read.getMessage(), above.getMessage());
        assertEquals(read.expected(), above.expected());
        assertEquals("\"11\" is greater than the maximum 10", above.getMessage());
        assertEquals("v=", sink.toString());
        RuntimeAtom<IntegerType, Short> uint8 = named("uint8");
        AtomValidationException width = assertThrows(AtomValidationException.class,
                () -> uint8.write(sink, (short) 256));
        assertEquals(assertThrows(AtomValidationException.class, () -> uint8.read("256")).getMessage(),
                width.getMessage());
        RuntimeAtom<IntegerType, Byte> stepped = atom(STEPPED);
        assertEquals(assertThrows(AtomValidationException.class, () -> stepped.read("7")).getMessage(),
                assertThrows(AtomValidationException.class, () -> stepped.write(sink, (byte) 7)).getMessage());
        RuntimeAtom<IntegerType, Short> ports = atom(PORTS);
        assertEquals(assertThrows(AtomValidationException.class, () -> ports.read("22")).getMessage(),
                assertThrows(AtomValidationException.class, () -> ports.write(sink, (short) 22)).getMessage());
        RuntimeAtom<IntegerType, BigInteger> vast = atom(VASTER_UNSIGNED);
        assertEquals(assertThrows(AtomValidationException.class, () -> vast.read("-1")).getMessage(),
                assertThrows(AtomValidationException.class, () -> vast.write(sink, BigInteger.ONE.negate())).getMessage());
        BigInteger tooLong = BigInteger.TEN.pow(1_024);
        assertEquals(outcome(() -> named("integer").read(tooLong.toString())),
                outcome(() -> { named("integer").write(sink, tooLong); return null; }));
        assertEquals("v=", sink.toString());
    }

    @Test
    void aBoundAndAWidthAreRefusedAlikeByEveryOfferedRead() throws Throwable {
        RuntimeAtom<IntegerType, Byte> small = atom(SMALL);
        String natural = assertThrows(AtomValidationException.class, () -> small.read("11")).getMessage();
        MethodHandle asLong = TextReads.bind(small, long.class);
        MethodHandle asString = TextReads.bind(small, String.class);
        assertEquals(natural, assertThrows(AtomValidationException.class,
                () -> { long unused = (long) asLong.invokeExact((CharSequence) "11"); }).getMessage());
        assertEquals(natural, assertThrows(AtomValidationException.class,
                () -> { String unused = (String) asString.invokeExact((CharSequence) "11"); }).getMessage());
        assertEquals("\"3000000000\" is out of range for a signed 32-bit integer [-2147483648, 2147483647]",
                assertThrows(AtomValidationException.class, () -> named("int32").read("3000000000")).getMessage());
    }

    @Test
    void membershipIsTheVerdictOfAReadOfTheCanonicalText() {
        RuntimeAtom<IntegerType, Byte> small = atom(SMALL);
        assertTrue(small.contains((byte) 10));
        assertFalse(small.contains((byte) 11));
        AtomValidationException value = assertThrows(AtomValidationException.class, () -> small.validate((byte) -1));
        AtomValidationException text = assertThrows(AtomValidationException.class, () -> small.read("-1"));
        assertEquals(text.getMessage(), value.getMessage());
        assertEquals(text.expected(), value.expected());
        RuntimeAtom<IntegerType, BigInteger> huge = atom(HUGE_MEMBERS);
        assertTrue(huge.contains(new BigInteger("99999999999999999999")));
        assertFalse(huge.contains(BigInteger.TWO));
        assertEquals(assertThrows(AtomValidationException.class, () -> huge.read("2")).getMessage(),
                assertThrows(AtomValidationException.class, () -> huge.validate(BigInteger.TWO)).getMessage());
        assertTrue(atom(PORTS).contains((short) 8080));
        assertFalse(atom(PORTS).contains((short) 8081));
        assertFalse(named("uint8").contains((short) -1));
        assertTrue(named("int8").contains((byte) -128));
        assertThrows(LimitExceededException.class, () -> named("integer").contains(BigInteger.TEN.pow(1_024)));
    }

    @Test
    void twoSpellingsOfOneValueAreOneValue() {
        RuntimeAtom<IntegerType, Integer> int32 = named("int32");
        assertEquals(int32.identity(int32.read("80")), int32.identity(int32.read("0x50")));
        assertEquals(int32.identity(int32.read("+80")).hashCode(), int32.identity(int32.read("0b101_0000")).hashCode());
        RuntimeAtom<IntegerType, BigInteger> integer = named("integer");
        assertEquals(integer.identity(integer.read("1_000")), integer.identity(integer.read("0x3E8")));
        assertNotEquals(integer.identity(integer.read("1")), integer.identity(integer.read("-1")));
    }

    @Test
    void theFactsFollowTheFamily() {
        RuntimeAtom<IntegerType, Integer> int32 = named("int32");
        assertEquals(AtomCarriage.NUMBER, int32.carriage());
        // [TSON-JSON] §5.3: an exact number is carried as a number, so JSON's string kind is no integer's.
        assertTrue(int32.carriage().admits(AtomLibrary.Content.NUMBER));
        assertFalse(int32.carriage().admits(AtomLibrary.Content.STRING));
    }

    // ── the forms a width reads, its range, a bound without one, and a member set ──

    private static BigInteger readBig(RuntimeAtom<IntegerType, ?> atom, String text) throws Throwable {
        return (BigInteger) TextReads.bind(atom, BigInteger.class).invokeExact((CharSequence) text);
    }

    private static <T> String writtenOf(RuntimeAtom<IntegerType, T> atom, T value) {
        StringBuilder sink = new StringBuilder();
        atom.write(sink, value);
        return sink.toString();
    }

    private static IntegerType members(long... admitted) {
        return facets(null, null, null, null, null, null,
                Arrays.stream(admitted).mapToObj(BigInteger::valueOf).toList());
    }

    @Test
    void anIntegerIsReadPlainBasedOrWithSeparators() throws Throwable {
        assertEquals(big(42), readBig(named("int32"), "42"));
        assertEquals(big(-42), readBig(named("int32"), "-42"));
        // §5.6: "the integer atoms accept based and signed forms uniformly".
        assertEquals(big(0xFF00_0000L), readBig(named("uint32"), "0xFF00_0000"));
        assertEquals(big(1_000_000), readBig(named("int64"), "1_000_000"));
    }

    @Test
    void aTokenOfAnotherFormIsAParseError() {
        // §5.6: "twelve under !int32 is a parse error", and an integer atom accepts no float or special value.
        for (String text : List.of("twelve", "3.14", ".inf")) {
            assertThrows(AtomParseException.class, () -> named("int32").read(text), text);
        }
    }

    @Test
    void aValuePastTheWidthParsesAndThenFailsValidation() {
        // §5.6: "9999999999 under !int32 parses as an integer and then fails validation", and "the range
        // constraint, not the lexer, enforces unsignedness".
        assertThrows(AtomValidationException.class, () -> named("int32").read("9999999999"));
        assertThrows(AtomValidationException.class, () -> named("uint32").read("-10"));
    }

    @Test
    void aWidthsRangeIsInclusiveAtBothEnds() throws Throwable {
        RuntimeAtom<IntegerType, ?> int32 = named("int32");
        assertEquals(big(Integer.MIN_VALUE), readBig(int32, "-2147483648"));
        assertEquals(big(Integer.MAX_VALUE), readBig(int32, "2147483647"));
        assertThrows(AtomValidationException.class, () -> int32.read("-2147483649"));
        assertThrows(AtomValidationException.class, () -> int32.read("2147483648"));
        RuntimeAtom<IntegerType, ?> uint32 = named("uint32");
        assertEquals(BigInteger.ZERO, readBig(uint32, "0"));
        assertEquals(big(4_294_967_295L), readBig(uint32, "4294967295"));
        assertThrows(AtomValidationException.class, () -> uint32.read("4294967296"));
        RuntimeAtom<IntegerType, ?> int128 = named("int128");
        BigInteger max = BigInteger.TWO.pow(127).subtract(BigInteger.ONE);
        assertEquals(max, readBig(int128, max.toString()));
        assertThrows(AtomValidationException.class, () -> int128.read(max.add(BigInteger.ONE).toString()));
    }

    @Test
    void aSignedAndAnUnsignedWidthOfTheSameBitsAreApart() {
        assertThrows(AtomValidationException.class, () -> named("uint8").read("-1"));
        assertEquals(-1, ((Number) named("int8").read("-1")).intValue());
        assertEquals(255, ((Number) named("uint8").read("255")).intValue());
        assertThrows(AtomValidationException.class, () -> named("int8").read("255"));
    }

    @Test
    void aWidthOffTheStandardLadderIsExactAtItsEnds() throws Throwable {
        RuntimeAtom<IntegerType, ?> int24 = atom(sized(24, true));
        assertEquals(8_388_607, ((Number) int24.read("8388607")).intValue());
        assertEquals(-8_388_608, ((Number) int24.read("-8388608")).intValue());
        assertEquals(big(8_388_607), readBig(int24, "8388607"));
        assertEquals(big(-8_388_608), readBig(int24, "-8388608"));
        assertThrows(AtomValidationException.class, () -> int24.read("8388608"));
        assertThrows(AtomValidationException.class, () -> int24.read("-8388609"));
        RuntimeAtom<IntegerType, ?> uint1 = atom(sized(1, false));
        assertEquals(1, ((Number) uint1.read("1")).intValue());
        assertThrows(AtomValidationException.class, () -> uint1.read("2"));
    }

    /** Its range is never built, so three billion bits reads a value and names its range by its power of two. */
    @Test
    void aHugeWidthReadsWithoutBuildingItsRange() throws Throwable {
        RuntimeAtom<IntegerType, ?> wide = atom(new IntegerType(new IntegerSize(BigInteger.valueOf(3_000_000_000L),
                true)));
        assertInstanceOf(BigInteger.class, wide.read("-99999999999999999999999"));
        assertEquals(BigInteger.TEN.pow(40), readBig(wide, "1" + "0".repeat(40)));
        assertEquals(">= 0 and <= 2^3000000000 - 1", assertThrows(AtomValidationException.class,
                () -> atom(VASTER_UNSIGNED).read("-1")).expected());
    }

    @Test
    void aBoundWithoutAWidthIsJudgedAlone() throws Throwable {
        RuntimeAtom<IntegerType, ?> positive = atom(IntegerType.ofMin(BigInteger.ONE));
        assertEquals(BigInteger.ONE, readBig(positive, "1"));
        assertThrows(AtomValidationException.class, () -> positive.read("0"));
        assertThrows(AtomValidationException.class, () -> positive.read("-1"));
        RuntimeAtom<IntegerType, ?> nonNegative = atom(IntegerType.ofMin(BigInteger.ZERO));
        assertEquals(BigInteger.ZERO, readBig(nonNegative, "0"));
        assertThrows(AtomValidationException.class, () -> nonNegative.read("-1"));
        RuntimeAtom<IntegerType, ?> negative = atom(IntegerType.ofMax(big(-1)));
        assertEquals(big(-1), readBig(negative, "-1"));
        assertThrows(AtomValidationException.class, () -> negative.read("0"));
        RuntimeAtom<IntegerType, ?> nonPositive = atom(IntegerType.ofMax(BigInteger.ZERO));
        assertEquals(BigInteger.ZERO, readBig(nonPositive, "0"));
        assertThrows(AtomValidationException.class, () -> nonPositive.read("1"));
    }

    @Test
    void anUnconstrainedIntegerReadsAnyMagnitude() throws Throwable {
        for (String text : List.of("0", "-99999999999999999999999999999", "99999999999999999999999999999")) {
            assertEquals(new BigInteger(text), readBig(named("integer"), text), text);
        }
    }

    @Test
    void theNaturalReadIsTheWidthsOwnBoxOrForAnUnsignedOneTheNextWiderSigned() {
        assertEquals((byte) 42, named("int8").read("42"));
        assertEquals((short) 42, named("int16").read("42"));
        assertEquals(42, named("int32").read("42"));
        assertEquals(42L, named("int64").read("42"));
        // Java has no unsigned primitives: an unsigned n-bit width needs the signed (n+1)-bit range.
        assertInstanceOf(Short.class, named("uint8").read("200"));
        assertInstanceOf(Integer.class, named("uint16").read("50000"));
        assertInstanceOf(Long.class, named("uint32").read("4000000000"));
        assertInstanceOf(BigInteger.class, named("int128").read("42"));
        assertInstanceOf(BigInteger.class, named("integer").read("42"));
        assertInstanceOf(BigInteger.class, atom(IntegerType.ofMin(BigInteger.ONE)).read("42"));
    }

    @Test
    void aWiderTargetIsStillHeldToTheWidth() throws Throwable {
        // A uint8 read into an int is one call, and still refuses past 255 though an int holds more.
        MethodHandle uint8 = TextReads.bind(named("uint8"), int.class);
        assertEquals(42, (int) uint8.invokeExact((CharSequence) "42"));
        assertThrows(AtomValidationException.class, () -> { int unused = (int) uint8.invokeExact((CharSequence) "256"); });
        RuntimeAtom<IntegerType, ?> int32 = named("int32");
        assertEquals(5, (int) TextReads.bind(int32, int.class).invokeExact((CharSequence) "5"));
        assertEquals(Integer.valueOf(5), (Integer) TextReads.bind(int32, Integer.class).invokeExact((CharSequence) "5"));
        assertEquals(big(5), readBig(int32, "5"));
    }

    @Test
    void aWriteOfAReadValueIsItsCanonicalText() {
        RuntimeAtom<IntegerType, Integer> int32 = named("int32");
        assertEquals("42", writtenOf(int32, int32.read("42")));
        assertEquals("-42", writtenOf(int32, int32.read("-42")));
        // §5.6: 0xFF and 255 are one value, and a write has no way, or need, to recover which was written.
        RuntimeAtom<IntegerType, Long> uint32 = named("uint32");
        assertEquals("255", writtenOf(uint32, uint32.read("0xFF")));
    }

    @Test
    void aMemberSetAdmitsItsMembersByTheValueDenotedAndNothingElse() throws Throwable {
        RuntimeAtom<IntegerType, ?> port = atom(members(80, 443, 8080));
        assertEquals(big(443), readBig(port, "443"));
        // Adjacent to a member on both sides, so nothing about the set reads as a range.
        for (String text : List.of("22", "79", "81")) {
            assertThrows(AtomValidationException.class, () -> port.read(text), text);
        }
        // [TSON-DATA] §4.3: 0x50 and 80 are one number, and the set compares the value denoted.
        for (String text : List.of("0x50", "0b101_0000", "+80")) {
            assertEquals(big(80), readBig(port, text), text);
        }
        assertEquals("one of (80, 443, 8080)",
                assertThrows(AtomValidationException.class, () -> port.read("22")).expected());
    }

    @Test
    void aMemberSetComposesWithTheFacetsBesideIt() throws Throwable {
        // §5.6: "a value must satisfy all present facets".
        RuntimeAtom<IntegerType, ?> small = atom(facets(new IntegerSize(BigInteger.valueOf(8), true), null, null,
                null, null, null, List.of(big(80))));
        assertEquals(big(80), readBig(small, "80"));
        assertThrows(AtomValidationException.class, () -> small.read("81"));
    }
}
