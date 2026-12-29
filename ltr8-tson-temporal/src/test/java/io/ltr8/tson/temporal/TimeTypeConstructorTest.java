package io.ltr8.tson.temporal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.base.WriteException;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.temporal.TimeTypeConstructor.TimeAtom;
import io.ltr8.tson.temporal.schema.TimeType;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.time.LocalTime;
import java.time.OffsetTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TimeTypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonTemporal.LIBRARY.atoms().constructors();

    @SuppressWarnings("unchecked") // the family's atom reads and writes an OffsetTime
    private static final RuntimeAtom<TimeType, OffsetTime> TIME =
            (RuntimeAtom<TimeType, OffsetTime>) ATOMS.instance("time");

    /** From 09:00:00Z to 17:00:00Z, in whole tenths of a second. */
    private static final TimeType BOUNDED = new TimeType(Optional.of(OffsetTime.parse("09:00:00Z")),
            Optional.of(OffsetTime.parse("17:00:00Z")), Optional.of(1L));

    /** A caller's value class: a time of day in UTC as its seconds. */
    record Seconds(int ofDay) {
    }

    private static final TsonLibrary SECONDS = secondsLibrary();

    private static TsonLibrary secondsLibrary() {
        var temporal = TsonTemporal.builder();
        temporal.constructor(TimeTypeConstructor.class)
                .reads(Seconds.class, (atom, text, begin, end) -> new Seconds(atom.format()
                        .readLocalTime(text, begin, end).toSecondOfDay()))
                .writes(Seconds.class, (atom, sink, seconds) -> atom.format().write(sink,
                        LocalTime.ofSecondOfDay(seconds.ofDay())));
        return temporal.build();
    }

    private static RuntimeAtom<TimeType, OffsetTime> bounded() {
        return atom(BOUNDED);
    }

    @SuppressWarnings("unchecked")
    private static RuntimeAtom<TimeType, OffsetTime> atom(TimeType definition) {
        return (RuntimeAtom<TimeType, OffsetTime>) ATOMS.construct(definition);
    }

    private static String written(OffsetTime value) {
        StringBuilder sink = new StringBuilder();
        TIME.write(sink, value);
        return sink.toString();
    }

    private static void assertSameRefusal(AtomTypeException expected, AtomTypeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        assertEquals(expected.expected(), actual.expected());
    }

    private static String written(MethodHandle write, LocalTime value) throws Throwable {
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, value);
        return sink.toString();
    }

    @Test
    void timeIsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(TIME, ATOMS.instance("time"));
        assertSame(TimeAtom.class, TIME.getClass());
        assertSame(TimeType.UNCONSTRAINED, TIME.definition());
        assertSame(BOUNDED, ATOMS.construct(BOUNDED).definition());
    }

    /** An offset past what {@link ZoneOffset} holds gives the same time of day at UTC. */
    @Test
    void theNaturalReadKeepsTheOffsetAsWrittenWhereItIsHeld() {
        assertSame(OffsetTime.class, TIME.naturalType());
        assertEquals(OffsetTime.of(12, 0, 0, 500_000_000, ZoneOffset.ofHoursMinutes(5, 30)),
                TIME.read("12:00:00.5+05:30"));
        assertEquals(OffsetTime.parse("01:30:15Z"), TIME.read("21:30:15+20:00"));
        assertEquals(OffsetTime.parse("10:15:30Z"), TIME.read("10:15:30-00:00"));
    }

    /** RFC 3339 reads {@code Z} as a known offset of zero, so the format writes one {@code Z}. */
    @Test
    void theNaturalWriteSpellsAZeroOffsetZ() throws Throwable {
        MethodHandle write = TIME.bindWriterTo(OffsetTime.class);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, OffsetTime.class), write.type());
        StringBuilder sink = new StringBuilder("t=");
        write.invokeExact(sink, OffsetTime.parse("10:15:30Z"));
        sink.append(' ');
        TIME.write(sink, OffsetTime.parse("10:15:30.120-08:00"));
        sink.append(' ');
        TIME.write(sink, TIME.read("21:30:15+20:00"));
        assertEquals("t=10:15:30Z 10:15:30.12-08:00 01:30:15Z", sink.toString());
    }

    @Test
    void aLocalTimeIsReadAsTheTimeOfDayInUtc() throws Throwable {
        MethodHandle read = TextReads.bind(TIME, LocalTime.class);
        assertEquals(MethodType.methodType(LocalTime.class, CharSequence.class), read.type());
        List<String> texts = List.of("10:15:30Z", "10:15:30-00:00", "12:00:00+01:00", "23:30:00-02:00",
                "00:30:00+01:00", "21:30:15+20:00", "01:30:30-23:59", "23:59:59.999999999+00:00", "00:00:00Z");
        List<String> utc = List.of("10:15:30", "10:15:30", "11:00", "01:30", "23:30", "01:30:15", "01:29:30",
                "23:59:59.999999999", "00:00");
        for (int i = 0; i < texts.size(); i++) {
            CharSequence text = texts.get(i);
            LocalTime read0 = (LocalTime) read.invokeExact(text);
            assertEquals(LocalTime.parse(utc.get(i)), read0, texts.get(i));
            assertEquals(TIME.identity(TIME.read(text)), read0, texts.get(i));
        }
    }

    @Test
    void aLocalTimeIsWrittenAtUtcEndingZ() throws Throwable {
        MethodHandle write = TIME.bindWriterTo(LocalTime.class);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, LocalTime.class), write.type());
        assertEquals("01:30:00Z", written(write, LocalTime.of(1, 30)));
        assertEquals("23:59:59.999999999Z", written(write, LocalTime.MAX));
        assertEquals("00:00:00Z", written(write, LocalTime.MIDNIGHT));
        assertEquals("12:00:00.5Z", written(write, LocalTime.NOON.plusNanos(500_000_000)));
    }

    @Test
    void anObjectPositionBindsTheNaturalReadAndWrite() throws Throwable {
        Object read = (Object) TextReads.bind(TIME, Object.class).invokeExact((CharSequence) "10:00:00+01:00");
        assertEquals(OffsetTime.parse("10:00:00+01:00"), read);
        StringBuilder sink = new StringBuilder();
        TIME.bindWriterTo(Object.class).invokeExact(sink, (Object) OffsetTime.parse("10:00:00+01:00"));
        assertEquals("10:00:00+01:00", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(TIME, String.class);
        MethodHandle write = TIME.bindWriterTo(String.class);
        for (String text : List.of("10:15:30Z", "10:15:30z", "10:15:30+00:00", "10:15:30-00:00", "10:15:30.500+05:30",
                "21:30:15+20:00")) {
            String held = (String) read.invokeExact((CharSequence) text);
            assertEquals(text, held);
            StringBuilder sink = new StringBuilder();
            write.invokeExact(sink, held);
            assertEquals(text, sink.toString());
        }
    }

    @Test
    void aRefusedLocalTimeReadIsWordedAsTheNaturalReadWordsIt() throws Throwable {
        MethodHandle read = TextReads.bind(bounded(), LocalTime.class);
        for (String text : List.of("10:15:30", "24:00:00Z", "23:59:60Z", "10:15:30.1234567890Z", "1:00:00Z",
                "not-a-time", "08:59:59Z", "17:00:01Z", "12:00:00.51Z", "10:00:00+02:00", "23:30:00-02:00")) {
            AtomTypeException natural = assertThrows(AtomTypeException.class, () -> bounded().read(text), text);
            assertSameRefusal(natural, assertThrows(AtomTypeException.class,
                    () -> { LocalTime unused = (LocalTime) read.invokeExact((CharSequence) text); }));
        }
        assertEquals(LocalTime.of(9, 0), (LocalTime) read.invokeExact((CharSequence) "10:00:00+01:00"));
    }

    @Test
    void aRefusedTextWriteIsWordedAsItsReadIs() throws Throwable {
        MethodHandle write = bounded().bindWriterTo(String.class);
        StringBuilder sink = new StringBuilder("t=");
        for (String text : List.of("10:15:30", "10:15:30.1234567890Z", "17:00:01Z", "12:00:00.51Z")) {
            AtomTypeException refused = assertThrows(AtomTypeException.class, () -> { write.invokeExact(sink, text); });
            assertSameRefusal(assertThrows(AtomTypeException.class, () -> bounded().read(text)), refused);
        }
        assertThrows(AtomParseException.class, () -> { write.invokeExact(sink, "10:15:30"); });
        assertEquals("t=", sink.toString());
    }

    @Test
    void aRefusedValueWriteIsWordedAsAReadOfItsCanonicalText() throws Throwable {
        MethodHandle write = bounded().bindWriterTo(OffsetTime.class);
        MethodHandle local = bounded().bindWriterTo(LocalTime.class);
        StringBuilder sink = new StringBuilder("t=");
        AtomValidationException after = assertThrows(AtomValidationException.class,
                () -> { write.invokeExact(sink, OffsetTime.parse("17:00:01Z")); });
        assertEquals("\"17:00:01Z\" is after the maximum 17:00Z", after.getMessage());
        assertEquals("<= 17:00Z", after.expected());
        assertSameRefusal(after, assertThrows(AtomValidationException.class,
                () -> { local.invokeExact(sink, LocalTime.of(17, 0, 1)); }));
        for (OffsetTime value : List.of(OffsetTime.parse("19:00:00+01:00"), OffsetTime.parse("12:00:00.05Z"),
                OffsetTime.parse("23:30:00-02:00"))) {
            AtomValidationException refused = assertThrows(AtomValidationException.class,
                    () -> { write.invokeExact(sink, value); });
            assertSameRefusal(assertThrows(AtomValidationException.class,
                    () -> bounded().read(written(value))), refused);
        }
        assertEquals("t=", sink.toString());
    }

    @Test
    void anOffsetWithSecondsIsUnwritable() {
        OffsetTime value = OffsetTime.of(12, 0, 0, 0, ZoneOffset.ofTotalSeconds(3601));
        StringBuilder sink = new StringBuilder("t=");
        WriteException refused = assertThrows(WriteException.class, () -> TIME.write(sink, value));
        assertEquals("the value cannot be written as a time (§5.4): RFC 3339 writes an offset in hours and "
                + "minutes, and this one has seconds", refused.getMessage());
        assertEquals(refused.getMessage(), assertThrows(WriteException.class, () -> TIME.validate(value)).getMessage());
        assertFalse(TIME.contains(value));
        assertEquals("t=", sink.toString());
    }

    @Test
    void membershipIsTheFormatsVerdictWithTheDiagnosticOfARead() {
        RuntimeAtom<TimeType, OffsetTime> bounded = bounded();
        assertTrue(bounded.contains(OffsetTime.parse("09:00:00Z")));
        assertTrue(bounded.contains(OffsetTime.parse("18:00:00+01:00")));
        assertTrue(bounded.contains(OffsetTime.parse("12:00:00.500Z")));
        for (OffsetTime value : List.of(OffsetTime.parse("08:59:59.9Z"), OffsetTime.parse("18:00:00.1+01:00"),
                OffsetTime.parse("12:00:00.05Z"), OffsetTime.parse("01:00:00+02:00"))) {
            assertFalse(bounded.contains(value), value::toString);
            AtomValidationException text = assertThrows(AtomValidationException.class,
                    () -> bounded.read(written(value)));
            assertSameRefusal(text, assertThrows(AtomValidationException.class, () -> bounded.validate(value)));
        }
    }

    /** The time of day in UTC wraps, as the identity {@link TsonTemporal} registers for {@link OffsetTime} does. */
    @Test
    void theIdentityIsTheTimeOfDayInUtc() {
        OffsetTime lateWest = TIME.read("23:30:00-02:00");
        OffsetTime utc = TIME.read("01:30:00Z");
        assertFalse(lateWest.equals(utc));
        assertEquals(TIME.identity(lateWest), TIME.identity(utc));
        assertEquals(LocalTime.of(1, 30), TIME.identity(lateWest));
        assertEquals(TIME.identity(TIME.read("10:00:00+01:00")), TIME.identity(TIME.read("09:00:00Z")));
        assertEquals(TIME.identity(TIME.read("21:30:15+20:00")), TIME.identity(TIME.read("01:30:15Z")));
        assertNotEquals(TIME.identity(utc), TIME.identity(TIME.read("01:30:00.000000001Z")));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        assertEquals(Set.of(OffsetTime.class, LocalTime.class, String.class), TIME.readTypes());
        assertEquals(Set.of(OffsetTime.class, LocalTime.class, String.class), TIME.writeTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(TIME, java.time.LocalDateTime.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(TIME, long.class));
        assertThrows(AtomBindException.class, () -> TIME.bindWriterTo(java.time.Duration.class));
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(TIME, long.class)).getMessage();
        assertTrue(refusal.contains("java.time.LocalTime"), refusal);
        assertTrue(refusal.contains("java.time.OffsetTime"), refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        assertEquals(AtomCarriage.STRING, TIME.carriage());
    }

    @Test
    void anIncoherentDefinitionIsRefused() {
        TimeType empty = new TimeType(Optional.of(OffsetTime.parse("17:00:00Z")),
                Optional.of(OffsetTime.parse("09:00:00Z")), Optional.empty());
        assertThrows(IllegalStateException.class, () -> ATOMS.construct(empty));
        TimeType fraction = new TimeType(Optional.empty(), Optional.empty(), Optional.of(10L));
        assertThrows(IllegalStateException.class, () -> ATOMS.construct(fraction));
    }

    @Test
    void theNamedAtomCarriesTheRegistrationAndTheLibrarysConstantDoesNot() throws Throwable {
        RuntimeAtom<?, ?> named = SECONDS.atoms().constructors().instance("time");
        assertSame(TimeAtom.class, named.getClass());
        assertSame(TimeType.UNCONSTRAINED, named.definition());
        assertEquals(Set.of(OffsetTime.class, LocalTime.class, String.class, Seconds.class), named.readTypes());
        assertEquals(new Seconds(5_400), (Seconds) TextReads.bind(named, Seconds.class)
                .invokeExact((CharSequence) "23:30:00-02:00"));
        StringBuilder sink = new StringBuilder();
        named.bindWriterTo(Seconds.class).invokeExact(sink, new Seconds(3_661));
        assertEquals("01:01:01Z", sink.toString());
        RuntimeAtom<?, ?> constant = TsonTemporal.LIBRARY.atoms().constructors().instance("time");
        assertEquals(Set.of(OffsetTime.class, LocalTime.class, String.class), constant.readTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(constant, Seconds.class));
        assertThrows(AtomBindException.class, () -> constant.bindWriterTo(Seconds.class));
    }

    @Test
    void acceptsUtcTime() {
        assertEquals(OffsetTime.parse("10:15:30Z"), TIME.read("10:15:30Z"));
    }

    /** RFC 3339 §5.6 allows a lowercase {@code z}. */
    @Test
    void acceptsLowercaseZ() {
        assertEquals(OffsetTime.parse("10:15:30Z"), TIME.read("10:15:30z"));
    }

    @Test
    void acceptsNumericOffset() {
        assertEquals(OffsetTime.parse("10:15:30+05:30"), TIME.read("10:15:30+05:30"));
    }

    @Test
    void acceptsFractionalSeconds() {
        assertEquals(OffsetTime.parse("10:15:30.123Z"), TIME.read("10:15:30.123Z"));
    }

    @Test
    void missingOffsetIsRejected() {
        assertThrows(AtomParseException.class, () -> TIME.read("10:15:30"));
    }

    @Test
    void invalidHourIsRejected() {
        assertThrows(AtomParseException.class, () -> TIME.read("24:00:00Z"));
    }

    /** RFC 3339's grammar admits second 60, but a time of day lies on [00:00:00, 24:00:00). */
    @Test
    void leapSecondIsRejected() {
        assertThrows(AtomParseException.class, () -> TIME.read("23:59:60Z"));
    }

    @Test
    void nonTimeTokenIsAParseError() {
        assertThrows(AtomParseException.class, () -> TIME.read("not-a-time"));
    }

    @Test
    void minRejectsEarlierTime() {
        RuntimeAtom<TimeType, OffsetTime> atom = atom(new TimeType(Optional.of(OffsetTime.parse("09:00:00Z")),
                Optional.empty()));
        assertEquals(OffsetTime.parse("09:00:00Z"), atom.read("09:00:00Z"));
        assertThrows(AtomValidationException.class, () -> atom.read("08:59:59Z"));
    }

    @Test
    void maxRejectsLaterTime() {
        RuntimeAtom<TimeType, OffsetTime> atom = atom(new TimeType(Optional.empty(),
                Optional.of(OffsetTime.parse("09:00:00Z"))));
        assertEquals(OffsetTime.parse("09:00:00Z"), atom.read("09:00:00Z"));
        assertThrows(AtomValidationException.class, () -> atom.read("09:00:01Z"));
    }

    @Test
    void exclusiveMinRefusesItsOwnInstantAndEveryEarlierOne() {
        RuntimeAtom<TimeType, OffsetTime> atom = atom(new TimeType(Optional.empty(),
                Optional.of(OffsetTime.parse("09:00:00Z")), Optional.empty(), Optional.empty(), Optional.empty()));
        AtomValidationException at = assertThrows(AtomValidationException.class, () -> atom.read("09:00:00Z"));
        assertEquals("> 09:00Z", at.expected());
        assertEquals(OffsetTime.parse("09:00:00.001Z"), atom.read("09:00:00.001Z"));
        assertThrows(AtomValidationException.class, () -> atom.read("08:59:59Z"));
    }

    @Test
    void exclusiveMaxRefusesItsOwnInstantAndEveryLaterOne() {
        RuntimeAtom<TimeType, OffsetTime> atom = atom(new TimeType(Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.of(OffsetTime.parse("17:00:00Z")), Optional.empty()));
        AtomValidationException at = assertThrows(AtomValidationException.class, () -> atom.read("17:00:00Z"));
        assertEquals("< 17:00Z", at.expected());
        assertEquals(OffsetTime.parse("16:59:59Z"), atom.read("16:59:59Z"));
        assertThrows(AtomValidationException.class, () -> atom.read("17:00:01Z"));
    }

    /** The offset is a spelling (§5.5): the bound's own instant written in another offset is still the bound. */
    @Test
    void anExclusiveBoundExcludesItsInstantInAnyOffset() {
        RuntimeAtom<TimeType, OffsetTime> atom = atom(new TimeType(Optional.empty(),
                Optional.of(OffsetTime.parse("09:00:00Z")), Optional.empty(), Optional.empty(), Optional.empty()));
        assertThrows(AtomValidationException.class, () -> atom.read("10:00:00+01:00"));
        assertEquals(OffsetTime.parse("10:00:01+01:00"), atom.read("10:00:01+01:00"));
    }

    /** A time is its time of day in UTC (§5.5), so {@code 23:30:00-02:00} is {@code 01:30:00Z} and not a day later. */
    @Test
    void aValueWhoseOffsetCarriesItPastMidnightIsJudgedAsItsUtcTimeOfDay() {
        RuntimeAtom<TimeType, OffsetTime> beforeTwo = atom(new TimeType(Optional.empty(),
                Optional.of(OffsetTime.parse("02:00:00Z"))));
        assertEquals(OffsetTime.parse("23:30:00-02:00"), beforeTwo.read("23:30:00-02:00"));
        assertThrows(AtomValidationException.class, () -> beforeTwo.read("00:30:00-02:00"));
        RuntimeAtom<TimeType, OffsetTime> afterTen = atom(new TimeType(Optional.of(OffsetTime.parse("22:00:00Z")),
                Optional.empty()));
        assertEquals(OffsetTime.parse("01:00:00+02:00"), afterTen.read("01:00:00+02:00"));
        assertThrows(AtomValidationException.class, () -> afterTen.read("23:00:00+02:00"));
    }

    @Test
    void writeRoundTripsThroughRead() {
        assertEquals("10:15:30+01:00", written(TIME.read("10:15:30+01:00")));
    }

    /** An offset beyond the host's ±18:00 is read to the time of day in UTC, and written back at {@code Z}. */
    @Test
    void anOffsetBeyondEighteenHoursIsReadAndWrittenAtUtc() {
        assertEquals("01:29:30Z", written(TIME.read("01:30:30-23:59")));
    }

    /**
     * <b>{@code fraction_digits} constrains the value, not the spelling</b> (§5.5): {@code fraction_digits: N}
     * admits an instant that is a whole number of 10⁻ᴺ seconds. temporal.tn's own {@code @doc} gives the example
     * this turns on -- "{@code 12:00:00.500} is admitted under {@code fraction_digits: 1}". The atom is exact
     * either way: an instant genuinely off the grid is refused rather than rounded onto it.
     */
    @Test
    void fractionDigitsConstrainsTheValueNotTheSpelling() {
        RuntimeAtom<TimeType, OffsetTime> atom = atom(new TimeType(Optional.empty(), Optional.empty(),
                Optional.of(3L)));
        assertEquals(OffsetTime.parse("10:15:30Z"), atom.read("10:15:30Z"));
        assertEquals(OffsetTime.parse("10:15:30.123Z"), atom.read("10:15:30.123Z"));
        // Six written digits and a millisecond value: the grid is what is tested, not the digit count.
        assertEquals(OffsetTime.parse("10:15:30.100000Z"), atom.read("10:15:30.100000Z"));
        assertThrows(AtomValidationException.class, () -> atom.read("10:15:30.1234Z"));
    }

    /** numeric.tn's own worked example, which counting written digits refuses and the value rule admits. */
    @Test
    void aTrailingZeroSpellingOfAnAdmittedValueIsAdmitted() {
        RuntimeAtom<TimeType, OffsetTime> tenths = atom(new TimeType(Optional.empty(), Optional.empty(),
                Optional.of(1L)));
        assertEquals(OffsetTime.parse("12:00:00.5Z"), tenths.read("12:00:00.500Z"));
        assertThrows(AtomValidationException.class, () -> tenths.read("12:00:00.51Z"));
    }

    /**
     * A fraction finer than a nanosecond is refused <b>by name</b>, and not as a shape error quoting a character
     * index, which would say the time is malformed rather than finer than the format carries.
     */
    @Test
    void aFractionFinerThanANanosecondIsNamedAsSuch() {
        AtomParseException refused = assertThrows(AtomParseException.class, () -> TIME.read("10:15:30.1234567890Z"));
        assertTrue(refused.getMessage().contains("fractional-second digits"), refused.getMessage());
        assertEquals("at most 9 fractional-second digits", refused.expected());
    }

    /** {@code fraction_digits: 0} admits no fractional part at all (§5.5). */
    @Test
    void fractionDigitsZeroAdmitsNoFraction() {
        RuntimeAtom<TimeType, OffsetTime> atom = atom(new TimeType(Optional.empty(), Optional.empty(),
                Optional.of(0L)));
        assertEquals(OffsetTime.parse("10:15:30Z"), atom.read("10:15:30Z"));
        assertThrows(AtomValidationException.class, () -> atom.read("10:15:30.1Z"));
    }
}
