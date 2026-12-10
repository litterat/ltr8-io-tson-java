package io.ltr8.datetime;

import io.ltr8.datetime.DateTimeConstraintException.Constraint;
import io.ltr8.datetime.DateTimeSyntaxException.Reason;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Reads a date-time as {@link DateTimes#parse} does and judges it against the options: from
 * {@link DateTimes#parser()}. Immutable, and safe to share between threads.
 *
 * <p>A date-time is judged against {@code fractionDigits}, then its lower bound, {@code min} or
 * {@code exclusiveMin}, then its upper, {@code max} or {@code exclusiveMax}. <b>The bounds compare the instant</b>,
 * as {@link OffsetDateTime#timeLineOrder()} does: the offset is a spelling, so {@code 2026-01-01T10:00:00+01:00} and
 * {@code 2026-01-01T09:00:00Z} are one date-time. {@link OffsetDateTime#compareTo} breaks a tie on the local
 * date-time, and is not that order.
 *
 * <p>The caller decides what a parse builds: {@link #parse(CharSequence, DateTimeValue, DateTimeRefusal)} takes the
 * function that makes the value and the one that answers a refusal, and {@link #reader} binds the two once.
 * {@link #parse(CharSequence)} is that form with {@link DateTimes#of} and {@link DateTimeRefusal#throwing()}.
 * {@code tryParse}, {@code isValid} and {@link #violation} consult no caller's function: they state what the options
 * admit.
 *
 * <p>Text is read as {@link DateTimes} reads it: copied only to build a refusal, and taken whole or as a range
 * {@code [from, to)}, or a range of octets in a {@code byte[]}. It must not change during a call, and nothing
 * retains it after the call returns.
 */
public final class DateTimeParser {

    /** The parser of every date-time: no option set. */
    public static final DateTimeParser ANY = DateTimes.parser().build();

    private static final long SECONDS_PER_DAY = 86_400L;
    /** The days from 0000-01-01 to 1970-01-01, where an epoch day counts from. */
    private static final long DAYS_0000_TO_1970 = 719_528L;

    private static final DateTimeValue<OffsetDateTime> NEW = DateTimes::of;
    private static final DateTimeValue<Optional<OffsetDateTime>> PRESENT = (year, month, day, hour, minute, second,
            nano, offsetSeconds, unknownOffset) -> Optional.of(DateTimes.of(year, month, day, hour, minute, second,
                    nano, offsetSeconds, unknownOffset));
    private static final DateTimeRefusal<Optional<OffsetDateTime>> EMPTY = new Answer<>(Optional.empty());
    private static final DateTimeValue<Boolean> ADMITTED = (year, month, day, hour, minute, second, nano,
            offsetSeconds, unknownOffset) -> Boolean.TRUE;
    private static final DateTimeRefusal<Boolean> REFUSED = new Answer<>(Boolean.FALSE);

    /** Each null where unset. */
    private final OffsetDateTime min;
    private final OffsetDateTime exclusiveMin;
    private final OffsetDateTime max;
    private final OffsetDateTime exclusiveMax;
    private final Integer fractionDigits;
    private final int fractionStep;

    private DateTimeParser(Builder builder, int fractionStep) {
        this.min = builder.min;
        this.exclusiveMin = builder.exclusiveMin;
        this.max = builder.max;
        this.exclusiveMax = builder.exclusiveMax;
        this.fractionDigits = builder.fractionDigits;
        this.fractionStep = fractionStep;
    }

    /**
     * The date-time {@code text} names, if the options admit it.
     *
     * @throws DateTimeSyntaxException if the text is not a date-time
     * @throws DateTimeConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public OffsetDateTime parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The date-time {@code text} names over {@code [from, to)}, if the options admit it.
     *
     * @throws DateTimeSyntaxException if the text is not a date-time
     * @throws DateTimeConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public OffsetDateTime parse(CharSequence text, int from, int to) {
        return read(text, from, to, NEW, DateTimeRefusal.throwing());
    }

    /**
     * What {@code value} makes of the date-time {@code text} names, if the options admit it, and otherwise what
     * {@code refusal} answers: {@link #parse(CharSequence)} with the caller deciding what is built. The options are
     * judged before {@code value} is called, so a refused date-time is never made, and whatever either function
     * returns or throws is the parse's.
     *
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, DateTimeValue<T> value, DateTimeRefusal<T> refusal) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length(), value, refusal);
    }

    /**
     * {@link #parse(CharSequence, DateTimeValue, DateTimeRefusal)} of the text {@code text} holds over
     * {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, int from, int to, DateTimeValue<T> value, DateTimeRefusal<T> refusal) {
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
    public <T> DateTimeReader<T> reader(DateTimeValue<T> value, DateTimeRefusal<T> refusal) {
        return new DateTimeReader<>(this, value, refusal);
    }

    /** The date-time {@code text} names, or empty where it is not one or an option refuses it. */
    public Optional<OffsetDateTime> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** The date-time {@code text} names over {@code [from, to)}, or empty where it is not one or is refused. */
    public Optional<OffsetDateTime> tryParse(CharSequence text, int from, int to) {
        return read(text, from, to, PRESENT, EMPTY);
    }

    /** Whether {@link #parse(CharSequence)} would return a date-time. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a date-time. */
    public boolean isValid(CharSequence text, int from, int to) {
        return read(text, from, to, ADMITTED, REFUSED);
    }

    /**
     * The date-time the octets of {@code text} over {@code [from, to)} name, as ASCII or UTF-8, if the options admit
     * it: {@link #parse(CharSequence, int, int)} of the text they hold, read in place, a refusal's index counting
     * octets as {@link DateParser#parse(byte[], int, int)}'s does.
     *
     * @throws DateTimeSyntaxException if the text is not a date-time
     * @throws DateTimeConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public OffsetDateTime parse(byte[] text, int from, int to) {
        return read(text, from, to, NEW, DateTimeRefusal.throwing());
    }

    /**
     * {@link #parse(CharSequence, int, int, DateTimeValue, DateTimeRefusal)} of the octets of {@code text} over
     * {@code [from, to)}, read as {@link #parse(byte[], int, int)} reads them. A refusal function is handed the octets
     * as a {@link CharSequence} whose every character is the octet of its value.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(byte[] text, int from, int to, DateTimeValue<T> value, DateTimeRefusal<T> refusal) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(refusal, "refusal");
        return read(text, from, to, value, refusal);
    }

    /** Whether {@link #parse(byte[], int, int)} would return a date-time. */
    public boolean isValid(byte[] text, int from, int to) {
        return read(text, from, to, ADMITTED, REFUSED);
    }

    /** The first option {@code dateTime} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(OffsetDateTime dateTime) {
        Objects.requireNonNull(dateTime, "dateTime");
        return Optional.ofNullable(judge(dateTime.toEpochSecond(), dateTime.getNano()));
    }

    public Optional<OffsetDateTime> min() {
        return Optional.ofNullable(min);
    }

    public Optional<OffsetDateTime> exclusiveMin() {
        return Optional.ofNullable(exclusiveMin);
    }

    public Optional<OffsetDateTime> max() {
        return Optional.ofNullable(max);
    }

    public Optional<OffsetDateTime> exclusiveMax() {
        return Optional.ofNullable(exclusiveMax);
    }

    public OptionalInt fractionDigits() {
        return fractionDigits == null ? OptionalInt.empty() : OptionalInt.of(fractionDigits);
    }

    <T> T read(CharSequence text, int from, int to, DateTimeValue<T> value, DateTimeRefusal<T> refusal) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        return judged(text, from, to, value, refusal);
    }

    <T> T read(byte[] text, int from, int to, DateTimeValue<T> value, DateTimeRefusal<T> refusal) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length);
        return judged(text, from, to, value, refusal);
    }

    /**
     * The one scan and the one judgement behind every form. {@code tryParse} and {@code isValid} pass functions of
     * the library's own that build no refusal, so that they catch nothing.
     */
    private <T> T judged(Object text, int from, int to, DateTimeValue<T> value, DateTimeRefusal<T> refusal) {
        long scanned = DateTimeGrammar.dateTime(text, from, to);
        if (scanned < 0) {
            return refusal instanceof Answer<T> answer ? answer.answer() : refusal.syntax(Input.sequence(text), from,
                    to, DateTimeGrammar.reason(scanned), DateTimeGrammar.index(scanned));
        }
        int offset = (int) scanned;
        int at = from + DateTimeGrammar.TIME_AT;
        int year = DateTimeGrammar.number(text, from, 4);
        int month = DateTimeGrammar.number(text, from + 5, 2);
        int day = DateTimeGrammar.number(text, from + 8, 2);
        int hour = DateTimeGrammar.number(text, at, 2);
        int minute = DateTimeGrammar.number(text, at + 3, 2);
        int second = DateTimeGrammar.number(text, at + 6, 2);
        int nano = DateTimeGrammar.nano(text, at, offset);
        int offsetSeconds = DateTimeGrammar.offsetSeconds(text, offset);
        boolean unknownOffset = DateTimeGrammar.unknownOffset(text, offset, offsetSeconds);
        Constraint broken = judge(epochSecond(year, month, day, hour, minute, second, offsetSeconds), nano);
        if (broken == null) {
            return value.of(year, month, day, hour, minute, second, nano, offsetSeconds, unknownOffset);
        }
        return refusal instanceof Answer<T> answer ? answer.answer() : refusal.constraint(Input.sequence(text), from,
                to, this, broken, year, month, day, hour, minute, second, nano, offsetSeconds, unknownOffset);
    }

    private Constraint judge(long epochSecond, int nano) {
        if (nano % fractionStep != 0) {
            return Constraint.FRACTION_DIGITS;
        }
        if (min != null && compare(epochSecond, nano, min) < 0) {
            return Constraint.MIN;
        }
        if (exclusiveMin != null && compare(epochSecond, nano, exclusiveMin) <= 0) {
            return Constraint.EXCLUSIVE_MIN;
        }
        if (max != null && compare(epochSecond, nano, max) > 0) {
            return Constraint.MAX;
        }
        return exclusiveMax != null && compare(epochSecond, nano, exclusiveMax) >= 0 ? Constraint.EXCLUSIVE_MAX : null;
    }

    /** The instant's order, as {@link OffsetDateTime#timeLineOrder()} compares. */
    private static int compare(long epochSecond, int nano, OffsetDateTime bound) {
        int order = Long.compare(epochSecond, bound.toEpochSecond());
        return order != 0 ? order : Integer.compare(nano, bound.getNano());
    }

    /**
     * The seconds from 1970-01-01T00:00:00Z, as {@link java.time.LocalDate#toEpochDay()} counts the days of a year not
     * negative, which every year read is.
     */
    private static long epochSecond(int year, int month, int day, int hour, int minute, int second,
            int offsetSeconds) {
        long days = 365L * year + (year + 3) / 4 - (year + 99) / 100 + (year + 399) / 400
                + (367 * month - 362) / 12 + day - 1;
        if (month > 2) {
            days -= DateTimeGrammar.lengthOfMonth(year, 2) == 29 ? 1 : 2;
        }
        return (days - DAYS_0000_TO_1970) * SECONDS_PER_DAY + hour * 3600 + minute * 60 + second - offsetSeconds;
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

    /** The answer of {@code tryParse} and {@code isValid} to every refusal, a constant, so that none allocates. */
    private record Answer<T>(T answer) implements DateTimeRefusal<T> {

        @Override
        public T syntax(CharSequence text, int from, int to, Reason reason, int index) {
            return answer;
        }

        @Override
        public T constraint(CharSequence text, int from, int to, DateTimeParser parser, Constraint constraint,
                int year, int month, int day, int hour, int minute, int second, int nano, int offsetSeconds,
                boolean unknownOffset) {
            return answer;
        }
    }

    /** The options of a {@link DateTimeParser}, each unset until given; an option given twice is the second. */
    public static final class Builder {

        private OffsetDateTime min;
        private OffsetDateTime exclusiveMin;
        private OffsetDateTime max;
        private OffsetDateTime exclusiveMax;
        private Integer fractionDigits;

        Builder() {
        }

        /** The earliest instant admitted. */
        public Builder min(OffsetDateTime min) {
            this.min = Objects.requireNonNull(min, "min");
            return this;
        }

        /** The instant every date-time admitted is after. */
        public Builder exclusiveMin(OffsetDateTime exclusiveMin) {
            this.exclusiveMin = Objects.requireNonNull(exclusiveMin, "exclusiveMin");
            return this;
        }

        /** The latest instant admitted. */
        public Builder max(OffsetDateTime max) {
            this.max = Objects.requireNonNull(max, "max");
            return this;
        }

        /** The instant every date-time admitted is before. */
        public Builder exclusiveMax(OffsetDateTime exclusiveMax) {
            this.exclusiveMax = Objects.requireNonNull(exclusiveMax, "exclusiveMax");
            return this;
        }

        /**
         * Admits only a date-time that is a whole number of 10<sup>-N</sup> seconds, {@code N} at most 9. It
         * constrains the value and not a spelling, as {@link TimeParser.Builder#fractionDigits} does.
         */
        public Builder fractionDigits(int fractionDigits) {
            this.fractionDigits = fractionDigits;
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the options, where {@code min} and {@code exclusiveMin} are both
         *         set, or {@code max} and {@code exclusiveMax}, or the bounds admit no instant: the lower after the
         *         upper, or the two one instant and either exclusive; or where {@code fractionDigits} is outside 0
         *         to 9
         */
        public DateTimeParser build() {
            Options.checkBounds(min, exclusiveMin, max, exclusiveMax, OffsetDateTime.timeLineOrder());
            return new DateTimeParser(this, fractionDigits == null ? 1 : Options.fractionStep(fractionDigits));
        }
    }
}
