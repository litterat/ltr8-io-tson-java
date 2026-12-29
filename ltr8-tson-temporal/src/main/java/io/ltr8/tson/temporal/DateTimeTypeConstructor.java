package io.ltr8.tson.temporal;

import io.ltr8.datetime.DateTimeConstraintException.Constraint;
import io.ltr8.datetime.DateTimeFormat;
import io.ltr8.datetime.DateTimeFormat.ReadRefusal;
import io.ltr8.datetime.DateTimeFormat.WriteRefusal;
import io.ltr8.datetime.DateTimeLimitException.Limit;
import io.ltr8.datetime.DateTimeSyntaxException.Reason;
import io.ltr8.datetime.DateTimeTextException;
import io.ltr8.datetime.ZReading;
import io.ltr8.datetime.ZeroOffset;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.temporal.schema.DateTimeType;
import java.time.Instant;
import java.time.OffsetDateTime;

/**
 * temporal.tn's {@code datetime_type} as the atom held in a definition's place: its natural type
 * {@link OffsetDateTime}, the offset kept as written; {@link Instant}, the value with no offset; and the text as
 * written. A value's identity is its instant ([TSON-SCHEMA] §5.5: the offset is a spelling).
 *
 * <p>The format reads {@code Z} as RFC 3339 does, a known offset of zero, so a write of an offset of zero, an
 * {@link Instant}'s among them, is {@link ZeroOffset#KNOWN} for {@code Z} to be its spelling, the one [TSON-DATA] §5
 * gives an instant.
 */
public final class DateTimeTypeConstructor
        extends AtomTypeConstructor<DateTimeType, DateTimeTypeConstructor.DateTimeAtom> {

    private static final String ATOM = "datetime";

    private static final AtomMethods<DateTimeAtom> METHODS = AtomMethods.stated(DateTimeAtom.class)
            .atom(DateTimeAtom.class, OffsetDateTime.class);

    private DateTimeTypeConstructor(AtomMethods<DateTimeAtom> methods) {
        super(DateTimeType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<DateTimeType, DateTimeAtom> builder() {
        return builder(METHODS, DateTimeTypeConstructor::new)
                .reads(Instant.class, (atom, text, begin, end) -> atom.format().readInstant(text, begin, end))
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(Instant.class, (atom, sink, value) -> atom.format().write(sink, value))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    /**
     * @throws IllegalStateException if the bounds admit no instant, or {@code fraction_digits} lies outside 0-9,
     *         which coherence refuses
     */
    @Override
    public DateTimeAtom construct(DateTimeType definition) {
        DateTimeFormat format = TemporalRefusal.build(() -> {
            DateTimeFormat.Builder builder = DateTimeFormat.builder()
                    .zReading(ZReading.RFC_3339)
                    .zeroOffset(ZeroOffset.KNOWN)
                    .readRefusal(Refusal.INSTANCE)
                    .writeRefusal(Refusal.INSTANCE);
            definition.min().ifPresent(builder::min);
            definition.exclusiveMin().ifPresent(builder::exclusiveMin);
            definition.max().ifPresent(builder::max);
            definition.exclusiveMax().ifPresent(builder::exclusiveMax);
            definition.fractionDigits().ifPresent(builder::fractionDigits);
            return builder.build();
        });
        return new DateTimeAtom(definition, format, methods());
    }

    /** A datetime's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class DateTimeAtom extends RuntimeAtom<DateTimeType, OffsetDateTime> {

        private final DateTimeFormat format;

        private DateTimeAtom(DateTimeType definition, DateTimeFormat format, AtomMethods<DateTimeAtom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public DateTimeFormat format() {
            return format;
        }

        @Override
        public OffsetDateTime read(CharSequence text, int begin, int end) {
            return format.readOffsetDateTime(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, OffsetDateTime value) {
            format.write(sink, value);
        }

        @Override
        protected Object key(OffsetDateTime value) {
            return value.toInstant();
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds. A write is handed
     * the text it makes of a date-time or an instant, so a refused value is worded as a read of that text.
     */
    private enum Refusal implements ReadRefusal, WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, DateTimeFormat format, Reason reason,
                int index) {
            return TemporalRefusal.syntax(text, from, to, reason,
                    () -> ReadRefusal.detail(text, from, to, reason, index - from), ATOM, "date-time",
                    "YYYY-MM-DDTHH:MM:SS[.fraction](Z|+HH:MM)");
        }

        @Override
        public RuntimeException bound(CharSequence text, int from, int to, DateTimeFormat format,
                Constraint constraint, OffsetDateTime bound) {
            return TemporalRefusal.bound(text, from, to, constraint.name(), bound);
        }

        @Override
        public RuntimeException fractionDigits(CharSequence text, int from, int to, DateTimeFormat format,
                long bound) {
            return TemporalRefusal.fraction(text, from, to, bound, ATOM);
        }

        @Override
        public RuntimeException limit(CharSequence text, int from, int to, DateTimeFormat format, Limit limit,
                long bound, int index) {
            return switch (limit) {
                case FRACTION_LENGTH -> TemporalRefusal.fractionLength(text, from, to, bound, index, ATOM);
            };
        }

        @Override
        public RuntimeException syntax(CharSequence text, DateTimeFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException bound(CharSequence text, DateTimeFormat format, Constraint constraint,
                OffsetDateTime bound) {
            return bound(text, 0, text.length(), format, constraint, bound);
        }

        @Override
        public RuntimeException fractionDigits(CharSequence text, DateTimeFormat format, long bound) {
            return fractionDigits(text, 0, text.length(), format, bound);
        }

        @Override
        public RuntimeException limit(CharSequence text, DateTimeFormat format, Limit limit, long bound, int index) {
            return limit(text, 0, text.length(), format, limit, bound, index);
        }

        @Override
        public RuntimeException unwritable(DateTimeFormat format, DateTimeTextException.Reason reason) {
            return TemporalRefusal.unwritable(reason, ATOM);
        }
    }
}
