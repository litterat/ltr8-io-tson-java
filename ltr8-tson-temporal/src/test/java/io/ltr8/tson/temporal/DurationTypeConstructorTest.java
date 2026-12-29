package io.ltr8.tson.temporal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.datetime.DurationFormat;
import io.ltr8.tson.base.WriteException;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.temporal.DurationTypeConstructor.DurationAtom;
import io.ltr8.tson.temporal.schema.DurationType;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DurationTypeConstructorTest {

    private static final MethodHandles.Lookup LOOKUP = MethodHandles.lookup();

    private static final AtomConstructors ATOMS = TsonTemporal.LIBRARY.atoms().constructors();

    @SuppressWarnings("unchecked") // the family's atom reads and writes a Duration
    private static final RuntimeAtom<DurationType, Duration> DURATION =
            (RuntimeAtom<DurationType, Duration>) ATOMS.instance("duration");

    private static final Duration WIDEST = Duration.ofSeconds(9_223_372_036L, 854_775_807);

    /** Over an hour, at most a day, in whole tenths of a second and quarter hours. */
    private static final DurationType BOUNDED = new DurationType(Optional.empty(), Optional.of(Duration.ofHours(1)),
            Optional.of(Duration.ofDays(1)), Optional.empty(), Optional.of(1L), Optional.of(Duration.ofMinutes(15)));

    /** A caller's read of whole seconds as an {@code int}, refusing a fraction. */
    static int seconds(DurationFormat format, CharSequence text, int begin, int end) {
        long nanos = format.readLong(text, begin, end);
        if (nanos % 1_000_000_000L != 0) {
            throw new ArithmeticException(nanos + " nanoseconds are no whole seconds");
        }
        return Math.toIntExact(nanos / 1_000_000_000L);
    }

    /** The same, handed the atom, as a registration on a library's builder is. */
    static int seconds(DurationAtom atom, CharSequence text, int begin, int end) {
        return seconds(atom.format(), text, begin, end);
    }

    static void seconds(DurationAtom atom, StringBuilder sink, int seconds) {
        atom.format().write(sink, seconds, 0);
    }

    static long nanos(DurationAtom atom, CharSequence text, int begin, int end) {
        return atom.format().readLong(text, begin, end);
    }

    /** A read of a whole text, the shape a registration refuses. */
    static long nanos(DurationAtom atom, CharSequence text) {
        return atom.format().readLong(text);
    }

    private static final MethodHandle SECONDS_READ = handle("seconds",
            MethodType.methodType(int.class, DurationFormat.class, CharSequence.class, int.class, int.class));

    private static final MethodHandle ATOM_SECONDS_READ = handle("seconds",
            MethodType.methodType(int.class, DurationAtom.class, CharSequence.class, int.class, int.class));

    private static final MethodHandle ATOM_SECONDS_WRITE = handle("seconds",
            MethodType.methodType(void.class, DurationAtom.class, StringBuilder.class, int.class));

    private static MethodHandle handle(String name, MethodType type) {
        try {
            return LOOKUP.findStatic(DurationTypeConstructorTest.class, name, type);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** temporal.tn's library, its duration constructor registering the caller's {@code int} seconds both ways. */
    private static final TsonLibrary SECONDS = secondsLibrary();

    private static TsonLibrary secondsLibrary() {
        var temporal = TsonTemporal.builder();
        temporal.constructor(DurationTypeConstructor.class).reads(ATOM_SECONDS_READ).writes(ATOM_SECONDS_WRITE);
        return temporal.build();
    }

    private static RuntimeAtom<DurationType, Duration> bounded() {
        return atom(BOUNDED);
    }

    @SuppressWarnings("unchecked")
    private static RuntimeAtom<DurationType, Duration> atom(DurationType definition) {
        return (RuntimeAtom<DurationType, Duration>) ATOMS.construct(definition);
    }

    private static String written(Duration value) {
        StringBuilder sink = new StringBuilder();
        DURATION.write(sink, value);
        return sink.toString();
    }

    @SuppressWarnings("unchecked") // the family's atom reads and writes a Duration
    private static RuntimeAtom<DurationType, Duration> x(TsonLibrary library, DurationType definition) {
        return (RuntimeAtom<DurationType, Duration>) library.atoms().constructors().construct(definition);
    }

    /** A length past the most is a limit, which is no {@link AtomTypeException}. */
    private static void assertSameRefusal(RuntimeException expected, RuntimeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        if (expected instanceof AtomTypeException refusal) {
            assertEquals(refusal.expected(), ((AtomTypeException) actual).expected());
        }
    }

    @Test
    void durationIsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(DURATION, ATOMS.instance("duration"));
        assertSame(DurationType.UNCONSTRAINED, DURATION.definition());
        assertSame(BOUNDED, ATOMS.construct(BOUNDED).definition());
    }

    @Test
    void theNaturalReadAndWriteAreADurationAndItsHoursMinutesAndSeconds() throws Throwable {
        assertEquals(Duration.ofDays(21), DURATION.read("P3W"));
        assertEquals(Duration.ofMinutes(90), DURATION.read("PT1H30M"));
        MethodHandle read = TextReads.bind(DURATION, Duration.class);
        assertEquals(MethodType.methodType(Duration.class, CharSequence.class), read.type());
        assertEquals(Duration.ofMillis(-1500), (Duration) read.invokeExact((CharSequence) "-PT1.5S"));
        MethodHandle write = DURATION.bindWriterTo(Duration.class);
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, Duration.ofDays(21));
        sink.append(' ');
        DURATION.write(sink, WIDEST.negated());
        assertEquals("PT504H -PT2562047H47M16.854775807S", sink.toString());
    }

    @Test
    void theNanosecondsAreReadAndWrittenAsALong() throws Throwable {
        MethodHandle read = TextReads.bind(DURATION, long.class);
        assertEquals(MethodType.methodType(long.class, CharSequence.class), read.type());
        assertEquals(5_400_000_000_000L, (long) read.invokeExact((CharSequence) "PT1H30M"));
        assertEquals(-1_500_000_000L, (long) read.invokeExact((CharSequence) "-PT1.5S"));
        assertEquals(Long.MAX_VALUE, (long) read.invokeExact((CharSequence) "PT2562047H47M16.854775807S"));
        assertEquals(-Long.MAX_VALUE, (long) read.invokeExact((CharSequence) "-PT2562047H47M16.854775807S"));
        MethodHandle boxed = TextReads.bind(DURATION, Long.class);
        assertEquals(Long.valueOf(1L), (Long) boxed.invokeExact((CharSequence) "PT0.000000001S"));
        MethodHandle write = DURATION.bindWriterTo(long.class);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, long.class), write.type());
        StringBuilder sink = new StringBuilder("d=");
        write.invokeExact(sink, 5_400_000_000_000L);
        sink.append(' ');
        write.invokeExact(sink, -1_500_000_000L);
        sink.append(' ');
        write.invokeExact(sink, Long.MAX_VALUE);
        assertEquals("d=PT1H30M -PT1.5S PT2562047H47M16.854775807S", sink.toString());
        AtomValidationException off = assertThrows(AtomValidationException.class,
                () -> { bounded().bindWriterTo(long.class).invokeExact(sink, 4_200_000_000_000L); });
        assertSameRefusal(assertThrows(AtomValidationException.class, () -> bounded().read("PT1H10M")), off);
    }

    @Test
    void anObjectPositionBindsTheNaturalReadAndWrite() throws Throwable {
        assertEquals(Duration.ofHours(1),
                (Object) TextReads.bind(DURATION, Object.class).invokeExact((CharSequence) "PT1H"));
        StringBuilder sink = new StringBuilder();
        DURATION.bindWriterTo(Object.class).invokeExact(sink, (Object) Duration.ofSeconds(3630));
        assertEquals("PT1H30S", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(DURATION, String.class);
        MethodHandle write = DURATION.bindWriterTo(String.class);
        for (String text : List.of("P3W", "P1DT12H", "PT90M", "PT0.250S", "-PT0S")) {
            String held = (String) read.invokeExact((CharSequence) text);
            assertEquals(text, held);
            StringBuilder sink = new StringBuilder();
            write.invokeExact(sink, held);
            assertEquals(text, sink.toString());
        }
    }

    @Test
    void aRefusedNanosecondsReadIsWordedAsTheNaturalReadWordsIt() throws Throwable {
        MethodHandle read = TextReads.bind(bounded(), long.class);
        for (String text : List.of("P1M", "P", "PT1H", "PT1H10M", "PT1H30M0.05S", "P2D", "PT0.0000000001S",
                "PT2562047788015215H", "PT" + "0".repeat(70) + "1H")) {
            RuntimeException natural = assertThrows(RuntimeException.class, () -> bounded().read(text), text);
            assertSameRefusal(natural, assertThrows(RuntimeException.class,
                    () -> { long unused = (long) read.invokeExact((CharSequence) text); }, text));
        }
        assertEquals(Duration.ofMinutes(90), bounded().read("PT1H30M"));
    }

    @Test
    void aRefusedTextWriteIsWordedAsItsReadIs() throws Throwable {
        MethodHandle write = bounded().bindWriterTo(String.class);
        StringBuilder sink = new StringBuilder("d=");
        AtomParseException form = assertThrows(AtomParseException.class, () -> { write.invokeExact(sink, "P1M"); });
        assertSameRefusal(assertThrows(AtomParseException.class, () -> bounded().read("P1M")), form);
        assertEquals("d=", sink.toString());
    }

    @Test
    void aRefusedValueWriteIsWordedAsAReadOfItsCanonicalText() throws Throwable {
        MethodHandle write = bounded().bindWriterTo(Duration.class);
        StringBuilder sink = new StringBuilder("d=");
        AtomValidationException low = assertThrows(AtomValidationException.class,
                () -> { write.invokeExact(sink, Duration.ofHours(1)); });
        assertEquals("\"PT1H\" is not > PT1H", low.getMessage());
        AtomValidationException step = assertThrows(AtomValidationException.class,
                () -> { write.invokeExact(sink, Duration.ofMinutes(70)); });
        assertEquals("\"PT1H10M\" is not a multiple of PT15M", step.getMessage());
        assertEquals("d=", sink.toString());
    }

    @Test
    void aMagnitudeTheFormCannotSpellIsUnwritable() {
        StringBuilder sink = new StringBuilder("d=");
        WriteException refused = assertThrows(WriteException.class, () -> DURATION.write(sink, WIDEST.plusNanos(1)));
        assertEquals("the value cannot be written as a duration (§5.4): its magnitude is past "
                + "9223372036.854775807 seconds, the widest a duration has", refused.getMessage());
        assertEquals(refused.getMessage(), assertThrows(WriteException.class,
                () -> { DURATION.bindWriterTo(long.class).invokeExact(sink, Long.MIN_VALUE); }).getMessage());
        assertEquals("d=", sink.toString());
        WriteException value = assertThrows(WriteException.class, () -> DURATION.validate(WIDEST.plusNanos(1)));
        assertEquals(refused.getMessage(), value.getMessage());
        assertFalse(DURATION.contains(WIDEST.plusNanos(1)));
    }

    @Test
    void membershipIsTheFormatsVerdictWithTheDiagnosticOfARead() {
        RuntimeAtom<DurationType, Duration> bounded = bounded();
        assertTrue(bounded.contains(Duration.ofMinutes(90)));
        assertTrue(bounded.contains(Duration.ofDays(1)));
        for (Duration value : List.of(Duration.ofHours(1), Duration.ofDays(1).plusMinutes(15), Duration.ofMinutes(70),
                Duration.ofMinutes(90).plusMillis(50))) {
            assertFalse(bounded.contains(value), value::toString);
            AtomValidationException text = assertThrows(AtomValidationException.class,
                    () -> bounded.read(written(value)));
            assertSameRefusal(text, assertThrows(AtomValidationException.class, () -> bounded.validate(value)));
        }
    }

    @Test
    void twoSpellingsOfOneDurationAreOneValue() {
        assertEquals(DURATION.identity(DURATION.read("P1D")), DURATION.identity(DURATION.read("PT24H")));
        assertEquals(DURATION.identity(DURATION.read("PT90M")), DURATION.identity(DURATION.read("PT1H30M")));
        assertEquals(DURATION.identity(DURATION.read("P1W")), DURATION.identity(DURATION.read("P7D")));
        assertNotEquals(DURATION.identity(DURATION.read("PT1S")), DURATION.identity(DURATION.read("-PT1S")));
        assertEquals(DURATION.identity(DURATION.read("PT0S")), DURATION.identity(DURATION.read("-PT0S")));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        assertEquals(Set.of(Duration.class, long.class, String.class), DURATION.readTypes());
        assertEquals(Set.of(Duration.class, long.class, String.class), DURATION.writeTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(DURATION, int.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(DURATION, java.time.Period.class));
        assertThrows(AtomBindException.class, () -> DURATION.bindWriterTo(java.math.BigDecimal.class));
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(DURATION, int.class)).getMessage();
        assertTrue(refusal.contains("java.time.Duration"), refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        assertEquals(AtomCarriage.STRING, DURATION.carriage());
    }

    @Test
    void aMillionLongReadsAndWritesAllocateNothing() throws Throwable {
        assumeTrue(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean
                && bean.isThreadAllocatedMemoryEnabled(), "the JVM counts no thread's allocation");
        com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        RuntimeAtom<DurationType, Duration> atom = x(SECONDS, DurationType.UNCONSTRAINED);
        MethodHandle read = TextReads.bind(atom, long.class);
        MethodHandle write = atom.bindWriterTo(long.class);
        MethodHandle readSeconds = TextReads.bind(atom, int.class);
        MethodHandle writeSeconds = atom.bindWriterTo(int.class);
        CharSequence text = "PT2562047H47M16.854775807S";
        CharSequence hours = "PT1H30M";
        StringBuilder sink = new StringBuilder(64);
        long total = 0;
        for (int i = 0; i < 1_000_000; i++) {
            sink.setLength(0);
            write.invokeExact(sink, (long) read.invokeExact(text));
            sink.setLength(0);
            writeSeconds.invokeExact(sink, (int) readSeconds.invokeExact(hours));
        }
        long before = bean.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 1_000_000; i++) {
            sink.setLength(0);
            long value = (long) read.invokeExact(text);
            write.invokeExact(sink, value);
            total += value & 1;
        }
        long allocated = bean.getCurrentThreadAllocatedBytes() - before;
        assertEquals(1_000_000L, total);
        assertEquals(text.toString(), sink.toString());
        // The counter's own call allocates a few bytes; a box per call would be 16 MB.
        assertEquals(0, allocated / 1_024, allocated + " bytes over a million calls");
        before = bean.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 1_000_000; i++) {
            sink.setLength(0);
            int seconds = (int) readSeconds.invokeExact(hours);
            writeSeconds.invokeExact(sink, seconds);
            total += seconds & 1;
        }
        allocated = bean.getCurrentThreadAllocatedBytes() - before;
        assertEquals("PT1H30M", sink.toString());
        assertEquals(0, allocated / 1_024, allocated + " bytes over a million registered int calls");
    }

    @Test
    void aCallersPrimitiveIsRegisteredByHandle() throws Throwable {
        RuntimeAtom<DurationType, Duration> unconstrained = x(SECONDS, DurationType.UNCONSTRAINED);
        MethodHandle read = TextReads.bind(unconstrained, int.class);
        MethodHandle write = unconstrained.bindWriterTo(int.class);
        assertEquals(MethodType.methodType(int.class, CharSequence.class), read.type());
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, int.class), write.type());
        int held = (int) read.invokeExact((CharSequence) "PT1H30M");
        assertEquals(5_400, held);
        StringBuilder sink = new StringBuilder("d=");
        write.invokeExact(sink, held);
        assertEquals("d=PT1H30M", sink.toString());
        assertEquals(Integer.valueOf(90), (Integer) TextReads.bind(unconstrained, Integer.class)
                .invokeExact((CharSequence) "PT1M30S"));
        assertThrows(ArithmeticException.class,
                () -> { int unused = (int) read.invokeExact((CharSequence) "PT0.5S"); });
        MethodHandle refusing = x(SECONDS, BOUNDED).bindWriterTo(int.class);
        AtomValidationException low = assertThrows(AtomValidationException.class,
                () -> { refusing.invokeExact(sink, 3_600); });
        assertEquals("\"PT1H\" is not > PT1H", low.getMessage());
        assertEquals("d=PT1H30M", sink.toString());
    }

    @Test
    void theNamedAtomCarriesTheRegistrationAndTheLibrarysConstantDoesNot() throws Throwable {
        RuntimeAtom<?, ?> named = SECONDS.atoms().constructors().instance("duration");
        assertSame(DurationAtom.class, named.getClass());
        assertSame(DurationType.UNCONSTRAINED, named.definition());
        assertEquals(Set.of(Duration.class, long.class, String.class, int.class), named.readTypes());
        assertEquals(5_400, (int) TextReads.bind(named, int.class).invokeExact((CharSequence) "PT1H30M"));
        RuntimeAtom<?, ?> constant = TsonTemporal.LIBRARY.atoms().constructors().instance("duration");
        assertEquals(Set.of(Duration.class, long.class, String.class), constant.readTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(constant, int.class));
        // Without the registration an int is written as the long it widens to, nanoseconds, not seconds.
        StringBuilder sink = new StringBuilder();
        constant.bindWriterTo(int.class).invokeExact(sink, 5_400);
        sink.append(' ');
        named.bindWriterTo(int.class).invokeExact(sink, 5_400);
        assertEquals("PT0.0000054S PT1H30M", sink.toString());
    }

    @Test
    void aHandleOfTheWrongShapeIsRefusedWhenRegistered() throws Throwable {
        AtomTypeConstructor.Builder<DurationType, DurationAtom> registrations = TsonTemporal.builder()
                .constructor(DurationTypeConstructor.class);
        MethodHandle atomUnranged = handle("nanos",
                MethodType.methodType(long.class, DurationAtom.class, CharSequence.class));
        assertEquals("A read through DurationAtom is a handle of type (DurationAtom,CharSequence,int,int)V, for "
                + "the type V it reads; (DurationAtom,CharSequence)long is not", assertThrows(
                IllegalArgumentException.class, () -> registrations.reads(atomUnranged)).getMessage());
        assertEquals("A read through DurationAtom is a handle of type (DurationAtom,CharSequence,int,int)V, for "
                + "the type V it reads; (DurationFormat,CharSequence,int,int)int is not", assertThrows(
                IllegalArgumentException.class, () -> registrations.reads(SECONDS_READ)).getMessage());
        assertEquals("A write through DurationAtom is a handle of type (DurationAtom,StringBuilder,V)void, for "
                + "the type V it writes; (DurationAtom,CharSequence,int,int)int is not", assertThrows(
                IllegalArgumentException.class, () -> registrations.writes(ATOM_SECONDS_READ)).getMessage());
        assertEquals("long is a primitive type, which an AtomRead would box: offer a handle of type "
                + "(DurationAtom,CharSequence,int,int)long instead", assertThrows(IllegalArgumentException.class,
                () -> registrations.reads(long.class, (atom, text, begin, end) -> atom.format().readLong(text, begin,
                        end))).getMessage());
        registrations.reads(ATOM_SECONDS_READ);
        assertEquals("int is read already", assertThrows(IllegalArgumentException.class,
                () -> registrations.reads(ATOM_SECONDS_READ)).getMessage());
    }

    @Test
    void aPrimitiveTheAtomReadsByAMethodIsRefusedAtTheCall() throws Throwable {
        MethodHandle atomNanos = handle("nanos",
                MethodType.methodType(long.class, DurationAtom.class, CharSequence.class, int.class, int.class));
        assertEquals("long is read already",
                assertThrows(IllegalArgumentException.class, () -> DurationTypeConstructor.builder()
                        .reads(atomNanos)).getMessage());
    }

    @Test
    void anUnwritableDurationIsNoMember() {
        Duration past = Duration.ofSeconds(9_223_372_036L, 854_775_808);
        assertFalse(DURATION.contains(past));
        assertThrows(WriteException.class, () -> DURATION.validate(past));
        assertFalse(bounded().contains(Duration.ofMinutes(70)));
        assertTrue(bounded().contains(Duration.ofMinutes(90)));
    }

    @Test
    void theLibrarysOwnTypesAreTheAtomsStatedReads() throws Throwable {
        assertSame(DurationAtom.class, DURATION.getClass());
        assertEquals(1L, (long) TextReads.bind(DURATION, long.class).invokeExact((CharSequence) "PT0.000000001S"));
        assertSame(DurationType.class, DurationTypeConstructor.builder().build().definitionClass());
    }

    @Test
    void readsTheClockComponents() {
        assertEquals(Duration.ofSeconds(4 * 3600 + 5 * 60 + 6), DURATION.read("PT4H5M6S"));
        assertEquals(Duration.ofMinutes(1), DURATION.read("PT1M"));
    }

    /** A day is exactly 86400 s and a week 7 days, so {@code P21D}, {@code P3W} and {@code PT504H} are one value. */
    @Test
    void aDayAndAWeekAreFixedLengths() {
        assertEquals(Duration.ofDays(21), DURATION.read("P21D"));
        assertEquals(Duration.ofDays(21), DURATION.read("PT504H"));
    }

    /** Any subset in order, which is how {@link Duration} itself writes a value with no minutes. */
    @Test
    void aComponentMayBeOmittedProvidedOrderIsKept() {
        assertEquals(Duration.ofSeconds(3630), DURATION.read("PT1H30S"));
        assertEquals(Duration.ofSeconds(86_401), DURATION.read("P1DT1S"));
    }

    @Test
    void theLeadingSignIsAdmitted() {
        assertEquals(Duration.ofHours(-1), DURATION.read("-PT1H"));
        assertEquals(Duration.ZERO, DURATION.read("-PT0S"));
        assertEquals(DURATION.read("PT0S"), DURATION.read("P0D"));
    }

    @Test
    void aFractionIsAdmittedOnTheSecondsComponentOnly() {
        assertEquals(Duration.ofMillis(500), DURATION.read("PT0.5S"));
        assertThrows(AtomParseException.class, () -> DURATION.read("PT1.5H"));
        assertThrows(AtomParseException.class, () -> DURATION.read("PT0,5S"));
    }

    /**
     * A year and a month have no fixed length, so they are not durations. {@code P1M} is one month and belongs to
     * {@code period}; a minute is {@code PT1M}.
     */
    @Test
    void theCalendarComponentsAreNotAdmitted() {
        assertThrows(AtomParseException.class, () -> DURATION.read("P1Y"));
        assertThrows(AtomParseException.class, () -> DURATION.read("P1M"));
        assertThrows(AtomParseException.class, () -> DURATION.read("P1Y2M3DT4H5M6S"));
    }

    /** {@code PnW} stands alone in the ABNF. */
    @Test
    void theWeekFormDoesNotCombine() {
        assertThrows(AtomParseException.class, () -> DURATION.read("P1W2D"));
        assertThrows(AtomParseException.class, () -> DURATION.read("P1WT1H"));
    }

    @Test
    void atLeastOneComponentIsRequired() {
        assertThrows(AtomParseException.class, () -> DURATION.read("P"));
        assertThrows(AtomParseException.class, () -> DURATION.read("PT"));
    }

    @Test
    void lowercaseIsRejected() {
        assertThrows(AtomParseException.class, () -> DURATION.read("pt1h"));
        assertThrows(AtomParseException.class, () -> DURATION.read("P1dT1H"));
    }

    @Test
    void boundsCompareTheValueAndNotTheToken() {
        RuntimeAtom<DurationType, Duration> atLeastAnHour = atom(new DurationType(Optional.of(Duration.ofHours(1)),
                Optional.empty()));
        assertEquals(Duration.ofMinutes(90), atLeastAnHour.read("PT90M"));
        assertEquals(Duration.ofMinutes(90), atLeastAnHour.read("PT1H30M"));
        assertThrows(AtomValidationException.class, () -> atLeastAnHour.read("PT59M"));
    }

    @Test
    void anExclusiveBoundExcludesItsOwnValue() {
        RuntimeAtom<DurationType, Duration> overAnHour = atom(new DurationType(Optional.empty(),
                Optional.of(Duration.ofHours(1)), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty()));
        assertEquals(Duration.ofSeconds(3601), overAnHour.read("PT3601S"));
        assertThrows(AtomValidationException.class, () -> overAnHour.read("PT1H"));
    }

    /**
     * {@code fraction_digits: N} admits a whole number of 10⁻ᴺ seconds, which §5.5 makes a constraint on the value
     * and not on the spelling -- {@code PT0.250S} is a whole number of hundredths however it was typed, the same
     * rule {@code time_type}'s own {@code @doc} spells out.
     */
    @Test
    void fractionDigitsConstrainsTheSecondsCountNotTheSpelling() {
        RuntimeAtom<DurationType, Duration> twoDigits = atom(new DurationType(Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of(2L), Optional.empty()));
        assertEquals(Duration.ofMillis(250), twoDigits.read("PT0.25S"));
        assertEquals(Duration.ofMillis(250), twoDigits.read("PT0.250S"));
        assertEquals(Duration.ofMillis(250), twoDigits.read("PT0.2500S"));
        assertThrows(AtomValidationException.class, () -> twoDigits.read("PT0.255S"));
    }

    /**
     * A signed 64-bit count of nanoseconds, both ends. Below it, {@code time-secfrac}'s unbounded {@code 1*DIGIT}
     * names a value no host runtime has a type for -- a nanosecond is the finest any of them offers and several are
     * coarser. Above it, the tightest host is a signed 64-bit nanosecond count exactly, and a range that depends on
     * which implementation read the document is not a range.
     */
    @Test
    void aFractionFinerThanANanosecondIsNotADuration() {
        assertEquals(Duration.ofNanos(1), DURATION.read("PT0.000000001S"));
        assertThrows(AtomParseException.class, () -> DURATION.read("PT0.0000000001S"));
    }

    @Test
    void aMagnitudePastTheCeilingIsNotADuration() {
        assertEquals(WIDEST, DURATION.read("PT9223372036.854775807S"));
        assertEquals(WIDEST.negated(), DURATION.read("-PT9223372036.854775807S"));
        assertThrows(AtomValidationException.class, () -> DURATION.read("PT9223372036.854775808S"));
        assertThrows(AtomValidationException.class, () -> DURATION.read("-PT9223372036.854775808S"));
    }

    /** {@link Duration} reaches ±292 billion years, so only the value space refuses this, its ceiling normative. */
    @Test
    void theCeilingIsBelowWhatTheHostTypeWouldTake() {
        assertEquals(400_000L * 86_400L, Duration.ofDays(400_000).getSeconds());
        assertThrows(AtomValidationException.class, () -> DURATION.read("P400000D"));
    }

    /**
     * {@code multiple_of} tests on {@code Duration.toNanos}, which throws past ±292 years. The ceiling is exactly
     * that range, so the overflow is unreachable rather than merely unlikely: a value that would have hit it is
     * refused before the facet is asked.
     */
    @Test
    void aValuePastTheCeilingIsRefusedBeforeMultipleOfCanOverflow() {
        RuntimeAtom<DurationType, Duration> quarterHours = atom(new DurationType(Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(Duration.ofMinutes(15))));
        assertThrows(AtomValidationException.class, () -> quarterHours.read("PT2562047788015215H"));
        assertEquals(Duration.ofDays(100_000), quarterHours.read("P100000D"));
    }

    /** Sign is ignored for the test, so a negative span is a multiple of a positive step. */
    @Test
    void multipleOfIgnoresSign() {
        RuntimeAtom<DurationType, Duration> quarterHours = atom(new DurationType(Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(Duration.ofMinutes(15))));
        assertEquals(Duration.ofMinutes(30), quarterHours.read("PT30M"));
        assertEquals(Duration.ofMinutes(-30), quarterHours.read("-PT30M"));
        assertThrows(AtomValidationException.class, () -> quarterHours.read("PT20M"));
    }

    @Test
    void writesTheValueBackInDurationsOwnForm() {
        assertEquals("PT0S", written(Duration.ZERO));
        assertEquals("PT1H30M", written(Duration.ofMinutes(90)));
        assertEquals("-PT1H", written(Duration.ofHours(-1)));
        assertEquals("PT0.5S", written(Duration.ofMillis(500)));
    }

    @Test
    void everySpellingOfOneValueWritesBackTheSameWay() {
        for (String spelling : List.of("P3W", "P21D", "PT504H")) {
            assertEquals("PT504H", written(DURATION.read(spelling)), spelling);
        }
    }
}
