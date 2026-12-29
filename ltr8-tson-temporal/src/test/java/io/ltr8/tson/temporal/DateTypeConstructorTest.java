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
import io.ltr8.tson.temporal.DateTypeConstructor.DateAtom;
import io.ltr8.tson.temporal.schema.DateType;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DateTypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonTemporal.LIBRARY.atoms().constructors();

    @SuppressWarnings("unchecked") // the family's atom reads and writes a LocalDate
    private static final RuntimeAtom<DateType, LocalDate> DATE =
            (RuntimeAtom<DateType, LocalDate>) ATOMS.instance("date");

    /** After 2025-12-31, and at most 2026-06-30. */
    private static final DateType BOUNDED = new DateType(Optional.empty(), Optional.of(LocalDate.of(2025, 12, 31)),
            Optional.of(LocalDate.of(2026, 6, 30)), Optional.empty());

    /** A caller's value class: a date as its day since the epoch. */
    record Day(long epochDay) {
    }

    private static final TsonLibrary DAYS = daysLibrary();

    private static TsonLibrary daysLibrary() {
        var temporal = TsonTemporal.builder();
        temporal.constructor(DateTypeConstructor.class)
                .reads(Day.class, (atom, text, begin, end) -> new Day(atom.format().readLocalDate(text, begin, end)
                        .toEpochDay()))
                .writes(Day.class, (atom, sink, day) -> atom.format().write(sink, LocalDate.ofEpochDay(day.epochDay())));
        return temporal.build();
    }

    private static RuntimeAtom<DateType, LocalDate> bounded() {
        return atom(BOUNDED);
    }

    @SuppressWarnings("unchecked")
    private static RuntimeAtom<DateType, LocalDate> atom(DateType definition) {
        return (RuntimeAtom<DateType, LocalDate>) ATOMS.construct(definition);
    }

    private static String written(LocalDate value) {
        StringBuilder sink = new StringBuilder();
        DATE.write(sink, value);
        return sink.toString();
    }

    private static void assertSameRefusal(AtomTypeException expected, AtomTypeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        assertEquals(expected.expected(), actual.expected());
    }

    @Test
    void dateIsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(DATE, ATOMS.instance("date"));
        assertSame(DateAtom.class, DATE.getClass());
        assertSame(DateType.UNCONSTRAINED, DATE.definition());
        assertSame(BOUNDED, ATOMS.construct(BOUNDED).definition());
    }

    @Test
    void theNaturalReadAndWriteAreTheDateAndItsOneSpelling() throws Throwable {
        assertSame(LocalDate.class, DATE.naturalType());
        assertEquals(LocalDate.of(2024, 2, 29), DATE.read("2024-02-29"));
        MethodHandle read = TextReads.bind(DATE, LocalDate.class);
        assertEquals(MethodType.methodType(LocalDate.class, CharSequence.class), read.type());
        assertEquals(LocalDate.of(0, 2, 29), (LocalDate) read.invokeExact((CharSequence) "0000-02-29"));
        MethodHandle write = DATE.bindWriterTo(LocalDate.class);
        StringBuilder sink = new StringBuilder("d=");
        write.invokeExact(sink, LocalDate.of(9999, 12, 31));
        sink.append(' ');
        DATE.write(sink, LocalDate.of(1, 1, 1));
        assertEquals("d=9999-12-31 0001-01-01", sink.toString());
    }

    @Test
    void anObjectPositionBindsTheNaturalReadAndWrite() throws Throwable {
        Object read = (Object) TextReads.bind(DATE, Object.class).invokeExact((CharSequence) "2026-01-31");
        assertEquals(LocalDate.of(2026, 1, 31), read);
        StringBuilder sink = new StringBuilder();
        DATE.bindWriterTo(Object.class).invokeExact(sink, (Object) LocalDate.of(2026, 1, 31));
        assertEquals("2026-01-31", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(DATE, String.class);
        MethodHandle write = DATE.bindWriterTo(String.class);
        for (String text : List.of("2026-01-31", "0000-02-29", "9999-12-31")) {
            String held = (String) read.invokeExact((CharSequence) text);
            assertEquals(text, held);
            StringBuilder sink = new StringBuilder();
            write.invokeExact(sink, held);
            assertEquals(text, sink.toString());
        }
    }

    @Test
    void aRefusedTextReadIsWordedAsTheNaturalReadWordsIt() throws Throwable {
        MethodHandle read = TextReads.bind(bounded(), String.class);
        for (String text : List.of("2026-1-31", "2026-02-30", "2025-02-29", "+12025-03-13", "2026-01-31 ",
                "not-a-date", "2025-12-31", "2026-07-01")) {
            AtomTypeException natural = assertThrows(AtomTypeException.class, () -> bounded().read(text), text);
            assertSameRefusal(natural, assertThrows(AtomTypeException.class,
                    () -> { String unused = (String) read.invokeExact((CharSequence) text); }));
        }
        assertEquals(LocalDate.of(2026, 1, 1), bounded().read("2026-01-01"));
    }

    @Test
    void aRefusedTextWriteIsWordedAsItsReadIs() throws Throwable {
        MethodHandle write = bounded().bindWriterTo(String.class);
        StringBuilder sink = new StringBuilder("d=");
        for (String text : List.of("2026-02-30", "2026-07-01")) {
            AtomTypeException refused = assertThrows(AtomTypeException.class, () -> { write.invokeExact(sink, text); });
            assertSameRefusal(assertThrows(AtomTypeException.class, () -> bounded().read(text)), refused);
        }
        assertThrows(AtomParseException.class, () -> { write.invokeExact(sink, "2026-02-30"); });
        assertEquals("d=", sink.toString());
    }

    @Test
    void aRefusedValueWriteIsWordedAsAReadOfItsCanonicalText() throws Throwable {
        MethodHandle write = bounded().bindWriterTo(LocalDate.class);
        StringBuilder sink = new StringBuilder("d=");
        AtomValidationException after = assertThrows(AtomValidationException.class,
                () -> { write.invokeExact(sink, LocalDate.of(2026, 7, 1)); });
        assertEquals("\"2026-07-01\" is after the maximum 2026-06-30", after.getMessage());
        assertEquals("<= 2026-06-30", after.expected());
        AtomValidationException low = assertThrows(AtomValidationException.class,
                () -> { write.invokeExact(sink, LocalDate.of(2025, 12, 31)); });
        assertSameRefusal(assertThrows(AtomValidationException.class, () -> bounded().read("2025-12-31")), low);
        assertEquals("d=", sink.toString());
    }

    @Test
    void aYearTheFormCannotSpellIsUnwritable() {
        StringBuilder sink = new StringBuilder("d=");
        for (LocalDate date : List.of(LocalDate.of(10_000, 1, 1), LocalDate.of(-1, 12, 31), LocalDate.MAX)) {
            WriteException refused = assertThrows(WriteException.class, () -> DATE.write(sink, date));
            assertEquals(refused.getMessage(), assertThrows(WriteException.class, () -> DATE.validate(date))
                    .getMessage());
            assertFalse(DATE.contains(date), date::toString);
        }
        assertEquals("the value cannot be written as a date (§5.4): RFC 3339 writes a year as four digits, 0000 "
                + "to 9999", assertThrows(WriteException.class, () -> DATE.write(sink, LocalDate.of(10_000, 1, 1)))
                .getMessage());
        assertEquals("d=", sink.toString());
    }

    @Test
    void membershipIsTheFormatsVerdictWithTheDiagnosticOfARead() {
        RuntimeAtom<DateType, LocalDate> bounded = bounded();
        assertTrue(bounded.contains(LocalDate.of(2026, 1, 1)));
        assertTrue(bounded.contains(LocalDate.of(2026, 6, 30)));
        for (LocalDate value : List.of(LocalDate.of(2025, 12, 31), LocalDate.of(2026, 7, 1), LocalDate.of(1, 1, 1))) {
            assertFalse(bounded.contains(value), value::toString);
            AtomValidationException text = assertThrows(AtomValidationException.class,
                    () -> bounded.read(written(value)));
            assertSameRefusal(text, assertThrows(AtomValidationException.class, () -> bounded.validate(value)));
        }
    }

    @Test
    void theIdentityIsTheDate() {
        assertEquals(DATE.identity(DATE.read("2026-01-31")), DATE.identity(LocalDate.of(2026, 1, 31)));
        assertNotEquals(DATE.identity(DATE.read("2026-01-31")), DATE.identity(DATE.read("2026-02-01")));
        assertEquals(LocalDate.of(2026, 1, 31), DATE.identity(LocalDate.of(2026, 1, 31)));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        assertEquals(Set.of(LocalDate.class, String.class), DATE.readTypes());
        assertEquals(Set.of(LocalDate.class, String.class), DATE.writeTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(DATE, java.time.LocalDateTime.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(DATE, long.class));
        assertThrows(AtomBindException.class, () -> DATE.bindWriterTo(java.time.Instant.class));
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(DATE, long.class)).getMessage();
        assertTrue(refusal.contains("java.time.LocalDate"), refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        assertEquals(AtomCarriage.STRING, DATE.carriage());
    }

    @Test
    void anIncoherentDefinitionIsRefused() {
        DateType empty = new DateType(Optional.of(LocalDate.of(2026, 7, 1)), Optional.empty(),
                Optional.of(LocalDate.of(2026, 1, 1)), Optional.empty());
        assertThrows(IllegalStateException.class, () -> ATOMS.construct(empty));
    }

    @Test
    void theNamedAtomCarriesTheRegistrationAndTheLibrarysConstantDoesNot() throws Throwable {
        RuntimeAtom<?, ?> named = DAYS.atoms().constructors().instance("date");
        assertSame(DateAtom.class, named.getClass());
        assertSame(DateType.UNCONSTRAINED, named.definition());
        assertEquals(Set.of(LocalDate.class, String.class, Day.class), named.readTypes());
        assertEquals(new Day(1), (Day) TextReads.bind(named, Day.class).invokeExact((CharSequence) "1970-01-02"));
        StringBuilder sink = new StringBuilder();
        named.bindWriterTo(Day.class).invokeExact(sink, new Day(-1));
        assertEquals("1969-12-31", sink.toString());
        RuntimeAtom<?, ?> constant = TsonTemporal.LIBRARY.atoms().constructors().instance("date");
        assertEquals(Set.of(LocalDate.class, String.class), constant.readTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(constant, Day.class));
        assertThrows(AtomBindException.class, () -> constant.bindWriterTo(Day.class));
    }

    @Test
    void acceptsPlainDate() {
        assertEquals(LocalDate.of(2025, 3, 13), DATE.read("2025-03-13"));
    }

    @Test
    void rejectsInvalidLeapDay() {
        assertThrows(AtomParseException.class, () -> DATE.read("2023-02-29"));
    }

    @Test
    void rejectsInvalidMonth() {
        assertThrows(AtomParseException.class, () -> DATE.read("2025-13-01"));
    }

    /** RFC 3339's full-date has exactly a four-digit year and no sign, where {@link LocalDate#parse} takes more. */
    @Test
    void extendedYearFormatIsRejectedEvenThoughLocalDateParseAcceptsIt() {
        assertThrows(AtomParseException.class, () -> DATE.read("+12025-03-13"));
    }

    @Test
    void unpaddedComponentsAreRejected() {
        assertThrows(AtomParseException.class, () -> DATE.read("2025-3-13"));
    }

    @Test
    void twoDigitYearIsRejected() {
        assertThrows(AtomParseException.class, () -> DATE.read("25-03-13"));
    }

    @Test
    void nonDateTokenIsAParseError() {
        assertThrows(AtomParseException.class, () -> DATE.read("not-a-date"));
    }

    @Test
    void minRejectsEarlierDate() {
        RuntimeAtom<DateType, LocalDate> atom = atom(new DateType(Optional.of(LocalDate.of(2025, 1, 1)),
                Optional.empty()));
        assertEquals(LocalDate.of(2025, 1, 1), atom.read("2025-01-01"));
        assertThrows(AtomValidationException.class, () -> atom.read("2024-12-31"));
    }

    @Test
    void maxRejectsLaterDate() {
        RuntimeAtom<DateType, LocalDate> atom = atom(new DateType(Optional.empty(),
                Optional.of(LocalDate.of(2025, 1, 1))));
        assertEquals(LocalDate.of(2025, 1, 1), atom.read("2025-01-01"));
        assertThrows(AtomValidationException.class, () -> atom.read("2025-01-02"));
    }

    @Test
    void exclusiveMinRefusesItsOwnDateAndEveryEarlierOne() {
        RuntimeAtom<DateType, LocalDate> atom = atom(new DateType(Optional.empty(),
                Optional.of(LocalDate.of(2000, 1, 1)), Optional.empty(), Optional.empty()));
        AtomValidationException at = assertThrows(AtomValidationException.class, () -> atom.read("2000-01-01"));
        assertEquals("> 2000-01-01", at.expected());
        assertEquals("\"2000-01-01\" must be strictly greater than 2000-01-01", at.getMessage());
        assertEquals(LocalDate.of(2000, 1, 2), atom.read("2000-01-02"));
        assertThrows(AtomValidationException.class, () -> atom.read("1999-01-01"));
    }

    @Test
    void exclusiveMaxRefusesItsOwnDateAndEveryLaterOne() {
        RuntimeAtom<DateType, LocalDate> atom = atom(new DateType(Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.of(LocalDate.of(2000, 1, 1))));
        AtomValidationException at = assertThrows(AtomValidationException.class, () -> atom.read("2000-01-01"));
        assertEquals("< 2000-01-01", at.expected());
        assertEquals("\"2000-01-01\" must be strictly less than 2000-01-01", at.getMessage());
        assertEquals(LocalDate.of(1999, 12, 31), atom.read("1999-12-31"));
        assertThrows(AtomValidationException.class, () -> atom.read("2001-01-01"));
    }

    @Test
    void writeRoundTripsThroughRead() {
        assertEquals("2025-03-13", written(DATE.read("2025-03-13")));
    }
}
