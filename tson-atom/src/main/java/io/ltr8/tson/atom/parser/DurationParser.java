package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.datetime.DurationConstraintException.Constraint;
import io.ltr8.datetime.DurationRefusal;
import io.ltr8.datetime.Durations;
import io.ltr8.datetime.SpanLimitException.Limit;
import io.ltr8.datetime.SpanSyntaxException.Reason;
import io.ltr8.datetime.SpanTextException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.base.WriteException;
import io.ltr8.tson.schema.temporal.DurationType;
import java.time.Duration;
import java.util.Optional;

/**
 * Parses and validates against meta's {@code duration_type} constructor ([TSON-SCHEMA] §5.5's {@code duration} atom):
 * elapsed time, as a signed exact decimal number of seconds. The lexical form puts a fraction on the seconds component
 * and nowhere else, so every duration is a terminating decimal count of seconds: {@code number}'s value space in
 * seconds, which is what makes {@code fraction_digits} and {@code multiple_of} exactly {@code number}'s own on that
 * count.
 *
 * <p>The text, the bounds, {@code fraction_digits} and {@code multiple_of} are judged by an
 * {@link io.ltr8.datetime.DurationParser} built once from {@link #constraints()}, in its order; {@link Durations}
 * states the form and the magnitude [TSON-DATA] §5.4 fixes, and {@link TemporalRefusal} words the refusals.
 */
public final class DurationParser implements AtomTypeParser<Duration> {

    /** §5.5's built-in annotation name -- {@code !duration}. */
    public static final String TYPENAME = "duration";

    /** {@code duration => !temporal.duration_type {}} -- the unconstrained duration. */
    public static final DurationParser UNCONSTRAINED = new DurationParser(DurationType.UNCONSTRAINED);

    private final DurationType constraints;
    private final io.ltr8.datetime.DurationParser<Duration> parser;

    /**
     * @throws IllegalStateException if the facets admit no duration, or name one past the magnitude, which coherence
     *         refuses
     */
    public DurationParser(DurationType constraints) {
        this.constraints = constraints;
        this.parser = TemporalRefusal.build(() -> {
            io.ltr8.datetime.DurationParser.Builder<Duration> builder = Durations.parser()
                    .reading(Duration::ofSeconds, new Refusal(constraints));
            constraints.min().ifPresent(builder::min);
            constraints.exclusiveMin().ifPresent(builder::exclusiveMin);
            constraints.max().ifPresent(builder::max);
            constraints.exclusiveMax().ifPresent(builder::exclusiveMax);
            constraints.fractionDigits().ifPresent(digits -> builder.fractionDigits(Math.toIntExact(digits)));
            constraints.multipleOf().ifPresent(builder::multipleOf);
            return builder.build();
        });
    }

    public DurationParser(Optional<Duration> min, Optional<Duration> max) {
        this(new DurationType(min, max));
    }

    public DurationType constraints() {
        return constraints;
    }

    @Override
    public Duration read(String text) {
        return parser.parse(text);
    }

    /** Throws this vocabulary's exception in its own words, so a refused read builds one exception. */
    private record Refusal(DurationType constraints) implements DurationRefusal<Duration> {

        @Override
        public Duration syntax(CharSequence text, int from, int to, Reason reason, int index) {
            throw TemporalRefusal.duration(text.toString(), reason);
        }

        /** No facet sets a length: the library's default maximum stands, and a text past it is refused. */
        @Override
        public Duration length(CharSequence text, int from, int to, Constraint constraint, int bound) {
            throw LengthRefusal.of(TYPENAME, bound);
        }

        @Override
        public Duration limit(CharSequence text, int from, int to, Limit limit, long bound, int index) {
            throw TemporalRefusal.limit(text.toString(), limit, bound, index, TYPENAME);
        }

        @Override
        public Duration constraint(CharSequence text, int from, int to, io.ltr8.datetime.DurationParser<?> parser,
                Constraint constraint, long seconds, int nano) {
            String quoted = text.toString();
            throw switch (constraint) {
                case FRACTION_DIGITS -> TemporalRefusal.fraction(quoted, constraints.fractionDigits(), TYPENAME);
                case MULTIPLE_OF -> TemporalRefusal.multiple(quoted, constraints.multipleOf().orElseThrow());
                default -> TemporalRefusal.spanBound(quoted, constraint.name(), constraints.min(),
                        constraints.exclusiveMin(), constraints.max(), constraints.exclusiveMax());
            };
        }
    }

    /** {@link Durations#text}, [TSON-DATA] §5.4's {@code PTnHnMnS}, its refusal a {@link WriteException}. */
    @Override
    public String write(Duration value) {
        try {
            return Durations.text(value);
        } catch (SpanTextException e) {
            throw TemporalRefusal.unwritable(value, e, TYPENAME);
        }
    }

    /**
     * Its own value, or the RFC 3339 duration text -- this family's wire form is text, so a component keeping the
     * spelling it validated loses nothing. The value is read first either way: a text target chooses the
     * representation, never the rules.
     */
    @Override
    public Optional<AtomType<?>> boundTo(Class<?> target) {
        return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(Duration.class, target);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof DurationParser that && constraints.equals(that.constraints);
    }

    @Override
    public int hashCode() {
        return constraints.hashCode();
    }

    @Override
    public String toString() {
        return "DurationParser[constraints=" + constraints + "]";
    }
}
