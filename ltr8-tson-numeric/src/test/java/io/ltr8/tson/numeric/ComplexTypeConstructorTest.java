package io.ltr8.tson.numeric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.number.Complex;
import io.ltr8.number.ComplexFormat;
import io.ltr8.number.ComplexValue;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.numeric.ComplexTypeConstructor.ComplexAtom;
import io.ltr8.tson.numeric.schema.ComplexType;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomRead;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.AtomWrite;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class ComplexTypeConstructorTest {

    private static final AtomRead<ComplexAtom, TsonComplex> READ =
            (atom, text, begin, end) -> atom.format().readValue(text, begin, end, TsonComplex::new);

    private static final AtomWrite<ComplexAtom, TsonComplex> WRITE =
            (atom, sink, value) -> atom.format().write(sink, value.real(), value.imaginary());

    private static final TsonLibrary REGISTERED = library(numeric -> numeric
            .reads(TsonComplex.class, READ).writes(TsonComplex.class, WRITE));

    private static final String TSON_COMPLEX = TsonComplex.class.getTypeName();

    /** Texts a read admits and refuses, each component's refusals among them. */
    private static final List<String> TEXTS = Stream.of(
            List.of("3+4i", "-3.5-2j", "4i", "42", "+1_000.50+.5j", "1.00+2.0i", "1E3-0i", "+.25", "1.0+2i",
                    "42.0+0.00i", "1e3i", "1000i", "1+2i", "2+1i", "1000+0i", "1.5-2i", "1+1i", "1.5+2i", "1.0+0i",
                    "1+0i", "0.000+0i", "0", "-7"),
            List.of("twelve", "3+4", "0xFF", ".nan", "1+.nani", "", "i", "1e2147483649", "1+1e6145i"),
            List.of("1".repeat(1_025) + "i", "1".repeat(1_025), "1+" + "1".repeat(1_022) + "i"),
            List.of("3-4i", "+4i", "-0i", "+42", "3.14", ".5", ".5+.5i", "1_000+2_000i", "1e3+2e-3i", "0.5-0.25i",
                    "01+2i", "1.+2i", "0e-7000+1i", "0e9999i", "3+-4i", "1+2I", "1e-6176i", "1e-6177i", "1e6144i",
                    "\u0661+2i"),
            List.of("99999999999999999999+1i", "99999999999999999999", "1+2e3i", "1.5", "-.5", ".5i"))
            .flatMap(List::stream).toList();

    /** Values a write admits and refuses: a limit, and a fractional part an integer component refuses. */
    private static final List<Complex> VALUES = List.of(complex("3", "-4"), complex("0.50", "0"),
            complex("1E-7000", "1"), complex("1E-7000", "0"), complex("1E+3", "0"), complex("1E+3", "2"),
            complex("1.5", "2"), complex("1.5", "-2"), complex("1", "-2"), complex("7", "0"), complex("-0", "0.000"));

    private static Complex complex(String real, String imaginary) {
        return new Complex(new BigDecimal(real), new BigDecimal(imaginary));
    }

    /** numeric.tn's library, built with what {@code registering} registers for complex. */
    private static TsonLibrary library(Consumer<AtomTypeConstructor.Builder<ComplexType, ComplexAtom>> registering) {
        TsonLibrary.Builder numeric = TsonNumeric.builder();
        registering.accept(numeric.constructor(ComplexTypeConstructor.class));
        return numeric.build();
    }

    @SuppressWarnings("unchecked") // the family's atom reads and writes a Complex
    private static RuntimeAtom<ComplexType, Complex> x(TsonLibrary library, ComplexType.Component component) {
        return (RuntimeAtom<ComplexType, Complex>) library.atoms().constructors()
                .construct(new ComplexType(component));
    }

    @FunctionalInterface
    private interface Attempt {
        Object get() throws Throwable;
    }

    /** What an attempt gives, or the refusal's class, message and expected constraint. */
    private static Object outcome(Attempt attempt) {
        try {
            return attempt.get();
        } catch (AtomTypeException e) {
            return List.of(e.getClass(), e.getMessage(), e.expected());
        } catch (LimitExceededException e) {
            return List.of(e.getClass(), e.getMessage(), e.expected());
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new AssertionError(e);
        }
    }

    /** What a write leaves in a sink holding {@code v=}, or the refusal and what the sink holds after it. */
    private static Object written(SinkWrite write) {
        StringBuilder sink = new StringBuilder("v=");
        Object outcome = outcome(() -> {
            write.write(sink);
            return "";
        });
        return List.of(outcome, sink.toString());
    }

    @FunctionalInterface
    private interface SinkWrite {
        void write(StringBuilder sink) throws Throwable;
    }

    /** The types a refusal's message lists as offered, after {@code prefix}. */
    private static Set<String> offered(String message, String prefix) {
        assertTrue(message.startsWith(prefix), message);
        return Set.of(message.substring(prefix.length()).split(", "));
    }

    private static final ComplexAtom COMPLEX =
            (ComplexAtom) TsonNumeric.LIBRARY.atoms().constructors().instance("complex");

    private static final RuntimeAtom<ComplexType, Complex> GAUSSIAN =
            x(TsonNumeric.LIBRARY, ComplexType.Component.INTEGER);

    private static String written(RuntimeAtom<ComplexType, Complex> atom, Complex value) {
        StringBuilder sink = new StringBuilder();
        atom.write(sink, value);
        return sink.toString();
    }

    @Test
    void complexIsFoundByNameAndItsTypeByTheRecord() {
        assertSame(COMPLEX, TsonNumeric.LIBRARY.atoms().constructors().instance("complex"));
        assertSame(ComplexType.class, ComplexTypeConstructor.builder().build().definitionClass());
        assertSame(ComplexType.UNCONSTRAINED, COMPLEX.definition());
    }

    @Test
    void theNaturalReadIsTheHubsComplex() {
        assertSame(Complex.class, COMPLEX.naturalType());
        assertEquals(complex("3", "4"), COMPLEX.read("3+4i"));
        assertEquals(complex("-3.5", "-2"), COMPLEX.read("-3.5-2j"));
        assertEquals(complex("0", "4"), COMPLEX.read("4i"));
        assertEquals(complex("42", "0"), COMPLEX.read("42"));
    }

    @Test
    void theNaturalWriteAppendsBothPartsAsTheyAreHeld() {
        StringBuilder sink = new StringBuilder("x=");
        COMPLEX.write(sink, complex("3", "-4"));
        assertEquals("x=3-4i", sink.toString());
        assertEquals("0.50+0i", written(COMPLEX, complex("0.50", "0")));
        assertEquals("42+0i", written(COMPLEX, COMPLEX.read("42")));
    }

    @Test
    void theOfferIsTheHubsComplexAndTheText() {
        assertEquals(Set.of(Complex.class, String.class), COMPLEX.readTypes());
        assertEquals(Set.of(Complex.class, String.class), COMPLEX.writeTypes());
    }

    @Test
    void eachOfferedTypeIsReadThroughItsHandle() throws Throwable {
        MethodHandle hub = TextReads.bind(COMPLEX, Complex.class);
        assertEquals(MethodType.methodType(Complex.class, CharSequence.class), hub.type());
        assertEquals(new Complex(new BigDecimal("1.5"), new BigDecimal("2")),
                (Complex) hub.invokeExact((CharSequence) "1.5+2i"));
        assertEquals(complex("1", "1"), (Object) TextReads.bind(COMPLEX, Object.class).invokeExact((CharSequence) "1+1i"));
    }

    @Test
    void eachOfferedTypeIsWrittenThroughItsHandle() throws Throwable {
        StringBuilder sink = new StringBuilder();
        COMPLEX.bindWriterTo(Complex.class).invokeExact(sink, new Complex(new BigDecimal("0.5"), BigDecimal.ONE));
        sink.append(' ');
        COMPLEX.bindWriterTo(Object.class).invokeExact(sink, (Object) complex("7", "0"));
        assertEquals("0.5+1i 7+0i", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(COMPLEX, String.class);
        MethodHandle write = COMPLEX.bindWriterTo(String.class);
        for (String text : List.of("+1_000.50+.5j", "1.00+2.0i", "1E3-0i", "4i", "+.25")) {
            String held = (String) read.invokeExact((CharSequence) text);
            assertEquals(text, held);
            StringBuilder sink = new StringBuilder();
            write.invokeExact(sink, held);
            assertEquals(text, sink.toString());
        }
        assertThrows(AtomParseException.class, () -> { String unused = (String) read.invokeExact((CharSequence) "3+4"); });
        StringBuilder sink = new StringBuilder("v=");
        assertThrows(AtomParseException.class, () -> { write.invokeExact(sink, "twelve"); });
        assertEquals("v=", sink.toString());
    }

    @Test
    void aRefusedTextIsRefusedAlikeByTheNaturalReadAndTheTextRead() {
        for (String text : List.of("twelve", "3+4", "0xFF", ".nan", "1+.nani", "", "i", "1e2147483649",
                "1+1e6145i")) {
            Object natural = outcome(() -> COMPLEX.read(text));
            assertTrue(natural instanceof List<?>, text);
            assertEquals(natural, outcome(() -> (String) COMPLEX.bindReaderTo(String.class)
                    .invokeExact((CharSequence) text, 0, text.length())), text);
        }
        assertEquals("a complex, integer or float form",
                assertThrows(AtomParseException.class, () -> COMPLEX.read("twelve")).expected());
    }

    @Test
    void anOverLongTextIsALimit() {
        for (String text : List.of("1".repeat(1_025) + "i", "1".repeat(1_025), "1+" + "1".repeat(1_022) + "i")) {
            assertEquals(LimitExceededException.class, ((List<?>) outcome(() -> COMPLEX.read(text))).getFirst());
        }
    }

    @Test
    void aPartIsWrittenAsTheFormatLaysOutADecimal() {
        Complex thousand = new Complex(new BigDecimal("1E+3"), BigDecimal.ZERO);
        StringBuilder sink = new StringBuilder();
        COMPLEX.write(sink, thousand);
        assertEquals("1e+3+0i", sink.toString());
        assertEquals(COMPLEX.identity(COMPLEX.read("1000+0i")), COMPLEX.identity(COMPLEX.read(sink)));
    }

    @Test
    void aValueWhoseTextNoReadAdmitsIsRefusedOnWriteLeavingTheSinkAsItWas() {
        Complex tiny = complex("1E-7000", "1");
        StringBuilder sink = new StringBuilder("v=");
        LimitExceededException refused = assertThrows(LimitExceededException.class, () -> COMPLEX.write(sink, tiny));
        assertEquals("an exponent from -6176 to 6144", refused.expected());
        assertEquals("v=", sink.toString());
    }

    @Test
    void twoSpellingsOfOneValueAreOneValue() {
        Complex one = COMPLEX.read("1.0+2i");
        Complex other = COMPLEX.read("1.00+2.0i");
        assertNotEquals(one, other);
        assertEquals(COMPLEX.identity(one), COMPLEX.identity(other));
        assertEquals(COMPLEX.identity(one).hashCode(), COMPLEX.identity(other).hashCode());
        assertEquals(COMPLEX.identity(COMPLEX.read("42")), COMPLEX.identity(COMPLEX.read("42.0+0.00i")));
        assertEquals(COMPLEX.identity(COMPLEX.read("1e3i")), COMPLEX.identity(COMPLEX.read("1000i")));
        assertNotEquals(COMPLEX.identity(COMPLEX.read("1+2i")), COMPLEX.identity(COMPLEX.read("2+1i")));
        assertEquals(COMPLEX.identity(COMPLEX.read("1.0+0i")), COMPLEX.identity(COMPLEX.read("1+0i")));
        assertEquals(COMPLEX.identity(COMPLEX.read("0.000+0i")), COMPLEX.identity(COMPLEX.read("0")));
    }

    @Test
    void anIntegerComponentReadsIntegerPartsAndRefusesOthers() {
        assertEquals(complex("3", "-4"), GAUSSIAN.read("3-4i"));
        assertEquals(complex("42", "0"), GAUSSIAN.read("42"));
        assertEquals(complex("99999999999999999999", "1"), GAUSSIAN.read("99999999999999999999+1i"));
        assertEquals(complex("99999999999999999999", "0"), GAUSSIAN.read("99999999999999999999"));
        for (String text : List.of("1.5+2i", "1+2e3i", "1.5", ".5", "-.5", ".5i")) {
            assertEquals("integer parts",
                    assertThrows(AtomValidationException.class, () -> GAUSSIAN.read(text)).expected(), text);
        }
        assertEquals("a complex or integer form",
                assertThrows(AtomParseException.class, () -> GAUSSIAN.read("0xFF")).expected());
    }

    @Test
    void anIntegerComponentRefusesToWriteAFractionalPartLeavingTheSinkAsItWas() {
        StringBuilder sink = new StringBuilder("v=");
        AtomValidationException refused = assertThrows(AtomValidationException.class,
                () -> GAUSSIAN.write(sink, complex("1.5", "2")));
        assertEquals(assertThrows(AtomValidationException.class, () -> GAUSSIAN.read("1.5+2i")).getMessage(),
                refused.getMessage());
        assertEquals("v=", sink.toString());
        assertEquals("1000+0i", written(GAUSSIAN, complex("1E+3", "0")));
    }

    @Test
    void membershipIsTheVerdictOfAReadOfTheCanonicalTextAndALimitIsNoVerdict() {
        assertTrue(COMPLEX.contains(complex("1.5", "-2")));
        assertThrows(LimitExceededException.class, () -> COMPLEX.contains(complex("1E-7000", "0")));
        assertTrue(GAUSSIAN.contains(complex("1E+3", "2")));
        assertFalse(GAUSSIAN.contains(complex("1.5", "2")));
        AtomValidationException value = assertThrows(AtomValidationException.class,
                () -> GAUSSIAN.validate(complex("1.5", "2")));
        AtomValidationException text = assertThrows(AtomValidationException.class, () -> GAUSSIAN.read("1.5+2i"));
        assertEquals(text.getMessage(), value.getMessage());
        assertEquals(text.expected(), value.expected());
    }

    @Test
    void aComponentTheHubHasNoPartForIsNotImplemented() {
        for (ComplexType.Component component : List.of(ComplexType.Component.RATIONAL,
                ComplexType.Component.FLOAT32, ComplexType.Component.FLOAT64)) {
            UnsupportedOperationException refused = assertThrows(UnsupportedOperationException.class,
                    () -> TsonNumeric.LIBRARY.atoms().constructors().construct(new ComplexType(component)));
            assertTrue(refused.getMessage().contains(component.name()), refused.getMessage());
        }
    }

    @Test
    void aTargetNotOfferedIsRefused() {
        assertThrows(AtomBindException.class, () -> TextReads.bind(COMPLEX, int.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(COMPLEX, BigDecimal.class));
        assertThrows(AtomBindException.class, () -> COMPLEX.bindWriterTo(Integer.class));
        assertThrows(AtomBindException.class, () -> COMPLEX.bindWriterTo(BigDecimal.class));
    }

    @Test
    void theFactsFollowTheFamily() {
        assertEquals(AtomCarriage.STRING, COMPLEX.carriage());
    }

    /** The atom's own slice read is the format's, so it judges a slice as the whole-text read judges that text. */
    @Test
    void theSliceReadOfTheMiddleOfATextIsTheReadOfThatText() {
        String text = "[1.5-2i]";
        assertEquals(COMPLEX.read("1.5-2i"), COMPLEX.read(text, 1, text.length() - 1));
        assertEquals(complex("1.5", "-2"), COMPLEX.read(text, 1, text.length() - 1));
        assertEquals(assertThrows(AtomValidationException.class, () -> GAUSSIAN.read("1.5-2i")).getMessage(),
                assertThrows(AtomValidationException.class, () -> GAUSSIAN.read(text, 1, text.length() - 1))
                        .getMessage());
    }

    @ParameterizedTest
    @EnumSource(names = {"NUMBER", "INTEGER"})
    void aRegisteredTypeIsBoundBothWaysAndRoundTrips(ComplexType.Component component) throws Throwable {
        RuntimeAtom<ComplexType, Complex> atom = x(REGISTERED, component);
        MethodHandle read = TextReads.bind(atom, TsonComplex.class);
        MethodHandle write = atom.bindWriterTo(TsonComplex.class);
        assertEquals(MethodType.methodType(TsonComplex.class, CharSequence.class), read.type());
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, TsonComplex.class), write.type());
        assertEquals(Set.of(Complex.class, String.class, TsonComplex.class), atom.readTypes());
        assertEquals(Set.of(Complex.class, String.class, TsonComplex.class), atom.writeTypes());

        TsonComplex value = (TsonComplex) read.invokeExact((CharSequence) "3-4i");
        assertEquals(new TsonComplex(new BigDecimal("3"), new BigDecimal("-4")), value);
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, value);
        sink.append(' ');
        write.invokeExact(sink, (TsonComplex) read.invokeExact((CharSequence) "42"));
        assertEquals("3-4i 42+0i", sink.toString());
    }

    @ParameterizedTest
    @EnumSource(names = {"NUMBER", "INTEGER"})
    void aRegisteredTypeIsRefusedInTheNaturalTypesWords(ComplexType.Component component) throws Throwable {
        RuntimeAtom<ComplexType, Complex> atom = x(REGISTERED, component);
        MethodHandle read = TextReads.bind(atom, TsonComplex.class);
        MethodHandle write = atom.bindWriterTo(TsonComplex.class);
        int refused = 0;
        for (String text : TEXTS) {
            Object natural = outcome(() -> atom.read(text));
            Object registered = outcome(() -> (TsonComplex) read.invokeExact((CharSequence) text));
            if (natural instanceof Complex value) {
                assertEquals(new TsonComplex(value.real(), value.imaginary()), registered, text);
            } else {
                assertEquals(natural, registered, text);
                refused++;
            }
        }
        assertTrue(refused > 5, "refusals compared: " + refused);
        for (Complex value : VALUES) {
            TsonComplex registered = new TsonComplex(value.real(), value.imaginary());
            assertEquals(written(sink -> atom.write(sink, value)), written(sink -> {
                write.invokeExact(sink, registered);
            }), value.toString());
        }
    }

    @Test
    void theCallersCodeRegistersOnTheLibrarysBuilderAndTheNamedAtomCarriesIt() throws Throwable {
        var numeric = TsonNumeric.builder();
        numeric.constructor(ComplexTypeConstructor.class)
                .reads(TsonComplex.class,
                        (atom, text, begin, end) -> atom.format().readValue(text, begin, end, TsonComplex::new))
                .writes(TsonComplex.class,
                        (atom, sink, value) -> atom.format().write(sink, value.real(), value.imaginary()));
        var library = numeric.build();

        RuntimeAtom<?, ?> named = library.atoms().constructors().instance("complex");
        assertSame(ComplexAtom.class, named.getClass());
        assertEquals(ComplexType.UNCONSTRAINED, named.definition());
        assertEquals(Set.of(Complex.class, String.class, TsonComplex.class), named.readTypes());
        assertEquals(Set.of(Complex.class, String.class, TsonComplex.class), named.writeTypes());
        TsonComplex value = (TsonComplex) TextReads.bind(named, TsonComplex.class).invokeExact((CharSequence) "1+2i");
        assertEquals(new TsonComplex(BigDecimal.ONE, BigDecimal.TWO), value);
        StringBuilder sink = new StringBuilder();
        named.bindWriterTo(TsonComplex.class).invokeExact(sink, value);
        assertEquals("1+2i", sink.toString());
    }

    @Test
    void theLibrarysConstantAndALibraryBuiltBeforeARegistrationCarryNone() throws Throwable {
        RuntimeAtom<?, ?> constant = TsonNumeric.LIBRARY.atoms().constructors().instance("complex");
        assertEquals(Set.of(Complex.class, String.class), constant.readTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(constant, TsonComplex.class));
        assertEquals(Set.of(Complex.class, String.class), x(TsonNumeric.LIBRARY, ComplexType.Component.NUMBER)
                .writeTypes());

        TsonLibrary.Builder numeric = TsonNumeric.builder();
        AtomTypeConstructor.Builder<ComplexType, ComplexAtom> registrations =
                numeric.constructor(ComplexTypeConstructor.class);
        registrations.reads(TsonComplex.class, READ);
        TsonLibrary before = numeric.build();
        assertSame(registrations, numeric.constructor(ComplexTypeConstructor.class));
        registrations.writes(TsonComplex.class, WRITE);
        TsonLibrary after = numeric.build();
        assertEquals(Set.of(Complex.class, String.class), x(before, ComplexType.Component.NUMBER).writeTypes());
        assertEquals(Set.of(Complex.class, String.class, TsonComplex.class),
                x(after, ComplexType.Component.NUMBER).writeTypes());
        assertEquals(Set.of(Complex.class, String.class),
                before.atoms().constructors().instance("complex").writeTypes());
    }

    @Test
    void aRegisteredReadIsHandedTheAtomAndTheCallersSequenceAndItsRangeReachesTheFormat() throws Throwable {
        List<Object> handed = new ArrayList<>();
        AtomRead<ComplexAtom, TsonComplex> recorded = (atom, text, begin, end) -> {
            handed.addAll(List.of(atom, text, begin, end));
            return READ.read(atom, text, begin, end);
        };
        RuntimeAtom<ComplexType, Complex> atom = x(library(numeric -> numeric.reads(TsonComplex.class, recorded)),
                ComplexType.Component.NUMBER);
        SpySequence whole = new SpySequence("3+4i", 0, 4);
        assertEquals(new TsonComplex(new BigDecimal("3"), new BigDecimal("4")),
                (TsonComplex) TextReads.bind(atom, TsonComplex.class).invokeExact((CharSequence) whole));
        assertSame(atom, handed.get(0));
        assertSame(whole, handed.get(1));
        assertEquals(List.of(0, 4), handed.subList(2, 4));

        ComplexAtom handedAtom = (ComplexAtom) handed.get(0);
        SpySequence part = new SpySequence("xx3+4yy", 2, 5);
        Object refused = outcome(() -> READ.read(handedAtom, part, 2, 5));
        assertEquals(outcome(() -> atom.read("3+4")), refused);
        assertTrue(((List<?>) refused).get(1).toString().startsWith("\"3+4\" is not"), refused.toString());
        assertFalse(part.strayed(), "the format or its refusal read outside the range or copied the text");
        SpySequence admitted = new SpySequence("xx1.5-2iyy", 2, 8);
        assertEquals(new TsonComplex(new BigDecimal("1.5"), new BigDecimal("-2")),
                READ.read(handedAtom, admitted, 2, 8));
        assertFalse(admitted.strayed());
    }

    @Test
    void aRegisteredReadMayCallTheAtomsOwnReadRatherThanItsFormat() throws Throwable {
        RuntimeAtom<ComplexType, Complex> atom = x(library(numeric -> numeric.reads(TsonComplex.class,
                (self, text, begin, end) -> {
                    Complex value = self.read(text.subSequence(begin, end));
                    return new TsonComplex(value.real(), value.imaginary());
                })), ComplexType.Component.NUMBER);
        RuntimeAtom<ComplexType, Complex> throughFormat = x(REGISTERED, ComplexType.Component.NUMBER);
        MethodHandle read = TextReads.bind(atom, TsonComplex.class);
        MethodHandle formatRead = TextReads.bind(throughFormat, TsonComplex.class);
        for (String text : TEXTS) {
            assertEquals(outcome(() -> (TsonComplex) formatRead.invokeExact((CharSequence) text)),
                    outcome(() -> (TsonComplex) read.invokeExact((CharSequence) text)), text);
        }
    }

    @Test
    void aReadOnlyRegistrationBindsTheReadAndRefusesTheWriteNamingWhatIsWritten() throws Throwable {
        RuntimeAtom<ComplexType, Complex> atom = x(library(numeric -> numeric.reads(TsonComplex.class, READ)),
                ComplexType.Component.NUMBER);
        assertEquals(new TsonComplex(BigDecimal.ONE, BigDecimal.TWO),
                (TsonComplex) TextReads.bind(atom, TsonComplex.class).invokeExact((CharSequence) "1+2i"));
        assertFalse(atom.writeTypes().contains(TsonComplex.class));
        assertEquals(Set.of(Complex.class.getTypeName(), String.class.getTypeName()), offered(assertThrows(
                AtomBindException.class, () -> atom.bindWriterTo(TsonComplex.class)).getMessage(),
                "No writer takes " + TSON_COMPLEX + ": the format writes "));
    }

    @Test
    void aWriteOnlyRegistrationBindsTheWriteAndRefusesTheReadNamingWhatIsRead() throws Throwable {
        RuntimeAtom<ComplexType, Complex> atom = x(library(numeric -> numeric.writes(TsonComplex.class, WRITE)),
                ComplexType.Component.NUMBER);
        StringBuilder sink = new StringBuilder();
        atom.bindWriterTo(TsonComplex.class).invokeExact(sink, new TsonComplex(BigDecimal.ONE, BigDecimal.TWO));
        assertEquals("1+2i", sink.toString());
        assertFalse(atom.readTypes().contains(TsonComplex.class));
        assertEquals(Set.of(Complex.class.getTypeName(), String.class.getTypeName()), offered(assertThrows(
                AtomBindException.class, () -> TextReads.bind(atom, TsonComplex.class)).getMessage(),
                "No reader reaches " + TSON_COMPLEX + ": the format reads "));
    }

    @ParameterizedTest
    @EnumSource(names = {"NUMBER", "INTEGER"})
    void aLongPairIsWrittenThroughTheOverloadTheCallerPicks(ComplexType.Component component) throws Throwable {
        RuntimeAtom<ComplexType, Complex> atom = x(library(numeric -> numeric
                .reads(LongComplex.class, (self, text, begin, end) -> self.format().readValue(text, begin, end,
                        LongComplex.VALUE))
                .writes(LongComplex.class, (self, sink, value) -> self.format().write(sink, value.real(),
                        value.imaginary()))), component);
        MethodHandle read = TextReads.bind(atom, LongComplex.class);
        MethodHandle write = atom.bindWriterTo(LongComplex.class);
        StringBuilder sink = new StringBuilder();
        for (LongComplex value : List.of(new LongComplex(3, -4), new LongComplex(Long.MIN_VALUE, Long.MAX_VALUE))) {
            sink.setLength(0);
            write.invokeExact(sink, value);
            assertEquals(value, (LongComplex) read.invokeExact((CharSequence) sink));
        }
        assertEquals("-9223372036854775808+9223372036854775807i", sink.toString());
    }

    @Test
    void aLibraryWithoutTheRegistrationRefusesTheTypeNamingWhatIsOffered() {
        RuntimeAtom<ComplexType, Complex> atom = x(TsonNumeric.LIBRARY, ComplexType.Component.NUMBER);
        assertFalse(atom.readTypes().contains(TsonComplex.class));
        Set<String> offered = Set.of(Complex.class.getTypeName(), String.class.getTypeName());
        assertEquals(offered, offered(assertThrows(AtomBindException.class,
                () -> TextReads.bind(atom, TsonComplex.class)).getMessage(),
                "No reader reaches " + TSON_COMPLEX + ": the format reads "));
        assertEquals(offered, offered(assertThrows(AtomBindException.class,
                () -> atom.bindWriterTo(TsonComplex.class)).getMessage(),
                "No writer takes " + TSON_COMPLEX + ": the format writes "));
    }

    @Test
    void aTypeRegisteredTwiceInADirectionIsRefusedAtTheCall() {
        AtomTypeConstructor.Builder<ComplexType, ComplexAtom> registrations = registering()
                .reads(TsonComplex.class, READ).writes(TsonComplex.class, WRITE);
        assertEquals(TSON_COMPLEX + " is read already", assertThrows(IllegalArgumentException.class,
                () -> registrations.reads(TsonComplex.class, READ)).getMessage());
        assertEquals(TSON_COMPLEX + " is written already", assertThrows(IllegalArgumentException.class,
                () -> registrations.writes(TsonComplex.class, WRITE)).getMessage());
    }

    /** A fresh builder of numeric.tn's complex constructor, as a caller's registration meets it. */
    private static AtomTypeConstructor.Builder<ComplexType, ComplexAtom> registering() {
        return TsonNumeric.builder().constructor(ComplexTypeConstructor.class);
    }

    @Test
    void aTypeTheFamilyReadsOrWritesItselfIsRefusedAtTheCall() {
        assertEquals("io.ltr8.number.Complex is read already",
                assertThrows(IllegalArgumentException.class, () -> registering().reads(Complex.class,
                        (atom, text, begin, end) -> atom.read(text.subSequence(begin, end)))).getMessage());
        assertEquals("java.lang.String is written already",
                assertThrows(IllegalArgumentException.class, () -> registering().writes(String.class,
                        (atom, sink, text) -> atom.format().write(sink, text))).getMessage());
        assertEquals("io.ltr8.number.Complex is written already",
                assertThrows(IllegalArgumentException.class, () -> registering().writes(Complex.class,
                        (atom, sink, value) -> atom.write(sink, value))).getMessage());
        assertEquals("java.lang.String is read already",
                assertThrows(IllegalArgumentException.class, () -> registering().reads(String.class,
                        (atom, text, begin, end) -> atom.format().readString(text, begin, end))).getMessage());
    }

    @Test
    void aSupertypeOfTheNaturalTypeOrAPrimitiveByALambdaIsRefusedAtTheCall() {
        assertEquals("java.lang.Object is a supertype of the natural type io.ltr8.number.Complex, whose read and "
                + "write a tree or an Object component asks for", assertThrows(IllegalArgumentException.class,
                () -> registering().reads(Object.class, (atom, text, begin, end) -> null)).getMessage());
        assertThrows(IllegalArgumentException.class,
                () -> registering().reads(Record.class, (atom, text, begin, end) -> null));
        assertThrows(IllegalArgumentException.class,
                () -> registering().writes(Record.class, (atom, sink, value) -> sink.append(value)));
        assertThrows(IllegalArgumentException.class,
                () -> registering().writes(Object.class, (atom, sink, value) -> sink.append(value)));
        assertEquals("long is a primitive type, which an AtomRead would box: offer a handle of type "
                + "(ComplexAtom,CharSequence,int,int)long instead", assertThrows(IllegalArgumentException.class,
                () -> registering().reads(long.class, (atom, text, begin, end) -> 0L)).getMessage());
    }

    @Test
    void aRefusedRegistrationLeavesTheBuilderAsItWasAndNothingIsRefusedAtBuildOrConstruct() throws Throwable {
        AtomTypeConstructor.Builder<ComplexType, ComplexAtom> builder = ComplexTypeConstructor.builder();
        assertThrows(IllegalArgumentException.class, () -> builder.reads(Object.class, (atom, text, b, e) -> null));
        assertThrows(IllegalArgumentException.class, () -> builder.reads(Complex.class, (atom, text, b, e) -> null));
        AtomTypeConstructor<ComplexType, ComplexAtom> built = builder.reads(TsonComplex.class, READ).build();
        ComplexAtom atom = built.construct(new ComplexType(ComplexType.Component.INTEGER));
        assertEquals(Set.of(Complex.class, String.class, TsonComplex.class), atom.readTypes());
        assertEquals(Set.of(Complex.class, String.class), atom.writeTypes());
        assertEquals(new TsonComplex(BigDecimal.ONE, BigDecimal.TWO),
                (TsonComplex) TextReads.bind(atom, TsonComplex.class).invokeExact((CharSequence) "1+2i"));
        assertSame(ComplexType.class, built.definitionClass());
    }

    @Test
    void aBoundHandleIsUnaffectedByALibraryBuiltLaterWithOtherRegistrations() throws Throwable {
        RuntimeAtom<ComplexType, Complex> atom = x(library(numeric -> numeric.reads(TsonComplex.class, READ)),
                ComplexType.Component.NUMBER);
        MethodHandle read = TextReads.bind(atom, TsonComplex.class);
        Set<Class<?>> writes = atom.writeTypes();
        TsonLibrary other = library(numeric -> numeric.writes(TsonComplex.class, WRITE)
                .reads(LongComplex.class, (self, text, begin, end) -> self.format().readValue(text, begin, end,
                        LongComplex.VALUE)));
        assertEquals(Set.of(Complex.class, String.class, LongComplex.class),
                x(other, ComplexType.Component.NUMBER).readTypes());
        assertEquals(Set.of(Complex.class, String.class, TsonComplex.class),
                x(other, ComplexType.Component.NUMBER).writeTypes());
        assertEquals(writes, atom.writeTypes());
        assertEquals(Set.of(Complex.class, String.class, TsonComplex.class), atom.readTypes());
        assertEquals(new TsonComplex(new BigDecimal("3"), new BigDecimal("-4")),
                (TsonComplex) read.invokeExact((CharSequence) "3-4i"));
    }

    @ParameterizedTest
    @EnumSource(names = {"NUMBER", "INTEGER"})
    void anIntegerComponentHandsARegisteredReadALongPair(ComplexType.Component component) throws Throwable {
        AtomicInteger longs = new AtomicInteger();
        ComplexValue<TsonComplex> value = new ComplexValue<>() {
            @Override
            public TsonComplex of(BigDecimal real, BigDecimal imaginary) {
                return new TsonComplex(real, imaginary);
            }

            @Override
            public TsonComplex of(long real, long imaginary) {
                longs.incrementAndGet();
                return new TsonComplex(BigDecimal.valueOf(real), BigDecimal.valueOf(imaginary));
            }
        };
        RuntimeAtom<ComplexType, Complex> atom = x(library(numeric -> numeric.reads(TsonComplex.class,
                (self, text, begin, end) -> self.format().readValue(text, begin, end, value))), component);
        MethodHandle read = TextReads.bind(atom, TsonComplex.class);
        for (String text : List.of("3+4i", "-7", "99999999999999999999+1i")) {
            TsonComplex unused = (TsonComplex) read.invokeExact((CharSequence) text);
        }
        assertEquals(component == ComplexType.Component.INTEGER ? 2 : 0, longs.get());
    }

    @Test
    void theLibrarysOwnTypesAreTheFamilysTable() throws Throwable {
        RuntimeAtom<ComplexType, Complex> atom = x(TsonNumeric.LIBRARY, ComplexType.Component.NUMBER);
        assertSame(ComplexAtom.class, atom.getClass());
        assertEquals(Set.of(Complex.class, String.class), atom.readTypes());
        assertEquals(Set.of(Complex.class, String.class), atom.writeTypes());
        assertEquals("3-4i", (String) atom.bindReaderTo(String.class).invokeExact((CharSequence) "z=3-4i;", 2, 6));
        assertSame(ComplexType.class, ComplexTypeConstructor.builder().build().definitionClass());
    }

    // ── the forms a complex reads, and its two-part write ──

    @Test
    void aPartWhoseExponentIsOutsideDecimal128sIsALimitRefusal() {
        for (String text : List.of("1e2147483649", "1+1e2147483649i", "1e2147483649+1i", "1+1e6145i")) {
            assertEquals("an exponent from -6176 to 6144",
                    assertThrows(LimitExceededException.class, () -> COMPLEX.read(text)).expected(), text);
        }
    }

    /** §7.6's {@code decimal-natural} is {@code "0" / nonzero-digit ...}, so a magnitude may lead with 0. */
    @Test
    void aMagnitudeMayLeadWithZero() {
        assertEquals(complex("0", "0.5"), COMPLEX.read("0.5i"));
        assertEquals(complex("0.5", "-0.25"), COMPLEX.read("0.5-0.25i"));
    }

    @Test
    void aFloatIsARealOnlyComplexAndABasedIntegerOrABareSumIsNoComplex() {
        // §5.6: !complex accepts complex, float and integer forms, and not based-integer.
        assertEquals(complex("3.14", "0"), COMPLEX.read("3.14"));
        assertThrows(AtomParseException.class, () -> COMPLEX.read("0xFF"));
        // Two magnitudes with no imaginary unit match neither the complex form nor a bare integer or float.
        assertThrows(AtomParseException.class, () -> COMPLEX.read("3+4"));
    }

    @Test
    void theHubsComplexAndTheTextAreReachedAndAnIntegerIsNot() throws Throwable {
        assertEquals(complex("3", "4"),
                (Complex) TextReads.bind(COMPLEX, Complex.class).invokeExact((CharSequence) "3+4i"));
        assertThrows(AtomBindException.class, () -> TextReads.bind(COMPLEX, Integer.class));
        assertEquals(String.class, TextReads.bind(COMPLEX, String.class).type().returnType());
    }

    @Test
    void aWriteIsAlwaysTheTwoPartFormWithASignBetweenAndNoExponent() {
        assertEquals("3+4i", written(COMPLEX, complex("3", "4")));
        assertEquals("3-4i", written(COMPLEX, complex("3", "-4")));
        assertEquals("-3+4i", written(COMPLEX, complex("-3", "4")));
        assertEquals("0.0001+2000000i", written(COMPLEX, complex("0.0001", "2000000")));
    }
}
