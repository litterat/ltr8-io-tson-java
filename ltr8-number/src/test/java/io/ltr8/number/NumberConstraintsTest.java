package io.ltr8.number;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.number.NumberConstraintException.Constraint;
import io.ltr8.number.NumberParserTest.Outcome;
import io.ltr8.number.NumberParserTest.Target;
import io.ltr8.number.NumberSyntaxException.Reason;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * A parser's bounds and {@code multipleOf} against an oracle of {@link BigDecimal} arithmetic on the exact value
 * {@link NumberForms} reads the same text's form to: every read of a text the target holds is refused with the first
 * constraint that value breaks, whatever the target, and otherwise answers what the same read answers with no
 * constraint. Fuzzed across the four reads, both forms of each, and at the boundaries by hand.
 */
class NumberConstraintsTest {

    /** A read's answer: its value, the reason and index of a refusal of the text, or the constraint it breaks. */
    record Verdict(Object value, Reason reason, int index, Constraint constraint) {

        static Verdict of(Object value) {
            return new Verdict(value, null, -1, null);
        }

        static Verdict refused(Reason reason, int index) {
            return new Verdict(null, reason, index, null);
        }

        static Verdict broken(Constraint constraint) {
            return new Verdict(null, null, -1, constraint);
        }
    }

    /** The options of a parser, each null where unset. */
    record Options(BigDecimal min, BigDecimal exclusiveMin, BigDecimal max, BigDecimal exclusiveMax,
            BigDecimal multipleOf) {

        static Options of(String min, String exclusiveMin, String max, String exclusiveMax, String multipleOf) {
            return new Options(decimal(min), decimal(exclusiveMin), decimal(max), decimal(exclusiveMax),
                    decimal(multipleOf));
        }

        private static BigDecimal decimal(String text) {
            return text == null ? null : new BigDecimal(text);
        }

        NumberParser parser(NumberGrammar grammar, boolean integralDecimals) {
            NumberParser.Builder builder = NumberParser.builder(grammar).allowIntegralDecimals(integralDecimals);
            if (min != null) {
                builder.min(min);
            }
            if (exclusiveMin != null) {
                builder.exclusiveMin(exclusiveMin);
            }
            if (max != null) {
                builder.max(max);
            }
            if (exclusiveMax != null) {
                builder.exclusiveMax(exclusiveMax);
            }
            if (multipleOf != null) {
                builder.multipleOf(multipleOf);
            }
            return builder.build();
        }

        /** The first constraint {@code value} breaks, by {@link BigDecimal} arithmetic, or null. */
        Constraint broken(BigDecimal value) {
            if (min != null && value.compareTo(min) < 0) {
                return Constraint.MIN;
            }
            if (exclusiveMin != null && value.compareTo(exclusiveMin) <= 0) {
                return Constraint.EXCLUSIVE_MIN;
            }
            if (max != null && value.compareTo(max) > 0) {
                return Constraint.MAX;
            }
            if (exclusiveMax != null && value.compareTo(exclusiveMax) >= 0) {
                return Constraint.EXCLUSIVE_MAX;
            }
            if (multipleOf != null && value.remainder(multipleOf).signum() != 0) {
                return Constraint.MULTIPLE_OF;
            }
            return null;
        }

        /** The same for a special value: NaN is within no bound, an infinity beyond every bound on its side. */
        Constraint broken(double special) {
            boolean nan = Double.isNaN(special);
            if (min != null && (nan || special < 0)) {
                return Constraint.MIN;
            }
            if (exclusiveMin != null && (nan || special < 0)) {
                return Constraint.EXCLUSIVE_MIN;
            }
            if (max != null && (nan || special > 0)) {
                return Constraint.MAX;
            }
            if (exclusiveMax != null && (nan || special > 0)) {
                return Constraint.EXCLUSIVE_MAX;
            }
            return multipleOf != null ? Constraint.MULTIPLE_OF : null;
        }
    }

