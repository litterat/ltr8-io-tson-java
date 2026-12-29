package io.ltr8.tson.schema.atom.constructor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.TextReads;
import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomRangeException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.constructor.CountTypeConstructor.CountAtom;
import io.ltr8.tson.schema.meta.CountType;
import io.ltr8.unicode.units.Quote;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The kernel's {@code meta.count}: decimal digits to a {@code long}, 0 to 2^63-1, one spelling per value, and inclusive
 * {@code min} and {@code max}.
 */
class CountTypeConstructorTest {

    private static final AtomVocabulary VOCABULARY = AtomVocabulary.of(List.of(TsonKernel.LIBRARY.atoms()));

    /** Counts in the grammar, either side of each facet below and of each integral class's ceiling. */
    private static final List<String> IN_GRAMMAR = List.of("0", "1", "3", "4", "10", "11", "127", "128", "300",
            "2147483647", "2147483648", "9223372036854775807");

    /** A spelling an integer admits and a count does not, and texts no number is. */
    private static final List<String> NO_COUNT = List.of("+5", "-1", "-0", "0x5", "0X5", "0o7", "0b1", "1_000",
            "010", "00", "1.0", "1e2", ".5", "", " 5", "5 ", "\uFF15", "inf", "nan", "five");

    /** Well-formed past 2^63-1, however many digits. */
    private static final List<String> PAST_THE_CEILING = List.of("9223372036854775808", "9999999999999999999",
            "18446744073709551616", "100000000000000000000000000000", "1".repeat(400));

    private static final CountType RANGE = new CountType(Optional.of(1L), Optional.of(10L));

    private static final CountType UP_TO_THREE = new CountType(Optional.empty(), Optional.of(3L));

    private static final List<CountType> DEFINITIONS = List.of(CountType.UNCONSTRAINED, RANGE, UP_TO_THREE);

    /** A caller's own value class, read and written through the atom. */
    record Size(long bytes) {
    }

    private static CountAtom count(CountType definition) {
        return (CountAtom) VOCABULARY.constructor(CountType.class).orElseThrow().construct(definition);
    }

    private static String notACount(String text) {
        return "AtomParseException: " + Quote.of(text) + " is not a count: a count is 0, or a digit 1 to 9 followed "
                + "by digits, with no sign, base prefix or separator | a count, 0 or a digit 1 to 9 then digits";
    }

    private static String pastTheCeiling(String text) {
        return "AtomValidationException: " + Quote.of(text) + " is out of range for a count [0, 9223372036854775807] | "
                + ">= 0 and <= 9223372036854775807";
    }

    /** What a read of {@code text} as {@code definition} gives at {@code target}, its class named as it is boxed. */
    private static String expected(CountType definition, Class<?> target, String text) {
        long value = Long.parseLong(text);
        if (definition.min().isPresent() && value < definition.min().get()) {
            return "AtomValidationException: " + Quote.of(text) + " is less than the minimum " + definition.min().get()
                    + " | >= " + definition.min().get();
        }
        if (definition.max().isPresent() && value > definition.max().get()) {
            return "AtomValidationException: " + Quote.of(text) + " is greater than the maximum "
                    + definition.max().get() + " | <= " + definition.max().get();
        }
        return MethodType.methodType(target).wrap().returnType().getSimpleName() + " " + value;
    }

    /** The natural read and the read at every class the atom offers, each of {@code text}, refused alike. */
    private static void refusedEverywhere(CountAtom atom, String text, String refusal) throws AtomBindException {
        assertEquals(refusal, Outcome.of(() -> atom.read(text)), text);
        for (Class<?> target : atom.readTypes()) {
            assertEquals(refusal, Outcome.of(TextReads.bind(atom, target), text), target + " " + text);
        }
    }

    @Test
    void decimalDigitsReadToTheirValue() throws Throwable {
        CountAtom count = count(CountType.UNCONSTRAINED);
        assertEquals(0L, count.read("0"));
        assertEquals(10L, count.read("10"));
        assertEquals(Long.MAX_VALUE, count.read("9223372036854775807"));
        assertEquals(7L, (long) TextReads.bind(count, long.class).invokeExact((CharSequence) "7"));
        assertEquals(BigInteger.valueOf(Long.MAX_VALUE),
                (BigInteger) TextReads.bind(count, BigInteger.class).invokeExact((CharSequence) "9223372036854775807"));
        StringBuilder sink = new StringBuilder();
        count.write(sink, 1048576L);
        assertEquals("1048576", sink.toString());
    }

