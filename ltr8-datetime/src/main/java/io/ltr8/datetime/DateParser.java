package io.ltr8.datetime;

import io.ltr8.datetime.DateConstraintException.Constraint;
import io.ltr8.datetime.DateTimeSyntaxException.Reason;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads a date as {@link Dates#parse} does and judges it against the options: from {@link Dates#parser()}.
 * Immutable, and safe to share between threads.
 *
 * <p>A date is judged against its lower bound, {@code min} or {@code exclusiveMin}, and then its upper,
 * {@code max} or {@code exclusiveMax}, in the calendar's order.
 *
 * <p>The caller decides what a parse builds: {@link #parse(CharSequence, DateValue, DateRefusal)} takes the function
 * that makes the value and the one that answers a refusal, and {@link #reader} binds the two once.
 * {@link #parse(CharSequence)} is that form with {@code LocalDate::of} and {@link DateRefusal#throwing()}.
 * {@code tryParse}, {@code isValid} and {@link #violation} consult no caller's function: they state what the options
 * admit.
 *
 * <p>Text is read as {@link Dates} reads it: copied only to build a refusal, and taken whole or as a range
 * {@code [from, to)}, or a range of octets in a {@code byte[]}. It must not change during a call, and nothing
 * retains it after the call returns.
 */
public final class DateParser {

    /** The parser of every date: no option set. */
    public static final DateParser ANY = Dates.parser().build();

    private static final DateValue<LocalDate> NEW = LocalDate::of;
    private static final DateValue<Optional<LocalDate>> PRESENT = (year, month, day) ->
            Optional.of(LocalDate.of(year, month, day));
    private static final DateRefusal<Optional<LocalDate>> EMPTY = new Answer<>(Optional.empty());
    private static final DateValue<Boolean> ADMITTED = (year, month, day) -> Boolean.TRUE;
    private static final DateRefusal<Boolean> REFUSED = new Answer<>(Boolean.FALSE);

    /** Each null where unset. */
    private final LocalDate min;
    private final LocalDate exclusiveMin;
    private final LocalDate max;
    private final LocalDate exclusiveMax;
    /** Each bound as {@link #key} orders it, so that a date read is judged on its fields. */
    private final long minKey;
    private final long exclusiveMinKey;
    private final long maxKey;
    private final long exclusiveMaxKey;

    private DateParser(Builder builder) {
        this.min = builder.min;
        this.exclusiveMin = builder.exclusiveMin;
        this.max = builder.max;
        this.exclusiveMax = builder.exclusiveMax;
        this.minKey = min == null ? Long.MIN_VALUE : key(min);
        this.exclusiveMinKey = exclusiveMin == null ? Long.MIN_VALUE : key(exclusiveMin);
        this.maxKey = max == null ? Long.MAX_VALUE : key(max);
        this.exclusiveMaxKey = exclusiveMax == null ? Long.MAX_VALUE : key(exclusiveMax);
    }

    /**
     * The date {@code text} names, if the options admit it.
     *
     * @throws DateTimeSyntaxException if the text is not a date
     * @throws DateConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public LocalDate parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The date {@code text} names over {@code [from, to)}, if the options admit it.
     *
     * @throws DateTimeSyntaxException if the text is not a date
     * @throws DateConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public LocalDate parse(CharSequence text, int from, int to) {
        return read(text, from, to, NEW, DateRefusal.throwing());
    }

    /**
     * What {@code value} makes of the date {@code text} names, if the options admit it, and otherwise what
     * {@code refusal} answers: {@link #parse(CharSequence)} with the caller deciding what is built. The options are
     * judged before {@code value} is called, so a refused date is never made, and whatever either function returns or
     * throws is the parse's.
     *
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, DateValue<T> value, DateRefusal<T> refusal) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length(), value, refusal);
    }

    /**
     * {@link #parse(CharSequence, DateValue, DateRefusal)} of the text {@code text} holds over {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, int from, int to, DateValue<T> value, DateRefusal<T> refusal) {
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
    public <T> DateReader<T> reader(DateValue<T> value, DateRefusal<T> refusal) {
        return new DateReader<>(this, value, refusal);
    }

    /** The date {@code text} names, or empty where it is not one or an option refuses it. */
    public Optional<LocalDate> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** The date {@code text} names over {@code [from, to)}, or empty where it is not one or is refused. */
    public Optional<LocalDate> tryParse(CharSequence text, int from, int to) {
        return read(text, from, to, PRESENT, EMPTY);
    }

    /** Whether {@link #parse(CharSequence)} would return a date. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a date. */
    public boolean isValid(CharSequence text, int from, int to) {
        return read(text, from, to, ADMITTED, REFUSED);
    }

    /**
     * The date the octets of {@code text} over {@code [from, to)} name, as ASCII or UTF-8, if the options admit it:
     * {@link #parse(CharSequence, int, int)} of the text they hold, read in place. A refusal's index counts octets
     * into {@code text}; every octet of the range before it is an ASCII character, so it counts characters too.
     *
     * @throws DateTimeSyntaxException if the text is not a date
     * @throws DateConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public LocalDate parse(byte[] text, int from, int to) {
        return read(text, from, to, NEW, DateRefusal.throwing());
    }

    /**
     * {@link #parse(CharSequence, int, int, DateValue, DateRefusal)} of the octets of {@code text} over
     * {@code [from, to)}, read as {@link #parse(byte[], int, int)} reads them. A refusal function is handed the octets
     * as a {@link CharSequence} whose every character is the octet of its value.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(byte[] text, int from, int to, DateValue<T> value, DateRefusal<T> refusal) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(refusal, "refusal");
        return read(text, from, to, value, refusal);
    }

    /** Whether {@link #parse(byte[], int, int)} would return a date. */
    public boolean isValid(byte[] text, int from, int to) {
        return read(text, from, to, ADMITTED, REFUSED);
    }

    /** The first option {@code date} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(LocalDate date) {
        Objects.requireNonNull(date, "date");
        return Optional.ofNullable(judge(key(date.getYear(), date.getMonthValue(), date.getDayOfMonth())));
    }

    public Optional<LocalDate> min() {
        return Optional.ofNullable(min);
    }

    public Optional<LocalDate> exclusiveMin() {
        return Optional.ofNullable(exclusiveMin);
    }

    public Optional<LocalDate> max() {
        return Optional.ofNullable(max);
    }

    public Optional<LocalDate> exclusiveMax() {
        return Optional.ofNullable(exclusiveMax);
    }

    <T> T read(CharSequence text, int from, int to, DateValue<T> value, DateRefusal<T> refusal) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length());
        return judged(text, from, to, value, refusal);
    }

    <T> T read(byte[] text, int from, int to, DateValue<T> value, DateRefusal<T> refusal) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(text, "text").length);
        return judged(text, from, to, value, refusal);
    }

    /**
     * The one scan and the one judgement behind every form. {@code tryParse} and {@code isValid} pass functions of
     * the library's own that build no refusal, so that they catch nothing.
     */
    private <T> T judged(Object text, int from, int to, DateValue<T> value, DateRefusal<T> refusal) {
        long scanned = DateTimeGrammar.date(text, from, to);
        if (scanned < 0) {
            return refusal instanceof Answer<T> answer ? answer.answer() : refusal.syntax(Input.sequence(text), from,
                    to, DateTimeGrammar.reason(scanned), DateTimeGrammar.index(scanned));
        }
        int year = DateTimeGrammar.number(text, from, 4);
        int month = DateTimeGrammar.number(text, from + 5, 2);
        int day = DateTimeGrammar.number(text, from + 8, 2);
        Constraint broken = judge(key(year, month, day));
        if (broken == null) {
            return value.of(year, month, day);
        }
        return refusal instanceof Answer<T> answer ? answer.answer()
                : refusal.constraint(Input.sequence(text), from, to, this, broken, year, month, day);
    }

    private Constraint judge(long date) {
        if (date < minKey) {
            return Constraint.MIN;
        }
        if (date <= exclusiveMinKey) {
            return Constraint.EXCLUSIVE_MIN;
        }
        if (date > maxKey) {
            return Constraint.MAX;
        }
        return date >= exclusiveMaxKey ? Constraint.EXCLUSIVE_MAX : null;
    }

    /** The calendar's order, for any year {@link LocalDate} holds: a month and a day add less than a year. */
    private static long key(int year, int month, int day) {
        return year * 10_000L + month * 100 + day;
    }

    private static long key(LocalDate date) {
        return key(date.getYear(), date.getMonthValue(), date.getDayOfMonth());
    }

    LocalDate limit(Constraint constraint) {
        return switch (constraint) {
            case MIN -> min;
            case EXCLUSIVE_MIN -> exclusiveMin;
            case MAX -> max;
            case EXCLUSIVE_MAX -> exclusiveMax;
        };
    }

    /** The answer of {@code tryParse} and {@code isValid} to every refusal, a constant, so that none allocates. */
    private record Answer<T>(T answer) implements DateRefusal<T> {

        @Override
        public T syntax(CharSequence text, int from, int to, Reason reason, int index) {
            return answer;
        }

        @Override
        public T constraint(CharSequence text, int from, int to, DateParser parser, Constraint constraint, int year,
                int month, int day) {
            return answer;
        }
    }

    /** The options of a {@link DateParser}, each unset until given; an option given twice is the second. */
    public static final class Builder {

        private LocalDate min;
        private LocalDate exclusiveMin;
        private LocalDate max;
        private LocalDate exclusiveMax;

        Builder() {
        }

        /** The earliest date admitted. */
        public Builder min(LocalDate min) {
            this.min = Objects.requireNonNull(min, "min");
            return this;
        }

        /** The date every date admitted is after. */
        public Builder exclusiveMin(LocalDate exclusiveMin) {
            this.exclusiveMin = Objects.requireNonNull(exclusiveMin, "exclusiveMin");
            return this;
        }

        /** The latest date admitted. */
        public Builder max(LocalDate max) {
            this.max = Objects.requireNonNull(max, "max");
            return this;
        }

        /** The date every date admitted is before. */
        public Builder exclusiveMax(LocalDate exclusiveMax) {
            this.exclusiveMax = Objects.requireNonNull(exclusiveMax, "exclusiveMax");
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the options, where {@code min} and {@code exclusiveMin} are both
         *         set, or {@code max} and {@code exclusiveMax}, or the bounds admit no date: the lower after the
         *         upper, or the two one date and either exclusive
         */
        public DateParser build() {
            Options.checkBounds(min, exclusiveMin, max, exclusiveMax, LocalDate::compareTo);
            return new DateParser(this);
        }
    }
}
