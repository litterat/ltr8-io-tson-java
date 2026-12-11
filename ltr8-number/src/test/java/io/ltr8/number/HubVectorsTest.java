package io.ltr8.number;

import io.ltr8.number.NumberConstraintException.Constraint;
import io.ltr8.number.NumberSyntaxException.Reason;
import io.ltr8.vectors.HubSuite;
import io.ltr8.vectors.HubSuite.Case;
import io.ltr8.vectors.HubSuite.Format;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.CharBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The hub's conformance suite ({@code ltr8-number/conformance/cases/}), every case judged through each entry point of
 * {@link NumberGrammar}, {@link NumberParser} and {@link NumberForms#floatToken}: whole, as a {@code String} and as a
 * {@code CharBuffer}, and over a range of a larger text, raising and answering quietly.
 *
 * <p>The library reads no {@code hex-float} to a value and no {@code binary32}: a hex float is asked of
 * {@link NumberGrammar#isHexFloat} for its verdict and of {@link Double#parseDouble} for its bits, and a binary32 of
 * {@link Float#parseFloat} alone, which reads texts the grammar refuses and no separator, radix prefix or special
 * value of the grammar's. Neither gives a refusal's reason or index, so a refusal of either is held to its verdict.
 */
class HubVectorsTest {

    private static final Set<String> SWITCHES = Set.of("allow_plus_sign", "allow_leading_point", "allow_separators",
            "allow_radix_prefixes", "allow_special_values");
    private static final Set<String> BOUNDS = Set.of("min", "exclusive_min", "max", "exclusive_max", "multiple_of");
    private static final Map<String, Boolean> SYNTAX = Map.of("CHARACTER", true, "END", true);
    private static final Map<String, Boolean> TYPED = Map.of("CHARACTER", true, "END", true, "DECIMAL", true,
            "SPECIAL_VALUE", true, "RANGE", true);
    private static final Map<String, Format> FORMATS = Map.ofEntries(
            Map.entry("number", new Format(SWITCHES, SYNTAX, Set.of())),
            Map.entry("scan", new Format(SWITCHES, SYNTAX, Set.of())),
            Map.entry("rational", new Format(SWITCHES, SYNTAX, Set.of())),
            Map.entry("complex", new Format(SWITCHES, SYNTAX, Set.of())),
            Map.entry("hex-float", new Format(SWITCHES, SYNTAX, Set.of())),
            Map.entry("binary32", new Format(SWITCHES, SYNTAX, Set.of())),
            Map.entry("int64", typed(true)),
            Map.entry("integer", typed(true)),
            Map.entry("binary64", typed(false)),
            Map.entry("decimal", typed(false)),
            Map.entry("binary64-text", new Format(Set.of(), Map.of(), Set.of())));

    // Text about a range, so that a refusal's index is seen to count from the start of the caller's buffer, and a
    // read is seen to stop at the range's end: neither is a character any number continues with.
    private static final String BEFORE = "x9.";
    private static final String AFTER = "5e";

    private static Format typed(boolean integral) {
        Set<String> options = new HashSet<>(SWITCHES);
        options.addAll(BOUNDS);
        if (integral) {
            options.add("allow_integral_decimals");
        }
        return new Format(options, TYPED, BOUNDS);
    }

    @TestFactory
    List<DynamicTest> everyCaseOfTheHubsSuiteHolds() {
        return HubSuite.tests("ltr8-number", FORMATS, Set.of(), HubVectorsTest::judge);
    }

    private static List<String> judge(Case c) {
        List<String> differences = new ArrayList<>();
        if (c.format().equals("binary64-text")) {
            double value = Double.longBitsToDouble(Long.parseUnsignedLong((String) c.value(), 16));
            String written = NumberForms.floatToken(value);
            if (!written.equals(c.written())) {
                differences.add(HubSuite.differs("floatToken", c.written(), written));
            }
            return differences;
        }
        NumberGrammar grammar = NumberGrammar.builder()
                .allowPlusSign(on(c, "allow_plus_sign"))
                .allowLeadingPoint(on(c, "allow_leading_point"))
                .allowSeparators(on(c, "allow_separators"))
                .allowRadixPrefixes(on(c, "allow_radix_prefixes"))
                .allowSpecialValues(on(c, "allow_special_values"))
                .build();
        // A case refusing its options holds no text; it is judged before any read.
        String text = c.input() == null ? "" : c.input();
        String buffer = BEFORE + text + AFTER;
        int from = BEFORE.length();
        int to = from + text.length();
        switch (c.format()) {
            case "number" -> grammarReads(c, differences, HubVectorsTest::form, List.of(
                    new Read("parse(String)", () -> grammar.parse(text), 0),
                    new Read("parse(CharBuffer)", () -> grammar.parse(CharBuffer.wrap(text)), 0),
                    new Read("parse(String, from, to)", () -> grammar.parse(buffer, from, to), from)),
                    List.of(grammar.tryParse(text), grammar.tryParse(buffer, from, to)),
                    List.of(grammar.isValid(text), grammar.isValid(buffer, from, to)));
            case "rational" -> grammarReads(c, differences, HubVectorsTest::rational, List.of(
                    new Read("parseRational(String)", () -> grammar.parseRational(text), 0),
                    new Read("parseRational(CharBuffer)", () -> grammar.parseRational(CharBuffer.wrap(text)), 0),
                    new Read("parseRational(String, from, to)", () -> grammar.parseRational(buffer, from, to),
                            from)),
                    List.of(grammar.tryParseRational(text), grammar.tryParseRational(buffer, from, to)),
                    List.of(grammar.isRational(text), grammar.isRational(buffer, from, to)));
            case "complex" -> grammarReads(c, differences, HubVectorsTest::complex, List.of(
                    new Read("parseComplex(String)", () -> grammar.parseComplex(text), 0),
                    new Read("parseComplex(CharBuffer)", () -> grammar.parseComplex(CharBuffer.wrap(text)), 0),
                    new Read("parseComplex(String, from, to)", () -> grammar.parseComplex(buffer, from, to), from)),
                    List.of(grammar.tryParseComplex(text), grammar.tryParseComplex(buffer, from, to)),
                    List.of(grammar.isComplex(text), grammar.isComplex(buffer, from, to)));
            case "hex-float" -> {
                boolean accepts = c.accepted() != null;
                same("isHexFloat(String)", grammar.isHexFloat(text), accepts, differences);
                same("isHexFloat(CharBuffer)", grammar.isHexFloat(CharBuffer.wrap(text)), accepts, differences);
                same("isHexFloat(String, from, to)", grammar.isHexFloat(buffer, from, to), accepts, differences);
                if (accepts) {
                    bits("Double.parseDouble", c, () -> String.format("%016x",
                            Double.doubleToLongBits(Double.parseDouble(text.replace("_", "")))), differences);
                }
            }
            case "binary32" -> bits("Float.parseFloat", c,
                    () -> String.format("%08x", Float.floatToIntBits(Float.parseFloat(text))), differences);
            case "scan" -> {
                scan(c, "scan(String)", grammar.scan(text, 0, text.length()), 0, differences);
                scan(c, "scan(CharBuffer, from, to)", grammar.scan(CharBuffer.wrap(buffer), from, to), from,
                        differences);
            }
            default -> typedReads(c, grammar, text, buffer, from, to, differences);
        }
        return differences;
    }

    /**
     * A read of bits by the host, which raises no refusal of the library's: where the case refuses, only its verdict is
     * asked.
     */
    private static void bits(String name, Case c, Supplier<String> read, List<String> differences) {
        String answered;
        try {
            answered = read.get();
        } catch (NumberFormatException e) {
            if (c.accepted() != null) {
                differences.add(name + " refused, expected " + answer(c));
            }
            return;
        }
        if (c.accepted() == null) {
            differences.add(name + " read " + answered + ", expected " + answer(c));
        } else if (!answered.equals(c.accepted())) {
            differences.add(HubSuite.differs(name + " read", c.accepted(), answered));
        }
    }

    private static boolean on(Case c, String option) {
        return Boolean.TRUE.equals(c.option(option));
    }

    /** One raising entry point, whose index counts from {@code offset}. */
    private record Read(String name, Supplier<Object> call, int offset) {
    }

    /** What a {@link NumberRefusal} answered, thrown so that one read stands for all four types. */
    private static final class Answered extends RuntimeException {
        private static final long serialVersionUID = 1L;
        final Reason reason;
        final int index;
        final Constraint constraint;

        Answered(Reason reason, int index, Constraint constraint) {
            super(null, null, false, false);
            this.reason = reason;
            this.index = index;
            this.constraint = constraint;
        }
    }

    private static <T> NumberRefusal<T> recorder() {
        return new NumberRefusal<>() {
            @Override
            public T syntax(CharSequence text, int begin, int end, Reason reason, int index) {
                throw new Answered(reason, index, null);
            }

            @Override
            public T constraint(CharSequence text, int begin, int end, Constraint constraint) {
                throw new Answered(null, -1, constraint);
            }
        };
    }

    private static void grammarReads(Case c, List<String> differences, Function<Object, Object> view,
                                     List<Read> reads, List<Optional<?>> quiet, List<Boolean> valid) {
        for (Read read : reads) {
            judge(c, read, view, differences);
        }
        boolean accepts = c.accepted() != null;
        for (Optional<?> answer : quiet) {
            if (answer.isPresent() != accepts) {
                differences.add("a quiet read " + (accepts ? "refused" : "accepted") + ", expected " + answer(c));
            } else if (accepts && !Objects.equals(view.apply(answer.get()), c.accepted())) {
                differences.add(HubSuite.differs("a quiet read", c.accepted(), view.apply(answer.get())));
            }
        }
        for (boolean answered : valid) {
            same("a validity check", answered, accepts, differences);
        }
    }

    private static void typedReads(Case c, NumberGrammar grammar, String text, String buffer, int from, int to,
                                   List<String> differences) {
        NumberParser.Builder builder = NumberParser.builder(grammar).allowIntegralDecimals(on(c, "allow_integral_decimals"));
        bound(c, "min", builder::min);
        bound(c, "exclusive_min", builder::exclusiveMin);
        bound(c, "max", builder::max);
        bound(c, "exclusive_max", builder::exclusiveMax);
        bound(c, "multiple_of", builder::multipleOf);
        NumberParser parser;
        try {
            parser = builder.build();
        } catch (IllegalArgumentException e) {
            if (c.refused() == null || !c.refused().options()) {
                differences.add("building the parser was refused: " + e.getMessage());
            }
            return;
        }
        if (c.refused() != null && c.refused().options()) {
            differences.add("the parser was built, and the case refuses its options");
            return;
        }
        List<Read> reads = switch (c.format()) {
            case "int64" -> List.of(
                    new Read("parseLong(String)", () -> parser.parseLong(text), 0),
                    new Read("parseLong(CharBuffer)", () -> parser.parseLong(CharBuffer.wrap(text)), 0),
                    new Read("parseLong(String, from, to, throwing)",
                            () -> parser.parseLong(buffer, from, to, NumberRefusal.throwing()), from),
                    new Read("parseLong(String, from, to, refusal)",
                            () -> parser.parseLong(buffer, from, to, recorder()), from));
            case "binary64" -> List.of(
                    new Read("parseDouble(String)", () -> parser.parseDouble(text), 0),
                    new Read("parseDouble(CharBuffer)", () -> parser.parseDouble(CharBuffer.wrap(text)), 0),
                    new Read("parseDouble(String, from, to, throwing)",
                            () -> parser.parseDouble(buffer, from, to, NumberRefusal.throwing()), from),
                    new Read("parseDouble(String, from, to, refusal)",
                            () -> parser.parseDouble(buffer, from, to, recorder()), from));
            case "integer" -> List.of(
                    new Read("parseBigInteger(String)", () -> parser.parseBigInteger(text), 0),
                    new Read("parseBigInteger(CharBuffer)", () -> parser.parseBigInteger(CharBuffer.wrap(text)), 0),
                    new Read("parseBigInteger(String, from, to, throwing)",
                            () -> parser.parseBigInteger(buffer, from, to, NumberRefusal.throwing()), from),
                    new Read("parseBigInteger(String, from, to, refusal)",
                            () -> parser.parseBigInteger(buffer, from, to, recorder()), from));
            default -> List.of(
                    new Read("parseBigDecimal(String)", () -> parser.parseBigDecimal(text), 0),
                    new Read("parseBigDecimal(CharBuffer)", () -> parser.parseBigDecimal(CharBuffer.wrap(text)), 0),
                    new Read("parseBigDecimal(String, from, to, throwing)",
                            () -> parser.parseBigDecimal(buffer, from, to, NumberRefusal.throwing()), from),
                    new Read("parseBigDecimal(String, from, to, refusal)",
                            () -> parser.parseBigDecimal(buffer, from, to, recorder()), from));
        };
        for (Read read : reads) {
            judge(c, read, HubVectorsTest::typedValue, differences);
        }
    }

    private static void bound(Case c, String option, Function<BigDecimal, NumberParser.Builder> set) {
        if (c.option(option) != null) {
            set.apply(new BigDecimal((String) c.option(option)));
        }
    }

    private static void judge(Case c, Read read, Function<Object, Object> view, List<String> differences) {
        String name = read.name();
        Object value;
        try {
            value = read.call().get();
        } catch (NumberSyntaxException e) {
            refusal(c, name, e.reason(), e.index() - read.offset(), null, differences);
            return;
        } catch (NumberConstraintException e) {
            refusal(c, name, null, -1, e.constraint(), differences);
            return;
        } catch (Answered a) {
            refusal(c, name, a.reason, a.reason == null ? -1 : a.index - read.offset(), a.constraint, differences);
            return;
        } catch (RuntimeException e) {
            differences.add(name + " raised " + e + ", expected " + answer(c));
            return;
        }
        Object answered = view.apply(value);
        if (c.accepted() == null) {
            differences.add(name + " accepted " + HubSuite.describe(answered) + ", expected " + answer(c));
        } else if (!Objects.equals(answered, c.accepted())) {
            differences.add(HubSuite.differs(name + " read", c.accepted(), answered));
        }
    }

    private static void refusal(Case c, String name, Reason reason, int index, Constraint constraint,
                                List<String> differences) {
        HubSuite.Refusal expected = c.refused();
        String actual = reason != null ? reason + " at " + Case.codePoints(c.input(), index)
                : "the constraint " + constraint.name();
        if (expected == null) {
            differences.add(name + " refused " + actual + ", expected " + answer(c));
        } else if (reason != null) {
            if (!reason.name().equals(expected.reason())
                    || !Objects.equals(Case.codePoints(c.input(), index), expected.index())) {
                differences.add(name + " refused " + actual + ", expected " + answer(c));
            }
        } else if (expected.constraint() == null
                || !constraint.name().equals(expected.constraint().toUpperCase(Locale.ROOT))) {
            differences.add(name + " refused " + actual + ", expected " + answer(c));
        }
    }

    /** A scan answers with an index, or its complement; the reason is the README's, from where it stands. */
    private static void scan(Case c, String name, int answer, int offset, List<String> differences) {
        String text = c.input();
        if (answer >= 0) {
            Map<String, Object> end = Map.of("end", BigInteger.valueOf(Case.codePoints(text, answer - offset)));
            if (c.accepted() == null) {
                differences.add(name + " ended at " + end.get("end") + ", expected " + answer(c));
            } else if (!end.equals(c.accepted())) {
                differences.add(HubSuite.differs(name, c.accepted(), end));
            }
            return;
        }
        int index = ~answer - offset;
        Reason reason = index == text.length() ? Reason.END : Reason.CHARACTER;
        refusal(c, name, reason, index, null, differences);
    }

    private static Object form(Object read) {
        Map<String, Object> form = new HashMap<>();
        switch ((NumberForm) read) {
            case NumberForm.IntegerForm f -> {
                sign(form, "sign", f.sign());
                form.put("kind", "integer");
                form.put("digits", f.digits());
                form.put("value", NumberForms.toBigInteger(f).toString());
            }
            case NumberForm.BasedIntegerForm f -> {
                sign(form, "sign", f.sign());
                form.put("kind", "based-integer");
                form.put("radix", BigInteger.valueOf(switch (f.radix()) {
                    case HEX -> 16;
                    case OCTAL -> 8;
                    case BINARY -> 2;
                }));
                form.put("digits", f.digits());
                form.put("value", NumberForms.toBigInteger(f).toString());
            }
            case NumberForm.FloatForm f -> {
                sign(form, "sign", f.sign());
                form.put("kind", "float");
                f.integerPart().ifPresent(v -> form.put("integer", v));
                f.fractionDigits().ifPresent(v -> form.put("fraction", v));
                f.exponent().ifPresent(e -> {
                    form.put("exponent", e.digits());
                    sign(form, "exponent_sign", e.sign());
                });
                BigDecimal value = NumberForms.toBigDecimal(f);
                form.put("unscaled", value.unscaledValue().toString());
                form.put("scale", BigInteger.valueOf(value.scale()));
            }
            case NumberForm.SpecialValueForm f -> {
                sign(form, "sign", f.sign());
                form.put("kind", "special-value");
                form.put("special", f.kind().name().toLowerCase(Locale.ROOT));
            }
        }
        return form;
    }

    private static Object rational(Object read) {
        RationalForm r = (RationalForm) read;
        Map<String, Object> form = new HashMap<>();
        sign(form, "sign", r.sign());
        form.put("numerator", r.numerator());
        form.put("denominator", r.denominator());
        return form;
    }

    private static Object complex(Object read) {
        ComplexForm z = (ComplexForm) read;
        Map<String, Object> form = new HashMap<>();
        sign(form, "real_sign", z.realSign());
        z.realMagnitude().ifPresent(v -> form.put("real", v));
        sign(form, "imaginary_sign", z.imaginarySign());
        form.put("imaginary", z.imaginaryMagnitude());
        return form;
    }

    private static void sign(Map<String, Object> form, String key, Optional<NumberForm.Sign> sign) {
        sign.ifPresent(s -> form.put(key, s == NumberForm.Sign.PLUS ? "+" : "-"));
    }

    private static Object typedValue(Object read) {
        return switch (read) {
            case Double d -> String.format("%016x", Double.doubleToLongBits(d));
            case BigDecimal d -> Map.of("exponent", String.valueOf(-(long) d.scale()),
                    "unscaled", d.unscaledValue().toString());
            default -> read.toString();
        };
    }

    private static String answer(Case c) {
        return c.accepted() != null ? "the value " + HubSuite.describe(c.accepted()) : HubSuite.expected(c.refused());
    }

    private static void same(String name, boolean answered, boolean expected, List<String> differences) {
        if (answered != expected) {
            differences.add(name + " answered " + answered);
        }
    }
}
