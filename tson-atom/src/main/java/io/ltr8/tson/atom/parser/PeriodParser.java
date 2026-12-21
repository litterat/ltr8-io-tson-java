package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.datetime.PeriodConstraintException.Constraint;
import io.ltr8.datetime.PeriodRefusal;
import io.ltr8.datetime.Periods;
import io.ltr8.datetime.SpanLimitException.Limit;
import io.ltr8.datetime.SpanSyntaxException.Reason;
import io.ltr8.datetime.SpanTextException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.base.WriteException;
import io.ltr8.tson.schema.temporal.PeriodType;
import java.time.Period;
import java.util.Optional;

/**
 * Parses and validates against meta's {@code period_type} constructor ([TSON-SCHEMA] §5.5's {@code period} atom): a
 * calendar span, as a signed integer number of months. A span that is both calendar and clock is a record with a
 * {@code period} field and a {@code duration} field, the shape that keeps each half orderable.
 *
 * <p>The text, the bounds and {@code multiple_of} are judged by an {@link io.ltr8.datetime.PeriodParser} built once
 * from {@link #constraints()}, on the months, as {@link PeriodType#months} is; {@link Periods} states the form, and
 * {@link TemporalRefusal} words the refusals.
 */
public final class PeriodParser implements AtomTypeParser<Period> {

    /** §5.5's built-in annotation name -- {@code !period}. */
    public static final String TYPENAME = "period";

    /** {@code period => !temporal.period_type {}} -- the unconstrained period. */
    public static final PeriodParser UNCONSTRAINED = new PeriodParser(PeriodType.UNCONSTRAINED);

    private final PeriodType constraints;
    private final io.ltr8.datetime.PeriodParser<Period> parser;

    /** @throws IllegalStateException if the facets admit no period, which coherence refuses */
    public PeriodParser(PeriodType constraints) {
        this.constraints = constraints;
        this.parser = TemporalRefusal.build(() -> {
            io.ltr8.datetime.PeriodParser.Builder<Period> builder = Periods.parser()
                    .reading(Periods::of, new Refusal(constraints));
            constraints.min().ifPresent(builder::min);
            constraints.exclusiveMin().ifPresent(builder::exclusiveMin);
            constraints.max().ifPresent(builder::max);
            constraints.exclusiveMax().ifPresent(builder::exclusiveMax);
            constraints.multipleOf().ifPresent(builder::multipleOf);
            return builder.build();
        });
    }

    public PeriodParser(Optional<Period> min, Optional<Period> max) {
        this(new PeriodType(min, max));
    }

    public PeriodType constraints() {
        return constraints;
    }

    @Override
    public Period read(String text) {
        return parser.parse(text);
    }

    /** Throws this vocabulary's exception in its own words, so a refused read builds one exception. */
    private record Refusal(PeriodType constraints) implements PeriodRefusal<Period> {

        @Override
        public Period syntax(CharSequence text, int from, int to, Reason reason, int index) {
            throw TemporalRefusal.period(text.toString(), reason);
        }

        /** No facet sets a length: the library's default maximum stands, and a text past it is refused. */
        @Override
        public Period length(CharSequence text, int from, int to, Constraint constraint, int bound) {
            throw LengthRefusal.of(TYPENAME, bound);
        }

        @Override
        public Period limit(CharSequence text, int from, int to, Limit limit, long bound, int index) {
            throw TemporalRefusal.limit(text.toString(), limit, bound, index, TYPENAME);
        }

        @Override
        public Period constraint(CharSequence text, int from, int to, io.ltr8.datetime.PeriodParser<?> parser,
                Constraint constraint, int months) {
            throw constraint == Constraint.MULTIPLE_OF
                    ? TemporalRefusal.multiple(text.toString(), constraints.multipleOf().orElseThrow())
                    : TemporalRefusal.spanBound(text.toString(), constraint.name(), constraints.min(),
                            constraints.exclusiveMin(), constraints.max(), constraints.exclusiveMax());
        }
    }

    /** {@link Periods#text}, years carrying every whole twelve months, its refusal a {@link WriteException}. */
    @Override
    public String write(Period value) {
        try {
            return Periods.text(value);
        } catch (SpanTextException e) {
            throw TemporalRefusal.unwritable(value, e, TYPENAME);
        }
    }

    /**
     * Its own value, or the period text -- this family's wire form is text, so a component keeping the
     * spelling it validated loses nothing. The value is read first either way: a text target chooses the
     * representation, never the rules.
     */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(Period.class, target);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PeriodParser that && constraints.equals(that.constraints);
    }

    @Override
    public int hashCode() {
        return constraints.hashCode();
    }

    @Override
    public String toString() {
        return "PeriodParser[constraints=" + constraints + "]";
    }
}
