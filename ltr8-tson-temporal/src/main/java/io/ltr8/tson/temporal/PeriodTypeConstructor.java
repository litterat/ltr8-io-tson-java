package io.ltr8.tson.temporal;

import io.ltr8.datetime.PeriodConstraintException.Constraint;
import io.ltr8.datetime.PeriodFormat;
import io.ltr8.datetime.PeriodFormat.ReadRefusal;
import io.ltr8.datetime.PeriodFormat.WriteRefusal;
import io.ltr8.datetime.SpanLimitException.Limit;
import io.ltr8.datetime.SpanSyntaxException.Reason;
import io.ltr8.datetime.SpanTextException;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.temporal.schema.PeriodType;
import java.lang.invoke.MethodHandles;
import java.time.Period;

/**
 * temporal.tn's {@code period_type} as the atom held in a definition's place: its natural type {@link Period}; an
 * {@code int}, the total months, which a read makes without a {@link Period}; and the text as written. A value is
 * its total months ([TSON-SCHEMA] §5.5), where {@link Period#equals} separates {@code P1Y} from {@code P12M}.
 */
public final class PeriodTypeConstructor
        extends AtomTypeConstructor<PeriodType, PeriodTypeConstructor.PeriodAtom> {

    private static final String ATOM = "period";

    private static final AtomMethods.Through FORMAT = AtomMethods.through(MethodHandles.lookup(),
            PeriodAtom.class, "format", PeriodFormat.class);

    /** The total months straight onto the format: a lambda would box them. */
    private static final AtomMethods<PeriodAtom> METHODS = AtomMethods.stated(PeriodAtom.class)
            .atom(PeriodAtom.class, Period.class)
            .reads(PeriodAtom.class, FORMAT.read("readInt", int.class))
            .writes(PeriodAtom.class, FORMAT.write(int.class));

    private PeriodTypeConstructor(AtomMethods<PeriodAtom> methods) {
        super(PeriodType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<PeriodType, PeriodAtom> builder() {
        return builder(METHODS, PeriodTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    /** @throws IllegalStateException if the facets admit no period, which coherence refuses */
    @Override
    public PeriodAtom construct(PeriodType definition) {
        PeriodFormat format = TemporalRefusal.build(() -> {
            PeriodFormat.Builder builder = PeriodFormat.builder()
                    .readRefusal(Refusal.INSTANCE)
                    .writeRefusal(Refusal.INSTANCE);
            definition.min().ifPresent(builder::min);
            definition.exclusiveMin().ifPresent(builder::exclusiveMin);
            definition.max().ifPresent(builder::max);
            definition.exclusiveMax().ifPresent(builder::exclusiveMax);
            definition.multipleOf().ifPresent(builder::multipleOf);
            return builder.build();
        });
        return new PeriodAtom(definition, format, methods());
    }

    /** A period's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class PeriodAtom extends RuntimeAtom<PeriodType, Period> {

        private final PeriodFormat format;

        private PeriodAtom(PeriodType definition, PeriodFormat format, AtomMethods<PeriodAtom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public PeriodFormat format() {
            return format;
        }

        @Override
        public Period read(CharSequence text, int begin, int end) {
            return format.readPeriod(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, Period value) {
            format.write(sink, value);
        }

        @Override
        protected Object key(Period value) {
            return value.toTotalMonths();
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds. A write is handed
     * the text it makes of a period, so a refused value is worded as a read of that text.
     */
    private enum Refusal implements ReadRefusal, WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, PeriodFormat format, Reason reason,
                int index) {
            return TemporalRefusal.period(text, from, to, reason);
        }

        /** No facet sets a length: the library's default maximum stands, and a text past it is refused. */
        @Override
        public RuntimeException length(CharSequence text, int from, int to, PeriodFormat format,
                Constraint constraint, long count, long bound) {
            return LengthRefusal.of(ATOM, bound);
        }

        @Override
        public RuntimeException bound(CharSequence text, int from, int to, PeriodFormat format,
                Constraint constraint, Period bound) {
            return constraint == Constraint.MULTIPLE_OF ? TemporalRefusal.multiple(text, from, to, bound)
                    : TemporalRefusal.spanBound(text, from, to, constraint.name(), bound);
        }

        @Override
        public RuntimeException limit(CharSequence text, int from, int to, PeriodFormat format, Limit limit,
                long bound, int index) {
            return TemporalRefusal.limit(text, from, to, limit, bound, index, ATOM);
        }

        @Override
        public RuntimeException syntax(CharSequence text, PeriodFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException length(PeriodFormat format, Constraint constraint, long count, long bound) {
            return LengthRefusal.of(ATOM, bound);
        }

        @Override
        public RuntimeException bound(CharSequence text, PeriodFormat format, Constraint constraint,
                Period bound) {
            return bound(text, 0, text.length(), format, constraint, bound);
        }

        @Override
        public RuntimeException limit(CharSequence text, PeriodFormat format, Limit limit, long bound, int index) {
            return limit(text, 0, text.length(), format, limit, bound, index);
        }

        @Override
        public RuntimeException unwritable(PeriodFormat format, SpanTextException.Reason reason) {
            return TemporalRefusal.unwritable(reason, ATOM);
        }
    }
}