    private static final List<Options> OPTIONS = List.of(
            Options.of("0", null, null, null, null),
            Options.of(null, "0", null, null, null),
            Options.of(null, null, "100", null, null),
            Options.of(null, null, null, "-1.5", null),
            Options.of("-9223372036854775808", null, "9223372036854775807", null, null),
            Options.of(null, "-9223372036854775808", null, "9223372036854775807", null),
            Options.of("1e30", null, null, null, null),
            Options.of(null, null, "-1e30", null, null),
            Options.of("-0.5", null, "0.5", null, null),
            Options.of(null, "1e-300", "1e300", null, null),
            Options.of(null, null, null, null, "0.1"),
            Options.of(null, null, null, null, "3"),
            Options.of(null, null, null, null, "1e3"),
            Options.of(null, null, null, null, "7e-3"),
            Options.of("-10", null, null, "1e25", "0.25"),
            Options.of(null, null, null, null, "18446744073709551616"));

    /** The answer of {@code target}'s read under {@code options}, from the oracle; empty where it declines. */
    private static Optional<Verdict> expected(Options options, NumberParser parser, Target target, String text) {
        Optional<Outcome> unconstrained = NumberParserTest.expected(parser, target, text);
        if (unconstrained.isEmpty()) {
            return Optional.empty();
        }
        Outcome outcome = unconstrained.get();
        if (outcome.reason() != null) {
            return Optional.of(Verdict.refused(outcome.reason(), outcome.index()));
        }
        Constraint broken;
        switch (parser.grammar().parse(text)) {
            case NumberForm.SpecialValueForm special -> broken = options.broken((Double) outcome.value());
            case NumberForm.FloatForm form -> {
                BigDecimal value;
                try {
                    value = NumberForms.toBigDecimal(form);
                } catch (NumberFormatException scaleBeyondAnInt) {
                    return Optional.empty();
                }
                broken = options.broken(value);
            }
            case NumberForm form -> broken = options.broken(new BigDecimal(NumberForms.toBigInteger(form)));
        }
        return Optional.of(broken != null ? Verdict.broken(broken) : Verdict.of(outcome.value()));
    }

    /** The answer a refusal function records, of either kind, in place of an exception. */
    private static final class Recorder<T> implements NumberRefusal<T> {

        private final CharSequence text;
        private final int begin;
        private final int end;
        private final T sentinel;
        Verdict verdict;

        Recorder(CharSequence text, int begin, int end, T sentinel) {
            this.text = text;
            this.begin = begin;
            this.end = end;
            this.sentinel = sentinel;
        }

        @Override
        public T syntax(CharSequence text, int begin, int end, Reason reason, int index) {
            assertRange(text, begin, end);
            verdict = Verdict.refused(reason, index - begin);
            return sentinel;
        }

        @Override
        public T constraint(CharSequence text, int begin, int end, Constraint constraint) {
            assertRange(text, begin, end);
            verdict = Verdict.broken(constraint);
            return sentinel;
        }

        private void assertRange(CharSequence text, int begin, int end) {
            assertSame(this.text, text);
            assertEquals(this.begin, begin);
            assertEquals(this.end, end);
        }
    }

    /** {@code target}'s ranged read, through a refusal function that records and does not throw. */
    static Verdict read(NumberParser parser, Target target, CharSequence text, int begin, int end) {
        Object value;
        Recorder<?> recorder;
        switch (target) {
            case LONG -> {
                Recorder<Long> r = new Recorder<>(text, begin, end, 7L);
                value = parser.parseLong(text, begin, end, r);
                recorder = r;
            }
            case DOUBLE -> {
                Recorder<Double> r = new Recorder<>(text, begin, end, 7.0);
                value = parser.parseDouble(text, begin, end, r);
                recorder = r;
            }
            case BIG_INTEGER -> {
                Recorder<BigInteger> r = new Recorder<>(text, begin, end, null);
                value = parser.parseBigInteger(text, begin, end, r);
                recorder = r;
            }
            default -> {
                Recorder<BigDecimal> r = new Recorder<>(text, begin, end, null);
                value = parser.parseBigDecimal(text, begin, end, r);
                recorder = r;
            }
        }
        return recorder.verdict != null ? recorder.verdict : Verdict.of(value);
    }

