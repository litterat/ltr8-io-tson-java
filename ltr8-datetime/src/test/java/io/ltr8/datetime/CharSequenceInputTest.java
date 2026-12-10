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
