package io.ltr8.number;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.number.NumberSyntaxException.Reason;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Each typed read against the value {@link NumberForms} reads the same text's form to, narrowed exactly: equal where
 * the target holds it, and refused, for the reason and at the index stated, where it does not. Over every grammar and
 * both settings of the option, fuzzed, and at the boundaries by hand.
 */
class NumberParserTest {

    enum Target { LONG, DOUBLE, BIG_INTEGER, BIG_DECIMAL }

    /** A read's answer: its value, or the reason and index it was refused for. */
    record Outcome(Object value, Reason reason, int index) {

        static Outcome of(Object value) {
            return new Outcome(value, null, -1);
        }

        static Outcome refused(Reason reason, int index) {
            return new Outcome(null, reason, index);
        }
    }

    private static final NumberParser ALL_ON = NumberParser.builder(TestGrammars.ALL_ON).build();
    private static final NumberParser INTEGRAL = NumberParser.builder(TestGrammars.ALL_ON)
            .allowIntegralDecimals(true).build();
    private static final NumberParser JSON = NumberParser.builder(NumberGrammar.JSON).build();

    /** The answer a refusal function records, in place of an exception. */
    private static final class Recorder<T> implements NumberRefusal<T> {

        private final T sentinel;
        Reason reason;
        int index;
        CharSequence text;
        int begin;
        int end;

        Recorder(T sentinel) {
            this.sentinel = sentinel;
        }

        @Override
        public T refuse(CharSequence text, int begin, int end, Reason reason, int index) {
            this.text = text;
            this.begin = begin;
            this.end = end;
            this.reason = reason;
            this.index = index;
            return sentinel;
        }
    }

    private static final Long LONG_SENTINEL = Long.MIN_VALUE + 7;
    private static final Double DOUBLE_SENTINEL = -7.25;

    /** {@code target}'s read of {@code [begin, end)}, through a refusal function that records and does not throw. */
    static Outcome read(NumberParser parser, Target target, CharSequence text, int begin, int end) {
        Object value;
        Recorder<?> recorder;
        switch (target) {
            case LONG -> {
                Recorder<Long> r = new Recorder<>(LONG_SENTINEL);
                value = parser.parseLong(text, begin, end, r);
                recorder = r;
            }
            case DOUBLE -> {
                Recorder<Double> r = new Recorder<>(DOUBLE_SENTINEL);
                value = parser.parseDouble(text, begin, end, r);
                recorder = r;
            }
            case BIG_INTEGER -> {
                Recorder<BigInteger> r = new Recorder<>(null);
                value = parser.parseBigInteger(text, begin, end, r);
                recorder = r;
            }
            default -> {
                Recorder<BigDecimal> r = new Recorder<>(null);
                value = parser.parseBigDecimal(text, begin, end, r);
                recorder = r;
            }
        }
        if (recorder.reason == null) {
            return Outcome.of(value);
        }
        assertSame(text, recorder.text);
        assertEquals(begin, recorder.begin);
        assertEquals(end, recorder.end);
        return Outcome.refused(recorder.reason, recorder.index - begin);
    }

    /** {@code target}'s whole-text read, which throws. */
    static Outcome readThrowing(NumberParser parser, Target target, String text) {
        try {
            return Outcome.of(switch (target) {
                case LONG -> parser.parseLong(text);
                case DOUBLE -> parser.parseDouble(text);
                case BIG_INTEGER -> parser.parseBigInteger(text);
                case BIG_DECIMAL -> parser.parseBigDecimal(text);
            });
        } catch (NumberSyntaxException e) {
            return Outcome.refused(e.reason(), e.index());
        }
    }

    // ── The oracle ──────────────────────────────────────────────────────

