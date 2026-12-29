package io.ltr8.tson.schema.atom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.base.WriteException;
import io.ltr8.tson.schema.meta.CountType;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RuntimeAtomTest {

    /**
     * A scratch atom over {@code long}s, its natural type the box and the primitive offered beside it. Its write
     * refuses 1000 to 1002, each in one of the ways a write refuses, and fails on 1003.
     */
    public static final class CountAtom extends RuntimeAtom<CountType, Long> {

        static final AtomMethods<CountAtom> METHODS;

        static {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            try {
                METHODS = AtomMethods.stated(CountAtom.class).atom(CountAtom.class, Long.class)
                        .reads(CountAtom.class, lookup.findStatic(CountAtom.class, "readLong",
                                MethodType.methodType(long.class, CountAtom.class, CharSequence.class, int.class,
                                        int.class)))
                        .writes(CountAtom.class, lookup.findStatic(CountAtom.class, "writeLong",
                                MethodType.methodType(void.class, CountAtom.class, StringBuilder.class, long.class)));
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        CountAtom() {
            this(METHODS);
        }

        CountAtom(AtomMethods<CountAtom> methods) {
            super(CountType.UNCONSTRAINED, methods);
        }

        @Override
        public Long read(CharSequence text, int begin, int end) {
            return readLong(this, text, begin, end);
        }

        private static long readLong(CountAtom atom, CharSequence text, int begin, int end) {
            return Long.parseLong(text, begin, end, 10);
        }

        @Override
        public void write(StringBuilder sink, Long value) {
            writeLong(this, sink, value);
        }

        private static void writeLong(CountAtom atom, StringBuilder sink, long value) {
            if (value == 1000) {
                throw new AtomValidationException(value + " is not < 1000", "< 1000");
            } else if (value == 1001) {
                throw new WriteException(value + " cannot be spelled");
            } else if (value == 1002) {
                throw new LimitExceededException(value + " is longer than this processor writes", 3, null);
            } else if (value == 1003) {
                throw new IllegalStateException("a broken write");
            }
            sink.append(value);
        }
    }

    /** An atom that says how it reads and writes and nothing else. */
    public static final class PlainAtom extends RuntimeAtom<CountType, Long> {

        static final AtomMethods<PlainAtom> METHODS = AtomMethods.stated(PlainAtom.class)
                .atom(PlainAtom.class, Long.class);

        PlainAtom() {
            super(CountType.UNCONSTRAINED, METHODS);
        }

        @Override
        public Long read(CharSequence text, int begin, int end) {
            return Long.valueOf(text.subSequence(begin, end).toString());
        }

        @Override
        public void write(StringBuilder sink, Long value) {
            sink.append(value);
        }
    }

    private static final CountAtom COUNT = new CountAtom();

    @Test
    void aPrimitiveMethodIsBoundUnboxed() throws Throwable {
        MethodHandle read = COUNT.bindReaderTo(long.class);
        MethodHandle write = COUNT.bindWriterTo(long.class);
        assertEquals(MethodType.methodType(long.class, CharSequence.class, int.class, int.class), read.type());
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, long.class), write.type());
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, (long) read.invokeExact((CharSequence) "-12", 0, 3));
        assertEquals("-12", sink.toString());
    }

    @Test
    void theNaturalTypeAndItsPrimitiveAreTheKeys() {
        assertEquals(Set.of(Long.class, long.class), COUNT.readTypes());
        assertEquals(Set.of(Long.class, long.class), COUNT.writeTypes());
        assertSame(Long.class, COUNT.naturalType());
    }

    @Test
    void aSupertypeOfTheNaturalTypeBindsTheNaturalReadAndWrite() throws Throwable {
        assertEquals(7L, (Object) COUNT.bindReaderTo(Object.class).invokeExact((CharSequence) "7", 0, 1));
        assertEquals(7L, (Number) COUNT.bindReaderTo(Number.class).invokeExact((CharSequence) "7", 0, 1));
        StringBuilder sink = new StringBuilder();
        COUNT.bindWriterTo(Number.class).invokeExact(sink, (Number) 8L);
        assertEquals("8", sink.toString());
    }

    @Test
    void aNarrowerTypeIsRefused() {
        assertThrows(AtomBindException.class, () -> COUNT.bindReaderTo(int.class));
        assertThrows(AtomBindException.class, () -> COUNT.bindWriterTo(String.class));
    }

    /** Read and write alike bind only what is offered: no {@code String} rule binds what the family offers not. */
    @Test
    void aStringIsBoundOnlyWhereItIsOffered() {
        assertEquals("No reader reaches java.lang.String: the format reads java.lang.Long, long",
                assertThrows(AtomBindException.class, () -> COUNT.bindReaderTo(String.class)).getMessage());
    }

    @Test
    void theDefaultsAreTheValueItselfAndAStringsCarriage() {
        PlainAtom plain = new PlainAtom();
        assertEquals(5L, plain.identity(5L));
        assertTrue(plain.contains(5L));
        assertEquals(AtomCarriage.STRING, plain.carriage());
    }

    @Test
    void membershipIsFalseForARefusedValueAndALimitOrAFailurePassesUp() {
        assertTrue(COUNT.contains(999L));
        assertThrows(AtomValidationException.class, () -> COUNT.validate(1000L));
        assertThrows(WriteException.class, () -> COUNT.validate(1001L));
        assertThrows(LimitExceededException.class, () -> COUNT.validate(1002L));
        assertFalse(COUNT.contains(1000L));
        assertFalse(COUNT.contains(1001L));
        assertThrows(LimitExceededException.class, () -> COUNT.contains(1002L));
        assertThrows(IllegalStateException.class, () -> COUNT.contains(1003L));
    }

    @Test
    void aMillionPrimitiveReadsAndWritesAllocateNothing() throws Throwable {
        assumeTrue(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean
                && bean.isThreadAllocatedMemoryEnabled(), "the JVM counts no thread's allocation");
        com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        MethodHandle read = COUNT.bindReaderTo(long.class);
        MethodHandle write = COUNT.bindWriterTo(long.class);
        CharSequence text = "1234567890123";
        StringBuilder sink = new StringBuilder(64);
        long total = 0;
        for (int i = 0; i < 1_000_000; i++) {
            sink.setLength(0);
            write.invokeExact(sink, (long) read.invokeExact(text, 0, 13));
        }
        long before = bean.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 1_000_000; i++) {
            sink.setLength(0);
            long value = (long) read.invokeExact(text, 0, 13);
            write.invokeExact(sink, value);
            total += value;
        }
        long allocated = bean.getCurrentThreadAllocatedBytes() - before;
        assertEquals(1_234_567_890_123_000_000L, total);
        // The counter's own call allocates a few bytes; a box per call would be 16 MB.
        assertEquals(0, allocated / 1_024, allocated + " bytes over a million calls");
    }
}
