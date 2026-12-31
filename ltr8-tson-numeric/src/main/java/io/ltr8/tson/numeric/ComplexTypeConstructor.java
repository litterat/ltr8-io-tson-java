package io.ltr8.tson.numeric;

import io.ltr8.number.Complex;
import io.ltr8.number.ComplexFormat;
import io.ltr8.number.NumberConstraintException.Constraint;
import io.ltr8.number.NumberLimitException.Limit;
import io.ltr8.number.NumberSyntaxException.Reason;
import io.ltr8.tson.base.policy.LimitsPolicy;
import io.ltr8.tson.numeric.schema.ComplexType;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.NumberNarrowing;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.units.Quote;

/**
 * numeric.tn's {@code complex_type} as the atom held in a definition's place: its natural type {@code ltr8-number}'s
 * {@link Complex}, and the text as written. A {@code NUMBER} component is the format's {@code DECIMAL} and an
 * {@code INTEGER} one its {@code INTEGER}; the format has no rational and no binary-float part. The format reads a real
 * part alone, §5.6's {@code integer} and {@code float} forms, as a complex number of no imaginary part.
 */
public final class ComplexTypeConstructor
        extends AtomTypeConstructor<ComplexType, ComplexTypeConstructor.ComplexAtom> {

    private static final AtomMethods<ComplexAtom> METHODS = AtomMethods.stated(ComplexAtom.class)
            .atom(ComplexAtom.class, Complex.class);

    private ComplexTypeConstructor(AtomMethods<ComplexAtom> methods) {
        super(ComplexType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<ComplexType, ComplexAtom> builder() {
        return builder(METHODS, ComplexTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    /** @throws UnsupportedOperationException for a {@code RATIONAL}, {@code FLOAT32} or {@code FLOAT64} component */
    @Override
    public ComplexAtom construct(ComplexType definition) {
        ComplexFormat format = ComplexFormat.builder().allowPlusSign(true).allowLeadingPoint(true)
                .allowSeparators(true).maxLength(LimitsPolicy.MOST_NUMERIC_LITERAL_LENGTH)
                .component(component(definition.component()))
                .readRefusal(Refusal.INSTANCE)
                .writeRefusal(Refusal.INSTANCE).build();
        return new ComplexAtom(definition, format, methods());
    }

    private static ComplexFormat.Component component(ComplexType.Component component) {
        return switch (component) {
            case NUMBER -> ComplexFormat.Component.DECIMAL;
            case INTEGER -> ComplexFormat.Component.INTEGER;
            case RATIONAL, FLOAT32, FLOAT64 -> throw new UnsupportedOperationException("a complex_type of "
                    + "component " + component + " is not implemented: ltr8-number reads integer and decimal "
                    + "parts only");
        };
    }

    /** A complex number's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class ComplexAtom extends RuntimeAtom<ComplexType, Complex> {

        private final ComplexFormat format;

        private ComplexAtom(ComplexType definition, ComplexFormat format, AtomMethods<ComplexAtom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public ComplexFormat format() {
            return format;
        }

        @Override
        public Complex read(CharSequence text, int begin, int end) {
            return format.readComplex(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, Complex value) {
            format.write(sink, value);
        }

        /**
         * Its parts with their trailing zeros stripped. {@link Complex}'s own equality is its parts'
         * {@code BigDecimal.equals}, which separates {@code 1.0+2i} from {@code 1.00+2.0i}, and [TSON-SCHEMA] §5.5 puts
         * the value space outside the lexical one.
         */
        @Override
        protected Object key(Complex value) {
            return new Complex(value.real().stripTrailingZeros(), value.imaginary().stripTrailingZeros());
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds; a refused value
     * write is worded as a read of the text the write makes. A syntax refusal for a part with a point or an exponent
     * comes only of an integer component, which the format handed says.
     */
    private static final class Refusal implements ComplexFormat.ReadRefusal, ComplexFormat.WriteRefusal {

        static final Refusal INSTANCE = new Refusal();

        @Override
        public RuntimeException syntax(CharSequence text, int begin, int end, ComplexFormat format, Reason reason,
                int index) {
            return syntax(Quote.of(text, begin, end), reason, format);
        }

        @Override
        public RuntimeException length(CharSequence text, int begin, int end, ComplexFormat format,
                Constraint constraint, long count, long bound) {
            return length(constraint, bound);
        }

        @Override
        public RuntimeException limit(CharSequence text, int begin, int end, ComplexFormat format, Limit limit,
                long bound, int index) {
            return limit(limit, bound);
        }

        @Override
        public RuntimeException syntax(CharSequence text, ComplexFormat format, Reason reason, int index) {
            return syntax(Quote.of(text), reason, format);
        }

        @Override
        public RuntimeException length(ComplexFormat format, Constraint constraint, long count, long bound) {
            return length(constraint, bound);
        }

        @Override
        public RuntimeException limit(CharSequence text, ComplexFormat format, Limit limit, long bound, int index) {
            return limit(limit, bound);
        }

        private static RuntimeException length(Constraint constraint, long bound) {
            return NumberRefusals.length("a complex", constraint, bound);
        }

        private static RuntimeException limit(Limit limit, long bound) {
            return limit == Limit.EXPONENT ? NumberNarrowing.exponent(bound)
                    : new IllegalStateException("a complex read refused past " + limit);
        }

        private static RuntimeException syntax(String subject, Reason reason, ComplexFormat format) {
            if (reason == Reason.DECIMAL) {
                return new AtomValidationException(subject + " has a part that is not an integer, which component "
                        + "INTEGER refuses", "integer parts");
            }
            return format.component() == ComplexFormat.Component.INTEGER
                    ? new AtomParseException(subject + " is not a valid complex number -- only complex and integer "
                            + "forms of integer parts are accepted (component: INTEGER)", "a complex or integer form")
                    : new AtomParseException(subject + " is not a valid complex number -- only complex, integer, "
                            + "and float forms are accepted (§5.6)", "a complex, integer or float form");
        }
    }
}
