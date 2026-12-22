package io.ltr8.tson.numeric;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.number.NumberConstraintException.Constraint;
import io.ltr8.number.NumberForm;
import io.ltr8.number.NumberLimitException.Limit;
import io.ltr8.number.NumberForms;
import io.ltr8.number.NumberParser;
import io.ltr8.number.NumberRefusal;
import io.ltr8.number.NumberSyntaxException.Reason;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.DataNumbers;
import io.ltr8.tson.schema.atom.NumberNarrowing;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.numeric.schema.FloatType;
import io.ltr8.unicode.units.Quote;
import java.math.BigDecimal;
import java.util.Optional;

/**
 * Parses and validates against numeric.tn's {@code float_type} constructor (§5.6's {@code
 * float32}/{@code float64} atoms -- SQL's approximate tier, IEEE 754-2019). Accepts {@code
 * integer}/{@code float}/{@code hex-float}/{@code special-value} forms (§7.6) -- the integer atoms'
 * {@code based-integer} is *not* accepted here, and {@code hex-float} *is*, the reverse of {@link
 * IntegerParser}'s and {@link DecimalParser}'s accepted-forms sets.
 *
 * <p>The text is read by an {@code ltr8-number} {@link NumberParser} built once from {@link #constraints()}, at the
 * format's own precision, rounded once and never through the other width ("double rounding"). Its bounds are judged
 * there, on the exact value as written and before rounding, as numeric.tn's {@code float_type} prescribes: under
 * {@code max: 0.1} the text {@code 0.1} is admitted though the nearest {@code double} is above it, and
 * {@code 0.10000000000000000001} refused though it rounds to that same {@code double}. A bound orders the infinities
 * and admits no NaN, so {@code allow_nan} decides NaN only where no bound is written. The four {@code allow_} facets
 * are judged here, on the rounded value, after the bounds.
 */
final class FloatParser implements AtomTypeParser<Number> {

    /** {@code float32 => !numeric.float_type { format: BINARY32 } }; {@code float64} is the BINARY64 twin. */
    public static final FloatParser FLOAT32 = new FloatParser(FloatType.FLOAT32);
    public static final FloatParser FLOAT64 = new FloatParser(FloatType.FLOAT64);

    private final FloatType constraints;
    private final NumberParser parser;
    private final boolean binary32;

    /** @throws IllegalStateException if the bounds admit no value, which coherence refuses */
    public FloatParser(FloatType constraints) {
        this.constraints = constraints;
        this.binary32 = constraints.format() == FloatType.Format.BINARY32;
        NumberParser.Builder builder = NumberParser.builder(DataNumbers.GRAMMAR)
                .doubleRefusal(new Refusal<>(constraints))
                .floatRefusal(new Refusal<>(constraints));
        constraints.min().ifPresent(builder::min);
        constraints.exclusiveMin().ifPresent(builder::exclusiveMin);
        constraints.max().ifPresent(builder::max);
        constraints.exclusiveMax().ifPresent(builder::exclusiveMax);
        try {
            this.parser = builder.build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("a float bound reached a reader without its coherence check", e);
        }
    }

    public FloatParser(FloatType.Format format, Optional<BigDecimal> min, Optional<BigDecimal> exclusiveMin,
                        Optional<BigDecimal> max, Optional<BigDecimal> exclusiveMax, boolean allowNan,
                        boolean allowInfinity, boolean allowSubnormal, boolean allowNegativeZero) {
        this(new FloatType(format, min, exclusiveMin, max, exclusiveMax, allowNan, allowInfinity, allowSubnormal,
                allowNegativeZero));
    }

    public FloatType constraints() {
        return constraints;
    }

    /** §5.6's built-in annotation name for this instance's format, e.g. {@code !float32}. */
    public String typeName() {
        return constraints.typeName();
    }

    @Override
    public Number read(String text) {
        return (Number) narrowTo(text, binary32 ? Float.class : Double.class);
    }

    private Object narrowTo(String text, Class<?> target) {
        return NumberNarrowing.narrowApproximate(readValue(text), target);
    }

    /**
     * The value at this format's precision, widened to a {@code double} where it is a {@code float}, which holds it
     * exactly. The library's {@code number} takes a {@code based-integer} as a number, so a radix prefix is told
     * apart first: only a hex one may begin a {@code hex-float}.
     */
    private double readValue(String text) {
        int s = text.startsWith("-") || text.startsWith("+") ? 1 : 0;
        double value;
        if (text.startsWith("0", s) && text.length() > s + 1 && isRadix(text.charAt(s + 1))) {
            if (text.charAt(s + 1) != 'x') {
                throw refused(text);
            }
            value = binary32 ? parser.parseHexFloat32(text) : parser.parseHexFloat(text);
        } else {
            value = binary32 ? parser.parseBinary32(text) : parser.parseDouble(text);
        }
        validate(value, text);
        return value;
    }

    private static boolean isRadix(char c) {
        return c == 'x' || c == 'o' || c == 'b';
    }

