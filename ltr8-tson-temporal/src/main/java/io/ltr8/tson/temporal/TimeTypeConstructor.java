package io.ltr8.tson.temporal;

import io.ltr8.datetime.DateTimeLimitException.Limit;
import io.ltr8.datetime.DateTimeSyntaxException.Reason;
import io.ltr8.datetime.DateTimeTextException;
import io.ltr8.datetime.TimeConstraintException.Constraint;
import io.ltr8.datetime.TimeFormat;
import io.ltr8.datetime.TimeFormat.ReadRefusal;
import io.ltr8.datetime.TimeFormat.WriteRefusal;
import io.ltr8.datetime.ZReading;
import io.ltr8.datetime.ZeroOffset;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.temporal.schema.TimeType;
import java.time.LocalTime;
import java.time.OffsetTime;
import java.time.ZoneOffset;

/**
 * temporal.tn's {@code time_type} as the atom held in a definition's place: its natural type {@link OffsetTime}, the
 * offset kept as written; {@link LocalTime}, the value with no offset; and the text as written. A value is its time
 * of day in UTC ([TSON-SCHEMA] §5.5: the offset is a spelling), which wraps: {@code 23:30:00-02:00} is
 * {@code 01:30:00Z}. That is the one {@link LocalTime} a time has, two spellings of it giving the same one, where the
 * local time as written differs between them and is no value of the definition.
 *
 * <p>The format reads {@code Z} as RFC 3339 does, a known offset of zero, so a write of an offset of zero is
 * {@link ZeroOffset#KNOWN} for {@code Z} to be its spelling, the one [TSON-DATA] §5 gives a time in UTC; a
 * {@link LocalTime} is written so too.
 */
public final class TimeTypeConstructor extends AtomTypeConstructor<TimeType, TimeTypeConstructor.TimeAtom> {

    private static final String ATOM = "time";

    private static final AtomMethods<TimeAtom> METHODS = AtomMethods.stated(TimeAtom.class)
            .atom(TimeAtom.class, OffsetTime.class);

    private TimeTypeConstructor(AtomMethods<TimeAtom> methods) {
        super(TimeType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<TimeType, TimeAtom> builder() {
        return builder(METHODS, TimeTypeConstructor::new)
                .reads(LocalTime.class, (atom, text, begin, end) -> atom.format().readLocalTime(text, begin, end))
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(LocalTime.class, (atom, sink, value) -> atom.format().write(sink, value))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    /**
     * @throws IllegalStateException if the bounds admit no time, or {@code fraction_digits} lies outside 0-9, which
     *         coherence refuses
     */
    @Override
    public TimeAtom construct(TimeType definition) {
        TimeFormat format = TemporalRefusal.build(() -> {
            TimeFormat.Builder builder = TimeFormat.builder()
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
        return new TimeAtom(definition, format, methods());
    }

    /** A time's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class TimeAtom extends RuntimeAtom<TimeType, OffsetTime> {

        private final TimeFormat format;

        private TimeAtom(TimeType definition, TimeFormat format, AtomMethods<TimeAtom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public TimeFormat format() {
            return format;
        }

        @Override
        public OffsetTime read(CharSequence text, int begin, int end) {
            return format.readOffsetTime(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, OffsetTime value) {
            format.write(sink, value);
        }

        @Override
        protected Object key(OffsetTime value) {
            return value.withOffsetSameInstant(ZoneOffset.UTC).toLocalTime();
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds. A write is handed
     * the text it makes of a time, so a refused value is worded as a read of that text.
     */
    private enum Refusal implements ReadRefusal, WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, TimeFormat format, Reason reason,
                int index) {
            return TemporalRefusal.syntax(text, from, to, reason,
                    () -> ReadRefusal.detail(text, from, to, reason, index - from), ATOM, "full-time",
                    "HH:MM:SS[.fraction](Z|+HH:MM)");
        }

        @Override
        public RuntimeException bound(CharSequence text, int from, int to, TimeFormat format,
                Constraint constraint, OffsetTime bound) {
            return TemporalRefusal.bound(text, from, to, constraint.name(), bound);
        }

        @Override
        public RuntimeException fractionDigits(CharSequence text, int from, int to, TimeFormat format, long bound) {
            return TemporalRefusal.fraction(text, from, to, bound, ATOM);
        }

        @Override
        public RuntimeException limit(CharSequence text, int from, int to, TimeFormat format, Limit limit,
                long bound, int index) {
            return switch (limit) {
                case FRACTION_LENGTH -> TemporalRefusal.fractionLength(text, from, to, bound, index, ATOM);
            };
        }

        @Override
        public RuntimeException syntax(CharSequence text, TimeFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException bound(CharSequence text, TimeFormat format, Constraint constraint,
                OffsetTime bound) {
            return bound(text, 0, text.length(), format, constraint, bound);
        }

        @Override
        public RuntimeException fractionDigits(CharSequence text, TimeFormat format, long bound) {
            return fractionDigits(text, 0, text.length(), format, bound);
        }

        @Override
        public RuntimeException limit(CharSequence text, TimeFormat format, Limit limit, long bound, int index) {
            return limit(text, 0, text.length(), format, limit, bound, index);
        }

        @Override
        public RuntimeException unwritable(TimeFormat format, DateTimeTextException.Reason reason) {
            return TemporalRefusal.unwritable(reason, ATOM);
        }
    }
}
