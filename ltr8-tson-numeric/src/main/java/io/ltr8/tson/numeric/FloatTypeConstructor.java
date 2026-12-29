package io.ltr8.tson.numeric;

import io.ltr8.number.FloatFormat;
import io.ltr8.number.NumberConstraintException.Constraint;
import io.ltr8.number.NumberForm;
import io.ltr8.number.NumberLimitException.Limit;
import io.ltr8.number.NumberSyntaxException.Reason;
import io.ltr8.number.NumberTextException;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.numeric.schema.FloatType;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.DataNumbers;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.units.Quote;
import java.lang.invoke.MethodHandles;
import java.math.BigDecimal;

/**
 * numeric.tn's {@code float_type} as the atom held in a definition's place, one atom class per width: a
 * {@code BINARY32} type reads and writes a {@code float}, its natural type {@code Float}, and a {@code BINARY64} one a
 * {@code double}, its natural type {@code Double}, so a wider target is reached by widening the value on the type's own
 * grid and a narrower one is refused. Either reads and writes its text as a {@code String} too, judged at the type's
 * precision, and a {@link BigDecimal}: the exact decimal of the value read, and a decimal written only where the type
 * holds it exactly. The {@code integer}, {@code float}, {@code hex-float} and {@code special-value} forms are read,
 * and no {@code based-integer} (§5.6).
 *
 * <p>Every facet is an option of one {@code ltr8-number} {@link FloatFormat} of the type's width, each bound rounded
 * once to that width, so {@link FloatAtom#format()} judges them all.
 */
