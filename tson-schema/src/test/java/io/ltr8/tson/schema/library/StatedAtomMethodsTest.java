package io.ltr8.tson.schema.library;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.library.LibraryAtomTest.YearType;
import io.ltr8.tson.schema.meta.TypeChain;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.time.Year;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * A family that states its table: its natural type named and read and written by the atom's own slice read and
 * write, every other type a slice read and a sink write as handles over methods that are not public and are found
 * by no shape. Every binding a position asks for is one of the table's or the rule over it.
 */
class StatedAtomMethodsTest {

    /** A year whose natural read and write are its own, and whose {@code int} is its family's table. */
    static final class YearAtom extends RuntimeAtom<YearType, Year> {

        YearAtom(YearType definition, AtomMethods<YearAtom> methods) {
            super(definition, methods);
        }

        @Override
        public Year read(CharSequence text, int begin, int end) {
            return year(this, text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, Year value) {
            StatedAtomMethodsTest.write(this, sink, value);
        }
    }

    private static int digits(YearAtom atom, CharSequence text, int begin, int end) {
        if (end - begin != 4) {
            throw new AtomParseException("'" + text.subSequence(begin, end) + "' is not a year", "four digits");
        }
        int year = 0;
        for (int i = begin; i < end; i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                throw new AtomParseException("'" + text.subSequence(begin, end) + "' is not a year", "four digits");
            }
            year = year * 10 + c - '0';
        }
        return year;
    }

    private static Year year(YearAtom atom, CharSequence text, int begin, int end) {
        return Year.of(digits(atom, text, begin, end));
    }

    private static void write(YearAtom atom, StringBuilder sink, int year) {
        sink.append(String.format("%04d", year));
    }

    private static void write(YearAtom atom, StringBuilder sink, Year year) {
        write(atom, sink, year.getValue());
    }

    private static final MethodHandle READ_YEAR;
    private static final MethodHandle READ_INT;
    private static final MethodHandle WRITE_YEAR;
    private static final MethodHandle WRITE_INT;