    /**
     * What {@code target}'s read of {@code text} must answer, from its form; empty where the oracle declines to
     * compute it, an integer of more than {@link #LARGEST_EXPONENT} digits.
     */
    static Optional<Outcome> expected(NumberParser parser, Target target, String text) {
        Optional<NumberForm> form = parser.grammar().tryParse(text);
        if (form.isEmpty()) {
            NumberSyntaxException e = assertThrows(NumberSyntaxException.class, () -> parser.grammar().parse(text));
            return Optional.of(Outcome.refused(e.reason(), e.index()));
        }
        boolean negative = text.startsWith("-");
        return switch (form.get()) {
            case NumberForm.SpecialValueForm special -> Optional.of(target != Target.DOUBLE
                    ? Outcome.refused(Reason.SPECIAL_VALUE, 0)
                    : Outcome.of(special.kind() == NumberForm.SpecialValueForm.Kind.NAN ? Double.NaN
                            : negative ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY));
            case NumberForm.IntegerForm f -> Optional.of(integer(NumberForms.toBigInteger(f), target, negative));
            case NumberForm.BasedIntegerForm f -> Optional.of(integer(NumberForms.toBigInteger(f), target, negative));
            case NumberForm.FloatForm f -> decimal(parser, f, target, text, negative);
        };
    }

    /** The largest exponent the oracle multiplies out: past it, an integer costs seconds to build. */
    private static final int LARGEST_EXPONENT = 10_000;

    private static Optional<Outcome> decimal(NumberParser parser, NumberForm.FloatForm f, Target target, String text,
            boolean negative) {
        int marker = firstOf(text, ".eE");
        BigDecimal value;
        try {
            value = NumberForms.toBigDecimal(f);
        } catch (NumberFormatException scaleBeyondAnInt) {
            value = null;
        }
        if (value == null) {
            boolean zero = f.integerPart().orElse("0").replaceAll("[0_]", "").isEmpty()
                    && f.fractionDigits().orElse("0").replaceAll("[0_]", "").isEmpty();
            boolean shrinks = f.exponent().orElseThrow().sign().equals(Optional.of(NumberForm.Sign.MINUS));
            return Optional.of(switch (target) {
                case BIG_DECIMAL -> Outcome.refused(Reason.RANGE, 0);
                case DOUBLE -> zero || shrinks ? Outcome.of(negative ? -0.0 : 0.0) : Outcome.refused(Reason.RANGE, 0);
                default -> !parser.allowIntegralDecimals() ? Outcome.refused(Reason.DECIMAL, marker)
                        : zero ? integer(BigInteger.ZERO, target, negative)
                        : shrinks ? Outcome.refused(Reason.DECIMAL, marker) : Outcome.refused(Reason.RANGE, 0);
            });
        }
        if (target == Target.BIG_DECIMAL) {
            return Optional.of(Outcome.of(value));
        }
        if (target == Target.DOUBLE) {
            return Optional.of(dbl(value.doubleValue(), negative));
        }
        if (!parser.allowIntegralDecimals()
                || value.signum() != 0 && value.stripTrailingZeros().scale() > 0) {
            return Optional.of(Outcome.refused(Reason.DECIMAL, marker));
        }
        if (value.signum() != 0 && value.precision() - value.scale() > LARGEST_EXPONENT) {
            return target == Target.LONG ? Optional.of(Outcome.refused(Reason.RANGE, 0)) : Optional.empty();
        }
        return Optional.of(integer(value.toBigIntegerExact(), target, negative));
    }

    private static Outcome integer(BigInteger value, Target target, boolean negative) {
        return switch (target) {
            case LONG -> value.bitLength() < Long.SIZE ? Outcome.of(value.longValue())
                    : Outcome.refused(Reason.RANGE, 0);
            case BIG_INTEGER -> Outcome.of(value);
            case BIG_DECIMAL -> Outcome.of(new BigDecimal(value));
            case DOUBLE -> dbl(new BigDecimal(value).doubleValue(), negative);
        };
    }

    /** A {@code double} keeps the sign written on a zero, which the exact value has lost. */
    private static Outcome dbl(double value, boolean negative) {
        if (Double.isInfinite(value)) {
            return Outcome.refused(Reason.RANGE, 0);
        }
        return Outcome.of(value == 0 ? (negative ? -0.0 : 0.0) : value);
    }

    private static int firstOf(String text, String characters) {
        for (int i = 0; i < text.length(); i++) {
            if (characters.indexOf(text.charAt(i)) >= 0) {
                return i;
            }
        }
        return -1;
    }