public final class FloatTypeConstructor
        extends AtomTypeConstructor<FloatType, FloatTypeConstructor.FloatAtom<?>> {

    @SuppressWarnings("unchecked") // the class of every FloatAtom, whatever its natural type
    private static final Class<FloatAtom<?>> ATOM = (Class<FloatAtom<?>>) (Class<?>) FloatAtom.class;

    private static final AtomMethods.Through FORMAT = AtomMethods.through(MethodHandles.lookup(), FloatAtom.class,
            "format", FloatFormat.class);

    /** Each width's primitive, straight onto its format: a lambda would box it. */
    private static final AtomMethods<FloatAtom<?>> METHODS = AtomMethods.stated(ATOM)
            .atom(Float32Atom.class, Float.class)
            .reads(Float32Atom.class, FORMAT.read("readFloat", float.class))
            .writes(Float32Atom.class, FORMAT.write(float.class))
            .atom(Float64Atom.class, Double.class)
            .reads(Float64Atom.class, FORMAT.read("readDouble", double.class))
            .writes(Float64Atom.class, FORMAT.write(double.class));

    private FloatTypeConstructor(AtomMethods<FloatAtom<?>> methods) {
        super(FloatType.class, methods);
    }

    public static Builder<FloatType, FloatAtom<?>> builder() {
        return builder(METHODS, FloatTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .reads(BigDecimal.class, (atom, text, begin, end) -> atom.format().readBigDecimal(text, begin, end))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text))
                .writes(BigDecimal.class, (atom, sink, value) -> atom.format().write(sink, value));
    }

    /** @throws IllegalStateException if the bounds admit no value, which coherence refuses */
    @Override
    public FloatAtom<?> construct(FloatType definition) {
        boolean binary32 = definition.format() == FloatType.Format.BINARY32;
        FloatFormat.Builder builder = FloatFormat.builder()
                .width(binary32 ? FloatFormat.Width.BINARY32 : FloatFormat.Width.BINARY64).allowPlusSign(true)
                .allowLeadingPoint(true).allowSeparators(true).allowHexFloats(true)
                .allowNan(!definition.refuseNan()).allowInfinity(!definition.refuseInfinity())
                .refuseOverflow(definition.refuseOverflow()).refuseSubnormal(definition.refuseSubnormal())
                .refuseNegativeZero(definition.refuseNegativeZero())
                .maxLength(LimitsPolicy.MOST_NUMERIC_LITERAL_LENGTH)
                .readRefusal(Refusal.INSTANCE).writeRefusal(Refusal.INSTANCE);
        definition.min().ifPresent(builder::min);
        definition.exclusiveMin().ifPresent(builder::exclusiveMin);
        definition.max().ifPresent(builder::max);
        definition.exclusiveMax().ifPresent(builder::exclusiveMax);
        FloatFormat format;
        try {
            format = builder.build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("a float bound reached a reader without its coherence check", e);
        }
        return binary32 ? new Float32Atom(definition, format, methods())
                : new Float64Atom(definition, format, methods());
    }

    /**
     * A float's atom, of either width: the format and the reads and writes both share. A registered read or write is
     * handed one of these.
     *
     * @param <T> the natural type
     */
    public abstract static sealed class FloatAtom<T> extends RuntimeAtom<FloatType, T>
            permits Float32Atom, Float64Atom {

        private final FloatFormat format;

        FloatAtom(FloatType definition, FloatFormat format, AtomMethods<?> methods) {
            this.format = format;
            super(definition, methods);
        }

        public FloatFormat format() {
            return format;
        }

        /** The write's refusal words the verdict, so a value is refused as a write of it would be. */
        final void validateDouble(double value) {
            format.write(new StringBuilder(), value);
        }

        /**
         * The family's, whatever the facets: a NaN or an infinity has no number spelling in JSON, and a definition
         * refusing both still reads a hex-float from a string ([TSON-JSON] §5.4), so no float has a class.
         */
        @Override
        public AtomCarriage carriage() {
            return AtomCarriage.NUMBER_OR_STRING;
        }
    }

    public static final class Float32Atom extends FloatAtom<Float> {

        private Float32Atom(FloatType definition, FloatFormat format, AtomMethods<?> methods) {
            super(definition, format, methods);
        }

        @Override
        public Float read(CharSequence text, int begin, int end) {
            return format().readFloat(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, Float value) {
            format().write(sink, value.floatValue());
        }

        @Override
        public void validate(Float value) {
            validateDouble(value.doubleValue());
        }
    }

    public static final class Float64Atom extends FloatAtom<Double> {

        private Float64Atom(FloatType definition, FloatFormat format, AtomMethods<?> methods) {
            super(definition, format, methods);
        }

        @Override
        public Double read(CharSequence text, int begin, int end) {
            return format().readDouble(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, Double value) {
            format().write(sink, value.doubleValue());
        }

        @Override
        public void validate(Double value) {
            validateDouble(value);
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds. A refused value
     * write is worded as a read of the text the write makes.
     */
    private static final class Refusal implements FloatFormat.ReadRefusal, FloatFormat.WriteRefusal {

        static final Refusal INSTANCE = new Refusal();

        /**
         * A text of no form of the format's options: a special value the type does not allow, or a
         * {@code based-integer} or a text of no form at all, which only the grammar that reads every form tells
         * apart. A special value the format reads, a finite text whose value at the width is an infinity among
         * them, read to a {@link BigDecimal} is the target holding no such value, not the text being wrong.
         */
        @Override
        public RuntimeException syntax(CharSequence text, int begin, int end, FloatFormat format, Reason reason,
                int index) {
            String quoted = Quote.of(text, begin, end);
            if (reason == Reason.NAN && format.allowNan()) {
                return nanUnderBound(quoted, format);
            }
            if (reason == Reason.NAN || reason == Reason.INFINITY) {
                return special(quoted, reason == Reason.NAN);
            }
            if (reason == Reason.SPECIAL_VALUE) {
                return new ArithmeticException(quoted + " is no finite " + type(format) + " value, and a BigDecimal "
                        + "holds only a finite one");
            }
            if (DataNumbers.GRAMMAR.tryParse(text, begin, end).orElse(null) instanceof NumberForm.BasedIntegerForm) {
                return new AtomParseException(quoted + " (a based-integer/hex/octal/binary whole number) is not "
                        + "accepted here -- only integer, float, hex-float, and special-value forms are (§5.6)",
                        "an integer, float, hex-float or special-value form");
            }
            return new AtomParseException(quoted + " does not match integer, float, hex-float, or special-value (§5.6)",
                    "an integer, float, hex-float or special-value form");
        }

        private static RuntimeException special(String quoted, boolean nan) {
            return nan ? new AtomValidationException(quoted + " is NaN, not permitted (refuse_nan: true)", "not NaN")
                    : new AtomValidationException(quoted + " is infinite, not permitted (refuse_infinity: true)",
                            "a finite value");
        }

        @Override
        public RuntimeException length(CharSequence text, int begin, int end, FloatFormat format,
                Constraint constraint, long count, long bound) {
            return NumberRefusals.length("a float", constraint, bound);
        }

        @Override
        public RuntimeException bound(CharSequence text, int begin, int end, FloatFormat format,
                Constraint constraint, double bound) {
            return NumberRefusals.bound(Quote.of(text, begin, end), constraint, figure(format, bound));
        }

        @Override
        public RuntimeException constraint(CharSequence text, int begin, int end, FloatFormat format,
                Constraint constraint) {
            String quoted = Quote.of(text, begin, end);
            return switch (constraint) {
                case REFUSE_NEGATIVE_ZERO -> new AtomValidationException(quoted
                        + " is negative zero, not permitted (refuse_negative_zero: true)", "not negative zero");
                case REFUSE_SUBNORMAL -> new AtomValidationException(quoted
                        + " is a subnormal value, not permitted (refuse_subnormal: true)", "not a subnormal value");
                case REFUSE_OVERFLOW -> overflow(quoted, format);
                default -> new IllegalStateException(constraint + " refused a float with no such option");
            };
        }

        /** The format refuses an overflow where it reads no infinity, whatever {@code refuse_overflow} is. */
        private static RuntimeException overflow(String quoted, FloatFormat format) {
            return new AtomValidationException(quoted + " rounds to an infinity, not permitted ("
                    + (format.allowInfinity() ? "refuse_overflow" : "refuse_infinity") + ": true)", "a finite value");
        }

        @Override
        public RuntimeException limit(CharSequence text, int begin, int end, FloatFormat format, Limit limit,
                long bound, int index) {
            return new IllegalStateException("a float read refused past " + limit + ", a limit of another read");
        }

        @Override
        public RuntimeException syntax(CharSequence text, FloatFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException length(FloatFormat format, Constraint constraint, long count, long bound) {
            return NumberRefusals.length("a float", constraint, bound);
        }

        @Override
        public RuntimeException bound(CharSequence text, FloatFormat format, Constraint constraint, double bound) {
            return bound(text, 0, text.length(), format, constraint, bound);
        }

        @Override
        public RuntimeException constraint(CharSequence text, FloatFormat format, Constraint constraint) {
            return constraint(text, 0, text.length(), format, constraint);
        }

        /** A decimal that no value of the width holds, which a write does not round and no text of the width spells. */
        @Override
        public RuntimeException unwritable(FloatFormat format, NumberTextException.Reason reason) {
            String type = type(format);
            return new AtomValidationException("the decimal written is no " + type + " value, and a decimal is "
                    + "written only where a " + type + " holds it exactly", "a decimal a " + type + " holds exactly");
        }

        private static String type(FloatFormat format) {
            return format.width() == FloatFormat.Width.BINARY32 ? "float32" : "float64";
        }

        /**
         * A NaN the type allows, refused because a bound is written: it breaks every bound, so no wording of a side
         * holds of it, and the first bound written is the one named.
         */
        private static RuntimeException nanUnderBound(String quoted, FloatFormat format) {
            Constraint first = format.min().isPresent() ? Constraint.MIN
                    : format.exclusiveMin().isPresent() ? Constraint.EXCLUSIVE_MIN
                    : format.max().isPresent() ? Constraint.MAX : Constraint.EXCLUSIVE_MAX;
            BigDecimal bound = switch (first) {
                case MIN -> format.min().orElseThrow();
                case EXCLUSIVE_MIN -> format.exclusiveMin().orElseThrow();
                case MAX -> format.max().orElseThrow();
                default -> format.exclusiveMax().orElseThrow();
            };
            String expected = relation(first) + " " + figure(format, bound.doubleValue());
            return new AtomValidationException(quoted + " is NaN, which no bound admits (" + expected + ")", expected);
        }

        /** The bound as the format judges by it, in the fewest digits that name it at the format's width. */
        private static String figure(FloatFormat format, double bound) {
            String digits = format.width() == FloatFormat.Width.BINARY32 ? Float.toString((float) bound)
                    : Double.toString(bound);
            return new BigDecimal(digits).stripTrailingZeros().toPlainString();
        }

        private static String relation(Constraint constraint) {
            return switch (constraint) {
                case MIN -> ">=";
                case EXCLUSIVE_MIN -> ">";
                case MAX -> "<=";
                case EXCLUSIVE_MAX -> "<";
                default -> throw new IllegalStateException(constraint + " is no bound of a float");
            };
        }
    }
}
