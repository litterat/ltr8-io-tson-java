package io.ltr8.tson.numeric;

import io.ltr8.number.NumberConstraintException.Constraint;
import io.ltr8.number.NumberSyntaxException.Reason;
import io.ltr8.number.Rational;
import io.ltr8.number.RationalFormat;
import io.ltr8.number.RationalValue;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.numeric.schema.RationalType;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.units.Quote;

/**
 * numeric.tn's {@code rational_type} as the atom held in a definition's place: its natural type {@link TsonRational},
 * which the format's {@link RationalFormat#readValue} builds from the fraction it admits, {@code ltr8-number}'s
 * {@link Rational} beside it, and the text as written. Only §7.6's {@code rational} form is read. Every facet is an
 * option of one {@code ltr8-number} {@link RationalFormat}, so {@link RationalAtom#format()} judges them all.
 */
public final class RationalTypeConstructor
        extends AtomTypeConstructor<RationalType, RationalTypeConstructor.RationalAtom> {

    private static final AtomMethods<RationalAtom> METHODS = AtomMethods.stated(RationalAtom.class)
            .atom(RationalAtom.class, TsonRational.class);

    private RationalTypeConstructor(AtomMethods<RationalAtom> methods) {
        super(RationalType.class, methods);
    }

    public static Builder<RationalType, RationalAtom> builder() {
        return builder(METHODS, RationalTypeConstructor::new)
                .reads(Rational.class, (atom, text, begin, end) -> atom.format().readRational(text, begin, end))
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(Rational.class, (atom, sink, value) -> atom.format().write(sink, value))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    /** @throws IllegalStateException if the facets admit no value, which coherence refuses */
    @Override
    public RationalAtom construct(RationalType definition) {
        RationalFormat.Builder builder = RationalFormat.builder().allowPlusSign(true).allowSeparators(true)
                .maxLength(LimitsPolicy.MOST_NUMERIC_LITERAL_LENGTH)
                .readRefusal(Refusal.INSTANCE)
                .writeRefusal(Refusal.INSTANCE);
        definition.min().ifPresent(builder::min);
        definition.exclusiveMin().ifPresent(builder::exclusiveMin);
        definition.max().ifPresent(builder::max);
        definition.exclusiveMax().ifPresent(builder::exclusiveMax);
        definition.multipleOf().ifPresent(builder::multipleOf);
        RationalFormat format;
        try {
            format = builder.build();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("a rational's facets reached a reader without their coherence check", e);
        }
        return new RationalAtom(definition, format, methods());
    }

    public static final class RationalAtom extends RuntimeAtom<RationalType, TsonRational> {

        private final RationalFormat format;

        private RationalAtom(RationalType definition, RationalFormat format, AtomMethods<RationalAtom> methods) {
            this.format = format;
            super(definition, methods);
        }

        public RationalFormat format() {
            return format;
        }

        @Override
        public TsonRational read(CharSequence text, int begin, int end) {
            return format.readValue(text, begin, end, VALUE);
        }

        /**
         * What {@code value} makes of the fraction {@code text} names, judged as {@link #read(CharSequence)} judges
         * it. Not a read a position binds to: a caller with a type of its own registers one, through
         * {@link #format()}.
         */
        public <V> V readValue(CharSequence text, RationalValue<V> value) {
            return format.readValue(text, value);
        }

        @Override
        public void write(StringBuilder sink, TsonRational value) {
            format.write(sink, value.numerator(), value.denominator());
        }

        /** The write's refusal words the verdict, so a value is refused as a write of it would be. */
        @Override
        public void validate(TsonRational value) {
            format.write(new StringBuilder(), value.numerator(), value.denominator());
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds; a refused value
     * write is worded as a read of the text the write makes.
     */
    private static final class Refusal implements RationalFormat.ReadRefusal, RationalFormat.WriteRefusal {

        static final Refusal INSTANCE = new Refusal();

        @Override
        public RuntimeException syntax(CharSequence text, int begin, int end, RationalFormat format, Reason reason,
                int index) {
            return syntax(Quote.of(text, begin, end));
        }

        @Override
        public RuntimeException length(CharSequence text, int begin, int end, RationalFormat format,
                Constraint constraint, long count, long bound) {
            return NumberRefusals.length("a rational", constraint, bound);
        }

        @Override
        public RuntimeException bound(CharSequence text, int begin, int end, RationalFormat format,
                Constraint constraint, Rational bound) {
            return NumberRefusals.bound(Quote.of(text, begin, end), constraint, bound);
        }

        @Override
        public RuntimeException syntax(CharSequence text, RationalFormat format, Reason reason, int index) {
            return syntax(Quote.of(text));
        }

        @Override
        public RuntimeException length(RationalFormat format, Constraint constraint, long count, long bound) {
            return NumberRefusals.length("a rational", constraint, bound);
        }

        @Override
        public RuntimeException bound(CharSequence text, RationalFormat format, Constraint constraint,
                Rational bound) {
            return NumberRefusals.bound(Quote.of(text), constraint, bound);
        }

        private static AtomParseException syntax(String quoted) {
            return new AtomParseException(quoted + " is not a valid rational -- expected numerator/denominator, e.g. "
                    + "\"2/3\" (§7.6)", "a rational form");
        }
    }

    private static final RationalValue<TsonRational> VALUE = TsonRational::new;
}
