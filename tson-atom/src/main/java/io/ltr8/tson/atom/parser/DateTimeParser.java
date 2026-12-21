package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.datetime.DateTimeConstraintException.Constraint;
import io.ltr8.datetime.DateTimeLimitException.Limit;
import io.ltr8.datetime.DateTimeRefusal;
import io.ltr8.datetime.DateTimeSyntaxException.Reason;
import io.ltr8.datetime.DateTimeTextException;
import io.ltr8.datetime.DateTimes;
import io.ltr8.datetime.ZReading;
import io.ltr8.datetime.ZeroOffset;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.base.WriteException;
import io.ltr8.tson.schema.temporal.DateTimeType;
import java.time.OffsetDateTime;
import java.util.Optional;

/**
 * Parses and validates against meta's {@code datetime_type} constructor (§5.4's {@code datetime} atom, RFC 3339
 * {@code date-time}). The text, the bounds and {@code fraction_digits} are judged by an
 * {@link io.ltr8.datetime.DateTimeParser} built once from {@link #constraints()}, in its order, the instant that
 * {@link DateTimeType#INSTANT_ORDER} is; {@link TemporalRefusal} words its refusals. A leap second is refused as
 * {@link TimeParser} refuses it: second {@code 60} is not an instant on the UTC timeline core's {@code datetime} is.
 */
public final class DateTimeParser implements AtomTypeParser<OffsetDateTime> {

    /** §5.4's built-in annotation name -- {@code !datetime}. */
    public static final String TYPENAME = "datetime";

    /** {@code datetime => !temporal.datetime_type {}} -- the unconstrained datetime, §5.4's {@code !datetime}. */
    public static final DateTimeParser UNCONSTRAINED = new DateTimeParser(DateTimeType.UNCONSTRAINED);

    private final DateTimeType constraints;
    private final io.ltr8.datetime.DateTimeParser<OffsetDateTime> parser;

    /**
     * @throws IllegalStateException if the bounds admit no instant, or {@code fraction_digits} lies outside 0-9,
     *         which coherence refuses
     */
    public DateTimeParser(DateTimeType constraints) {
        this.constraints = constraints;
        this.parser = TemporalRefusal.build(() -> {
            io.ltr8.datetime.DateTimeParser.Builder<OffsetDateTime> builder = DateTimes.parser()
                    .zReading(ZReading.RFC_3339).reading(DateTimes::of, new Refusal(constraints));
            constraints.min().ifPresent(builder::min);
            constraints.exclusiveMin().ifPresent(builder::exclusiveMin);
            constraints.max().ifPresent(builder::max);
            constraints.exclusiveMax().ifPresent(builder::exclusiveMax);
            constraints.fractionDigits().ifPresent(digits -> builder.fractionDigits(Math.toIntExact(digits)));
            return builder.build();
        });
    }

    public DateTimeParser(Optional<OffsetDateTime> min, Optional<OffsetDateTime> max) {
        this(new DateTimeType(min, max));
    }

    public DateTimeType constraints() {
        return constraints;
    }

    @Override
    public OffsetDateTime read(String text) {
        return parser.parse(text);
    }

    /** Throws this vocabulary's exception in its own words, so a refused read builds one exception. */
    private record Refusal(DateTimeType constraints) implements DateTimeRefusal<OffsetDateTime> {

        @Override
        public OffsetDateTime syntax(CharSequence text, int from, int to, Reason reason, int index) {
            throw TemporalRefusal.syntax(text.toString(), reason, index,
                    () -> DateTimeRefusal.detail(text, from, to, reason, index), "datetime", "date-time",
                    "YYYY-MM-DDTHH:MM:SS[.fraction](Z|+HH:MM)");
        }

        @Override
        public OffsetDateTime constraint(CharSequence text, int from, int to, io.ltr8.datetime.DateTimeParser<?> parser,
                Constraint constraint, int year, int month, int day, int hour, int minute, int second, int nano,
                int offsetSeconds, boolean unknownOffset) {
            throw constraint == Constraint.FRACTION_DIGITS
                    ? TemporalRefusal.fraction(text.toString(), constraints.fractionDigits(), "datetime")
                    : TemporalRefusal.bound(text.toString(), constraint.name(), constraints.min(),
                            constraints.exclusiveMin(), constraints.max(), constraints.exclusiveMax());
        }

        @Override
        public OffsetDateTime limit(CharSequence text, int from, int to, Limit limit, int bound, int index) {
            throw switch (limit) {
                case FRACTION_LENGTH -> TemporalRefusal.fractionLength(text.toString(), bound, index, "datetime");
            };
        }
    }

    /**
     * {@link DateTimes#text}, its refusal a {@link WriteException}. An offset of 0 is written {@code Z}, the spelling
     * [TSON-DATA] §5 gives an instant: the value holds no mark that would say otherwise.
     */
    @Override
    public String write(OffsetDateTime value) {
        try {
            return DateTimes.text(value, ZeroOffset.UNKNOWN);
        } catch (DateTimeTextException e) {
            throw TemporalRefusal.unwritable(value, e, "datetime");
        }
    }

    /**
     * Its own value, or the RFC 3339 text -- this family's wire form is text, so a component keeping the
     * spelling it validated loses nothing. The value is read first either way: a text target chooses the
     * representation, never the rules.
     */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(OffsetDateTime.class, target);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof DateTimeParser that && constraints.equals(that.constraints);
    }

    @Override
    public int hashCode() {
        return constraints.hashCode();
    }

    @Override
    public String toString() {
        return "DateTimeParser[constraints=" + constraints + "]";
    }
}