    /** {@code target}'s whole-text read, which throws. */
    static Verdict readThrowing(NumberParser parser, Target target, String text) {
        try {
            return Verdict.of(switch (target) {
                case LONG -> parser.parseLong(text);
                case DOUBLE -> parser.parseDouble(text);
                case BIG_INTEGER -> parser.parseBigInteger(text);
                case BIG_DECIMAL -> parser.parseBigDecimal(text);
            });
        } catch (NumberSyntaxException e) {
            return Verdict.refused(e.reason(), e.index());
        } catch (NumberConstraintException e) {
            return Verdict.broken(e.constraint());
        }
    }

    // ── Fuzzed, against the oracle ──────────────────────────────────────

    @Test
    void everyReadJudgesTheExactValueTheTextWrites() {
        List<String> texts = NumberParserTest.fuzzed(4_000);
        for (NumberGrammar grammar : List.of(TestGrammars.ALL_ON, NumberGrammar.JSON)) {
            for (Options options : OPTIONS) {
                int[] admittedAndBroken = new int[2];
                for (boolean integral : new boolean[] {false, true}) {
                    NumberParser parser = options.parser(grammar, integral);
                    for (String text : texts) {
                        assertJudges(options, parser, text, admittedAndBroken);
                    }
                }
                assertTrue(admittedAndBroken[0] > 10 && admittedAndBroken[1] > 10,
                        () -> options + " admitted " + admittedAndBroken[0] + " and broke " + admittedAndBroken[1]);
            }
        }
    }

    /**
     * Texts that round to a bound's own {@code double}, on either side of the bound and on it, where a {@code double}
     * comparison cannot tell and the text's exact value settles the verdict.
     */
    @Test
    void aTextRoundingToABoundsDoubleIsJudgedOnItsExactValue() {
        Random random = new Random(20261210L);
        int[] admittedAndBroken = new int[2];
        for (int i = 0; i < 3_000; i++) {
            double x = i % 2 == 0 ? Double.longBitsToDouble(random.nextLong()) : random.nextGaussian() * 1e3;
            if (!Double.isFinite(x)) {
                continue;
            }
            BigDecimal bound = new BigDecimal(Double.toString(x));
            BigDecimal nudge = BigDecimal.ONE.movePointLeft(bound.scale() + 25);
            List<String> texts = List.of(bound.toString(), new BigDecimal(x).toString(), bound.add(nudge).toString(),
                    bound.subtract(nudge).toString());
            for (Options options : List.of(new Options(bound, null, null, null, null),
                    new Options(null, bound, null, null, null), new Options(null, null, bound, null, null),
                    new Options(null, null, null, bound, null))) {
                NumberParser parser = options.parser(NumberGrammar.JSON, false);
                for (String text : texts) {
                    assertJudges(options, parser, text, admittedAndBroken);
                }
            }
        }
        assertTrue(admittedAndBroken[0] > 1_000 && admittedAndBroken[1] > 1_000);
    }

    private static void assertJudges(Options options, NumberParser parser, String text, int[] admittedAndBroken) {
        String buffer = "[" + text + "]";
        for (Target target : Target.values()) {
            Optional<Verdict> expected = expected(options, parser, target, text);
            if (expected.isEmpty()) {
                continue;
            }
            String context = target + " \"" + text + "\" under " + options + ", integral decimals "
                    + parser.allowIntegralDecimals();
            assertEquals(expected.get(), read(parser, target, buffer, 1, buffer.length() - 1), context);
            assertEquals(expected.get(), readThrowing(parser, target, text), () -> context + ", throwing");
            if (expected.get().constraint() != null) {
                admittedAndBroken[1]++;
            } else if (expected.get().reason() == null) {
                admittedAndBroken[0]++;
            }
        }
    }