    /**
     * §7.6's {@code special-value} spelling ({@code .nan}/{@code +.inf}/{@code -.inf}) -- nothing
     * like {@code Double#toString()}'s own {@code NaN}/{@code Infinity}/{@code -Infinity}. A {@code
     * Float} is formatted via {@link Float#toString()} directly, not widened to {@code double}
     * first -- widening can introduce extra noise digits {@code Double#toString()} would then
     * (correctly, for the widened value, but not for the original float) print.
     */
    @Override
    public String write(Number value) {
        return NumberForms.floatToken(value);
    }

    /** A text that is no number of this family's forms: a based-integer is told from one of no form at all. */
    private static RuntimeException refused(CharSequence text) {
        String written = text.toString();
        LengthRefusal.number(written);
        if (DataNumbers.GRAMMAR.tryParse(written).orElse(null) instanceof NumberForm.BasedIntegerForm) {
            return new AtomParseException(Quote.of(written)
                    + " (a based-integer/hex/octal/binary whole number) is not accepted here -- only "
                    + "integer, float, hex-float, and special-value forms are (§5.6)",
                    "an integer, float, hex-float or special-value form");
        }
        return new AtomParseException(
                Quote.of(written) + " does not match integer, float, hex-float, or special-value (§5.6)",
                "an integer, float, hex-float or special-value form");
    }

    /**
     * The library's refusals as this family's diagnostics, the one exception a refused text builds. The grammar's
     * length is {@link LimitsPolicy#MOST_NUMERIC_LITERAL_LENGTH}, which no author moves, so a text past it is §9.1's.
     */
    private record Refusal<T>(FloatType constraints) implements NumberRefusal<T> {

        @Override
        public T syntax(CharSequence text, int begin, int end, Reason reason, int index) {
            throw refused(text);
        }

        @Override
        public T constraint(CharSequence text, int begin, int end, Constraint constraint, int bound) {
            String quoted = Quote.of(text, begin, end);
            // Only .nan ends in an n, and it breaks every bound: no wording of a side holds of it.
            boolean nan = text.charAt(end - 1) == 'n';
            throw switch (constraint) {
                case MAX_LENGTH -> LengthRefusal.of("number", bound);
                case MIN -> bound(nan, quoted, " is less than the minimum ", ">= ", constraints.min());
                case EXCLUSIVE_MIN -> bound(nan, quoted, " must be strictly greater than ", "> ",
                        constraints.exclusiveMin());
                case MAX -> bound(nan, quoted, " is greater than the maximum ", "<= ", constraints.max());
                case EXCLUSIVE_MAX -> bound(nan, quoted, " must be strictly less than ", "< ",
                        constraints.exclusiveMax());
                case MIN_LENGTH, REFUSE_OVERFLOW, MULTIPLE_OF -> new IllegalStateException(constraint
                        + " refused a float read with no such option");
            };
        }

        @Override
        public T limit(CharSequence text, int begin, int end, Limit limit, long bound, int index) {
            throw new IllegalStateException("a float read refused past " + limit + ", a limit of another read");
        }

        private static AtomValidationException bound(boolean nan, String quoted, String words, String relation,
                Optional<BigDecimal> limit) {
            BigDecimal m = limit.orElseThrow();
            return new AtomValidationException(nan ? quoted + " is NaN, which no bound admits (" + relation.strip()
                    + " " + m + ")" : quoted + words + m, relation + m);
        }
    }

    private void validate(double value, String text) {
        if (Double.isNaN(value)) {
            if (!constraints.allowNan()) {
                throw new AtomValidationException(Quote.of(text) + " is NaN, not permitted (allow_nan: false)", "not NaN");
            }
            return;
        }
        if (Double.isInfinite(value)) {
            if (!constraints.allowInfinity()) {
                throw new AtomValidationException(Quote.of(text) + " is infinite, not permitted (allow_infinity: false)",
                        "a finite value");
            }
            return;
        }
        if (!constraints.allowNegativeZero() && value == 0.0 && Double.doubleToRawLongBits(value) != 0L) {
            throw new AtomValidationException(Quote.of(text)
                    + " is negative zero, not permitted (allow_negative_zero: false)", "not negative zero");
        }
        if (!constraints.allowSubnormal() && isSubnormal(value)) {
            throw new AtomValidationException(Quote.of(text)
                    + " is a subnormal value, not permitted (allow_subnormal: false)", "not a subnormal value");
        }
    }

    private boolean isSubnormal(double value) {
        double abs = Math.abs(value);
        if (abs == 0.0) {
            return false;
        }
        return binary32 ? abs < Float.MIN_NORMAL : abs < Double.MIN_NORMAL;
    }

    /**
     * The numeric targets narrowsApproximate reaches, and no text one: a number's wire form is a number,
     * so handing back its spelling would be a different reading rather than the same value.
     */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        if (!NumberNarrowing.narrowsApproximate(target)) {
            return Optional.empty();
        }
        return bound(text -> narrowTo(text, target), value -> write((Number) value));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof FloatParser that && constraints.equals(that.constraints);
    }

    @Override
    public int hashCode() {
        return constraints.hashCode();
    }

    @Override
    public String toString() {
        return "FloatParser[constraints=" + constraints + "]";
    }
}
