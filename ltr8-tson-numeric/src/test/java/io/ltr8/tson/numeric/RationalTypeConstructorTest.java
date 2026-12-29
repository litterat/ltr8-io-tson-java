package io.ltr8.tson.numeric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.number.Rational;
import io.ltr8.number.RationalValue;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.numeric.RationalTypeConstructor.RationalAtom;
import io.ltr8.tson.numeric.schema.RationalType;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class RationalTypeConstructorTest {

    private static final RationalAtom RATIONAL =
            (RationalAtom) TsonNumeric.LIBRARY.atoms().constructors().instance("rational");

    private static Rational fraction(long numerator, long denominator) {
        return new Rational(BigInteger.valueOf(numerator), BigInteger.valueOf(denominator));
    }

    private static TsonRational rational(long numerator, long denominator) {
        return new TsonRational(BigInteger.valueOf(numerator), BigInteger.valueOf(denominator));
    }

    /** {@code !rational ^ { min: -1/2  exclusive_max: 3/4  multiple_of: 1/8 } }. */
    private static final RationalType EIGHTHS = new RationalType(Optional.of(fraction(-1, 2)), Optional.empty(),
            Optional.empty(), Optional.of(fraction(3, 4)), Optional.of(fraction(1, 8)));

    /** {@code !rational ^ { exclusive_min: 0  max: 1 } }. */
    private static final RationalType UNIT = new RationalType(Optional.empty(), Optional.of(fraction(0, 1)),
            Optional.of(fraction(1, 1)), Optional.empty(), Optional.empty());

    @SuppressWarnings("unchecked")
    private static RuntimeAtom<RationalType, TsonRational> atom(RationalType definition) {
        return (RuntimeAtom<RationalType, TsonRational>) TsonNumeric.LIBRARY.atoms().constructors().construct(definition);
    }

    private static Object outcome(Supplier<Object> read) {
        try {
            return read.get();
        } catch (AtomTypeException e) {
            return List.of(e.getClass(), e.getMessage(), e.expected());
        } catch (LimitExceededException e) {
            return List.of(e.getClass(), e.getMessage(), e.expected());
        } catch (RuntimeException e) {
            return List.of(e.getClass(), String.valueOf(e.getMessage()));
        }
    }

    @Test
    void rationalIsFoundByNameAndItsTypeByTheRecord() {
        assertSame(RATIONAL, TsonNumeric.LIBRARY.atoms().constructors().instance("rational"));
        assertSame(RationalType.class, RationalTypeConstructor.builder().build().definitionClass());
        assertSame(RationalType.UNCONSTRAINED, RATIONAL.definition());
        assertSame(EIGHTHS, atom(EIGHTHS).definition());
    }

    @Test
    void theNaturalReadIsTheLocalTypeAsWritten() {
        assertSame(TsonRational.class, RATIONAL.naturalType());
        TsonRational half = RATIONAL.read("2/4");
        assertEquals(BigInteger.TWO, half.numerator());
        assertEquals(BigInteger.valueOf(4), half.denominator());
        assertEquals(rational(-2, 3), RATIONAL.read("-2/3"));
        assertEquals(rational(1000, 3), RATIONAL.read("+1_000/3"));
        assertEquals(new TsonRational(new BigInteger("99999999999999999999"), BigInteger.ONE),
                RATIONAL.read("99999999999999999999/1"));
    }

    @Test
    void theNaturalWriteAppendsThePartsAsHeld() {
        StringBuilder sink = new StringBuilder("x=");
        RATIONAL.write(sink, rational(2, 4));
        sink.append(' ');
        RATIONAL.write(sink, rational(-7, 3));
        assertEquals("x=2/4 -7/3", sink.toString());
    }

    @Test
    void equalityIsByValueAsTheHubsIs() {
        assertEquals(rational(1, 2), rational(2, 4));
        assertEquals(rational(1, 2).hashCode(), rational(2, 4).hashCode());
        assertEquals(rational(0, 3), rational(0, 7));
        assertEquals(rational(0, 3).hashCode(), rational(0, 7).hashCode());
        assertEquals(rational(-1, 2), rational(-3, 6));
        assertNotEquals(rational(1, 2), rational(-1, 2));
        assertEquals(fraction(1, 2), fraction(2, 4));
        assertEquals(fraction(1, 2).hashCode(), fraction(2, 4).hashCode());
        assertEquals(RATIONAL.identity(RATIONAL.read("2/4")), RATIONAL.identity(RATIONAL.read("1/2")));
        assertEquals(RATIONAL.identity(RATIONAL.read("3/6")).hashCode(),
                RATIONAL.identity(RATIONAL.read("1_0/20")).hashCode());
        assertThrows(IllegalArgumentException.class, () -> rational(1, 0));
        assertThrows(IllegalArgumentException.class, () -> rational(1, -2));
    }

    @Test
    void theOfferIsTheLocalTypeTheHubsAndTheText() {
        assertEquals(Set.of(TsonRational.class, Rational.class, String.class), RATIONAL.readTypes());
        assertEquals(Set.of(TsonRational.class, Rational.class, String.class), RATIONAL.writeTypes());
    }

    @Test
    void eachOfferedTypeIsReadAndWrittenThroughItsHandle() throws Throwable {
        MethodHandle local = TextReads.bind(RATIONAL, TsonRational.class);
        assertEquals(MethodType.methodType(TsonRational.class, CharSequence.class), local.type());
        assertEquals(rational(2, 3), (TsonRational) local.invokeExact((CharSequence) "2/3"));
        Rational hub = (Rational) TextReads.bind(RATIONAL, Rational.class).invokeExact((CharSequence) "2/4");
        assertEquals(BigInteger.valueOf(4), hub.denominator());
        assertEquals(rational(1, 3), (Object) TextReads.bind(RATIONAL, Object.class).invokeExact((CharSequence) "1/3"));
        StringBuilder sink = new StringBuilder();
        RATIONAL.bindWriterTo(TsonRational.class).invokeExact(sink, rational(1, 2));
        sink.append(' ');
        RATIONAL.bindWriterTo(Rational.class).invokeExact(sink, fraction(-3, 9));
        sink.append(' ');
        RATIONAL.bindWriterTo(Object.class).invokeExact(sink, (Object) rational(5, 1));
        assertEquals("1/2 -3/9 5/1", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(RATIONAL, String.class);
        MethodHandle write = RATIONAL.bindWriterTo(String.class);
        for (String text : List.of("+2/4", "1_000/3", "-0/5", "2/4")) {
            String held = (String) read.invokeExact((CharSequence) text);
            assertEquals(text, held);
            StringBuilder sink = new StringBuilder();
            write.invokeExact(sink, held);
            assertEquals(text, sink.toString());
        }
        StringBuilder sink = new StringBuilder("v=");
        assertThrows(AtomParseException.class, () -> { write.invokeExact(sink, "1/0"); });
        assertThrows(AtomValidationException.class,
                () -> { atom(UNIT).bindWriterTo(String.class).invokeExact(sink, "0/1"); });
        assertEquals("v=", sink.toString());
    }

    @Test
    void theNaturalReadAndTheHubsReadAgreeOnEveryText() {
        List<String> texts = new ArrayList<>(List.of("2/3", "-2/3", "+2/3", "1_000/3", "1/1_000", "0/1", "-0/1", "1/0",
                "1/00", "1/-2", "1/+2", "-1/-2", "1", "1/", "/2", "abc", "", "/", "01/2", "1/02", "00/1", "0x1/2",
                "1/0x2", "1.5/2", "1/2.5", "1e2/3", "1__0/3", "_1/3", "1_/3", "1 /2", " 1/2", "1/2 ", "1//2",
                "1/2/3", ".nan", "\u0661/2", "1/2i", "-1/2", "-3/6", "3/4", "6/8", "5/8", "1/3", "2/1", "1/1", "-5/8",
                "-4/8", "99999999999999999999/99999999999999999999", "9223372036854775808/1",
                "-9223372036854775808/1", "1/9223372036854775808"));
        texts.add("1".repeat(1_022) + "/1");
        texts.add("1".repeat(1_023) + "/1");
        for (RationalType type : List.of(RationalType.UNCONSTRAINED, EIGHTHS, UNIT)) {
            RuntimeAtom<RationalType, TsonRational> atom = atom(type);
            for (String text : texts) {
                Object hub = outcome(() -> {
                    Rational value = rationalAtom(atom).format().readRational(text);
                    return new TsonRational(value.numerator(), value.denominator());
                });
                assertEquals(hub, outcome(() -> atom.read(text)), type + " " + text);
            }
        }
    }

    private static RationalAtom rationalAtom(RuntimeAtom<RationalType, TsonRational> atom) {
        return (RationalAtom) atom;
    }

    @Test
    void aRefusedValueWriteIsWordedAsAReadOfItsCanonicalTextLeavingTheSinkAsItWas() throws Throwable {
        RuntimeAtom<RationalType, TsonRational> eighths = atom(EIGHTHS);
        StringBuilder sink = new StringBuilder("v=");
        for (TsonRational value : List.of(rational(3, 4), rational(-3, 4), rational(1, 3), rational(6, 8))) {
            AtomValidationException write = assertThrows(AtomValidationException.class,
                    () -> eighths.write(sink, value));
            AtomValidationException read = assertThrows(AtomValidationException.class,
                    () -> eighths.read(value.toString()));
            assertEquals(read.getMessage(), write.getMessage(), value.toString());
            assertEquals(read.expected(), write.expected(), value.toString());
        }
        assertEquals("\"6/8\" must be strictly less than 3/4", assertThrows(AtomValidationException.class,
                () -> eighths.write(sink, rational(6, 8))).getMessage());
        MethodHandle hub = eighths.bindWriterTo(Rational.class);
        assertEquals("\"1/3\" is not a multiple of 1/8", assertThrows(AtomValidationException.class,
                () -> { hub.invokeExact(sink, fraction(1, 3)); }).getMessage());
        TsonRational tooLong = new TsonRational(BigInteger.TEN.pow(1_023), BigInteger.ONE);
        assertEquals(outcome(() -> RATIONAL.read(tooLong.toString())),
                outcome(() -> { RATIONAL.write(sink, tooLong); return null; }));
        assertEquals("v=", sink.toString());
    }

    @Test
    void membershipIsTheVerdictOfAReadOfTheCanonicalText() {
        RuntimeAtom<RationalType, TsonRational> unit = atom(UNIT);
        assertTrue(unit.contains(rational(1, 1)));
        assertTrue(unit.contains(rational(2, 2)));
        assertFalse(unit.contains(rational(0, 5)));
        AtomValidationException value = assertThrows(AtomValidationException.class, () -> unit.validate(rational(3, 2)));
        AtomValidationException text = assertThrows(AtomValidationException.class, () -> unit.read("3/2"));
        assertEquals(text.getMessage(), value.getMessage());
        assertEquals(text.expected(), value.expected());
        assertTrue(atom(EIGHTHS).contains(rational(-4, 8)));
        assertFalse(atom(EIGHTHS).contains(rational(5, 9)));
    }

    @Test
    void theValueIsHandedTheFractionAsWrittenAndALongPairWhereBothFit() {
        List<Object> handed = new ArrayList<>();
        RationalValue<String> value = new RationalValue<>() {
            @Override
            public String of(BigInteger numerator, BigInteger denominator) {
                handed.add(List.of(numerator, denominator));
                return "big";
            }

            @Override
            public String of(long numerator, long denominator) {
                handed.add(List.of(numerator, denominator));
                return "long";
            }
        };
        assertEquals("long", RATIONAL.readValue("-2/4", value));
        assertEquals(List.of(-2L, 4L), handed.getLast());
        assertEquals("big", RATIONAL.readValue("9223372036854775808/2", value));
        assertEquals(List.of(new BigInteger("9223372036854775808"), BigInteger.TWO), handed.getLast());
        assertEquals("long", RATIONAL.readValue("-9223372036854775808/1", value));
        assertEquals("long", ((RationalAtom) atom(UNIT)).readValue("1/2", value));
        assertThrows(AtomValidationException.class, () -> ((RationalAtom) atom(UNIT)).readValue("3/2", value));
        assertEquals(4, handed.size());
    }

    /** An application's own fraction, which no library of TSON's names. */
    private record Ratio(long top, long bottom) {
    }

    @Test
    void aTypeOfTheCallersOwnIsReadThroughTheFormatsValue() throws Throwable {
        RationalValue<Ratio> ratio = new RationalValue<>() {
            @Override
            public Ratio of(BigInteger numerator, BigInteger denominator) {
                return new Ratio(numerator.longValueExact(), denominator.longValueExact());
            }

            @Override
            public Ratio of(long numerator, long denominator) {
                return new Ratio(numerator, denominator);
            }
        };
        assertEquals(new Ratio(-3, 4), RATIONAL.readValue("-3/4", ratio));
        MethodHandle readValue = MethodHandles.lookup().findVirtual(RationalAtom.class, "readValue",
                MethodType.methodType(Object.class, CharSequence.class, RationalValue.class));
        MethodHandle read = MethodHandles.insertArguments(readValue.bindTo(RATIONAL), 1, ratio)
                .asType(MethodType.methodType(Ratio.class, CharSequence.class));
        assertEquals(new Ratio(1, 2), (Ratio) read.invokeExact((CharSequence) "1/2"));
        assertThrows(AtomBindException.class, () -> TextReads.bind(RATIONAL, Ratio.class));
    }

    @Test
    void aTargetNotOfferedIsRefusedNamingTheOfferedTypes() {
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(RATIONAL, double.class)).getMessage();
        assertTrue(refusal.contains(TsonRational.class.getName()) && refusal.contains("io.ltr8.number.Rational")
                && refusal.contains("java.lang.String"), refusal);
        assertThrows(AtomBindException.class, () -> TextReads.bind(RATIONAL, java.math.BigDecimal.class));
        assertThrows(AtomBindException.class, () -> RATIONAL.bindWriterTo(long.class));
    }

    @Test
    void theFactsFollowTheFamily() {
        assertEquals(AtomCarriage.STRING, RATIONAL.carriage());
    }

    private static RuntimeAtom<?, ?> x(TsonLibrary library, RationalType definition) {
        return library.atoms().constructors().construct(definition);
    }

    @Test
    void aCallersTypeRegisteredOnceIsBoundOnTheNamedAtomAndEveryConstructedOne() throws Throwable {
        TsonLibrary.Builder numeric = TsonNumeric.builder();
        numeric.constructor(RationalTypeConstructor.class)
                .reads(Held.class, (atom, text, begin, end) -> new Held(atom.format().readRational(text, begin, end)))
                .writes(Held.class, (atom, sink, value) -> atom.format().write(sink, (Rational) value.value()));
        TsonLibrary library = numeric.build();
        RuntimeAtom<?, ?> named = library.atoms().constructors().instance("rational");
        assertTrue(named instanceof RationalAtom);
        assertTrue(named.readTypes().contains(Held.class) && named.writeTypes().contains(Held.class));
        RuntimeAtom<?, ?> plain = TsonNumeric.LIBRARY.atoms().constructors().instance("rational");
        assertFalse(plain.readTypes().contains(Held.class) || plain.writeTypes().contains(Held.class));
        MethodHandle read = TextReads.bind(x(library, EIGHTHS), Held.class);
        assertEquals(new Held(fraction(3, 8)), (Held) read.invokeExact((CharSequence) "3/8"));
        StringBuilder sink = new StringBuilder();
        x(library, UNIT).bindWriterTo(Held.class).invokeExact(sink, new Held(fraction(2, 4)));
        assertEquals("2/4", sink.toString());
    }

    // ── the rational form, a fraction read as the hub's, and the facets ──

    private static Rational hub(RuntimeAtom<RationalType, ?> atom, String text) throws Throwable {
        return (Rational) TextReads.bind(atom, Rational.class).invokeExact((CharSequence) text);
    }

    @Test
    void aFractionIsReadWithItsSignOnTheNumerator() throws Throwable {
        assertEquals(fraction(2, 3), hub(RATIONAL, "2/3"));
        assertEquals(fraction(-2, 3), hub(RATIONAL, "-2/3"));
        assertEquals(fraction(0, 5), hub(RATIONAL, "0/5"));
        assertEquals(fraction(1, 1000), hub(RATIONAL, "1/1_000"));
    }

    @Test
    void onlyTheRationalFormIsARational() {
        // §5.6: !rational accepts the rational form alone, not a bare integer or float.
        assertThrows(AtomParseException.class, () -> RATIONAL.read("twelve"));
        assertThrows(AtomParseException.class, () -> RATIONAL.read("2"));
        // The grammar's denominator is nonzero-digit ..., so a zero one is refused before any value is built.
        assertThrows(AtomParseException.class, () -> RATIONAL.read("1/0"));
    }

    @Test
    void theHubsRationalAndTheTextAreReachedAndAnIntegerIsNot() throws AtomBindException {
        assertThrows(AtomBindException.class, () -> TextReads.bind(RATIONAL, Integer.class));
        assertEquals(Rational.class, TextReads.bind(RATIONAL, Rational.class).type().returnType());
        assertEquals(String.class, TextReads.bind(RATIONAL, String.class).type().returnType());
    }

    @Test
    void eachFacetRefusesWhatItExcludes() throws Throwable {
        Optional<Rational> none = Optional.empty();
        RuntimeAtom<RationalType, ?> min = atom(new RationalType(Optional.of(fraction(1, 2)), none, none, none, none));
        assertEquals(fraction(1, 2), hub(min, "1/2"));
        assertThrows(AtomValidationException.class, () -> min.read("1/3"));
        RuntimeAtom<RationalType, ?> max = atom(new RationalType(none, none, Optional.of(fraction(1, 2)), none, none));
        assertEquals(fraction(1, 3), hub(max, "1/3"));
        assertThrows(AtomValidationException.class, () -> max.read("2/3"));
        RuntimeAtom<RationalType, ?> sixths = atom(new RationalType(none, none, none, none,
                Optional.of(fraction(1, 6))));
        assertEquals(fraction(1, 3), hub(sixths, "2/6"));
        assertThrows(AtomValidationException.class, () -> sixths.read("1/4"));
    }

    @Test
    void aWriteOfAReadValueKeepsTheFractionAsWritten() {
        StringBuilder sink = new StringBuilder();
        RATIONAL.write(sink, RATIONAL.read("2/4"));
        sink.append(' ');
        RATIONAL.write(sink, RATIONAL.read("-1/3"));
        assertEquals("2/4 -1/3", sink.toString());
    }
}
