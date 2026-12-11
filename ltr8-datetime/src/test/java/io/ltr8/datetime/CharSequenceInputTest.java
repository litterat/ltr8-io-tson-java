package io.ltr8.datetime;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.CharBuffer;
import java.time.OffsetTime;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class CharSequenceInputTest {

    private static final List<String> ACCEPTED = List.of("2026-01-31", "0000-02-29", "12:00:00Z",
            "23:59:59.999999999-18:00", "00:00:00.5+05:30", "2026-01-01T00:00:00Z", "2026-01-01t12:30:00.25-00:00");

    private static final List<String[]> PADDING = List.of(new String[] {"", ""}, new String[] {"0", "0"},
            new String[] {"2026-", "Z"}, new String[] {"\u00E9{", "}\u0661"});

    private record Outcome(Object value, DateTimeSyntaxException.Reason reason, int index, String detail) {

        Outcome shifted(int by) {
            return reason == null ? this : new Outcome(null, reason, index + by,
                    detail.replace(" index " + index + ",", " index " + (index + by) + ","));
        }
    }

    static Stream<String> texts() {
        return Stream.concat(ACCEPTED.stream(), ReasonTest.refusals().map(arguments -> (String) arguments.get()[1]));
    }

    static Stream<Arguments> textsAndPadding() {
        return texts().flatMap(text -> PADDING.stream().map(pad -> Arguments.of(text, pad[0], pad[1])));
    }

    @ParameterizedTest
    @MethodSource("texts")
    void aSequenceOtherThanAStringIsReadAsTheString(String text) {
        for (ReasonTest.Format format : ReasonTest.Format.values()) {
            Outcome expected = outcome(() -> format.parse(text, 0, text.length()));
            for (CharSequence sequence : List.of(new StringBuilder(text), CharBuffer.wrap(text),
                    CharBuffer.wrap(text.toCharArray()), new Guarded(text, 0, text.length(), true))) {
                assertEquals(expected, outcome(() -> format.parse(sequence, 0, sequence.length())),
                        sequence.getClass().getSimpleName());
            }
        }
    }

    @ParameterizedTest
    @MethodSource("textsAndPadding")
    void aRangeIsReadAsTheTextItHoldsAndARefusalIndexesTheBuffer(String text, String before, String after) {
        String buffer = before + text + after;
        int from = before.length();
        int to = from + text.length();
        for (ReasonTest.Format format : ReasonTest.Format.values()) {
            assertEquals(outcome(() -> format.parse(text, 0, text.length())).shifted(from),
                    outcome(() -> format.parse(new Guarded(buffer, from, to, true), from, to)), format + " " + text);
        }
    }

    /** No form copies the text it accepts, nor reads outside its range, configured or not. */
    @ParameterizedTest
    @MethodSource("textsAndPadding")
    void aValueIsReadWithoutACopy(String text, String before, String after) {
        String buffer = before + text + after;
        int from = before.length();
        int to = from + text.length();
        CharSequence alone = new Guarded(text, 0, text.length(), false);
        CharSequence ranged = new Guarded(buffer, from, to, false);
        Object date = Dates.tryParse(text).orElse(null);
        OffsetTime time = Times.tryParse(text).orElse(null);
        Object dateTime = DateTimes.tryParse(text).orElse(null);
        assertEquals(date, Dates.tryParse(alone).orElse(null));
        assertEquals(date, Dates.tryParse(ranged, from, to).orElse(null));
        assertEquals(date != null, Dates.isValid(ranged, from, to));
        assertEquals(date, DateParser.ANY.tryParse(ranged, from, to).orElse(null));
        assertEquals(date != null, DateParser.ANY.isValid(alone));
        assertEquals(time, Times.tryParse(alone).orElse(null));
        assertEquals(time, Times.tryParse(ranged, from, to).orElse(null));
        assertEquals(time != null, Times.isValid(ranged, from, to));
        assertEquals(time, TimeParser.ANY.tryParse(ranged, from, to).orElse(null));
        TimeParser millis = Times.parser().fractionDigits(3).build();
        boolean onTheGrid = time != null && millis.violation(time).isEmpty();
        assertEquals(onTheGrid, millis.isValid(alone));
        assertEquals(onTheGrid, millis.tryParse(ranged, from, to).isPresent());
        assertEquals(dateTime, DateTimes.tryParse(alone).orElse(null));
        assertEquals(dateTime, DateTimes.tryParse(ranged, from, to).orElse(null));
        assertEquals(dateTime != null, DateTimes.isValid(ranged, from, to));
        assertEquals(dateTime, DateTimeParser.ANY.tryParse(ranged, from, to).orElse(null));
        if (date != null) {
            assertEquals(date, Dates.parse(ranged, from, to));
            assertEquals(date, DateParser.ANY.parse(alone));
        }
        if (time != null) {
            assertEquals(time, Times.parse(ranged, from, to));
            assertEquals(time, TimeParser.ANY.parse(alone));
        }
        if (dateTime != null) {
            assertEquals(dateTime, DateTimes.parse(ranged, from, to));
            assertEquals(dateTime, DateTimeParser.ANY.parse(alone));
        }
    }

    private static final List<String> SPANS_ACCEPTED = List.of("PT0S", "-P3W", "P1DT1H30M0.5S", "PT1H30S", "P1DT1S",
            "PT9223372036.854775807S", "P1Y6M", "-P0M", "-P2147483648M");

    static Stream<String> spanTexts() {
        return Stream.concat(SPANS_ACCEPTED.stream(),
                SpanReasonTest.refusals().map(arguments -> (String) arguments.get()[1]));
    }

    static Stream<Arguments> spanTextsAndPadding() {
        return spanTexts().flatMap(text -> PADDING.stream().map(pad -> Arguments.of(text, pad[0], pad[1])));
    }

    @ParameterizedTest
    @MethodSource("spanTexts")
    void aSpanInASequenceOtherThanAStringIsReadAsTheString(String text) {
        for (SpanReasonTest.Span span : SpanReasonTest.Span.values()) {
            SpanOutcome expected = spanOutcome(() -> span.parse(text, 0, text.length()));
            for (CharSequence sequence : List.of(new StringBuilder(text), CharBuffer.wrap(text),
                    CharBuffer.wrap(text.toCharArray()), new Guarded(text, 0, text.length(), true))) {
                assertEquals(expected, spanOutcome(() -> span.parse(sequence, 0, sequence.length())),
                        sequence.getClass().getSimpleName());
            }
        }
    }

    /** No form copies the span it accepts, nor reads outside its range, configured or not. */
    @ParameterizedTest
    @MethodSource("spanTextsAndPadding")
    void aSpanIsReadWithoutACopy(String text, String before, String after) {
        String buffer = before + text + after;
        int from = before.length();
        int to = from + text.length();
        CharSequence alone = new Guarded(text, 0, text.length(), false);
        CharSequence ranged = new Guarded(buffer, from, to, false);
        Object duration = Durations.tryParse(text).orElse(null);
        Object period = Periods.tryParse(text).orElse(null);
        assertEquals(duration, Durations.tryParse(alone).orElse(null));
        assertEquals(duration, Durations.tryParse(ranged, from, to).orElse(null));
        assertEquals(duration != null, Durations.isValid(ranged, from, to));
        assertEquals(duration, DurationParser.ANY.tryParse(ranged, from, to).orElse(null));
        assertEquals(period, Periods.tryParse(alone).orElse(null));
        assertEquals(period, Periods.tryParse(ranged, from, to).orElse(null));
        assertEquals(period != null, Periods.isValid(ranged, from, to));
        assertEquals(period, PeriodParser.ANY.tryParse(ranged, from, to).orElse(null));
        if (duration != null) {
            assertEquals(duration, Durations.parse(ranged, from, to));
            assertEquals(duration, DurationParser.ANY.parse(alone));
        }
        if (period != null) {
            assertEquals(period, Periods.parse(ranged, from, to));
            assertEquals(period, PeriodParser.ANY.parse(alone));
        }
    }

    private record SpanOutcome(Object value, SpanSyntaxException.Reason reason, int index, String detail) {
    }

    private static SpanOutcome spanOutcome(Supplier<Object> parse) {
        try {
            return new SpanOutcome(parse.get(), null, -1, null);
        } catch (SpanSyntaxException e) {
            return new SpanOutcome(null, e.reason(), e.index(), e.detail());
        }
    }

    private static Outcome outcome(Supplier<Object> parse) {
        try {
            return new Outcome(parse.get(), null, -1, null);
        } catch (DateTimeSyntaxException e) {
            return new Outcome(null, e.reason(), e.index(), e.detail());
        }
    }

    /**
     * A sequence that fails the test where it is read outside {@code [from, to)}, or, unless {@code copyable},
     * copied by {@code toString()} or {@code subSequence()}.
     */
    private record Guarded(String backing, int from, int to, boolean copyable) implements CharSequence {

        @Override
        public int length() {
            return backing.length();
        }

        @Override
        public char charAt(int index) {
            if (index < from || index >= to) {
                throw new AssertionError("read index " + index + " outside [" + from + ", " + to + ")");
            }
            return backing.charAt(index);
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            if (!copyable) {
                throw new AssertionError("subSequence(" + start + ", " + end + ")");
            }
            return backing.subSequence(start, end);
        }

        @Override
        public String toString() {
            if (!copyable) {
                throw new AssertionError("toString()");
            }
            return backing;
        }
    }
}