    // ── The boundaries, by hand ─────────────────────────────────────────

    private static NumberParser.Builder strict() {
        return NumberParser.builder(TestGrammars.ALL_ON);
    }

    private static NumberParser.Builder all() {
        return NumberParser.builder(TestGrammars.ALL_ON).allowIntegralDecimals(true);
    }

    private static BigDecimal d(String text) {
        return new BigDecimal(text);
    }

    /** Every read of {@code text} under {@code parser} breaks {@code constraint}, by both forms. */
    private static void assertBroken(NumberParser parser, String text, Constraint constraint, Target... targets) {
        for (Target target : targets.length == 0 ? Target.values() : targets) {
            assertEquals(Verdict.broken(constraint), readThrowing(parser, target, text), () -> target + " " + text);
            assertEquals(Verdict.broken(constraint), read(parser, target, text, 0, text.length()),
                    () -> target + " " + text);
        }
    }

    /** Every read of {@code text} under {@code parser} admits it. */
    private static void assertAdmitted(NumberParser parser, String text, Target... targets) {
        for (Target target : targets.length == 0 ? Target.values() : targets) {
            Verdict verdict = readThrowing(parser, target, text);
            assertEquals(null, verdict.constraint(), () -> target + " " + text);
            assertEquals(null, verdict.reason(), () -> target + " " + text);
            assertEquals(verdict, read(parser, target, text, 0, text.length()), () -> target + " " + text);
        }
    }

    @Test
    void aBoundEqualToTheValueAdmitsItInclusiveAndRefusesItExclusive() {
        for (String text : List.of("5", "5.0", "50e-1", "0x5", "+5", "5_0e-1")) {
            assertAdmitted(all().min(d("5")).build(), text);
            assertAdmitted(all().max(d("5.000")).build(), text);
            assertBroken(all().exclusiveMin(d("5")).build(), text, Constraint.EXCLUSIVE_MIN);
            assertBroken(all().exclusiveMax(d("5e0")).build(), text, Constraint.EXCLUSIVE_MAX);
        }
    }

    @Test
    void aLongsEdgesAreBoundsLikeAnyOther() {
        String least = "-9223372036854775808";
        String greatest = "9223372036854775807";
        NumberParser inclusive = all().min(d(least)).max(d(greatest)).build();
        assertEquals(Long.MIN_VALUE, inclusive.parseLong(least));
        assertEquals(Long.MAX_VALUE, inclusive.parseLong(greatest));
        assertBroken(inclusive, "-9223372036854775809", Constraint.MIN, Target.BIG_INTEGER, Target.BIG_DECIMAL);
        assertBroken(inclusive, "9223372036854775808", Constraint.MAX, Target.BIG_INTEGER, Target.BIG_DECIMAL);
        NumberParser exclusive = all().exclusiveMin(d(least)).exclusiveMax(d(greatest)).build();
        assertBroken(exclusive, least, Constraint.EXCLUSIVE_MIN);
        assertBroken(exclusive, greatest, Constraint.EXCLUSIVE_MAX);
        assertEquals(Long.MIN_VALUE + 1, exclusive.parseLong("-9223372036854775807"));
        assertEquals(Long.MAX_VALUE - 1, exclusive.parseLong("9223372036854775806"));
    }