    @Test
    void minAndMaxAreInclusive() throws Throwable {
        CountAtom range = count(RANGE);
        assertEquals(1L, range.read("1"));
        assertEquals(10L, range.read("10"));
        assertEquals(">= 1", assertThrows(AtomValidationException.class, () -> range.read("0")).expected());
        assertEquals("<= 10", assertThrows(AtomValidationException.class, () -> range.read("11")).expected());
        for (CountType definition : DEFINITIONS) {
            CountAtom atom = count(definition);
            for (String text : IN_GRAMMAR) {
                assertEquals(expected(definition, Long.class, text), Outcome.of(() -> atom.read(text)), text);
                for (Class<?> target : atom.readTypes()) {
                    assertEquals(expected(definition, target, text), Outcome.of(TextReads.bind(atom, target), text),
                            definition + " " + target + " " + text);
                }
            }
        }
    }

    /** A spelling an integer admits and a count does not is outside the count's grammar, never out of its range. */
    @Test
    void everyOtherSpellingIsOutsideTheGrammar() throws AtomBindException {
        for (CountType definition : DEFINITIONS) {
            for (String text : NO_COUNT) {
                refusedEverywhere(count(definition), text, notACount(text));
            }
        }
    }

    /** Well-formed past 2^63-1, however many digits: the type's range, judged without summing every digit. */
    @Test
    void aWellFormedCountPastTheCeilingIsOutOfRange() throws AtomBindException {
        for (CountType definition : DEFINITIONS) {
            for (String text : PAST_THE_CEILING) {
                refusedEverywhere(count(definition), text, pastTheCeiling(text));
            }
        }
    }

    @Test
    void aBoundTargetKeepsTheFacets() throws Throwable {
        assertThrows(AtomValidationException.class,
                () -> { int unused = (int) TextReads.bind(count(UP_TO_THREE), int.class)
                        .invokeExact((CharSequence) "4"); });
    }

    @Test
    void everyIntegralClassIsWrittenAsItsDigits() throws Throwable {
        CountAtom atom = count(RANGE);
        List<Object[]> writes = List.of(new Object[] {long.class, Long.MAX_VALUE}, new Object[] {Long.class, 99L},
                new Object[] {int.class, 7}, new Object[] {Integer.class, 70}, new Object[] {short.class, (short) 300},
                new Object[] {Short.class, (short) 30}, new Object[] {byte.class, (byte) 127},
                new Object[] {Byte.class, (byte) 1}, new Object[] {BigInteger.class, BigInteger.TEN});
        for (Object[] write : writes) {
            StringBuilder sink = new StringBuilder();
            atom.bindWriterTo((Class<?>) write[0]).invoke(sink, write[1]);
            assertEquals(String.valueOf(write[1]), sink.toString(), write[0] + " " + write[1]);
        }
    }

    @Test
    void aWriteIsJudgedByNothing() {
        StringBuilder sink = new StringBuilder();
        count(RANGE).write(sink, 50L);
        assertEquals("50", sink.toString());
    }

    @Test
    void theFactsAreTheKernels() {
        CountAtom atom = count(CountType.UNCONSTRAINED);
        assertSame(Long.class, atom.naturalType());
        assertEquals(Set.of(Long.class, long.class, BigInteger.class, String.class), atom.readTypes());
        assertEquals(Set.of(Long.class, long.class, int.class, short.class, byte.class, BigInteger.class,
                String.class), atom.writeTypes());
        assertEquals(atom.writeTypes(), count(RANGE).readTypes());
        assertEquals(AtomCarriage.NUMBER, atom.carriage());
    }

    /** The kernel alone reads a count: the constructor is meta.tn's, and reads through no numeric library. */
    @Test
    void theKernelHoldsTheFamily() {
        assertInstanceOf(CountAtom.class, VOCABULARY.constructor(CountType.class).orElseThrow()
                .construct(CountType.UNCONSTRAINED));
        assertTrue(VOCABULARY.instance("count").isEmpty(), "a count has no root name");
    }

    /** An unbounded count is refused a class narrower than a {@code long}, naming the fixes. */
    @Test
    void anUnboundedCountRefusesANarrowerClass() {
        for (Class<?> narrower : List.of(int.class, Integer.class, short.class, Short.class, byte.class, Byte.class)) {
            String refusal = assertThrows(AtomRangeException.class,
                    () -> TextReads.bind(count(CountType.UNCONSTRAINED), narrower)).getMessage();
            assertEquals("reads as long, which " + narrower.getTypeName() + " cannot hold: declare a type whose range "
                    + "fits " + narrower.getTypeName() + ", or bind long", refusal);
        }
    }

