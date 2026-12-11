package io.ltr8.datetime;

import io.ltr8.datetime.DateTimeSyntaxException.Reason;
import io.ltr8.datetime.TimeConstraintException.Constraint;
import java.time.OffsetTime;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Reads a time as {@link Times#parse} does and judges it against the options: from {@link Times#parser()}.
 * Immutable, and safe to share between threads.
 *
 * <p>A time is judged against {@code fractionDigits}, then its lower bound, {@code min} or {@code exclusiveMin},
 * then its upper, {@code max} or {@code exclusiveMax}. <b>The bounds compare the time of day in UTC</b>, on
 * {@code [00:00:00, 24:00:00)}: the offset is a spelling, so {@code 10:00:00+01:00} and {@code 09:00:00Z} are one
 * time, and {@code 23:30:00-02:00} is {@code 01:30:00Z}, which is before {@code 02:00:00Z}. Neither
 * {@link OffsetTime#compareTo}, which breaks a tie on the local time, nor {@link OffsetTime#isBefore}, which does not
 * wrap at midnight, is that order.
 *
 * <p>The caller decides what a parse builds: {@link #parse(CharSequence, TimeValue, TimeRefusal)} takes the function
 * that makes the value and the one that answers a refusal, and {@link #reader} binds the two once.
 * {@link #parse(CharSequence)} is that form with {@link Times#of} and {@link TimeRefusal#throwing()}.
 * {@code tryParse}, {@code isValid} and {@link #violation} consult no caller's function: they state what the options
 * admit.
 *
 * <p>Text is read as {@link Times} reads it: copied only to build a refusal, and taken whole or as a range
 * {@code [from, to)}, or a range of octets in a {@code byte[]}. It must not change during a call, and nothing
 * retains it after the call returns.
 */
public final class TimeParser {

    /** The parser of every time: no option set. */
    public static final TimeParser ANY = Times.parser().build();

    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    private static final long NANOS_PER_DAY = 86_400L * NANOS_PER_SECOND;

    private static final TimeValue<OffsetTime> NEW = Times::of;
    private static final TimeValue<Optional<OffsetTime>> PRESENT = (hour, minute, second, nano, offsetSeconds,
            unknownOffset) -> Optional.of(Times.of(hour, minute, second, nano, offsetSeconds, unknownOffset));
    private static final TimeRefusal<Optional<OffsetTime>> EMPTY = new Answer<>(Optional.empty());
    private static final TimeValue<Boolean> ADMITTED = (hour, minute, second, nano, offsetSeconds, unknownOffset) ->
            Boolean.TRUE;
    private static final TimeRefusal<Boolean> REFUSED = new Answer<>(Boolean.FALSE);

    /** Each null where unset. */
    private final OffsetTime min;
    private final OffsetTime exclusiveMin;
    private final OffsetTime max;
    private final OffsetTime exclusiveMax;
    private final Integer fractionDigits;
    private final int fractionStep;
    /** Each bound as {@link #utcNanoOfDay} orders it, so that a time read is judged on its fields. */
    private final long minUtc;
    private final long exclusiveMinUtc;
    private final long maxUtc;
    private final long exclusiveMaxUtc;

    private TimeParser(Builder builder, int fractionStep) {
        this.min = builder.min;
        this.exclusiveMin = builder.exclusiveMin;
        this.max = builder.max;
        this.exclusiveMax = builder.exclusiveMax;
        this.fractionDigits = builder.fractionDigits;
        this.fractionStep = fractionStep;
        this.minUtc = min == null ? Long.MIN_VALUE : utcNanoOfDay(min);
        this.exclusiveMinUtc = exclusiveMin == null ? Long.MIN_VALUE : utcNanoOfDay(exclusiveMin);
        this.maxUtc = max == null ? Long.MAX_VALUE : utcNanoOfDay(max);
        this.exclusiveMaxUtc = exclusiveMax == null ? Long.MAX_VALUE : utcNanoOfDay(exclusiveMax);
    }

    /**
     * The time {@code text} names, if the options admit it.
     *
     * @throws DateTimeSyntaxException if the text is not a time
     * @throws TimeConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public OffsetTime parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The time {@code text} names over {@code [from, to)}, if the options admit it.
     *
     * @throws DateTimeSyntaxException if the text is not a time
     * @throws TimeConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public OffsetTime parse(CharSequence text, int from, int to) {
        return read(text, from, to, NEW, TimeRefusal.throwing());
    }

    /**
     * What {@code value} makes of the time {@code text} names, if the options admit it, and otherwise what
     * {@code refusal} answers: {@link #parse(CharSequence)} with the caller deciding what is built. The options are
     * judged before {@code value} is called, so a refused time is never made, and whatever either function returns or
     * throws is the parse's.
     *
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, TimeValue<T> value, TimeRefusal<T> refusal) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length(), value, refusal);
    }

    /**
     * {@link #parse(CharSequence, TimeValue, TimeRefusal)} of the text {@code text} holds over {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, int from, int to, TimeValue<T> value, TimeRefusal<T> refusal) {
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
    public <T> TimeReader<T> reader(TimeValue<T> value, TimeRefusal<T> refusal) {
        return new TimeReader<>(this, value, refusal);
    }

    /** The time {@code text} names, or empty where it is not one or an option refuses it. */
    public Optional<OffsetTime> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** The time {@code text} names over {@code [from, to)}, or empty where it is not one or is refused. */
    public Optional<OffsetTime> tryParse(CharSequence text, int from, int to) {
        return read(text, from, to, PRESENT, EMPTY);
    }

    /** Whether {@link #parse(CharSequence)} would return a time. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a time. */
    public boolean isValid(CharSequence text, int from, int to) {
        return read(text, from, to, ADMITTED, REFUSED);
    }

    /**
     * The time the octets of {@code text} over {@code [from, to)} name, as ASCII or UTF-8, if the options admit it:
     * {@link #parse(CharSequence, int, int)} of the text they hold, read in place, a refusal's index counting octets
     * as {@link DateParser#parse(byte[], int, int)}'s does.
     *
     * @throws DateTimeSyntaxException if the text is not a time
     * @throws TimeConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public OffsetTime parse(byte[] text, int from, int to) {
        return read(text, from, to, NEW, TimeRefusal.throwing());
    }

    /**
     * {@link #parse(CharSequence, int, int, TimeValue, TimeRefusal)} of the octets of {@code text} over
     * {@code [from, to)}, read as {@link #parse(byte[], int, int)} reads them. A refusal function is handed the octets
     * as a {@link CharSequence} whose every character is the octet of its value.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(byte[] text, int from, int to, TimeValue<T> value, TimeRefusal<T> refusal) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(refusal, "refusal");
        return read(text, from, to, value, refusal);
    }

    /** Whether {@link #parse(byte[], int, int)} would return a time. */
    public boolean isValid(byte[] text, int from, int to) {
        return read(text, from, to, ADMITTED, REFUSED);
    }

    /** The first option {@code time} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(OffsetTime time) {
        Objects.requireNonNull(time, "time");
        return Optional.ofNullable(judge(time.getNano(), utcNanoOfDay(time)));
    }

    public Optional<OffsetTime> min() {
        return Optional.ofNullable(min);
    }

    public Optional<OffsetTime> exclusiveMin() {
        return Optional.ofNullable(exclusiveMin);
    }

    public Optional<OffsetTime> max() {
        return Optional.ofNullable(max);
    }

    public Optional<OffsetTime> exclusiveMax() {
        return Optional.ofNullable(exclusiveMax);
    }

    public OptionalInt fractionDigits() {
        return fractionDigits == null ? OptionalInt.empty() : OptionalInt.of(fractionDigits);
    }

    <T> T read(CharSequence text, int from, int to, TimeValue<T> value, TimeRefusal<T> refusal) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        return judged(text, from, to, value, refusal);
    }

    <T> T read(byte[] text, int from, int to, TimeValue<T> value, TimeRefusal<T> refusal) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length);
        return judged(text, from, to, value, refusal);
    }

    /**
     * The one scan and the one judgement behind every form. {@code tryParse} and {@code isValid} pass functions of
     * the library's own that build no refusal, so that they catch nothing.
     */
    private <T> T judged(Object text, int from, int to, TimeValue<T> value, TimeRefusal<T> refusal) {
        long scanned = DateTimeGrammar.time(text, from, to);
        if (scanned < 0) {
            return refusal instanceof Answer<T> answer ? answer.answer() : refusal.syntax(Input.sequence(text), from,
                    to, DateTimeGrammar.reason(scanned), DateTimeGrammar.index(scanned));
        }
        int offset = (int) scanned;
        int hour = DateTimeGrammar.number(text, from, 2);
        int minute = DateTimeGrammar.number(text, from + 3, 2);
        int second = DateTimeGrammar.number(text, from + 6, 2);
        int nano = DateTimeGrammar.nano(text, from, offset);
        int offsetSeconds = DateTimeGrammar.offsetSeconds(text, offset);
        boolean unknownOffset = DateTimeGrammar.unknownOffset(text, offset, offsetSeconds);
        Constraint broken = judge(nano, utcNanoOfDay(hour, minute, second, nano, offsetSeconds));
        if (broken == null) {
            return value.of(hour, minute, second, nano, offsetSeconds, unknownOffset);
        }
        return refusal instanceof Answer<T> answer ? answer.answer() : refusal.constraint(Input.sequence(text), from,
                to, this, broken, hour, minute, second, nano, offsetSeconds, unknownOffset);
    }

    private Constraint judge(int nano, long utc) {
        if (nano % fractionStep != 0) {
            return Constraint.FRACTION_DIGITS;
        }
        if (utc < minUtc) {
            return Constraint.MIN;
        }
        if (utc <= exclusiveMinUtc) {
            return Constraint.EXCLUSIVE_MIN;
        }
        if (utc > maxUtc) {
            return Constraint.MAX;
        }
        return utc >= exclusiveMaxUtc ? Constraint.EXCLUSIVE_MAX : null;
    }

    Object limit(Constraint constraint) {
        return switch (constraint) {
            case FRACTION_DIGITS -> fractionDigits;
            case MIN -> min;
            case EXCLUSIVE_MIN -> exclusiveMin;
            case MAX -> max;
            case EXCLUSIVE_MAX -> exclusiveMax;
        };
    }

    private static long utcNanoOfDay(OffsetTime time) {
        return utcNanoOfDay(time.getHour(), time.getMinute(), time.getSecond(), time.getNano(),
                time.getOffset().getTotalSeconds());
    }

    /** The order the bounds compare in: the time of day in UTC, in nanoseconds from midnight. */
    private static long utcNanoOfDay(int hour, int minute, int second, int nano, int offsetSeconds) {
        long local = (hour * 3600L + minute * 60L + second) * NANOS_PER_SECOND + nano;
        return Math.floorMod(local - offsetSeconds * NANOS_PER_SECOND, NANOS_PER_DAY);
    }

    /** The answer of {@code tryParse} and {@code isValid} to every refusal, a constant, so that none allocates. */
    private record Answer<T>(T answer) implements TimeRefusal<T> {

        @Override
        public T syntax(CharSequence text, int from, int to, Reason reason, int index) {
            return answer;
        }

        @Override
        public T constraint(CharSequence text, int from, int to, TimeParser parser, Constraint constraint, int hour,
                int minute, int second, int nano, int offsetSeconds, boolean unknownOffset) {
            return answer;
        }
    }

    /** The options of a {@link TimeParser}, each unset until given; an option given twice is the second. */
    public static final class Builder {

        private OffsetTime min;
        private OffsetTime exclusiveMin;
        private OffsetTime max;
        private OffsetTime exclusiveMax;
        private Integer fractionDigits;

        Builder() {
        }

        /** The earliest time of day in UTC admitted. */
        public Builder min(OffsetTime min) {
            this.min = Objects.requireNonNull(min, "min");
            return this;
        }

        /** The time of day in UTC every time admitted is after. */
        public Builder exclusiveMin(OffsetTime exclusiveMin) {
            this.exclusiveMin = Objects.requireNonNull(exclusiveMin, "exclusiveMin");
            return this;
        }

        /** The latest time of day in UTC admitted. */
        public Builder max(OffsetTime max) {
            this.max = Objects.requireNonNull(max, "max");
            return this;
        }

        /** The time of day in UTC every time admitted is before. */
        public Builder exclusiveMax(OffsetTime exclusiveMax) {
            this.exclusiveMax = Objects.requireNonNull(exclusiveMax, "exclusiveMax");
            return this;
        }

        /**
         * Admits only a time that is a whole number of 10<sup>-N</sup> seconds, {@code N} at most 9. It constrains
         * the value and not a spelling: {@code 12:00:00.500} is admitted under 1, being the half-second.
         */
        public Builder fractionDigits(int fractionDigits) {
            this.fractionDigits = fractionDigits;
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the options, where {@code min} and {@code exclusiveMin} are both
         *         set, or {@code max} and {@code exclusiveMax}, or the bounds admit no time of day: the lower after
         *         the upper, or the two one time of day and either exclusive; or where {@code fractionDigits} is
         *         outside 0 to 9
         */
        public TimeParser build() {
            Options.checkBounds(min, exclusiveMin, max, exclusiveMax, Comparator.comparingLong(
                    TimeParser::utcNanoOfDay));
            return new TimeParser(this, fractionDigits == null ? 1 : Options.fractionStep(fractionDigits));
        }
    }
}
