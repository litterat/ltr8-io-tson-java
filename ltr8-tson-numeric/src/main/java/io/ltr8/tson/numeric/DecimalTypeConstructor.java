package io.ltr8.tson.numeric;

import io.ltr8.number.DecimalFormat;
import io.ltr8.number.NumberConstraintException.Constraint;
import io.ltr8.number.NumberLimitException.Limit;
import io.ltr8.number.NumberSyntaxException.Reason;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.numeric.schema.DecimalType;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.NumberNarrowing;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.units.Quote;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

/**
 * numeric.tn's {@code decimal_type}, §5.6's {@code number}, as the atom held in a definition's place: its natural type
 * {@link BigDecimal}, kept at the scale it was written with, and the text as written. Being exact, it offers no
 * {@code float} or {@code double}, which would round. Only the {@code integer} and {@code float} forms are read: no
 * special value and no {@code based-integer} (§5.6).
 *
 * <p>The bounds and the step are the format's. {@code total_digits}, {@code fraction_digits} and {@code members} are
 * judged beside it, on the value, in the atom's own reads and writes, which {@link DecimalAtom#format()} bypasses:
 * the format's digit bounds count the digits as written, where numeric.tn's measure the value, so {@code 1.230} has
 * two fraction digits.
 */
public final class DecimalTypeConstructor
        extends AtomTypeConstructor<DecimalType, DecimalTypeConstructor.DecimalAtom> {

    private static final AtomMethods<DecimalAtom> METHODS = AtomMethods.stated(DecimalAtom.class)
            .atom(DecimalAtom.class, BigDecimal.class);

    private DecimalTypeConstructor(AtomMethods<DecimalAtom> methods) {
        super(DecimalType.class, methods);
    }

    public static Builder<DecimalType, DecimalAtom> builder() {
        return builder(METHODS, DecimalTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.readString(text, begin, end))
                .writes(String.class, (atom, sink, text) -> atom.writeString(sink, text));
    }

    /** @throws IllegalStateException if the facets admit no value, which coherence refuses */
    @Override
    public DecimalAtom construct(DecimalType definition) {
        DecimalFormat.Builder builder = DecimalFormat.builder().allowPlusSign(true).allowLeadingPoint(true)
                .allowSeparators(true).maxLength(LimitsPolicy.MOST_NUMERIC_LITERAL_LENGTH)
                .readRefusal(Refusal.INSTANCE)
                .writeRefusal(Refusal.INSTANCE);
        definition.min().ifPresent(builder::min);
        definition.exclusiveMin().ifPresent(builder::exclusiveMin);
        definition.max().ifPresent(builder::max);
        definition.exclusiveMax().ifPresent(builder::exclusiveMax);
        definition.multipleOf().ifPresent(builder::multipleOf);
        DecimalFormat format;
        try {
            format = builder.build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("a decimal's facets reached a reader without their coherence check", e);
        }
        return new DecimalAtom(definition, format, methods());
    }

    public static final class DecimalAtom extends RuntimeAtom<DecimalType, BigDecimal> {

        private final DecimalFormat format;
        private final boolean beside;

        private DecimalAtom(DecimalType definition, DecimalFormat format, AtomMethods<DecimalAtom> methods) {
            this.format = format;
            this.beside = definition.totalDigits().isPresent() || definition.fractionDigits().isPresent()
                    || definition.members().isPresent();
            super(definition, methods);
        }

        /** The format, its refusals installed; it judges neither digit count nor {@code members}. */
        public DecimalFormat format() {
            return format;
        }

        @Override
        public BigDecimal read(CharSequence text, int begin, int end) {
            BigDecimal value = format.readBigDecimal(text, begin, end);
            if (beside) {
                judge(value, text, begin, end);
            }
            return value;
        }

        /** A facet beside the format judges the value once its text is written, which a refusal takes back. */
        @Override
        public void write(StringBuilder sink, BigDecimal value) {
            int from = sink.length();
            format.write(sink, value);
            if (beside) {
                try {
                    judge(value, sink, from, sink.length());
                } catch (AtomValidationException refused) {
                    sink.setLength(from);
                    throw refused;
                }
            }
        }

        private String readString(CharSequence text, int begin, int end) {
            if (!beside) {
                return format.readString(text, begin, end);
            }
            read(text, begin, end);
            return text.subSequence(begin, end).toString();
        }

        /** A facet beside the format needs the text's value, which the read gives and refuses in the write's words. */
        private void writeString(StringBuilder sink, String text) {
            if (!beside) {
                format.write(sink, text);
                return;
            }
            read(text);
            sink.append(text);
        }

        /** Both digit counts measure the value, never the spelling: "1, 1.0 and 1.00 are one value" (numeric.tn). */
        private void judge(BigDecimal value, CharSequence text, int from, int to) {
            DecimalType definition = definition();
            BigDecimal measured = value.stripTrailingZeros();
            if (definition.totalDigits().isPresent() && measured.precision() > definition.totalDigits().get()) {
                long td = definition.totalDigits().get();
                throw new AtomValidationException(Quote.of(text, from, to) + " has more than the maximum " + td
                        + " total significant digits", "at most " + td + " total significant digits");
            }
            // A negative scale, 1E+2's -2, is a whole number with no fraction digits at all.
            if (definition.fractionDigits().isPresent()
                    && Math.max(measured.scale(), 0) > definition.fractionDigits().get()) {
                long fd = definition.fractionDigits().get();
                throw new AtomValidationException(Quote.of(text, from, to) + " has more than the maximum " + fd
                        + " digits after the decimal point", "at most " + fd + " digits after the decimal point");
            }
            // §4.3's identity, and BigDecimal's own is not it: 2.50 and 2.5 are two objects and one number.
            if (definition.members().isPresent()) {
                List<BigDecimal> members = definition.members().get();
                if (members.stream().noneMatch(member -> value.compareTo(member) == 0)) {
                    throw new AtomValidationException(Quote.of(text, from, to) + " is not a member of this type -- "
                            + "expected one of " + members, "one of (" + members.stream().map(BigDecimal::toString)
                            .collect(Collectors.joining(", ")) + ")");
                }
            }
        }

        /** Scale is a spelling and no part of the value ([TSON-SCHEMA] §5.5): {@code 1.0} and {@code 1} are one. */
        @Override
        protected Object key(BigDecimal value) {
            return value.stripTrailingZeros();
        }

        @Override
        public AtomCarriage carriage() {
            return AtomCarriage.NUMBER;
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds; a refused value
     * write is worded as a read of the text the write makes.
     */
    private static final class Refusal implements DecimalFormat.ReadRefusal, DecimalFormat.WriteRefusal {

        static final Refusal INSTANCE = new Refusal();

        @Override
        public RuntimeException syntax(CharSequence text, int begin, int end, DecimalFormat format, Reason reason,
                int index) {
            return syntax(Quote.of(text, begin, end));
        }

        @Override
        public RuntimeException length(CharSequence text, int begin, int end, DecimalFormat format,
                Constraint constraint, long count, long bound) {
            return NumberRefusals.length("a decimal", constraint, bound);
        }

        @Override
        public RuntimeException bound(CharSequence text, int begin, int end, DecimalFormat format,
                Constraint constraint, BigDecimal bound) {
            return NumberRefusals.bound(Quote.of(text, begin, end), constraint, bound);
        }

        /** The exponent the format reads in is [TSON-DATA] §9.1's limit, since the value is not judged. */
        @Override
        public RuntimeException limit(CharSequence text, int begin, int end, DecimalFormat format, Limit limit,
                long bound, int index) {
            return limit(limit, bound);
        }

        @Override
        public RuntimeException syntax(CharSequence text, DecimalFormat format, Reason reason, int index) {
            return syntax(Quote.of(text));
        }

        @Override
        public RuntimeException length(DecimalFormat format, Constraint constraint, long count, long bound) {
            return NumberRefusals.length("a decimal", constraint, bound);
        }

        @Override
        public RuntimeException bound(CharSequence text, DecimalFormat format, Constraint constraint,
                BigDecimal bound) {
            return NumberRefusals.bound(Quote.of(text), constraint, bound);
        }

        @Override
        public RuntimeException limit(CharSequence text, DecimalFormat format, Limit limit, long bound, int index) {
            return limit(limit, bound);
        }

        private static AtomParseException syntax(String quoted) {
            return new AtomParseException(quoted + " is not a valid exact number -- only integer and float forms are "
                    + "accepted (§5.6); !number does not accept based-integer or the special values",
                    "an integer or float form");
        }

        private static RuntimeException limit(Limit limit, long bound) {
            return limit == Limit.EXPONENT ? NumberNarrowing.exponent(bound)
                    : new IllegalStateException("a decimal refused past " + limit);
        }
    }
}
