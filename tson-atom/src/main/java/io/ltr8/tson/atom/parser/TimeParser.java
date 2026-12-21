package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.datetime.DateTimeLimitException.Limit;
import io.ltr8.datetime.DateTimeSyntaxException.Reason;
import io.ltr8.datetime.DateTimeTextException;
import io.ltr8.datetime.TimeConstraintException.Constraint;
import io.ltr8.datetime.TimeRefusal;
import io.ltr8.datetime.Times;
import io.ltr8.datetime.ZReading;
import io.ltr8.datetime.ZeroOffset;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.base.WriteException;
import io.ltr8.tson.schema.temporal.TimeType;
import java.time.OffsetTime;
import java.util.Optional;

/**
 * Parses and validates against meta's {@code time_type} constructor (§5.4's {@code time} atom, RFC 3339
 * {@code full-time}). The text, the bounds and {@code fraction_digits} are judged by an
 * {@link io.ltr8.datetime.TimeParser} built once from {@link #constraints()}, in its order, the time of day in UTC
 * that {@link TimeType#INSTANT_ORDER} is; {@link TemporalRefusal} words its refusals. A leap second is refused as a
 * parse error: {@code 23:59:60} is not a time of day on {@code [00:00:00, 24:00:00)} ([TSON-DATA] §5.4).
 */
public final class TimeParser implements AtomTypeParser<OffsetTime> {

    /** §5.4's built-in annotation name -- {@code !time}. */
    public static final String TYPENAME = "time";

    /** {@code time => !temporal.time_type {}} -- the unconstrained time, §5.4's {@code !time}. */
    public static final TimeParser UNCONSTRAINED = new TimeParser(TimeType.UNCONSTRAINED);

    private final TimeType constraints;
    private final io.ltr8.datetime.TimeParser<OffsetTime> parser;

    /**
     * @throws IllegalStateException if the bounds admit no time, or {@code fraction_digits} lies outside 0-9, which
     *         coherence refuses
     */
    public TimeParser(TimeType constraints) {
        this.constraints = constraints;
        this.parser = TemporalRefusal.build(() -> {
            io.ltr8.datetime.TimeParser.Builder<OffsetTime> builder = Times.parser()
                    .zReading(ZReading.RFC_3339).reading(Times::of, new Refusal(constraints));
            constraints.min().ifPresent(builder::min);
            constraints.exclusiveMin().ifPresent(builder::exclusiveMin);
            constraints.max().ifPresent(builder::max);
            constraints.exclusiveMax().ifPresent(builder::exclusiveMax);
            constraints.fractionDigits().ifPresent(digits -> builder.fractionDigits(Math.toIntExact(digits)));
            return builder.build();
        });
    }

    public TimeParser(Optional<OffsetTime> min, Optional<OffsetTime> max) {
        this(new TimeType(min, max));
    }

    public TimeType constraints() {
        return constraints;
    }

    @Override
    public OffsetTime read(String text) {
        return parser.parse(text);
    }

    /** Throws this vocabulary's exception in its own words, so a refused read builds one exception. */
    private record Refusal(TimeType constraints) implements TimeRefusal<OffsetTime> {

        @Override
        public OffsetTime syntax(CharSequence text, int from, int to, Reason reason, int index) {
            throw TemporalRefusal.syntax(text.toString(), reason, index,
                    () -> TimeRefusal.detail(text, from, to, reason, index), "time", "full-time",
                    "HH:MM:SS[.fraction](Z|+HH:MM)");
        }

        @Override
        public OffsetTime constraint(CharSequence text, int from, int to, io.ltr8.datetime.TimeParser<?> parser,
                Constraint constraint, int hour, int minute, int second, int nano, int offsetSeconds,
                boolean unknownOffset) {
            throw constraint == Constraint.FRACTION_DIGITS
                    ? TemporalRefusal.fraction(text.toString(), constraints.fractionDigits(), "time")
                    : TemporalRefusal.bound(text.toString(), constraint.name(), constraints.min(),
                            constraints.exclusiveMin(), constraints.max(), constraints.exclusiveMax());
        }

        @Override
        public OffsetTime limit(CharSequence text, int from, int to, Limit limit, int bound, int index) {
            throw switch (limit) {
                case FRACTION_LENGTH -> TemporalRefusal.fractionLength(text.toString(), bound, index, "time");
            };
        }
    }

    /**
     * {@link Times#text}, its refusal a {@link WriteException}. An offset of 0 is written {@code Z}, the spelling
     * [TSON-DATA] §5 gives an instant: the value holds no mark that would say otherwise.
     */
    @Override
    public String write(OffsetTime value) {
        try {
            return Times.text(value, ZeroOffset.UNKNOWN);
        } catch (DateTimeTextException e) {
            throw TemporalRefusal.unwritable(value, e, "time");
        }
    }

    /**
     * Its own value, or the RFC 3339 text -- this family's wire form is text, so a component keeping the
     * spelling it validated loses nothing. The value is read first either way: a text target chooses the
     * representation, never the rules.
     */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(OffsetTime.class, target);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof TimeParser that && constraints.equals(that.constraints);
    }

    @Override
    public int hashCode() {
        return constraints.hashCode();
    }

    @Override
    public String toString() {
        return "TimeParser[constraints=" + constraints + "]";
    }
}
