package io.ltr8.datetime;

import io.ltr8.datetime.DurationConstraintException.Constraint;
import io.ltr8.datetime.SpanSyntaxException.Reason;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Reads a duration as {@link Durations#parse} does and judges it against the options: from {@link Durations#parser()}.
 * Immutable, and safe to share between threads.
 *
 * <p>A duration is judged against {@code fractionDigits}, then its lower bound, {@code min} or {@code exclusiveMin},
 * then its upper, {@code max} or {@code exclusiveMax}, then {@code multipleOf}. The bounds compare the signed value,
 * as {@link Duration#compareTo} does, so {@code -PT1H} is less than {@code PT0S}; {@code multipleOf} judges the
 * magnitude, so {@code -PT30M} is a multiple of {@code PT15M}.
 *
 * <p>The caller decides what a parse builds: {@link #parse(CharSequence, DurationValue, DurationRefusal)} takes the
 * function that makes the value and the one that answers a refusal, and {@link #reader} binds the two once.
 * {@link #parse(CharSequence)} is that form with {@code Duration::ofSeconds} and {@link DurationRefusal#throwing()}.
 * {@code tryParse}, {@code isValid} and {@link #violation} consult no caller's function: they state what the options
 * admit.
 *
 * <p>Text is read as {@link Durations} reads it: copied only to build a refusal, and taken whole or as a range
 * {@code [from, to)}, or a range of octets in a {@code byte[]}. It must not change during a call, and nothing
 * retains it after the call returns.
 */
public final class DurationParser {

    /** The parser of every duration: no option set. */
    public static final DurationParser ANY = Durations.parser().build();

    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    private static final DurationValue<Duration> NEW = Duration::ofSeconds;
    private static final DurationValue<Optional<Duration>> PRESENT = (seconds, nano) ->
            Optional.of(Duration.ofSeconds(seconds, nano));
    private static final DurationRefusal<Optional<Duration>> EMPTY = new Answer<>(Optional.empty());
    private static final DurationValue<Boolean> ADMITTED = (seconds, nano) -> Boolean.TRUE;
    private static final DurationRefusal<Boolean> REFUSED = new Answer<>(Boolean.FALSE);

    /** Each null where unset. */
    private final Duration min;
    private final Duration exclusiveMin;
    private final Duration max;
    private final Duration exclusiveMax;
    private final Integer fractionDigits;
    private final Duration multipleOf;
    private final int fractionStep;
    /** Each bound in nanoseconds, which every one fits, so that a duration read is judged on its sum. */
    private final long minNanos;
    private final long exclusiveMinNanos;
    private final long maxNanos;
    private final long exclusiveMaxNanos;
    /** {@code multipleOf} in nanoseconds, 1 where it is unset. */
    private final long step;

    private DurationParser(Builder builder, int fractionStep) {
        this.min = builder.min;
        this.exclusiveMin = builder.exclusiveMin;
        this.max = builder.max;
        this.exclusiveMax = builder.exclusiveMax;
        this.fractionDigits = builder.fractionDigits;
        this.multipleOf = builder.multipleOf;
        this.fractionStep = fractionStep;
        this.minNanos = min == null ? Long.MIN_VALUE : min.toNanos();
        this.exclusiveMinNanos = exclusiveMin == null ? Long.MIN_VALUE : exclusiveMin.toNanos();
        this.maxNanos = max == null ? Long.MAX_VALUE : max.toNanos();
        this.exclusiveMaxNanos = exclusiveMax == null ? Long.MAX_VALUE : exclusiveMax.toNanos();
        this.step = multipleOf == null ? 1 : multipleOf.toNanos();
    }

    /**
     * The duration {@code text} names, if the options admit it.
     *
     * @throws SpanSyntaxException if the text is not a duration
     * @throws DurationConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public Duration parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The duration {@code text} names over {@code [from, to)}, if the options admit it.
     *
     * @throws SpanSyntaxException if the text is not a duration
     * @throws DurationConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public Duration parse(CharSequence text, int from, int to) {
        return read(text, from, to, NEW, DurationRefusal.throwing());
    }

    /**
     * What {@code value} makes of the duration {@code text} names, if the options admit it, and otherwise what
     * {@code refusal} answers: {@link #parse(CharSequence)} with the caller deciding what is built. The options are
     * judged before {@code value} is called, so a refused duration is never made, and whatever either function
     * returns or throws is the parse's.
     *
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, DurationValue<T> value, DurationRefusal<T> refusal) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length(), value, refusal);
    }

    /**
     * {@link #parse(CharSequence, DurationValue, DurationRefusal)} of the text {@code text} holds over
     * {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, int from, int to, DurationValue<T> value, DurationRefusal<T> refusal) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(refusal, "refusal");
        return read(text, from, to, value, refusal);
    }

    /**
     * This parser with {@code value} and {@code refusal} bound to it, for a caller that reads many texts with the
     * same two functions.
     *
     * @throws NullPointerException if an argument is null
     */
    public <T> DurationReader<T> reader(DurationValue<T> value, DurationRefusal<T> refusal) {
        return new DurationReader<>(this, value, refusal);
    }

    /** The duration {@code text} names, or empty where it is not one or an option refuses it. */
    public Optional<Duration> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** The duration {@code text} names over {@code [from, to)}, or empty where it is not one or is refused. */
    public Optional<Duration> tryParse(CharSequence text, int from, int to) {
        return read(text, from, to, PRESENT, EMPTY);
    }

    /** Whether {@link #parse(CharSequence)} would return a duration. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a duration. */
    public boolean isValid(CharSequence text, int from, int to) {
        return read(text, from, to, ADMITTED, REFUSED);
    }

    /**
     * The duration the octets of {@code text} over {@code [from, to)} name, as ASCII or UTF-8, if the options admit
     * it: {@link #parse(CharSequence, int, int)} of the text they hold, read in place, a refusal's index counting
     * octets as {@link DateParser#parse(byte[], int, int)}'s does.
     *
     * @throws SpanSyntaxException if the text is not a duration
     * @throws DurationConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public Duration parse(byte[] text, int from, int to) {
        return read(text, from, to, NEW, DurationRefusal.throwing());
    }

    /**
     * {@link #parse(CharSequence, int, int, DurationValue, DurationRefusal)} of the octets of {@code text} over
     * {@code [from, to)}, read as {@link #parse(byte[], int, int)} reads them. A refusal function is handed the octets
     * as a {@link CharSequence} whose every character is the octet of its value.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(byte[] text, int from, int to, DurationValue<T> value, DurationRefusal<T> refusal) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(refusal, "refusal");
        return read(text, from, to, value, refusal);
    }

    /** Whether {@link #parse(byte[], int, int)} would return a duration. */
    public boolean isValid(byte[] text, int from, int to) {
        return read(text, from, to, ADMITTED, REFUSED);
    }

    /**
     * The first option {@code duration} breaks, or empty where every one admits it.
     *
     * @throws IllegalArgumentException if its magnitude is past 2<sup>63</sup> - 1 nanoseconds, which no text reads to
     */
    public Optional<Constraint> violation(Duration duration) {
        Options.checkMagnitude("duration", Objects.requireNonNull(duration, "duration"));
        return Optional.ofNullable(judge(duration.toNanos()));
    }

    public Optional<Duration> min() {
        return Optional.ofNullable(min);
    }

    public Optional<Duration> exclusiveMin() {
        return Optional.ofNullable(exclusiveMin);
    }

    public Optional<Duration> max() {
        return Optional.ofNullable(max);
    }

    public Optional<Duration> exclusiveMax() {
        return Optional.ofNullable(exclusiveMax);
    }

    public OptionalInt fractionDigits() {
        return fractionDigits == null ? OptionalInt.empty() : OptionalInt.of(fractionDigits);
    }

    public Optional<Duration> multipleOf() {
        return Optional.ofNullable(multipleOf);
    }

    <T> T read(CharSequence text, int from, int to, DurationValue<T> value, DurationRefusal<T> refusal) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        return judged(text, from, to, value, refusal);
    }

    <T> T read(byte[] text, int from, int to, DurationValue<T> value, DurationRefusal<T> refusal) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length);
        return judged(text, from, to, value, refusal);
    }

    /**
     * The one scan and the one judgement behind every form. {@code tryParse} and {@code isValid} pass functions of
     * the library's own that build no refusal, so that they catch nothing.
     */
    private <T> T judged(Object text, int from, int to, DurationValue<T> value, DurationRefusal<T> refusal) {
        long magnitude = SpanGrammar.duration(text, from, to);
        if (magnitude < 0) {
            return refusal instanceof Answer<T> answer ? answer.answer() : refusal.syntax(Input.sequence(text), from,
                    to, SpanGrammar.reason(magnitude), SpanGrammar.index(magnitude));
        }
        long nanos = SpanGrammar.negative(text, from, to) ? -magnitude : magnitude;
        long seconds = Math.floorDiv(nanos, NANOS_PER_SECOND);
        int nano = (int) Math.floorMod(nanos, NANOS_PER_SECOND);
        Constraint broken = judge(nanos);
        if (broken == null) {
            return value.of(seconds, nano);
        }
        return refusal instanceof Answer<T> answer ? answer.answer()
                : refusal.constraint(Input.sequence(text), from, to, this, broken, seconds, nano);
    }

    /** A fraction step divides a second, so a signed sum is on the grid where its nanosecond of the second is. */
    private Constraint judge(long nanos) {
        if (nanos % fractionStep != 0) {
            return Constraint.FRACTION_DIGITS;
        }
        if (nanos < minNanos) {
            return Constraint.MIN;
        }
        if (nanos <= exclusiveMinNanos) {
            return Constraint.EXCLUSIVE_MIN;
        }
        if (nanos > maxNanos) {
            return Constraint.MAX;
        }
        if (exclusiveMax != null && nanos >= exclusiveMaxNanos) {
            return Constraint.EXCLUSIVE_MAX;
        }
        return Math.abs(nanos) % step != 0 ? Constraint.MULTIPLE_OF : null;
    }

    Object limit(Constraint constraint) {
        return switch (constraint) {
            case FRACTION_DIGITS -> fractionDigits;
            case MIN -> min;
            case EXCLUSIVE_MIN -> exclusiveMin;
            case MAX -> max;
            case EXCLUSIVE_MAX -> exclusiveMax;
            case MULTIPLE_OF -> multipleOf;
        };
    }

    /** The answer of {@code tryParse} and {@code isValid} to every refusal, a constant, so that none allocates. */
    private record Answer<T>(T answer) implements DurationRefusal<T> {

        @Override
        public T syntax(CharSequence text, int from, int to, Reason reason, int index) {
            return answer;
        }

        @Override
        public T constraint(CharSequence text, int from, int to, DurationParser parser, Constraint constraint,
                long seconds, int nano) {
            return answer;
        }
    }

    /** The options of a {@link DurationParser}, each unset until given; an option given twice is the second. */
    public static final class Builder {

        private Duration min;
        private Duration exclusiveMin;
        private Duration max;
        private Duration exclusiveMax;
        private Integer fractionDigits;
        private Duration multipleOf;

        Builder() {
        }

        /** The least duration admitted. */
        public Builder min(Duration min) {
            this.min = Objects.requireNonNull(min, "min");
            return this;
        }

        /** The duration every duration admitted is greater than. */
        public Builder exclusiveMin(Duration exclusiveMin) {
            this.exclusiveMin = Objects.requireNonNull(exclusiveMin, "exclusiveMin");
            return this;
        }

        /** The greatest duration admitted. */
        public Builder max(Duration max) {
            this.max = Objects.requireNonNull(max, "max");
            return this;
        }

        /** The duration every duration admitted is less than. */
        public Builder exclusiveMax(Duration exclusiveMax) {
            this.exclusiveMax = Objects.requireNonNull(exclusiveMax, "exclusiveMax");
            return this;
        }

        /**
         * Admits only a duration that is a whole number of 10<sup>-N</sup> seconds, {@code N} at most 9. It
         * constrains the value and not a spelling: {@code PT0.50S} is admitted under 1, being half a second.
         */
        public Builder fractionDigits(int fractionDigits) {
            this.fractionDigits = fractionDigits;
            return this;
        }

        /** Admits only a duration whose magnitude is a whole multiple of {@code multipleOf}: {@code PT15M}. */
        public Builder multipleOf(Duration multipleOf) {
            this.multipleOf = Objects.requireNonNull(multipleOf, "multipleOf");
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the options, where {@code min} and {@code exclusiveMin} are both
         *         set, or {@code max} and {@code exclusiveMax}, or the bounds admit no duration: the lower greater
         *         than the upper, or the two one duration and either exclusive; where {@code fractionDigits} is
         *         outside 0 to 9; where {@code multipleOf} is zero or negative; or where a bound or
         *         {@code multipleOf} has a magnitude past 2<sup>63</sup> - 1 nanoseconds, which no text reads to
         */
        public DurationParser build() {
            Options.checkBounds(min, exclusiveMin, max, exclusiveMax, Duration::compareTo);
            int fractionStep = fractionDigits == null ? 1 : Options.fractionStep(fractionDigits);
            if (multipleOf != null && (multipleOf.isZero() || multipleOf.isNegative())) {
                throw new IllegalArgumentException("multipleOf " + multipleOf + " is not greater than zero, and a "
                        + "step is");
            }
            Options.checkMagnitude("min", min);
            Options.checkMagnitude("exclusiveMin", exclusiveMin);
            Options.checkMagnitude("max", max);
            Options.checkMagnitude("exclusiveMax", exclusiveMax);
            Options.checkMagnitude("multipleOf", multipleOf);
            return new DurationParser(this, fractionStep);
        }
    }
}