    private static void assertReads(NumberParser parser, String text) {
        for (Target target : Target.values()) {
            Optional<Outcome> expected = expected(parser, target, text);
            if (expected.isEmpty()) {
                continue;
            }
            String context = target + " \"" + text + "\" under " + TestGrammars.describe(parser.grammar())
                    + ", integral decimals " + parser.allowIntegralDecimals();
            for (Placements at : Placements.of(text)) {
                if (at.measuresIndex()) {
                    assertEquals(expected.get(), read(parser, target, at.sequence(), at.begin(), at.end()),
                            () -> context + " over a " + at.name());
                }
            }
        }
    }

    // ── Fuzzed, over every grammar ──────────────────────────────────────

    /** Texts near a number, and texts that are numbers with every kind of value, a long's edges among them. */
    private static List<String> fuzzed(int count) {
        Random random = new Random(20261210L);
        List<String> texts = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            texts.add(NumberFragments.fuzz(random));
            texts.add(numeral(random));
        }
        return texts;
    }

    private static String numeral(Random random) {
        StringBuilder text = new StringBuilder();
        switch (random.nextInt(3)) {
            case 0 -> text.append('-');
            case 1 -> text.append('+');
            default -> {
            }
        }
        if (random.nextInt(6) == 0) {
            String[] prefixes = {"0x", "0o", "0b"};
            String[] alphabets = {"0123456789abcdefABCDEF", "01234567", "01"};
            int which = random.nextInt(3);
            text.append(prefixes[which]);
            appendDigits(text, random, alphabets[which], 1 + random.nextInt(which == 2 ? 70 : 24));
            return text.toString();
        }
        int integerDigits = random.nextInt(4) == 0 ? 0 : 1 + random.nextInt(random.nextBoolean() ? 21 : 400);
        if (integerDigits > 0) {
            text.append((char) ('1' + random.nextInt(9)));
            appendDigits(text, random, "0123456789", integerDigits - 1);
        }
        if (integerDigits == 0 || random.nextInt(3) == 0) {
            text.append('.');
            appendDigits(text, random, "0123456789", 1 + random.nextInt(25));
        }
        if (random.nextInt(3) == 0) {
            text.append(random.nextBoolean() ? 'e' : 'E').append(random.nextBoolean() ? "-" : "");
            text.append(1 + random.nextInt(random.nextInt(8) == 0 ? 400 : 30));
        }
        return text.toString();
    }

    private static void appendDigits(StringBuilder text, Random random, String alphabet, int count) {
        for (int i = 0; i < count; i++) {
            if (i > 0 && random.nextInt(12) == 0) {
                text.append('_');
            }
            text.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
    }

    @Test
    void everyReadAgreesWithTheFormsValueUnderEveryGrammar() {
        List<String> texts = fuzzed(2_000);
        for (NumberGrammar grammar : TestGrammars.all()) {
            NumberParser strict = NumberParser.builder(grammar).build();
            NumberParser integral = NumberParser.builder(grammar).allowIntegralDecimals(true).build();
            for (String text : texts) {
                assertReads(strict, text);
                assertReads(integral, text);
            }
        }
    }

    /** With every switch on, so that most of a long run of texts are numbers. */
    @Test
    void everyReadAgreesWithTheFormsValueOverManyNumbers() {
        for (String text : fuzzed(40_000)) {
            assertReads(ALL_ON, text);
            assertReads(INTEGRAL, text);
        }
    }

    // ── Against the JDK's own reads ─────────────────────────────────────

    @Test
    void aLongReadsAsLongParseLongReadsIt() {
        Random random = new Random(20261210L);
        for (int i = 0; i < 100_000; i++) {
            long value = switch (i % 3) {
                case 0 -> random.nextLong();
                case 1 -> random.nextInt();
                default -> random.nextLong() >> random.nextInt(64);
            };
            String text = Long.toString(value);
            assertEquals(Long.parseLong(text), JSON.parseLong(text), text);
            assertEquals(BigInteger.valueOf(value), JSON.parseBigInteger(text), text);
            assertEquals(new BigDecimal(text), JSON.parseBigDecimal(text), text);
        }
    }

    @Test
    void aDoubleReadsAsDoubleParseDoubleReadsIt() {
        Random random = new Random(20261210L);
        for (int i = 0; i < 100_000; i++) {
            double value = i % 2 == 0 ? Double.longBitsToDouble(random.nextLong()) : random.nextGaussian() * 1e6;
            if (!Double.isFinite(value)) {
                continue;
            }
            String text = Double.toString(value);
            assertEquals(Double.doubleToRawLongBits(value), Double.doubleToRawLongBits(JSON.parseDouble(text)), text);
            assertEquals(new BigDecimal(text), JSON.parseBigDecimal(text), text);
        }
    }

    // ── The boundaries, by hand ─────────────────────────────────────────

    @Test
    void aLongReadRefusesWhatALongDoesNotHold() {
        assertEquals(Long.MAX_VALUE, ALL_ON.parseLong("9223372036854775807"));
        assertEquals(Long.MIN_VALUE, ALL_ON.parseLong("-9223372036854775808"));
        assertRefused(ALL_ON, Target.LONG, "9223372036854775808", Reason.RANGE, 0);
        assertRefused(ALL_ON, Target.LONG, "-9223372036854775809", Reason.RANGE, 0);
        assertRefused(ALL_ON, Target.LONG, "100000000000000000000000000000", Reason.RANGE, 0);
        assertEquals(Long.MAX_VALUE, ALL_ON.parseLong("+9_223_372_036_854_775_807"));
        assertEquals(0L, ALL_ON.parseLong("-0"));
    }

    @Test
    void aRadixAndSeparatorsReadToTheirValue() {
        assertEquals(255L, ALL_ON.parseLong("0xFF"));
        assertEquals(255L, ALL_ON.parseLong("0xf_f"));
        assertEquals(15L, ALL_ON.parseLong("0o17"));
        assertEquals(-5L, ALL_ON.parseLong("-0b101"));
        assertEquals(1_000_000L, ALL_ON.parseLong("1_000_000"));
        assertEquals(Long.MAX_VALUE, ALL_ON.parseLong("0x7fff_ffff_ffff_ffff"));
        assertEquals(Long.MIN_VALUE, ALL_ON.parseLong("-0x8000000000000000"));
        assertRefused(ALL_ON, Target.LONG, "0x8000000000000000", Reason.RANGE, 0);
        assertRefused(ALL_ON, Target.LONG, "0xFFFFFFFFFFFFFFFFe", Reason.RANGE, 0);
        assertEquals(Long.MAX_VALUE, ALL_ON.parseLong("0b" + "1".repeat(63)));
        assertRefused(ALL_ON, Target.LONG, "0b1" + "0".repeat(63), Reason.RANGE, 0);
        assertEquals(Long.MAX_VALUE, ALL_ON.parseLong("0o777777777777777777777"));
        assertRefused(ALL_ON, Target.LONG, "0o1000000000000000000000", Reason.RANGE, 0);
        assertEquals(new BigInteger("ffffffffffffffffff", 16), ALL_ON.parseBigInteger("0xFFFF_FFFF_FFFF_FFFF_FF"));
        assertEquals(new BigDecimal("255"), ALL_ON.parseBigDecimal("0xFF"));
        assertEquals(1.8446744073709552E19, ALL_ON.parseDouble("0xFFFFFFFFFFFFFFFF"));
        assertEquals(255.0, ALL_ON.parseDouble("0xFF"));
        assertEquals(-0.0, ALL_ON.parseDouble("-0x0"));
        assertEquals(1000.5, ALL_ON.parseDouble("1_000.5"));
    }

    @Test
    void aDoubleReadRefusesOnlyWhatRoundsToAnInfinity() {
        assertEquals(1e308, ALL_ON.parseDouble("1e308"));
        assertRefused(ALL_ON, Target.DOUBLE, "1e309", Reason.RANGE, 0);
        assertRefused(ALL_ON, Target.DOUBLE, "-1e309", Reason.RANGE, 0);
        assertEquals(Double.MAX_VALUE, ALL_ON.parseDouble("1.7976931348623157e308"));
        assertEquals(Double.MAX_VALUE, ALL_ON.parseDouble("1.7976931348623158e308"));
        assertRefused(ALL_ON, Target.DOUBLE, "1.7976931348623159e308", Reason.RANGE, 0);
        assertRefused(ALL_ON, Target.DOUBLE, "1" + "0".repeat(400), Reason.RANGE, 0);
        assertEquals(Double.MIN_VALUE, ALL_ON.parseDouble("4.9e-324"));
        assertEquals(0.0, ALL_ON.parseDouble("2e-324"));
        assertEquals(-0.0, ALL_ON.parseDouble("-2e-324"));
        assertEquals(0.0, ALL_ON.parseDouble("1e-99999999999"));
        assertEquals(2.2250738585072014E-308, ALL_ON.parseDouble("2.2250738585072014e-308"));
        assertEquals(-0.0, ALL_ON.parseDouble("-0"));
        assertEquals(-0.0, ALL_ON.parseDouble("-0.0"));
        assertEquals(0.0, ALL_ON.parseDouble("0"));
        assertEquals(0.0, ALL_ON.parseDouble("0." + "0".repeat(399) + "1"));
        assertEquals(1e-300, ALL_ON.parseDouble("0." + "0".repeat(299) + "1"));
        assertEquals(Double.NaN, ALL_ON.parseDouble(".nan"));
        assertEquals(Double.POSITIVE_INFINITY, ALL_ON.parseDouble("+.inf"));
        assertEquals(Double.NEGATIVE_INFINITY, ALL_ON.parseDouble("-.infinity"));
    }

    @Test
    void aSpecialValueIsRefusedByATargetWithNone() {
        for (Target target : List.of(Target.LONG, Target.BIG_INTEGER, Target.BIG_DECIMAL)) {
            assertRefused(ALL_ON, target, ".nan", Reason.SPECIAL_VALUE, 0);
            assertRefused(ALL_ON, target, "-.inf", Reason.SPECIAL_VALUE, 0);
        }
        assertRefused(JSON, Target.DOUBLE, ".nan", Reason.CHARACTER, 0);
    }

    @Test
    void aDecimalIsNoIntegerUnlessAllowedAndIntegral() {
        for (Target target : List.of(Target.LONG, Target.BIG_INTEGER)) {
            assertRefused(ALL_ON, target, "1.0", Reason.DECIMAL, 1);
            assertRefused(ALL_ON, target, "1e3", Reason.DECIMAL, 1);
            assertRefused(ALL_ON, target, "-.5", Reason.DECIMAL, 1);
            assertRefused(INTEGRAL, target, "1.5", Reason.DECIMAL, 1);
            assertRefused(INTEGRAL, target, "1e-1", Reason.DECIMAL, 1);
            assertRefused(INTEGRAL, target, "1e-99999999999", Reason.DECIMAL, 1);
            assertRefused(INTEGRAL, target, "1.000_000_1e6", Reason.DECIMAL, 1);
        }
        assertEquals(1L, INTEGRAL.parseLong("1.0"));
        assertEquals(1000L, INTEGRAL.parseLong("1e3"));
        assertEquals(1L, INTEGRAL.parseLong("100e-2"));
        assertEquals(0L, INTEGRAL.parseLong("-0.0e-99999999999"));
        assertEquals(1_000_000_1L, INTEGRAL.parseLong("1.000_000_1e7"));
        assertEquals(Long.MIN_VALUE, INTEGRAL.parseLong("-9.223372036854775808e18"));
        assertRefused(INTEGRAL, Target.LONG, "9.223372036854775808e18", Reason.RANGE, 0);
        assertRefused(INTEGRAL, Target.LONG, "1e19", Reason.RANGE, 0);
        assertRefused(INTEGRAL, Target.LONG, "1e99999999999", Reason.RANGE, 0);
        assertEquals(BigInteger.TEN.pow(40), INTEGRAL.parseBigInteger("1e40"));
        assertEquals(BigInteger.TEN.pow(40).negate(), INTEGRAL.parseBigInteger("-0.0001e44"));
        assertRefused(INTEGRAL, Target.BIG_INTEGER, "1e99999999999", Reason.RANGE, 0);
    }

    @Test
    void aBigDecimalKeepsItsScaleAndRefusesOneBeyondAnInt() {
        assertEquals(new BigDecimal("1.50"), ALL_ON.parseBigDecimal("1.50"));
        assertEquals(new BigDecimal("1E+3"), ALL_ON.parseBigDecimal("1e3"));
        assertEquals(new BigDecimal("0.5"), ALL_ON.parseBigDecimal(".5"));
        assertEquals(new BigDecimal("1E+2147483648"), ALL_ON.parseBigDecimal("1e2147483648"));
        assertRefused(ALL_ON, Target.BIG_DECIMAL, "1e2147483649", Reason.RANGE, 0);
        assertRefused(ALL_ON, Target.BIG_DECIMAL, "0e9999999999", Reason.RANGE, 0);
        assertEquals(new BigDecimal("123456789012345678901234567890"),
                ALL_ON.parseBigDecimal("123_456_789_012_345_678_901_234_567_890"));
    }

    @Test
    void aTextNoNumberIsRefusedWhereTheGrammarRefusesIt() {
        assertRefused(JSON, Target.LONG, "", Reason.END, 0);
        assertRefused(JSON, Target.LONG, "-", Reason.END, 1);
        assertRefused(JSON, Target.DOUBLE, "1e+", Reason.END, 3);
        assertRefused(JSON, Target.LONG, "+1", Reason.CHARACTER, 0);
        assertRefused(JSON, Target.LONG, "01", Reason.CHARACTER, 1);
        assertRefused(JSON, Target.LONG, "1_000", Reason.CHARACTER, 1);
        assertRefused(ALL_ON, Target.LONG, "1__0", Reason.CHARACTER, 2);
        assertRefused(ALL_ON, Target.LONG, "1ex", Reason.CHARACTER, 2);
        assertRefused(ALL_ON, Target.LONG, "0x", Reason.END, 2);
        assertRefused(ALL_ON, Target.DOUBLE, ".infinit", Reason.END, 8);
        assertRefused(ALL_ON, Target.DOUBLE, "+.nan", Reason.CHARACTER, 2);
    }

    /** The refusal function receives the caller's sequence and range, and its index is into that sequence. */
    @Test
    void aRefusalIsAnsweredByTheCallersFunctionInTheCallersCoordinates() {
        String buffer = "[12, 1.5, 9223372036854775808]";
        Recorder<Long> recorder = new Recorder<>(LONG_SENTINEL);
        assertEquals(12L, ALL_ON.parseLong(buffer, 1, 3, recorder));
        assertEquals(LONG_SENTINEL, ALL_ON.parseLong(buffer, 5, 8, recorder));
        assertEquals(Reason.DECIMAL, recorder.reason);
        assertEquals(6, recorder.index);
        assertSame(buffer, recorder.text);
        assertEquals(5, recorder.begin);
        assertEquals(8, recorder.end);
        assertEquals(LONG_SENTINEL, ALL_ON.parseLong(buffer, 10, 29, recorder));
        assertEquals(Reason.RANGE, recorder.reason);
        assertEquals(10, recorder.index);
        NumberSyntaxException e = assertThrows(NumberSyntaxException.class,
                () -> ALL_ON.parseLong(buffer, 5, 8, NumberRefusal.throwing()));
        assertEquals(Reason.DECIMAL, e.reason());
        assertEquals(6, e.index());
        assertEquals("\"1.5\" is written as a decimal, at index 6, where an integer is read", e.getMessage());
        assertThrows(IndexOutOfBoundsException.class, () -> ALL_ON.parseLong(buffer, 5, 40, recorder));
        assertThrows(NullPointerException.class, () -> ALL_ON.parseLong(buffer, 1, 3, null));
    }

    private static void assertRefused(NumberParser parser, Target target, String text, Reason reason, int index) {
        assertEquals(Outcome.refused(reason, index), readThrowing(parser, target, text), () -> target + " " + text);
        assertEquals(Outcome.refused(reason, index), read(parser, target, text, 0, text.length()),
                () -> target + " " + text);
    }
}
