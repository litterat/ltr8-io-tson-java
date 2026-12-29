package io.ltr8.tson.temporal;

import io.ltr8.datetime.DurationConstraintException.Constraint;
import io.ltr8.datetime.DurationFormat;
import io.ltr8.datetime.DurationFormat.ReadRefusal;
import io.ltr8.datetime.DurationFormat.WriteRefusal;
import io.ltr8.datetime.SpanLimitException.Limit;
import io.ltr8.datetime.SpanSyntaxException.Reason;
import io.ltr8.datetime.SpanTextException;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.temporal.schema.DurationType;
import java.lang.invoke.MethodHandles;
import java.time.Duration;

/**
 * temporal.tn's {@code duration_type} as the atom held in a definition's place: its natural type {@link Duration};
 * a {@code long}, its nanoseconds, which hold every duration since [TSON-DATA] §5.4 fixes the magnitude at
 * 2<sup>63</sup> - 1 of them, and which a read makes without a {@link Duration}; and the text as written. Every facet
 * is an option of the format, which also states the form and the magnitude.
 */
public final class DurationTypeConstructor
        extends AtomTypeConstructor<DurationType, DurationTypeConstructor.DurationAtom> {

    private static final String ATOM = "duration";

    private static final AtomMethods.Through FORMAT = AtomMethods.through(MethodHandles.lookup(),
            DurationAtom.class, "format", DurationFormat.class);

    /** The nanoseconds straight onto the format: a lambda would box them. */
    private static final AtomMethods<DurationAtom> METHODS = AtomMethods.stated(DurationAtom.class)
            .atom(DurationAtom.class, Duration.class)
            .reads(DurationAtom.class, FORMAT.read("readLong", long.class))
            .writes(DurationAtom.class, FORMAT.write(long.class));

    private DurationTypeConstructor(AtomMethods<DurationAtom> methods) {
        super(DurationType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<DurationType, DurationAtom> builder() {
        return builder(METHODS, DurationTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    /**
     * @throws IllegalStateException if the facets admit no duration, or name one past the magnitude, which coherence
     *         refuses
     */
    @Override
    public DurationAtom construct(DurationType definition) {
        DurationFormat format = TemporalRefusal.build(() -> {
            DurationFormat.Builder builder = DurationFormat.builder()
                    .readRefusal(Refusal.INSTANCE)
                    .writeRefusal(Refusal.INSTANCE);
            definition.min().ifPresent(builder::min);
            definition.exclusiveMin().ifPresent(builder::exclusiveMin);
            definition.max().ifPresent(builder::max);
            definition.exclusiveMax().ifPresent(builder::exclusiveMax);
            definition.fractionDigits().ifPresent(builder::fractionDigits);
            definition.multipleOf().ifPresent(builder::multipleOf);
            return builder.build();
        });
        return new DurationAtom(definition, format, methods());
    }

    /** A duration's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class DurationAtom extends RuntimeAtom<DurationType, Duration> {

        private final DurationFormat format;

        private DurationAtom(DurationType definition, DurationFormat format, AtomMethods<DurationAtom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public DurationFormat format() {
            return format;
        }

        @Override
        public Duration read(CharSequence text, int begin, int end) {
            return format.readDuration(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, Duration value) {
            format.write(sink, value);
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds. A write is handed
     * the text it makes of a duration, so a refused value is worded as a read of that text.
     */
    private enum Refusal implements ReadRefusal, WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, DurationFormat format, Reason reason,
                int index) {
            return TemporalRefusal.duration(text, from, to, reason);
        }

        /** No facet sets a length: the library's default maximum stands, and a text past it is refused. */
        @Override
        public RuntimeException length(CharSequence text, int from, int to, DurationFormat format,
                Constraint constraint, long count, long bound) {
            return LengthRefusal.of(ATOM, bound);
        }

        @Override
        public RuntimeException bound(CharSequence text, int from, int to, DurationFormat format,
                Constraint constraint, Duration bound) {
            return constraint == Constraint.MULTIPLE_OF ? TemporalRefusal.multiple(text, from, to, bound)
                    : TemporalRefusal.spanBound(text, from, to, constraint.name(), bound);
        }

        @Override
        public RuntimeException fractionDigits(CharSequence text, int from, int to, DurationFormat format,
                long bound) {
            return TemporalRefusal.fraction(text, from, to, bound, ATOM);
        }

        @Override
        public RuntimeException limit(CharSequence text, int from, int to, DurationFormat format, Limit limit,
                long bound, int index) {
            return TemporalRefusal.limit(text, from, to, limit, bound, index, ATOM);
        }

        @Override
        public RuntimeException syntax(CharSequence text, DurationFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException length(DurationFormat format, Constraint constraint, long count, long bound) {
            return LengthRefusal.of(ATOM, bound);
        }

        @Override
        public RuntimeException bound(CharSequence text, DurationFormat format, Constraint constraint,
                Duration bound) {
            return bound(text, 0, text.length(), format, constraint, bound);
        }

        @Override
        public RuntimeException fractionDigits(CharSequence text, DurationFormat format, long bound) {
            return fractionDigits(text, 0, text.length(), format, bound);
        }

        @Override
        public RuntimeException limit(CharSequence text, DurationFormat format, Limit limit, long bound, int index) {
            return limit(text, 0, text.length(), format, limit, bound, index);
        }

        @Override
        public RuntimeException unwritable(DurationFormat format, SpanTextException.Reason reason) {
            return TemporalRefusal.unwritable(reason, ATOM);
        }
    }
}
