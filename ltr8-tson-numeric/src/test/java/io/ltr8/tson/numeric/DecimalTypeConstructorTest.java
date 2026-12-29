package io.ltr8.tson.numeric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.numeric.DecimalTypeConstructor.DecimalAtom;
import io.ltr8.tson.numeric.schema.DecimalType;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DecimalTypeConstructorTest {

    @SuppressWarnings("unchecked")
    private static final RuntimeAtom<DecimalType, BigDecimal> NUMBER = (RuntimeAtom<DecimalType, BigDecimal>)
            TsonNumeric.LIBRARY.atoms().constructors().instance("number");

    private static BigDecimal decimal(String text) {
        return new BigDecimal(text);
    }

    /** {@code !number ^ { min: 0  exclusive_max: 100  multiple_of: 0.05 } }. */
    private static final DecimalType PRICE = new DecimalType(Optional.of(BigDecimal.ZERO), Optional.empty(),
            Optional.empty(), Optional.of(decimal("100")), Optional.of(decimal("0.05")), Optional.empty(),
            Optional.empty());

    /** {@code !number ^ { exclusive_min: -1  max: 1  total_digits: 4  fraction_digits: 2 } }. */
    private static final DecimalType DIGITS = new DecimalType(Optional.empty(), Optional.of(decimal("-1")),
            Optional.of(BigDecimal.ONE), Optional.empty(), Optional.empty(), Optional.of(4L), Optional.of(2L));

    /** {@code !number ^ { members: [0.5 2.50 1E+2] } }. */
    private static final DecimalType MEMBERS = new DecimalType(Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.of(List.of(decimal("0.5"), decimal("2.50"), decimal("1E+2"))));

    @SuppressWarnings("unchecked")
    private static RuntimeAtom<DecimalType, BigDecimal> atom(DecimalType definition) {
        return (RuntimeAtom<DecimalType, BigDecimal>) TsonNumeric.LIBRARY.atoms().constructors().construct(definition);
    }

    @Test
    void numberIsFoundByNameAndItsTypeByTheRecord() {
        assertSame(NUMBER, TsonNumeric.LIBRARY.atoms().constructors().instance("number"));
        assertSame(DecimalType.class, DecimalTypeConstructor.builder().build().definitionClass());
        assertSame(DecimalType.UNCONSTRAINED, NUMBER.definition());
        assertSame(PRICE, atom(PRICE).definition());
    }

    @Test
    void theNaturalReadKeepsTheScaleAsWritten() {
        assertSame(BigDecimal.class, NUMBER.naturalType());
        assertEquals(2, NUMBER.read("1.50").scale());
        assertEquals(decimal("1000.5"), NUMBER.read("+1_000.5"));
        assertEquals(decimal("0.5"), NUMBER.read(".5"));
        assertEquals(decimal("1E+3"), NUMBER.read("1e3"));
        assertEquals(decimal("-0.000"), NUMBER.read("-0.000"));
    }

    @Test
    void theNaturalWriteAppendsTheValueAtItsScale() {
        StringBuilder sink = new StringBuilder("x=");
        NUMBER.write(sink, decimal("19.90"));
        sink.append(' ');
        NUMBER.write(sink, decimal("1E+3"));
        sink.append(' ');
        NUMBER.write(sink, decimal("1.23E-7"));
        assertEquals("x=19.90 1e+3 1.23e-7", sink.toString());
    }

    private static String written(RuntimeAtom<DecimalType, BigDecimal> atom, BigDecimal value) {
        StringBuilder sink = new StringBuilder();
        atom.write(sink, value);
        return sink.toString();
    }

    @Test
    void theOfferIsTheDecimalAndTheTextAndNoBinaryFloat() {
        assertEquals(Set.of(BigDecimal.class, String.class), NUMBER.readTypes());
        assertEquals(Set.of(BigDecimal.class, String.class), NUMBER.writeTypes());
        for (Class<?> rounded : List.of(double.class, Double.class, float.class, Float.class)) {
            String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(NUMBER, rounded)).getMessage();
            assertTrue(refusal.contains("java.math.BigDecimal") && refusal.contains("java.lang.String"), refusal);
            assertThrows(AtomBindException.class, () -> NUMBER.bindWriterTo(rounded));
        }
        assertThrows(AtomBindException.class, () -> TextReads.bind(NUMBER, long.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(NUMBER, java.math.BigInteger.class));
    }

    @Test
    void eachOfferedTypeIsReadAndWrittenThroughItsHandle() throws Throwable {
        MethodHandle read = TextReads.bind(NUMBER, BigDecimal.class);
        assertEquals(MethodType.methodType(BigDecimal.class, CharSequence.class), read.type());
        assertEquals(decimal("2.50"), (BigDecimal) read.invokeExact((CharSequence) "2.50"));
        assertEquals(decimal("7"), (Number) TextReads.bind(NUMBER, Number.class).invokeExact((CharSequence) "7"));
        assertEquals(decimal("7"), (Object) TextReads.bind(NUMBER, Object.class).invokeExact((CharSequence) "7"));
        StringBuilder sink = new StringBuilder();
        NUMBER.bindWriterTo(BigDecimal.class).invokeExact(sink, decimal("2.50"));
        sink.append(' ');
        NUMBER.bindWriterTo(Object.class).invokeExact(sink, (Object) decimal("-3"));
        assertEquals("2.50 -3", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        for (RuntimeAtom<DecimalType, BigDecimal> atom : List.of(NUMBER, atom(DIGITS), atom(MEMBERS))) {
            MethodHandle read = TextReads.bind(atom, String.class);
            MethodHandle write = atom.bindWriterTo(String.class);
            for (String text : List.of("+.5", "0.50", "5e-1", "0.5000")) {
                String held = (String) read.invokeExact((CharSequence) text);
                assertEquals(text, held);
                StringBuilder sink = new StringBuilder();
                write.invokeExact(sink, held);
                assertEquals(text, sink.toString());
            }
        }
        MethodHandle digits = TextReads.bind(atom(DIGITS), String.class);
        assertEquals("at most 2 digits after the decimal point", assertThrows(AtomValidationException.class,
                () -> { String unused = (String) digits.invokeExact((CharSequence) "0.125"); }).expected());
        StringBuilder sink = new StringBuilder("v=");
        MethodHandle write = atom(MEMBERS).bindWriterTo(String.class);
        assertThrows(AtomParseException.class, () -> { write.invokeExact(sink, "0x10"); });
        assertThrows(AtomValidationException.class, () -> { write.invokeExact(sink, "0.25"); });
        assertThrows(AtomValidationException.class,
                () -> { atom(PRICE).bindWriterTo(String.class).invokeExact(sink, "0.01"); });
        assertEquals("v=", sink.toString());
    }

    @Test
    void aRefusedValueWriteIsWordedAsAReadOfItsCanonicalTextLeavingTheSinkAsItWas() {
        StringBuilder sink = new StringBuilder("v=");
        RuntimeAtom<DecimalType, BigDecimal> price = atom(PRICE);
        AtomValidationException step = assertThrows(AtomValidationException.class,
                () -> price.write(sink, decimal("0.07")));
        AtomValidationException read = assertThrows(AtomValidationException.class, () -> price.read("0.07"));
        assertEquals(read.getMessage(), step.getMessage());
        assertEquals(read.expected(), step.expected());
        assertEquals("\"0.07\" is not a multiple of 0.05", step.getMessage());
        assertEquals("\"1e+2\" must be strictly less than 100", assertThrows(AtomValidationException.class,
                () -> price.write(sink, decimal("1E+2"))).getMessage());
        RuntimeAtom<DecimalType, BigDecimal> digits = atom(DIGITS);
        assertEquals(assertThrows(AtomValidationException.class, () -> digits.read("0.125")).getMessage(),
                assertThrows(AtomValidationException.class, () -> digits.write(sink, decimal("0.125"))).getMessage());
        RuntimeAtom<DecimalType, BigDecimal> members = atom(MEMBERS);
        assertEquals(assertThrows(AtomValidationException.class, () -> members.read("0.25")).getMessage(),
                assertThrows(AtomValidationException.class, () -> members.write(sink, decimal("0.25"))).getMessage());
        LimitExceededException exponent = assertThrows(LimitExceededException.class,
                () -> NUMBER.write(sink, decimal("1E-7000")));
        assertEquals("an exponent from -6176 to 6144", exponent.expected());
        assertEquals("v=", sink.toString());
    }

    @Test
    void membershipIsTheVerdictOfAReadOfTheCanonicalText() {
        RuntimeAtom<DecimalType, BigDecimal> digits = atom(DIGITS);
        assertTrue(digits.contains(decimal("0.120")));
        assertTrue(digits.contains(decimal("1")));
        assertFalse(digits.contains(decimal("-1")));
        assertFalse(digits.contains(decimal("0.125")));
        AtomValidationException value = assertThrows(AtomValidationException.class, () -> digits.validate(decimal("-1")));
        AtomValidationException text = assertThrows(AtomValidationException.class, () -> digits.read("-1"));
        assertEquals(text.getMessage(), value.getMessage());
        assertEquals(text.expected(), value.expected());
        assertTrue(atom(MEMBERS).contains(decimal("100.00")));
        assertTrue(atom(MEMBERS).contains(decimal("2.5")));
        assertFalse(atom(PRICE).contains(decimal("0.01")));
        assertThrows(LimitExceededException.class, () -> NUMBER.contains(decimal("1E-7000")));
    }

    @Test
    void twoSpellingsOfOneValueAreOneValue() {
        assertEquals(NUMBER.identity(NUMBER.read("1")), NUMBER.identity(NUMBER.read("1.00")));
        assertEquals(NUMBER.identity(NUMBER.read("100")).hashCode(), NUMBER.identity(NUMBER.read("1e2")).hashCode());
        assertEquals(NUMBER.identity(NUMBER.read("0")), NUMBER.identity(NUMBER.read("-0.000")));
        assertNotEquals(NUMBER.identity(NUMBER.read("0.1")), NUMBER.identity(NUMBER.read("0.10000001")));
    }

    @Test
    void theFactsFollowTheFamily() {
        assertEquals(AtomCarriage.NUMBER, NUMBER.carriage());
    }

    private static RuntimeAtom<?, ?> x(TsonLibrary library, DecimalType definition) {
        return library.atoms().constructors().construct(definition);
    }

    @Test
    void aCallersTypeRegisteredOnceIsBoundOnTheNamedAtomAndEveryConstructedOne() throws Throwable {
        TsonLibrary.Builder numeric = TsonNumeric.builder();
        numeric.constructor(DecimalTypeConstructor.class)
                .reads(Held.class, (atom, text, begin, end) -> new Held(atom.format().readBigDecimal(text, begin, end)))
                .writes(Held.class, (atom, sink, value) -> atom.write(sink, (BigDecimal) value.value()));
        TsonLibrary library = numeric.build();
        RuntimeAtom<?, ?> named = library.atoms().constructors().instance("number");
        assertTrue(named instanceof DecimalAtom);
        assertTrue(named.readTypes().contains(Held.class) && named.writeTypes().contains(Held.class));
        RuntimeAtom<?, ?> plain = TsonNumeric.LIBRARY.atoms().constructors().instance("number");
        assertFalse(plain.readTypes().contains(Held.class) || plain.writeTypes().contains(Held.class));
        MethodHandle read = TextReads.bind(x(library, PRICE), Held.class);
        assertEquals(new Held(decimal("19.90")), (Held) read.invokeExact((CharSequence) "19.90"));
        StringBuilder sink = new StringBuilder();
        x(library, MEMBERS).bindWriterTo(Held.class).invokeExact(sink, new Held(decimal("2.5")));
        assertEquals("2.5", sink.toString());
    }

    // ── the forms a number reads, its facets and its members ──

    private static DecimalType facets(BigDecimal min, BigDecimal multipleOf, Long totalDigits, Long fractionDigits,
            List<BigDecimal> members) {
        return new DecimalType(Optional.ofNullable(min), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.ofNullable(multipleOf), Optional.ofNullable(totalDigits), Optional.ofNullable(fractionDigits),
                Optional.ofNullable(members));
    }

    private static DecimalType members(String... admitted) {
        return facets(null, null, null, null, Arrays.stream(admitted).map(BigDecimal::new).toList());
    }

    /** §5.6: the exact tier is preserved as written, where a double would drop the trailing zero. */
    @Test
    void aDecimalReadKeepsTheScaleItIsWrittenAt() {
        BigDecimal price = NUMBER.read("199.90");
        assertEquals(decimal("199.90"), price);
        assertEquals(2, price.scale());
        assertEquals("199.90", price.toString());
        assertEquals("199.90", written(NUMBER, NUMBER.read("199.90")));
    }

    @Test
    void aNumberIsAnIntegerOrAFloatFormAndNoOther() {
        assertEquals(decimal("42"), NUMBER.read("42"));
        // §5.6: number's forms are integer and float, not based-integer, and "!number, being exact, does not
        // accept the special values".
        for (String text : List.of("0xFF", ".inf", ".nan", "twelve")) {
            assertThrows(AtomParseException.class, () -> NUMBER.read(text), text);
        }
    }

    @Test
    void anExponentOutsideDecimal128sIsALimitRefusal() {
        for (String text : List.of("1e9007199254740993", "1e2147483649", "-1.5e-2147483648", "1e6145", "1e-6177")) {
            assertEquals("an exponent from -6176 to 6144",
                    assertThrows(LimitExceededException.class, () -> NUMBER.read(text), text).expected(), text);
        }
        for (String text : List.of("1e1024", "1e6144", "1e-6176", "-9.9e6144")) {
            assertEquals(decimal(text), NUMBER.read(text), text);
        }
    }

    @Test
    void eachFacetRefusesWhatItExcludes() {
        RuntimeAtom<DecimalType, BigDecimal> min = atom(facets(BigDecimal.ZERO, null, null, null, null));
        assertEquals(decimal("0"), min.read("0"));
        assertThrows(AtomValidationException.class, () -> min.read("-0.01"));
        RuntimeAtom<DecimalType, BigDecimal> step = atom(facets(null, decimal("0.05"), null, null, null));
        assertEquals(decimal("0.10"), step.read("0.10"));
        assertThrows(AtomValidationException.class, () -> step.read("0.11"));
        RuntimeAtom<DecimalType, BigDecimal> total = atom(facets(null, null, 3L, null, null));
        assertEquals(decimal("123"), total.read("123"));
        assertThrows(AtomValidationException.class, () -> total.read("1234"));
        RuntimeAtom<DecimalType, BigDecimal> fraction = atom(facets(null, null, null, 2L, null));
        assertEquals(decimal("1.23"), fraction.read("1.23"));
        assertThrows(AtomValidationException.class, () -> fraction.read("1.234"));
    }

    @Test
    void aMemberSetAdmitsItsMembersByValueAndNothingElse() {
        RuntimeAtom<DecimalType, BigDecimal> price = atom(members("1", "2.50"));
        assertEquals(decimal("2.50"), price.read("2.50"));
        assertThrows(AtomValidationException.class, () -> price.read("3"));
        assertThrows(AtomValidationException.class, () -> price.read("2.51"));
        assertEquals("one of (1, 2.50)", assertThrows(AtomValidationException.class, () -> price.read("3")).expected());
        // [TSON-DATA] §4.3: 2.50 and 2.5 are one number though BigDecimal.equals separates them, and the value read
        // still keeps the scale written.
        assertEquals(decimal("2.5"), price.read("2.5"));
        assertEquals(decimal("1.00"), price.read("1.00"));
        assertEquals(decimal("1E+2"), atom(members("100")).read("1E+2"));
    }

    @Test
    void aMemberSetComposesWithTheFacetsBesideIt() {
        // §5.6: "a value must satisfy all present facets", so a member still has to clear the bound beside it.
        RuntimeAtom<DecimalType, BigDecimal> bounded = atom(facets(decimal("2"), null, null, null,
                List.of(decimal("1"), decimal("2.50"))));
        assertEquals(decimal("2.50"), bounded.read("2.50"));
        assertThrows(AtomValidationException.class, () -> bounded.read("1"));
        // numeric.tn: "scale is not part of the value", so 2.500 is the member 2.50, a whole number of tenths, and
        // three significant digits rather than four.
        RuntimeAtom<DecimalType, BigDecimal> digits = atom(facets(null, null, 3L, 1L, List.of(decimal("2.50"))));
        assertEquals(decimal("2.500"), digits.read("2.500"));
    }
}
