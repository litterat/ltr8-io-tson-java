package io.ltr8.tson.atom.parser;

import io.ltr8.datetime.DateTimeConstraintException.Constraint;
import io.ltr8.datetime.DateTimeReader;
import io.ltr8.datetime.DateTimeRefusal;
import io.ltr8.datetime.DateTimeSyntaxException.Reason;
import io.ltr8.datetime.DateTimeTextException;
import io.ltr8.datetime.DateTimes;
import io.ltr8.tson.atom.AtomType;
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
    private final DateTimeReader<OffsetDateTime> reader;

    /**
     * @throws IllegalStateException if the bounds admit no instant, or {@code fraction_digits} lies outside 0-9,
     *         which coherence refuses
     */
    public DateTimeParser(DateTimeType constraints) {
        this.constraints = constraints;
        this.reader = TemporalRefusal.build(() -> {
            io.ltr8.datetime.DateTimeParser.Builder builder = DateTimes.parser();
            constraints.min().ifPresent(builder::min);
            constraints.exclusiveMin().ifPresent(builder::exclusiveMin);
            constraints.max().ifPresent(builder::max);
            constraints.exclusiveMax().ifPresent(builder::exclusiveMax);
            constraints.fractionDigits().ifPresent(digits -> builder.fractionDigits(Math.toIntExact(digits)));
            return builder.build();
        }).reader(DateTimes::of, new Refusal(constraints));
    }

    public DateTimeParser(Optional<OffsetDateTime> min, Optional<OffsetDateTime> max) {
        this(new DateTimeType(min, max));
    }

    public DateTimeType constraints() {
        return constraints;
    }

    @Override
    public OffsetDateTime read(String text) {
        return reader.read(text);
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
        public OffsetDateTime constraint(CharSequence text, int from, int to, io.ltr8.datetime.DateTimeParser parser,
                Constraint constraint, int year, int month, int day, int hour, int minute, int second, int nano,
                int offsetSeconds, boolean unknownOffset) {
            throw constraint == Constraint.FRACTION_DIGITS
                    ? TemporalRefusal.fraction(text.toString(), constraints.fractionDigits(), "datetime")
                    : TemporalRefusal.bound(text.toString(), constraint.name(), constraints.min(),
                            constraints.exclusiveMin(), constraints.max(), constraints.exclusiveMax());
        }
    }

    /** {@link DateTimes#text}, its refusal a {@link WriteException}. */
    @Override
    public String write(OffsetDateTime value) {
        try {
            return DateTimes.text(value);
        } catch (DateTimeTextException e) {
            throw TemporalRefusal.unwritable(e, "datetime");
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
