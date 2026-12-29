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
import io.ltr8.tson.temporal.DateTimeTypeConstructor.DateTimeAtom;
import io.ltr8.tson.temporal.schema.DateTimeType;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DateTimeTypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonTemporal.LIBRARY.atoms().constructors();

    @SuppressWarnings("unchecked") // the family's atom reads and writes an OffsetDateTime
    private static final RuntimeAtom<DateTimeType, OffsetDateTime> DATETIME =
            (RuntimeAtom<DateTimeType, OffsetDateTime>) ATOMS.instance("datetime");

    private static final OffsetDateTime NEW_YEAR = OffsetDateTime.parse("2026-01-01T00:00:00Z");

    /** At most 2026-01-01T00:00:00Z, in whole seconds. */
    private static final DateTimeType BOUNDED = new DateTimeType(Optional.empty(), Optional.empty(),
            Optional.of(NEW_YEAR), Optional.empty(), Optional.of(0L));

    /** A caller's value class: an instant as its whole seconds since the epoch. */
    record Stamp(long epochSecond) {
    }

    private static final TsonLibrary STAMPS = stampsLibrary();

    private static TsonLibrary stampsLibrary() {
        var temporal = TsonTemporal.builder();
        temporal.constructor(DateTimeTypeConstructor.class)
                .reads(Stamp.class, (atom, text, begin, end) -> new Stamp(atom.format().readInstant(text, begin, end)
                        .getEpochSecond()))
                .writes(Stamp.class, (atom, sink, stamp) -> atom.format().write(sink,
                        Instant.ofEpochSecond(stamp.epochSecond())));
        return temporal.build();
    }

    private static RuntimeAtom<DateTimeType, OffsetDateTime> bounded() {
        return atom(BOUNDED);
    }

    @SuppressWarnings("unchecked")
    private static RuntimeAtom<DateTimeType, OffsetDateTime> atom(DateTimeType definition) {
        return (RuntimeAtom<DateTimeType, OffsetDateTime>) ATOMS.construct(definition);
    }

    private static String written(OffsetDateTime value) {
        StringBuilder sink = new StringBuilder();
        DATETIME.write(sink, value);
        return sink.toString();
    }

    private static void assertSameRefusal(AtomTypeException expected, AtomTypeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        assertEquals(expected.expected(), actual.expected());
    }

    private static String written(MethodHandle write, Instant value) throws Throwable {
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, value);
        return sink.toString();
    }

    @Test
    void datetimeIsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(DATETIME, ATOMS.instance("datetime"));
        assertSame(DateTimeAtom.class, DATETIME.getClass());
        assertSame(DateTimeType.UNCONSTRAINED, DATETIME.definition());
        assertSame(BOUNDED, ATOMS.construct(BOUNDED).definition());
    }

    @Test
    void theNaturalReadKeepsTheOffsetAsWritten() {
        OffsetDateTime read = DATETIME.read("2026-06-30T12:00:00.5+05:30");
        assertEquals(OffsetDateTime.of(2026, 6, 30, 12, 0, 0, 500_000_000, ZoneOffset.ofHoursMinutes(5, 30)), read);
        assertSame(OffsetDateTime.class, DATETIME.naturalType());
    }

    /** RFC 3339 reads {@code Z} as a known offset of zero, so the format writes one {@code Z}. */
    @Test
    void theNaturalWriteSpellsAZeroOffsetZ() {
        StringBuilder sink = new StringBuilder("t=");
        DATETIME.write(sink, NEW_YEAR);
        sink.append(' ');
        DATETIME.write(sink, OffsetDateTime.of(2026, 1, 1, 0, 0, 0, 0, ZoneOffset.ofHours(-8)));
        assertEquals("t=2026-01-01T00:00:00Z 2026-01-01T00:00:00-08:00", sink.toString());
        assertEquals(NEW_YEAR, DATETIME.read("2026-01-01T00:00:00-00:00"));
    }

    @Test
    void anInstantIsReadAsTheInstantTheTextNames() throws Throwable {
        MethodHandle read = TextReads.bind(DATETIME, Instant.class);
        assertEquals(MethodType.methodType(Instant.class, CharSequence.class), read.type());
        List<String> texts = List.of("2026-01-01T00:00:00Z", "2026-01-01T05:30:00+05:30",
                "2025-12-31T16:00:00-08:00", "2026-01-01T20:00:00+20:00", "0000-01-01T00:00:00+20:00",
                "9999-12-31T23:59:59.999999999-23:59", "2024-02-29T12:00:00.000000001Z", "1969-12-31T23:59:59.5Z",
                "1900-03-01T00:00:00Z");
        List<String> instants = List.of("2026-01-01T00:00:00Z", "2026-01-01T00:00:00Z", "2026-01-01T00:00:00Z",
                "2026-01-01T00:00:00Z", "-0001-12-31T04:00:00Z", "+10000-01-01T23:58:59.999999999Z",
                "2024-02-29T12:00:00.000000001Z", "1969-12-31T23:59:59.5Z", "1900-03-01T00:00:00Z");
        for (int i = 0; i < texts.size(); i++) {
            CharSequence text = texts.get(i);
            assertEquals(Instant.parse(instants.get(i)), (Instant) read.invokeExact(text), texts.get(i));
            assertEquals(DATETIME.read(text).toInstant(), (Instant) read.invokeExact(text), texts.get(i));
        }
    }

    @Test
    void anInstantIsWrittenAtUtcEndingZ() throws Throwable {
        MethodHandle write = DATETIME.bindWriterTo(Instant.class);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, Instant.class), write.type());
        assertEquals("2026-01-01T00:00:00Z", written(write, NEW_YEAR.toInstant()));
        assertEquals("1969-12-31T23:59:59.5Z", written(write, Instant.ofEpochSecond(-1, 500_000_000)));
        assertEquals("2024-02-29T23:59:59.000000001Z", written(write, Instant.parse("2024-02-29T23:59:59.000000001Z")));
        assertEquals("0000-01-01T00:00:00Z", written(write, Instant.parse("0000-01-01T00:00:00Z")));
        assertEquals("9999-12-31T23:59:59.999999999Z", written(write, Instant.parse("9999-12-31T23:59:59.999999999Z")));
        for (long day = -719_528; day < 2_932_897; day += 997) {
            Instant instant = Instant.ofEpochSecond(day * 86_400 + 3_723, 4);
            assertEquals(instant.toString(), written(write, instant));
        }
    }

    @Test
    void anInstantOutsideTheYearsIsUnwritable() throws Throwable {
        MethodHandle write = DATETIME.bindWriterTo(Instant.class);
        StringBuilder sink = new StringBuilder("t=");
        WriteException refused = assertThrows(WriteException.class,
                () -> { write.invokeExact(sink, Instant.parse("-0001-12-31T23:59:59Z")); });
        assertEquals("the value cannot be written as a datetime (§5.4): RFC 3339 writes a year as four digits, 0000 "
                + "to 9999", refused.getMessage());
        assertThrows(WriteException.class, () -> { write.invokeExact(sink, Instant.MAX); });
        assertEquals("t=", sink.toString());
    }

    @Test
    void anObjectPositionBindsTheNaturalReadAndWrite() throws Throwable {
        Object read = (Object) TextReads.bind(DATETIME, Object.class).invokeExact((CharSequence) "2026-01-01T00:00:00Z");
        assertEquals(NEW_YEAR, read);
        StringBuilder sink = new StringBuilder();
        DATETIME.bindWriterTo(Object.class).invokeExact(sink, (Object) NEW_YEAR);
        assertEquals("2026-01-01T00:00:00Z", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(DATETIME, String.class);
        MethodHandle write = DATETIME.bindWriterTo(String.class);
        for (String text : List.of("2026-01-01T00:00:00Z", "2026-01-01t00:00:00z", "2026-01-01T00:00:00+00:00",
                "2026-01-01T00:00:00-00:00", "2026-01-01T00:00:00.500Z")) {
            String held = (String) read.invokeExact((CharSequence) text);
            assertEquals(text, held);
            StringBuilder sink = new StringBuilder();
            write.invokeExact(sink, held);
            assertEquals(text, sink.toString());
        }
    }

    @Test
    void aRefusedInstantReadIsWordedAsTheNaturalReadWordsIt() throws Throwable {
        MethodHandle read = TextReads.bind(bounded(), Instant.class);
        for (String text : List.of("2026-01-01", "2026-02-30T00:00:00Z", "2025-12-31T23:59:60Z",
                "2026-01-01T00:00:00.0000000001Z", "2026-01-01T00:00:01Z", "2025-12-31T23:59:59.5Z")) {
            AtomTypeException natural = assertThrows(AtomTypeException.class, () -> bounded().read(text), text);
            assertSameRefusal(natural, assertThrows(AtomTypeException.class,
                    () -> { Instant unused = (Instant) read.invokeExact((CharSequence) text); }));
        }
        assertTrue(NEW_YEAR.isEqual(bounded().read("2026-01-01T01:00:00+01:00")));
    }

    @Test
    void aRefusedTextWriteIsWordedAsItsReadIs() throws Throwable {
        MethodHandle write = bounded().bindWriterTo(String.class);
        StringBuilder sink = new StringBuilder("t=");
        AtomParseException form = assertThrows(AtomParseException.class,
                () -> { write.invokeExact(sink, "2026-01-01"); });
        assertSameRefusal(assertThrows(AtomParseException.class, () -> bounded().read("2026-01-01")), form);
        assertEquals("t=", sink.toString());
    }

    @Test
    void aRefusedValueWriteIsWordedAsAReadOfItsCanonicalText() throws Throwable {
        MethodHandle write = bounded().bindWriterTo(OffsetDateTime.class);
        MethodHandle instant = bounded().bindWriterTo(Instant.class);
        StringBuilder sink = new StringBuilder("t=");
        AtomValidationException after = assertThrows(AtomValidationException.class,
                () -> { write.invokeExact(sink, NEW_YEAR.plusSeconds(1)); });
        assertEquals("\"2026-01-01T00:00:01Z\" is after the maximum 2026-01-01T00:00Z", after.getMessage());
        assertEquals("<= 2026-01-01T00:00Z", after.expected());
        assertSameRefusal(after, assertThrows(AtomValidationException.class,
                () -> { instant.invokeExact(sink, NEW_YEAR.plusSeconds(1).toInstant()); }));
        AtomValidationException fraction = assertThrows(AtomValidationException.class,
                () -> { write.invokeExact(sink, NEW_YEAR.minusNanos(1)); });
        assertSameRefusal(assertThrows(AtomValidationException.class,
                () -> bounded().read("2025-12-31T23:59:59.999999999Z")), fraction);
        assertEquals("t=", sink.toString());
    }

    @Test
    void membershipIsTheFormatsVerdictWithTheDiagnosticOfARead() {
        RuntimeAtom<DateTimeType, OffsetDateTime> bounded = bounded();
        assertTrue(bounded.contains(NEW_YEAR));
        assertTrue(bounded.contains(OffsetDateTime.parse("2026-01-01T01:00:00+01:00")));
        assertFalse(bounded.contains(NEW_YEAR.plusSeconds(1)));
        assertFalse(bounded.contains(NEW_YEAR.minusNanos(500_000_000)));
        for (OffsetDateTime value : List.of(NEW_YEAR.plusSeconds(1), NEW_YEAR.minusNanos(500_000_000),
                OffsetDateTime.parse("2026-01-01T05:00:01+05:00"))) {
            AtomValidationException text = assertThrows(AtomValidationException.class,
                    () -> bounded.read(written(value)));
            assertSameRefusal(text, assertThrows(AtomValidationException.class, () -> bounded.validate(value)));
        }
    }

    /** A value of the definition, read at UTC past its offset, that the form cannot spell at UTC, and so no member. */
    @Test
    void aValueTheFormatCannotWriteIsRefusedAsItsWriteIs() {
        OffsetDateTime early = DATETIME.read("0000-01-01T00:00:00+20:00");
        assertEquals(-1, early.getYear());
        WriteException refused = assertThrows(WriteException.class, () -> DATETIME.validate(early));
        assertEquals(assertThrows(WriteException.class, () -> DATETIME.write(new StringBuilder(), early))
                .getMessage(), refused.getMessage());
        assertFalse(DATETIME.contains(early));
    }

    @Test
    void theIdentityIsTheInstant() {
        OffsetDateTime utc = DATETIME.read("2026-01-01T00:00:00Z");
        OffsetDateTime plusOne = DATETIME.read("2026-01-01T01:00:00+01:00");
        assertFalse(utc.equals(plusOne));
        assertEquals(DATETIME.identity(utc), DATETIME.identity(plusOne));
        assertEquals(NEW_YEAR.toInstant(), DATETIME.identity(plusOne));
        assertNotEquals(DATETIME.identity(utc), DATETIME.identity(DATETIME.read("2026-01-01T00:00:00.000000001Z")));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        assertEquals(Set.of(OffsetDateTime.class, Instant.class, String.class), DATETIME.readTypes());
        assertEquals(Set.of(OffsetDateTime.class, Instant.class, String.class), DATETIME.writeTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(DATETIME, java.time.LocalDateTime.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(DATETIME, long.class));
        assertThrows(AtomBindException.class, () -> DATETIME.bindWriterTo(java.time.ZonedDateTime.class));
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(DATETIME, long.class)).getMessage();
        assertTrue(refusal.contains("java.time.Instant"), refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        assertEquals(AtomCarriage.STRING, DATETIME.carriage());
    }

    @Test
    void anIncoherentDefinitionIsRefused() {
        DateTimeType empty = new DateTimeType(Optional.of(NEW_YEAR.plusDays(1)), Optional.empty(),
                Optional.of(NEW_YEAR), Optional.empty(), Optional.empty());
        assertThrows(IllegalStateException.class, () -> ATOMS.construct(empty));
        DateTimeType fraction = new DateTimeType(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.of(10L));
        assertThrows(IllegalStateException.class, () -> ATOMS.construct(fraction));
    }

    @Test
    void theNamedAtomCarriesTheRegistrationAndTheLibrarysConstantDoesNot() throws Throwable {
        RuntimeAtom<?, ?> named = STAMPS.atoms().constructors().instance("datetime");
        assertSame(DateTimeAtom.class, named.getClass());
        assertSame(DateTimeType.UNCONSTRAINED, named.definition());
        assertEquals(Set.of(OffsetDateTime.class, Instant.class, String.class, Stamp.class), named.readTypes());
        assertEquals(new Stamp(3_600), (Stamp) TextReads.bind(named, Stamp.class)
                .invokeExact((CharSequence) "1970-01-01T02:00:00+01:00"));
        StringBuilder sink = new StringBuilder();
        named.bindWriterTo(Stamp.class).invokeExact(sink, new Stamp(-1));
        assertEquals("1969-12-31T23:59:59Z", sink.toString());
        RuntimeAtom<?, ?> constant = TsonTemporal.LIBRARY.atoms().constructors().instance("datetime");
        assertEquals(Set.of(OffsetDateTime.class, Instant.class, String.class), constant.readTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(constant, Stamp.class));
        assertThrows(AtomBindException.class, () -> constant.bindWriterTo(Stamp.class));
    }

    @Test
    void acceptsUtcDateTime() {
        assertEquals(OffsetDateTime.parse("2025-03-13T10:15:30Z"), DATETIME.read("2025-03-13T10:15:30Z"));
    }

    /** RFC 3339 §5.6 allows a lowercase {@code t} and {@code z}. */
    @Test
    void acceptsLowercaseTAndZ() {
        assertEquals(OffsetDateTime.parse("2025-03-13T10:15:30Z"), DATETIME.read("2025-03-13t10:15:30z"));
    }

    @Test
    void acceptsNumericOffset() {
        assertEquals(OffsetDateTime.parse("2025-03-13T10:15:30+05:30"), DATETIME.read("2025-03-13T10:15:30+05:30"));
    }

    @Test
    void extendedYearFormatIsRejectedEvenThoughOffsetDateTimeParseAcceptsIt() {
        assertThrows(AtomParseException.class, () -> DATETIME.read("+12025-03-13T10:00:00Z"));
    }

    @Test
    void missingOffsetIsRejected() {
        assertThrows(AtomParseException.class, () -> DATETIME.read("2025-03-13T10:15:30"));
    }

    @Test
    void spaceInsteadOfTIsRejected() {
        assertThrows(AtomParseException.class, () -> DATETIME.read("2025-03-13 10:15:30Z"));
    }

    @Test
    void nonDateTimeTokenIsAParseError() {
        assertThrows(AtomParseException.class, () -> DATETIME.read("not-a-datetime"));
    }

    @Test
    void minRejectsEarlierDateTime() {
        RuntimeAtom<DateTimeType, OffsetDateTime> atom = atom(new DateTimeType(
                Optional.of(OffsetDateTime.parse("2025-01-01T00:00:00Z")), Optional.empty()));
        assertEquals(OffsetDateTime.parse("2025-01-01T00:00:00Z"), atom.read("2025-01-01T00:00:00Z"));
        assertThrows(AtomValidationException.class, () -> atom.read("2024-12-31T23:59:59Z"));
    }

    @Test
    void maxRejectsLaterDateTime() {
        RuntimeAtom<DateTimeType, OffsetDateTime> atom = atom(new DateTimeType(Optional.empty(),
                Optional.of(OffsetDateTime.parse("2025-01-01T00:00:00Z"))));
        assertEquals(OffsetDateTime.parse("2025-01-01T00:00:00Z"), atom.read("2025-01-01T00:00:00Z"));
        assertThrows(AtomValidationException.class, () -> atom.read("2025-01-01T00:00:01Z"));
    }

    @Test
    void exclusiveMinRefusesItsOwnInstantAndEveryEarlierOne() {
        RuntimeAtom<DateTimeType, OffsetDateTime> atom = atom(new DateTimeType(Optional.empty(),
                Optional.of(OffsetDateTime.parse("2025-01-01T00:00:00Z")), Optional.empty(), Optional.empty(),
                Optional.empty()));
        AtomValidationException at = assertThrows(AtomValidationException.class,
                () -> atom.read("2025-01-01T00:00:00Z"));
        assertEquals("> 2025-01-01T00:00Z", at.expected());
        assertEquals(OffsetDateTime.parse("2025-01-01T00:00:01Z"), atom.read("2025-01-01T00:00:01Z"));
        assertThrows(AtomValidationException.class, () -> atom.read("2024-12-31T23:59:59Z"));
    }

    @Test
    void exclusiveMaxRefusesItsOwnInstantAndEveryLaterOne() {
        RuntimeAtom<DateTimeType, OffsetDateTime> atom = atom(new DateTimeType(Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.of(OffsetDateTime.parse("2025-01-01T00:00:00Z")), Optional.empty()));
        AtomValidationException at = assertThrows(AtomValidationException.class,
                () -> atom.read("2025-01-01T00:00:00Z"));
        assertEquals("< 2025-01-01T00:00Z", at.expected());
        assertEquals(OffsetDateTime.parse("2024-12-31T23:59:59Z"), atom.read("2024-12-31T23:59:59Z"));
        assertThrows(AtomValidationException.class, () -> atom.read("2025-01-01T00:00:01Z"));
    }

    /** The offset is a spelling (§5.5): the bound's own instant written in another offset is still the bound. */
    @Test
    void anExclusiveBoundExcludesItsInstantInAnyOffset() {
        RuntimeAtom<DateTimeType, OffsetDateTime> atom = atom(new DateTimeType(Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.of(OffsetDateTime.parse("2025-01-01T00:00:00Z")), Optional.empty()));
        assertThrows(AtomValidationException.class, () -> atom.read("2025-01-01T01:00:00+01:00"));
        assertEquals(OffsetDateTime.parse("2025-01-01T00:59:59+01:00"), atom.read("2025-01-01T00:59:59+01:00"));
    }

    /** An offset beyond the host's ±18:00 is read to the same instant at UTC, and written back at {@code Z}. */
    @Test
    void anOffsetBeyondEighteenHoursIsReadAndWrittenAtUtc() {
        assertEquals("2026-01-01T00:00:15Z", written(DATETIME.read("2026-01-01T20:00:15+20:00")));
    }

    @Test
    void writeRoundTripsThroughRead() {
        assertEquals("2025-03-13T10:15:30Z", written(DATETIME.read("2025-03-13T10:15:30Z")));
    }

    /**
     * <b>{@code fraction_digits} constrains the value, not the spelling</b> (§5.5), the rule a time's follows, from
     * the same {@code full-time} production: an instant that is a whole number of 10⁻ᴺ seconds, however many digits
     * an encoding spelled it with. Exact either way; an instant off the grid is refused rather than rounded onto it.
     */
    @Test
    void fractionDigitsConstrainsTheValueNotTheSpelling() {
        RuntimeAtom<DateTimeType, OffsetDateTime> atom = atom(new DateTimeType(Optional.empty(), Optional.empty(),
                Optional.of(3L)));
        assertEquals(OffsetDateTime.parse("2025-03-13T10:15:30Z"), atom.read("2025-03-13T10:15:30Z"));
        assertEquals(OffsetDateTime.parse("2025-03-13T10:15:30.100Z"), atom.read("2025-03-13T10:15:30.100Z"));
        assertEquals(OffsetDateTime.parse("2025-03-13T10:15:30.100000Z"), atom.read("2025-03-13T10:15:30.100000Z"));
        assertThrows(AtomValidationException.class, () -> atom.read("2025-03-13T10:15:30.1234Z"));
    }

    /**
     * A fraction finer than a nanosecond is refused <b>by name</b>, and not as a shape error quoting a character
     * index, which would say the timestamp is malformed rather than finer than the format carries.
     */
    @Test
    void aFractionFinerThanANanosecondIsNamedAsSuch() {
        AtomParseException refused = assertThrows(AtomParseException.class,
                () -> DATETIME.read("2025-03-13T10:15:30.1234567890Z"));
        assertTrue(refused.getMessage().contains("fractional-second digits"), refused.getMessage());
        assertEquals("at most 9 fractional-second digits", refused.expected());
    }

    /** {@code fraction_digits: 0} admits no fractional part at all (§5.5). */
    @Test
    void fractionDigitsZeroAdmitsNoFraction() {
        RuntimeAtom<DateTimeType, OffsetDateTime> atom = atom(new DateTimeType(Optional.empty(), Optional.empty(),
                Optional.of(0L)));
        assertEquals(OffsetDateTime.parse("2025-03-13T10:15:30Z"), atom.read("2025-03-13T10:15:30Z"));
        assertThrows(AtomValidationException.class, () -> atom.read("2025-03-13T10:15:30.1Z"));
    }
}