    @Test
    void membershipIsTheFacetsJudgement() {
        CountAtom atom = count(RANGE);
        assertTrue(atom.contains(1L));
        assertTrue(atom.contains(10L));
        assertFalse(atom.contains(0L));
        assertFalse(atom.contains(-1L));
        AtomValidationException read = assertThrows(AtomValidationException.class, () -> atom.read("11"));
        AtomValidationException value = assertThrows(AtomValidationException.class, () -> atom.validate(11L));
        assertEquals(read.getMessage(), value.getMessage());
        assertEquals(read.expected(), value.expected());
        assertEquals(atom.identity(7L), atom.identity(Long.valueOf(7L)));
        assertNotEquals(atom.identity(7L), atom.identity(8L));
    }

    /**
     * Past the integral classes, a count binds {@code Number}, {@code Object} and {@code Comparable} by the natural
     * read, a {@code double} only by widening the {@code int} a count whose {@code max} fits one reads, and a {@code
     * String} by its stated read, the text it judged.
     */
    @Test
    void theBaseBindsTargetsPastTheIntegralClasses() throws Throwable {
        CountAtom atom = count(CountType.UNCONSTRAINED);
        assertEquals(7L, (Object) TextReads.bind(atom, Object.class).invoke((CharSequence) "7"));
        assertEquals(7L, (Number) TextReads.bind(atom, Number.class).invoke((CharSequence) "7"));
        assertThrows(AtomBindException.class, () -> TextReads.bind(atom, double.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(atom, Double.class));
        assertEquals(new BigDecimal("7"), (BigDecimal) TextReads.bind(atom, BigDecimal.class).invoke((CharSequence) "7"),
                "every count is exactly a decimal");
        assertEquals(7.0, (double) TextReads.bind(count(RANGE), double.class).invoke((CharSequence) "7"));
        assertEquals("7", (String) TextReads.bind(atom, String.class).invoke((CharSequence) "7"));
        assertThrows(AtomTypeException.class,
                () -> { String unused = (String) TextReads.bind(atom, String.class).invoke((CharSequence) "-1"); });
        assertThrows(AtomBindException.class, () -> TextReads.bind(atom, float.class));
    }

    /** The stated {@code String} read judges the slice alone and gives its text as given. */
    @Test
    void aStringIsTheSlicesTextAsGivenFromTheMiddleOfALongerText() throws Throwable {
        MethodHandle read = count(CountType.UNCONSTRAINED).bindReaderTo(String.class);
        CharSequence text = "[x, 42, -1]";
        assertEquals("42", (String) read.invokeExact(text, 4, 6));
        assertEquals(assertThrows(AtomTypeException.class, () -> count(CountType.UNCONSTRAINED).read("-1"))
                .getMessage(), assertThrows(AtomTypeException.class,
                () -> { String unused = (String) read.invokeExact(text, 8, 10); }).getMessage());
        StringBuilder sink = new StringBuilder();
        count(CountType.UNCONSTRAINED).bindWriterTo(String.class).invokeExact(sink, "42");
        assertEquals("42", sink.toString());
        assertThrows(AtomTypeException.class,
                () -> { count(CountType.UNCONSTRAINED).bindWriterTo(String.class).invokeExact(sink, "042"); });
    }

    @Test
    void aCallersClassIsBoundOnItsLibraryAndNotTheKernels() throws Throwable {
        TsonLibrary.Builder kernel = TsonKernel.builder();
        kernel.constructor(CountTypeConstructor.class)
                .reads(Size.class, (atom, text, begin, end) -> new Size(atom.read(text, begin, end)))
                .writes(Size.class, (atom, sink, size) -> atom.write(sink, size.bytes()));
        TsonLibrary sizes = kernel.build();

        RuntimeAtom<?, ?> atom = sizes.atoms().constructors().construct(RANGE);
        assertEquals(new Size(4), (Size) TextReads.bind(atom, Size.class).invokeExact((CharSequence) "4"));
        assertThrows(AtomValidationException.class,
                () -> { Size unused = (Size) TextReads.bind(atom, Size.class).invokeExact((CharSequence) "40"); });
        StringBuilder sink = new StringBuilder();
        atom.bindWriterTo(Size.class).invokeExact(sink, new Size(12));
        assertEquals("12", sink.toString());

        assertThrows(AtomBindException.class, () -> TextReads.bind(count(RANGE), Size.class));
    }
}