    @Test
    void aBoundOutsideTheTargetsRangeRefusesEveryValueOrNone() {
        NumberParser above = all().min(d("1e30")).build();
        assertBroken(above, "9223372036854775807", Constraint.MIN);
        assertBroken(above, "1", Constraint.MIN);
        assertAdmitted(above, "1e30", Target.DOUBLE, Target.BIG_INTEGER, Target.BIG_DECIMAL);
        NumberParser below = all().max(d("-1e30")).build();
        assertBroken(below, "-9223372036854775808", Constraint.MAX);
        NumberParser wide = all().min(d("-1e30")).max(d("1e30")).build();
        assertAdmitted(wide, "-9223372036854775808");
        assertAdmitted(wide, "9223372036854775807");
        NumberParser pastDoubles = all().max(d("1e400")).build();
        assertAdmitted(pastDoubles, "1e308", Target.DOUBLE, Target.BIG_INTEGER, Target.BIG_DECIMAL);
        assertAdmitted(pastDoubles, "1e399", Target.BIG_DECIMAL);
        assertBroken(pastDoubles, "1e401", Constraint.MAX, Target.BIG_DECIMAL);
        assertBroken(pastDoubles, ".inf", Constraint.MAX, Target.DOUBLE);
        assertBroken(all().min(d("1e400")).build(), "1e308", Constraint.MIN, Target.DOUBLE, Target.BIG_INTEGER,
                Target.BIG_DECIMAL);
        assertBroken(all().min(d("-1e400")).build(), "-.inf", Constraint.MIN, Target.DOUBLE);
        NumberParser fraction = all().min(d("0.2")).max(d("0.8")).build();
        assertBroken(fraction, "0", Constraint.MIN);
        assertBroken(fraction, "1", Constraint.MAX);
        assertAdmitted(fraction, "0.5", Target.DOUBLE, Target.BIG_DECIMAL);
    }

    @Test
    void negativeZeroIsZero() {
        NumberParser exclusive = all().exclusiveMax(d("0")).build();
        NumberParser inclusive = all().min(d("0")).build();
        for (String text : List.of("-0", "-0.0", "-0e5", "-0x0")) {
            assertBroken(exclusive, text, Constraint.EXCLUSIVE_MAX);
            assertAdmitted(inclusive, text);
        }
        assertEquals(-0.0, inclusive.parseDouble("-0.0"));
        assertBroken(all().exclusiveMin(d("0")).build(), "-0", Constraint.EXCLUSIVE_MIN);
    }

    @Test
    void multipleOfIsExactOnTheDecimalWritten() {
        NumberParser tenth = all().multipleOf(d("0.1")).build();
        assertAdmitted(tenth, "0.3", Target.DOUBLE, Target.BIG_DECIMAL);
        assertEquals(0.3, tenth.parseDouble("0.3"));
        assertAdmitted(tenth, "3");
        assertAdmitted(tenth, "-123.4", Target.DOUBLE, Target.BIG_DECIMAL);
        assertBroken(tenth, "0.35", Constraint.MULTIPLE_OF, Target.DOUBLE, Target.BIG_DECIMAL);
        assertBroken(tenth, "0.30000000000000004", Constraint.MULTIPLE_OF, Target.DOUBLE, Target.BIG_DECIMAL);
        assertBroken(tenth, "1e-400", Constraint.MULTIPLE_OF, Target.DOUBLE, Target.BIG_DECIMAL);
        assertAdmitted(tenth, "1e400", Target.BIG_INTEGER, Target.BIG_DECIMAL);
        NumberParser quarter = all().multipleOf(d("0.25")).build();
        assertAdmitted(quarter, "0.75", Target.DOUBLE, Target.BIG_DECIMAL);
        assertAdmitted(quarter, "-3");
        assertBroken(quarter, "0.7", Constraint.MULTIPLE_OF, Target.DOUBLE, Target.BIG_DECIMAL);
        NumberParser twoAndAHalf = all().multipleOf(d("2.5")).build();
        assertAdmitted(twoAndAHalf, "5");
        assertBroken(twoAndAHalf, "6", Constraint.MULTIPLE_OF);
        NumberParser three = all().multipleOf(d("3")).build();
        assertAdmitted(three, "-9");
        assertAdmitted(three, "0x1b");
        assertAdmitted(three, "9223372036854775806");
        assertBroken(three, "10", Constraint.MULTIPLE_OF);
        assertBroken(three, "9223372036854775807", Constraint.MULTIPLE_OF);
        NumberParser pastLongs = all().multipleOf(d("9223372036854775808")).build();
        assertAdmitted(pastLongs, "0");
        assertAdmitted(pastLongs, "-9223372036854775808");
        assertBroken(pastLongs, "9223372036854775807", Constraint.MULTIPLE_OF);
        NumberParser thousand = all().multipleOf(d("1e3")).build();
        assertAdmitted(thousand, "5000");
        assertAdmitted(thousand, "5e3");
        assertBroken(thousand, "500", Constraint.MULTIPLE_OF);
    }

