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
import io.ltr8.tson.temporal.PeriodTypeConstructor.PeriodAtom;
import io.ltr8.tson.temporal.schema.PeriodType;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.time.Period;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PeriodTypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonTemporal.LIBRARY.atoms().constructors();

    @SuppressWarnings("unchecked") // the family's atom reads and writes a Period
    private static final RuntimeAtom<PeriodType, Period> PERIOD =
            (RuntimeAtom<PeriodType, Period>) ATOMS.instance("period");

    /** More than no months, at most ten years, in quarters. */
    private static final PeriodType BOUNDED = new PeriodType(Optional.empty(), Optional.of(Period.ZERO),
            Optional.of(Period.ofYears(10)), Optional.empty(), Optional.of(Period.ofMonths(3)));

    /** A caller's value class: a period as whole quarters. */
    record Quarters(int count) {
    }

    private static final TsonLibrary QUARTERS = quartersLibrary();

    private static TsonLibrary quartersLibrary() {
        var temporal = TsonTemporal.builder();
        temporal.constructor(PeriodTypeConstructor.class)
                .reads(Quarters.class, (atom, text, begin, end) -> new Quarters(atom.format().readInt(text, begin,
                        end) / 3))
                .writes(Quarters.class, (atom, sink, quarters) -> atom.format().write(sink, quarters.count() * 3));
        return temporal.build();
    }

    private static RuntimeAtom<PeriodType, Period> bounded() {
        return atom(BOUNDED);
    }

    @SuppressWarnings("unchecked")
    private static RuntimeAtom<PeriodType, Period> atom(PeriodType definition) {
        return (RuntimeAtom<PeriodType, Period>) ATOMS.construct(definition);
    }

    private static String written(Period value) {
        StringBuilder sink = new StringBuilder();
        PERIOD.write(sink, value);
        return sink.toString();
    }

    private static long months(String text) {
        return PERIOD.read(text).toTotalMonths();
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
    void periodIsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(PERIOD, ATOMS.instance("period"));
        assertSame(PeriodAtom.class, PERIOD.getClass());
        assertSame(PeriodType.UNCONSTRAINED, PERIOD.definition());
        assertSame(BOUNDED, ATOMS.construct(BOUNDED).definition());
    }

    /** A read is in years and months, each of the sign of the whole; a write carries every twelve months as a year. */
    @Test
    void theNaturalReadAndWriteAreThePeriodInYearsAndMonths() throws Throwable {
        assertSame(Period.class, PERIOD.naturalType());
        assertEquals(Period.of(1, 6, 0), PERIOD.read("P18M"));
        assertEquals(Period.of(1, 6, 0), PERIOD.read("P1Y6M"));
        MethodHandle read = TextReads.bind(PERIOD, Period.class);
        assertEquals(MethodType.methodType(Period.class, CharSequence.class), read.type());
        assertEquals(Period.ofMonths(-3), (Period) read.invokeExact((CharSequence) "-P3M"));
        MethodHandle write = PERIOD.bindWriterTo(Period.class);
        StringBuilder sink = new StringBuilder("p=");
        write.invokeExact(sink, Period.ofMonths(18));
        sink.append(' ');
        PERIOD.write(sink, Period.of(1, -13, 0));
        sink.append(' ');
        PERIOD.write(sink, Period.ZERO);
        assertEquals("p=P1Y6M -P1M P0M", sink.toString());
    }

    @Test
    void theMonthsAreReadAndWrittenAsAnInt() throws Throwable {
        MethodHandle read = TextReads.bind(PERIOD, int.class);
        assertEquals(MethodType.methodType(int.class, CharSequence.class), read.type());
        assertEquals(18, (int) read.invokeExact((CharSequence) "P1Y6M"));
        assertEquals(12, (int) read.invokeExact((CharSequence) "P12M"));
        assertEquals(0, (int) read.invokeExact((CharSequence) "-P0Y"));
        assertEquals(Integer.MIN_VALUE, (int) read.invokeExact((CharSequence) "-P2147483648M"));
        assertEquals(Integer.MAX_VALUE, (int) read.invokeExact((CharSequence) "P178956970Y7M"));
        assertEquals(18L, (long) TextReads.bind(PERIOD, long.class).invokeExact((CharSequence) "P18M"));
        MethodHandle write = PERIOD.bindWriterTo(int.class);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, int.class), write.type());
        StringBuilder sink = new StringBuilder("p=");
        write.invokeExact(sink, 18);
        sink.append(' ');
        write.invokeExact(sink, Integer.MIN_VALUE);
        sink.append(' ');
        write.invokeExact(sink, 0);
        assertEquals("p=P1Y6M -P178956970Y8M P0M", sink.toString());
        assertEquals(Integer.MIN_VALUE, (int) read.invokeExact((CharSequence) "-P178956970Y8M"));
    }

    @Test
    void anObjectPositionBindsTheNaturalReadAndWrite() throws Throwable {
        assertEquals(Period.ofYears(1), (Object) TextReads.bind(PERIOD, Object.class).invokeExact((CharSequence) "P12M"));
        StringBuilder sink = new StringBuilder();
        PERIOD.bindWriterTo(Object.class).invokeExact(sink, (Object) Period.ofMonths(12));
        assertEquals("P1Y", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(PERIOD, String.class);
        MethodHandle write = PERIOD.bindWriterTo(String.class);
        for (String text : List.of("P12M", "P1Y", "-P0M", "P0Y0M", "P0001Y")) {
            String held = (String) read.invokeExact((CharSequence) text);
            assertEquals(text, held);
            StringBuilder sink = new StringBuilder();
            write.invokeExact(sink, held);
            assertEquals(text, sink.toString());
        }
    }

    @Test
    void aRefusedMonthsReadIsWordedAsTheNaturalReadWordsIt() throws Throwable {
        MethodHandle read = TextReads.bind(bounded(), int.class);
        for (String text : List.of("P1M15D", "P2W", "P1YT1H", "P", "P1.5Y", "P6M1Y", "1Y", "P2147483648M",
                "-P178956971Y", "P" + "0".repeat(70) + "1Y", "P0M", "-P3M", "P10Y3M", "P1Y1M")) {
            RuntimeException natural = assertThrows(RuntimeException.class, () -> bounded().read(text), text);
            assertSameRefusal(natural, assertThrows(RuntimeException.class,
                    () -> { int unused = (int) read.invokeExact((CharSequence) text); }, text));
        }
        assertEquals(Period.ofYears(10), bounded().read("P120M"));
    }

    @Test
    void aRefusedTextWriteIsWordedAsItsReadIs() throws Throwable {
        MethodHandle write = bounded().bindWriterTo(String.class);
        StringBuilder sink = new StringBuilder("p=");
        for (String text : List.of("P1M15D", "P2147483648M", "P1Y1M")) {
            RuntimeException refused = assertThrows(RuntimeException.class, () -> { write.invokeExact(sink, text); });
            assertSameRefusal(assertThrows(RuntimeException.class, () -> bounded().read(text)), refused);
        }
        assertThrows(AtomParseException.class, () -> { write.invokeExact(sink, "P1M15D"); });
        assertEquals("p=", sink.toString());
    }

    @Test
    void aRefusedValueWriteIsWordedAsAReadOfItsCanonicalText() throws Throwable {
        MethodHandle write = bounded().bindWriterTo(Period.class);
        MethodHandle months = bounded().bindWriterTo(int.class);
        StringBuilder sink = new StringBuilder("p=");
        AtomValidationException step = assertThrows(AtomValidationException.class,
                () -> { write.invokeExact(sink, Period.ofMonths(13)); });
        assertEquals("\"P1Y1M\" is not a multiple of P3M", step.getMessage());
        assertEquals("a multiple of P3M", step.expected());
        assertSameRefusal(step, assertThrows(AtomValidationException.class, () -> { months.invokeExact(sink, 13); }));
        for (int value : List.of(0, -3, 123)) {
            AtomValidationException refused = assertThrows(AtomValidationException.class,
                    () -> { months.invokeExact(sink, value); });
            assertSameRefusal(assertThrows(AtomValidationException.class,
                    () -> bounded().read(written(Period.ofMonths(value)))), refused);
            assertSameRefusal(refused, assertThrows(AtomValidationException.class,
                    () -> { write.invokeExact(sink, Period.ofMonths(value)); }));
        }
        assertEquals("p=", sink.toString());
    }

    @Test
    void aPeriodTheFormCannotSpellIsUnwritable() {
        StringBuilder sink = new StringBuilder("p=");
        for (Period value : List.of(Period.ofDays(1), Period.of(1, 0, -1), Period.ofYears(Integer.MAX_VALUE),
                Period.ofYears(-178_956_971))) {
            WriteException refused = assertThrows(WriteException.class, () -> PERIOD.write(sink, value));
            assertEquals(refused.getMessage(), assertThrows(WriteException.class, () -> PERIOD.validate(value))
                    .getMessage());
            assertFalse(PERIOD.contains(value), value::toString);
        }
        assertEquals("the value cannot be written as a period (§5.4): a period is a number of months, and this one "
                + "has days", assertThrows(WriteException.class, () -> PERIOD.write(sink, Period.ofDays(1))).getMessage());
        assertEquals("p=", sink.toString());
    }

    @Test
    void membershipIsTheFormatsVerdictWithTheDiagnosticOfARead() {
        RuntimeAtom<PeriodType, Period> bounded = bounded();
        assertTrue(bounded.contains(Period.ofMonths(3)));
        assertTrue(bounded.contains(Period.ofMonths(120)));
        assertTrue(bounded.contains(Period.of(1, 6, 0)));
        for (Period value : List.of(Period.ZERO, Period.ofMonths(-3), Period.of(10, 3, 0), Period.ofMonths(13))) {
            assertFalse(bounded.contains(value), value::toString);
            AtomValidationException text = assertThrows(AtomValidationException.class,
                    () -> bounded.read(written(value)));
            assertSameRefusal(text, assertThrows(AtomValidationException.class, () -> bounded.validate(value)));
        }
    }

    @Test
    void theIdentityIsTheTotalMonths() {
        assertFalse(Period.ofYears(1).equals(Period.ofMonths(12)));
        assertEquals(PERIOD.identity(Period.ofYears(1)), PERIOD.identity(Period.ofMonths(12)));
        assertEquals(PERIOD.identity(PERIOD.read("P0Y")), PERIOD.identity(PERIOD.read("-P0M")));
        assertEquals(PERIOD.identity(Period.of(1, 6, 0)), PERIOD.identity(Period.ofMonths(18)));
        assertNotEquals(PERIOD.identity(PERIOD.read("P1M")), PERIOD.identity(PERIOD.read("-P1M")));
        assertEquals(18L, PERIOD.identity(Period.ofMonths(18)));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        assertEquals(Set.of(Period.class, int.class, String.class), PERIOD.readTypes());
        assertEquals(Set.of(Period.class, int.class, String.class), PERIOD.writeTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(PERIOD, short.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(PERIOD, java.time.Duration.class));
        assertThrows(AtomBindException.class, () -> PERIOD.bindWriterTo(long.class));
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(PERIOD, short.class)).getMessage();
        assertTrue(refusal.contains("java.time.Period"), refusal);
        assertTrue(refusal.contains("int"), refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        assertEquals(AtomCarriage.STRING, PERIOD.carriage());
    }

    @Test
    void anIncoherentDefinitionIsRefused() {
        PeriodType empty = new PeriodType(Optional.of(Period.ofYears(2)), Optional.empty(),
                Optional.of(Period.ofYears(1)), Optional.empty(), Optional.empty());
        assertThrows(IllegalStateException.class, () -> ATOMS.construct(empty));
    }

    @Test
    void theNamedAtomCarriesTheRegistrationAndTheLibrarysConstantDoesNot() throws Throwable {
        RuntimeAtom<?, ?> named = QUARTERS.atoms().constructors().instance("period");
        assertSame(PeriodAtom.class, named.getClass());
        assertSame(PeriodType.UNCONSTRAINED, named.definition());
        assertEquals(Set.of(Period.class, int.class, String.class, Quarters.class), named.readTypes());
        assertEquals(new Quarters(6), (Quarters) TextReads.bind(named, Quarters.class)
                .invokeExact((CharSequence) "P1Y6M"));
        StringBuilder sink = new StringBuilder();
        named.bindWriterTo(Quarters.class).invokeExact(sink, new Quarters(5));
        assertEquals("P1Y3M", sink.toString());
        RuntimeAtom<?, ?> constant = TsonTemporal.LIBRARY.atoms().constructors().instance("period");
        assertEquals(Set.of(Period.class, int.class, String.class), constant.readTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(constant, Quarters.class));
        assertThrows(AtomBindException.class, () -> constant.bindWriterTo(Quarters.class));
    }

    @Test
    void readsAYearComponentAnMComponentOrBothInThatOrder() {
        assertEquals(12, months("P1Y"));
    }

    /** {@code P1Y} and {@code P12M} are one value, which is why bounds compare months and not the token. */
    @Test
    void aYearIsTwelveMonthsExactly() {
        assertEquals(months("P1Y"), months("P12M"));
        assertEquals(months("P0Y"), months("P0M"));
        assertEquals(months("P0M"), months("-P0M"));
    }

    @Test
    void theLeadingSignIsAdmitted() {
        assertEquals(-12, months("-P1Y"));
    }

    /**
     * Everything with a fixed length belongs to {@code duration}. A span that is genuinely both is a record with a
     * field of each, which is the shape that keeps the two orders total.
     */
    @Test
    void theFixedLengthComponentsAreNotAdmitted() {
        assertThrows(AtomParseException.class, () -> PERIOD.read("P1M15D"));
        assertThrows(AtomParseException.class, () -> PERIOD.read("P2W"));
        assertThrows(AtomParseException.class, () -> PERIOD.read("P1YT1H"));
        assertThrows(AtomParseException.class, () -> PERIOD.read("P1Y0D"));
    }

    @Test
    void theOrderIsYearsThenMonths() {
        assertThrows(AtomParseException.class, () -> PERIOD.read("P6M1Y"));
    }

    @Test
    void atLeastOneComponentIsRequired() {
        assertThrows(AtomParseException.class, () -> PERIOD.read("P"));
    }

    @Test
    void noFractionIsAdmitted() {
        assertThrows(AtomParseException.class, () -> PERIOD.read("P1.5Y"));
    }

    @Test
    void boundsCompareTheValueAndNotTheToken() {
        RuntimeAtom<PeriodType, Period> atLeastAYear = atom(new PeriodType(Optional.of(Period.ofYears(1)),
                Optional.empty()));
        assertEquals(12, atLeastAYear.read("P12M").toTotalMonths());
        assertEquals(18, atLeastAYear.read("P1Y6M").toTotalMonths());
        assertThrows(AtomValidationException.class, () -> atLeastAYear.read("P11M"));
    }

    @Test
    void multipleOfIgnoresSign() {
        RuntimeAtom<PeriodType, Period> quarters = atom(new PeriodType(Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of(Period.ofMonths(3))));
        assertEquals(6, quarters.read("P6M").toTotalMonths());
        assertEquals(-6, quarters.read("-P6M").toTotalMonths());
        assertThrows(AtomValidationException.class, () -> quarters.read("P4M"));
    }

    @Test
    void writesTheValuesOwnNormalForm() {
        assertEquals("P6M", written(Period.ofMonths(6)));
        assertEquals("-P3M", written(Period.ofMonths(-3)));
    }

    @Test
    void everySpellingOfOneValueWritesBackTheSameWay() {
        for (String spelling : List.of("P1Y", "P12M")) {
            assertEquals("P1Y", written(PERIOD.read(spelling)), spelling);
        }
    }
}