    static {
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        try {
            READ_YEAR = lookup.findStatic(StatedAtomMethodsTest.class, "year", MethodType.methodType(Year.class,
                    YearAtom.class, CharSequence.class, int.class, int.class));
            READ_INT = lookup.findStatic(StatedAtomMethodsTest.class, "digits", MethodType.methodType(int.class,
                    YearAtom.class, CharSequence.class, int.class, int.class));
            WRITE_YEAR = lookup.findStatic(StatedAtomMethodsTest.class, "write", MethodType.methodType(void.class,
                    YearAtom.class, StringBuilder.class, Year.class));
            WRITE_INT = lookup.findStatic(StatedAtomMethodsTest.class, "write", MethodType.methodType(void.class,
                    YearAtom.class, StringBuilder.class, int.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static final AtomMethods<YearAtom> STATED = AtomMethods.stated(YearAtom.class)
            .atom(YearAtom.class, Year.class)
            .reads(YearAtom.class, READ_INT)
            .writes(YearAtom.class, WRITE_INT);

    static final class YearTypeConstructor extends AtomTypeConstructor<YearType, YearAtom> {

        private YearTypeConstructor(AtomMethods<YearAtom> methods) {
            super(YearType.class, methods);
        }

        static Builder<YearType, YearAtom> builder(AtomMethods<YearAtom> stated) {
            return builder(stated, YearTypeConstructor::new);
        }

        @Override
        public YearAtom construct(YearType definition) {
            return new YearAtom(definition, methods());
        }
    }

    private static final YearAtom YEAR = YearTypeConstructor.builder(STATED).build()
            .construct(new YearType(TypeChain.EMPTY));

    @Test
    void theNaturalTypeIsStatedAndTheTableIsWhatItReadsAndWrites() {
        assertSame(Year.class, YEAR.naturalType());
        assertEquals(Set.of(Year.class, int.class), YEAR.readTypes());
        assertEquals(Set.of(Year.class, int.class), YEAR.writeTypes());
    }

    @Test
    void eachReadIsASliceRead() throws Throwable {
        CharSequence text = "from 2026 to 2027";
        MethodHandle read = YEAR.bindReaderTo(Year.class);
        assertEquals(MethodType.methodType(Year.class, CharSequence.class, int.class, int.class), read.type());
        assertEquals(Year.of(2026), (Year) read.invokeExact(text, 5, 9));
        assertEquals(2027, (int) YEAR.bindReaderTo(int.class).invokeExact(text, 13, 17));
        assertEquals(Year.of(2026), YEAR.read("2026"));
    }

    @Test
    void theSliceReadOfTheMiddleOfATextIsTheReadOfThatText() {
        String text = "from 2026 to 2027";
        assertEquals(YEAR.read("2026"), YEAR.read(text, 5, 9));
        assertEquals(YEAR.read("2027"), YEAR.read(text, 13, 17));
        assertEquals(assertThrows(AtomParseException.class, () -> YEAR.read("from")).getMessage(),
                assertThrows(AtomParseException.class, () -> YEAR.read(text, 0, 4)).getMessage());
    }

    /** The rule over the table: a supertype by the natural read, widening, and refusals. */
    @Test
    void aTargetTheTableHoldsNotIsBoundByTheRuleOverIt() throws Throwable {
        CharSequence text = "x2026y";
        assertEquals(Year.of(2026), (Object) YEAR.bindReaderTo(Object.class).invokeExact(text, 1, 5));
        assertEquals(2026L, (long) YEAR.bindReaderTo(long.class).invokeExact(text, 1, 5));
        assertEquals(2026L, (Long) YEAR.bindReaderTo(Long.class).invokeExact(text, 1, 5));
        assertThrows(AtomBindException.class, () -> YEAR.bindReaderTo(short.class));
        StringBuilder sink = new StringBuilder();
        YEAR.bindWriterTo(Integer.class).invokeExact(sink, (Integer) 7);
        YEAR.bindWriterTo(Object.class).invokeExact(sink.append(' '), (Object) Year.of(2026));
        YEAR.write(sink.append(' '), Year.of(1999));
        assertEquals("0007 2026 1999", sink.toString());
    }

    /** A {@code String} is one more type a family offers or does not: one it does not is refused as any class is. */
    @Test
    void aStringTargetIsBoundOnlyWhereTheFamilyOffersOne() {
        assertEquals("No reader reaches java.lang.String: the format reads java.time.Year, int",
                assertThrows(AtomBindException.class, () -> YEAR.bindReaderTo(String.class)).getMessage());
    }

    @Test
    void aCallersRegistrationJoinsTheTableAndATypeItHoldsIsRefused() throws Throwable {
        YearAtom atom = YearTypeConstructor.builder(STATED)
                .reads(String.class, (self, text, begin, end) -> "year " + text.subSequence(begin, end))
                .build().construct(new YearType(TypeChain.EMPTY));
        assertEquals("year 2026", (String) atom.bindReaderTo(String.class).invokeExact((CharSequence) "2026", 0, 4));
        assertEquals("java.time.Year is read already", assertThrows(IllegalArgumentException.class,
                () -> YearTypeConstructor.builder(STATED).reads(Year.class, (self, text, begin, end) -> null))
                .getMessage());
    }

    /** The atom's own read and write are the natural type's entries, so a table stating them states them twice. */
    @Test
    void aTableStatingItsNaturalTypeIsRefusedAsStatingItTwice() {
        AtomMethods<YearAtom> natural = AtomMethods.stated(YearAtom.class).atom(YearAtom.class, Year.class);
        assertEquals("java.time.Year is read already", assertThrows(IllegalArgumentException.class,
                () -> natural.reads(YearAtom.class, READ_YEAR)).getMessage());
        assertEquals("java.time.Year is written already", assertThrows(IllegalArgumentException.class,
                () -> natural.writes(YearAtom.class, WRITE_YEAR)).getMessage());
        assertThrows(IllegalArgumentException.class,
                () -> YearTypeConstructor.builder(AtomMethods.stated(YearAtom.class)));
    }

    @Test
    void aReadOfAnotherShapeOrATypeStatedTwiceIsRefused() {
        AtomMethods<YearAtom> empty = AtomMethods.stated(YearAtom.class).atom(YearAtom.class, Year.class);
        MethodHandle whole = MethodHandles.dropArguments(MethodHandles.constant(Year.class, Year.of(1)), 0,
                YearAtom.class, CharSequence.class);
        assertEquals("A read of YearAtom is a handle of type (YearAtom,CharSequence,int,int)V; "
                + "(YearAtom,CharSequence)Year is not",
                assertThrows(IllegalArgumentException.class, () -> empty.reads(YearAtom.class, whole)).getMessage());
        assertEquals("int is read already", assertThrows(IllegalArgumentException.class,
                () -> empty.reads(YearAtom.class, READ_INT).reads(YearAtom.class, READ_INT)).getMessage());
        assertThrows(IllegalArgumentException.class, () -> empty.atom(YearAtom.class, Year.class));
    }
}