    @Test
    void aSpecialValueLiesWithinNoBoundAndIsNoMultiple() {
        assertBroken(all().min(d("0")).build(), ".nan", Constraint.MIN, Target.DOUBLE);
        assertBroken(all().max(d("0")).build(), ".nan", Constraint.MAX, Target.DOUBLE);
        assertBroken(all().multipleOf(d("1")).build(), ".nan", Constraint.MULTIPLE_OF, Target.DOUBLE);
        assertEquals(Double.POSITIVE_INFINITY, all().min(d("0")).build().parseDouble("+.inf"));
        assertBroken(all().max(d("1e300")).build(), ".inf", Constraint.MAX, Target.DOUBLE);
        assertEquals(Double.NEGATIVE_INFINITY, all().max(d("0")).build().parseDouble("-.infinity"));
        assertBroken(all().exclusiveMin(d("0")).build(), "-.inf", Constraint.EXCLUSIVE_MIN, Target.DOUBLE);
        assertBroken(all().multipleOf(d("1")).build(), "-.inf", Constraint.MULTIPLE_OF, Target.DOUBLE);
        assertEquals(Verdict.refused(Reason.SPECIAL_VALUE, 0), readThrowing(all().min(d("0")).build(),
                Target.LONG, ".nan"));
    }

    /** The text's exact value is judged, not the {@code double} it rounds to, which may lie on the bound. */
    @Test
    void aDoubleReadIsJudgedOnTheTextNotOnItsRounding() {
        NumberParser tenth = all().max(d("0.1")).build();
        assertEquals(0.1, tenth.parseDouble("0.1"));
        assertBroken(tenth, "0.10000000000000001", Constraint.MAX, Target.DOUBLE);
        assertEquals(0.09999999999999999, tenth.parseDouble("0.09999999999999999"));
        assertEquals(0.0, all().exclusiveMin(d("0")).build().parseDouble("1e-400"));
        assertBroken(all().exclusiveMin(d("1e-400")).build(), "1e-400", Constraint.EXCLUSIVE_MIN, Target.DOUBLE);
        assertEquals(0.0, all().exclusiveMin(d("1e-401")).build().parseDouble("1e-400"));
        assertEquals(0.0, all().exclusiveMin(d("0")).build().parseDouble("1e-99999999999"));
        assertBroken(all().max(d("0")).build(), "1e-99999999999", Constraint.MAX, Target.DOUBLE);
        assertEquals(Double.MAX_VALUE, all().max(d("1.7976931348623158e308")).build()
                .parseDouble("1.7976931348623158e308"));
        assertBroken(all().max(d("1.7976931348623157e308")).build(), "1.7976931348623158e308", Constraint.MAX,
                Target.DOUBLE);
        assertEquals(16.0, all().max(d("16")).build().parseDouble("0x10"));
        assertBroken(all().exclusiveMax(d("16")).build(), "0x10", Constraint.EXCLUSIVE_MAX, Target.DOUBLE);
    }

    @Test
    void theTextsRefusalComesBeforeTheValues() {
        NumberParser bounded = strict().min(d("10")).max(d("20")).build();
        assertEquals(Verdict.refused(Reason.DECIMAL, 1), readThrowing(bounded, Target.LONG, "1.5"));
        assertEquals(Verdict.refused(Reason.RANGE, 0), readThrowing(bounded, Target.LONG, "9223372036854775808"));
        assertEquals(Verdict.refused(Reason.RANGE, 0), readThrowing(bounded, Target.DOUBLE, "1e400"));
        assertEquals(Verdict.refused(Reason.CHARACTER, 1), readThrowing(bounded, Target.LONG, "1x"));
    }

    /** With an upper bound, a hostile exponent is refused on its magnitude before an integer is built from it. */
    @Test
    void aBoundRefusesAHostileExponentBeforeItIsMultipliedOut() {
        NumberParser bounded = all().min(d("-100")).max(d("100")).build();
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            assertBroken(bounded, "1e100000000", Constraint.MAX, Target.BIG_INTEGER, Target.BIG_DECIMAL);
            assertBroken(bounded, "-1e100000000", Constraint.MIN, Target.BIG_INTEGER, Target.BIG_DECIMAL);
            assertBroken(bounded, "1e99999999999", Constraint.MAX, Target.BIG_INTEGER);
            assertEquals(Verdict.refused(Reason.RANGE, 0), readThrowing(bounded, Target.LONG, "1e100000000"));
            NumberParser tenth = all().multipleOf(d("0.1")).build();
            assertAdmitted(tenth, "1e100000000", Target.BIG_DECIMAL);
            assertBroken(tenth, "1e-100000000", Constraint.MULTIPLE_OF, Target.DOUBLE, Target.BIG_DECIMAL);
        });
    }

    // ── build()'s refusals ──────────────────────────────────────────────

    private static void assertRefusedBuild(NumberParser.Builder builder, String message) {
        assertEquals(message, assertThrows(IllegalArgumentException.class, builder::build).getMessage());
    }

    @Test
    void bothFormsOfOneSideAreRefused() {
        assertRefusedBuild(strict().min(d("1")).exclusiveMin(d("0")),
                "min 1 and exclusiveMin 0 are both set, and a lower bound is one or the other");
        assertRefusedBuild(NumberParser.builder(NumberGrammar.JSON).max(d("1")).exclusiveMax(d("2")),
                "max 1 and exclusiveMax 2 are both set, and an upper bound is one or the other");
    }

    @Test
    void boundsLeavingNothingBetweenThemAreRefused() {
        assertRefusedBuild(NumberParser.builder(NumberGrammar.JSON).min(d("2")).max(d("1.5")),
                "min 2 and max 1.5 leave nothing between them: the lower is greater than the upper");
        assertRefusedBuild(NumberParser.builder(NumberGrammar.JSON).exclusiveMin(d("1")).max(d("1.0")),
                "exclusiveMin 1 and max 1.0 leave nothing between them: they are one value, which an exclusive bound "
                        + "excludes");
        assertRefusedBuild(NumberParser.builder(NumberGrammar.JSON).min(d("1")).exclusiveMax(d("1")),
                "min 1 and exclusiveMax 1 leave nothing between them: they are one value, which an exclusive bound "
                        + "excludes");
        assertEquals(1L, NumberParser.builder(NumberGrammar.JSON).min(d("1")).max(d("1.00")).build().parseLong("1"));
    }

    @Test
    void aStepThatIsNotPositiveIsRefused() {
        assertRefusedBuild(NumberParser.builder(NumberGrammar.JSON).multipleOf(d("0")),
                "multipleOf 0 is not greater than zero, and a step is");
        assertRefusedBuild(NumberParser.builder(NumberGrammar.JSON).multipleOf(d("-0.5")),
                "multipleOf -0.5 is not greater than zero, and a step is");
    }

    @Test
    void boundsHoldingNoMultipleAreRefused() {
        assertRefusedBuild(NumberParser.builder(NumberGrammar.JSON).min(d("0.1")).max(d("0.9")).multipleOf(d("1")),
                "min 0.1 and max 0.9 leave no multiple of multipleOf 1 between them");
        assertRefusedBuild(NumberParser.builder(NumberGrammar.JSON).exclusiveMin(d("0")).exclusiveMax(d("1"))
                .multipleOf(d("1")), "exclusiveMin 0 and exclusiveMax 1 leave no multiple of multipleOf 1 between them");
        assertRefusedBuild(NumberParser.builder(NumberGrammar.JSON).min(d("-0.9")).max(d("-0.1"))
                .multipleOf(d("1")), "min -0.9 and max -0.1 leave no multiple of multipleOf 1 between them");
        NumberParser.builder(NumberGrammar.JSON).min(d("1")).max(d("1")).multipleOf(d("1")).build();
        NumberParser.builder(NumberGrammar.JSON).exclusiveMin(d("0")).exclusiveMax(d("1")).multipleOf(d("0.5"))
                .build();
        NumberParser.builder(NumberGrammar.JSON).min(d("-1")).max(d("-0.5")).multipleOf(d("1")).build();
    }

    @Test
    void anOptionIsGivenAsAValueAndReadBack() {
        assertThrows(NullPointerException.class, () -> strict().min(null));
        assertThrows(NullPointerException.class, () -> strict().multipleOf(null));
        NumberParser parser = NumberParser.builder(NumberGrammar.JSON).exclusiveMin(d("0")).max(d("1.50"))
                .multipleOf(d("0.25")).build();
        assertEquals(Optional.empty(), parser.min());
        assertEquals(Optional.of(d("0")), parser.exclusiveMin());
        assertEquals(Optional.of(d("1.50")), parser.max());
        assertEquals(Optional.empty(), parser.exclusiveMax());
        assertEquals(Optional.of(d("0.25")), parser.multipleOf());
    }

    // ── The refusal ─────────────────────────────────────────────────────

    @Test
    void aRefusalLambdaOfTheSyntaxAloneThrowsWhatTheWholeTextReadThrows() {
        NumberParser parser = NumberParser.builder(NumberGrammar.JSON).max(d("100")).build();
        String buffer = "[150]";
        NumberRefusal<Long> sentinel = (text, begin, end, reason, index) -> -1L;
        NumberConstraintException e = assertThrows(NumberConstraintException.class,
                () -> parser.parseLong(buffer, 1, 4, sentinel));
        assertEquals(Constraint.MAX, e.constraint());
        assertEquals("\"150\" is greater than max", e.getMessage());
        assertEquals("\"150\" is greater than max",
                assertThrows(NumberConstraintException.class, () -> parser.parseLong("150")).getMessage());
        assertEquals(15L, parser.parseLong(buffer, 1, 3, sentinel));
        assertEquals(-1L, parser.parseLong(buffer, 0, 3, sentinel));
    }

    @Test
    void eachConstraintIsWorded() {
        NumberParser parser = NumberParser.builder(NumberGrammar.JSON).exclusiveMin(d("0")).exclusiveMax(d("10"))
                .multipleOf(d("2")).build();
        assertEquals("\"0\" is not greater than exclusiveMin",
                assertThrows(NumberConstraintException.class, () -> parser.parseLong("0")).getMessage());
        assertEquals("\"10\" is not less than exclusiveMax",
                assertThrows(NumberConstraintException.class, () -> parser.parseLong("10")).getMessage());
        assertEquals("\"3\" is not a multiple of multipleOf",
                assertThrows(NumberConstraintException.class, () -> parser.parseLong("3")).getMessage());
        assertEquals("\"-1\" is less than min", assertThrows(NumberConstraintException.class,
                () -> NumberParser.builder(NumberGrammar.JSON).min(d("0")).build().parseLong("-1")).getMessage());
    }
}
