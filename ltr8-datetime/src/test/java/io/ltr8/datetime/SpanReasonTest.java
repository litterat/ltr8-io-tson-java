package io.ltr8.datetime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.datetime.SpanSyntaxException.Reason;
import java.time.Duration;
import java.time.Period;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class SpanReasonTest {

    enum Span {
        DURATION, PERIOD;

        Object parse(CharSequence text, int from, int to) {
            return this == DURATION ? Durations.parse(text, from, to) : Periods.parse(text, from, to);
        }

        boolean isValid(CharSequence text, int from, int to) {
            return this == DURATION ? Durations.isValid(text, from, to) : Periods.isValid(text, from, to);
        }

        boolean tryParses(CharSequence text, int from, int to) {
            return (this == DURATION ? Durations.tryParse(text, from, to) : Periods.tryParse(text, from, to))
                    .isPresent();
        }
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of(Span.DURATION, "PX", Reason.DIGIT, 1),
                Arguments.of(Span.DURATION, "P-1D", Reason.DIGIT, 1),
                Arguments.of(Span.DURATION, "PT1Hx", Reason.DIGIT, 4),
                Arguments.of(Span.DURATION, "PT.5S", Reason.DIGIT, 2),
                Arguments.of(Span.DURATION, "PT0.xS", Reason.DIGIT, 4),
                Arguments.of(Span.DURATION, "P１D", Reason.DIGIT, 1),
                Arguments.of(Span.DURATION, "pt1h", Reason.DESIGNATOR, 0),
                Arguments.of(Span.DURATION, "+PT1S", Reason.DESIGNATOR, 0),
                Arguments.of(Span.DURATION, "--PT1S", Reason.DESIGNATOR, 1),
                Arguments.of(Span.DURATION, "P1H", Reason.DESIGNATOR, 2),
                Arguments.of(Span.DURATION, "P1.5D", Reason.DESIGNATOR, 2),
                Arguments.of(Span.DURATION, "P1D1H", Reason.DESIGNATOR, 3),
                Arguments.of(Span.DURATION, "PT1.5H", Reason.DESIGNATOR, 5),
                Arguments.of(Span.DURATION, "PT0,5S", Reason.DESIGNATOR, 3),
                Arguments.of(Span.DURATION, "PT1D", Reason.DESIGNATOR, 3),
                Arguments.of(Span.DURATION, "P1Y", Reason.COMPONENT, 2),
                Arguments.of(Span.DURATION, "P1M", Reason.COMPONENT, 2),
                Arguments.of(Span.DURATION, "P1Y2M3DT4H5M6S", Reason.COMPONENT, 2),
                Arguments.of(Span.DURATION, "PT1M1H", Reason.ORDER, 5),
                Arguments.of(Span.DURATION, "PT1H1H", Reason.ORDER, 5),
                Arguments.of(Span.DURATION, "", Reason.END, 0),
                Arguments.of(Span.DURATION, "-", Reason.END, 1),
                Arguments.of(Span.DURATION, "P1", Reason.END, 2),
                Arguments.of(Span.DURATION, "PT1", Reason.END, 3),
                Arguments.of(Span.DURATION, "PT1H5", Reason.END, 5),
                Arguments.of(Span.DURATION, "PT0.", Reason.END, 4),
                Arguments.of(Span.DURATION, "PT0.5", Reason.END, 5),
                Arguments.of(Span.DURATION, "P1DT", Reason.END, 4),
                Arguments.of(Span.DURATION, "-P0DT", Reason.END, 5),
                Arguments.of(Span.DURATION, "P400000DT", Reason.END, 9),
                Arguments.of(Span.DURATION, "P1W2D", Reason.TRAILING, 3),
                Arguments.of(Span.DURATION, "P1WT1H", Reason.TRAILING, 3),
                Arguments.of(Span.DURATION, "PT1S1H", Reason.TRAILING, 4),
                Arguments.of(Span.DURATION, "PT0.5SS", Reason.TRAILING, 6),
                Arguments.of(Span.DURATION, "P", Reason.EMPTY, 1),
                Arguments.of(Span.DURATION, "-PT", Reason.EMPTY, 3),
                Arguments.of(Span.DURATION, "PT0.1234567890S", Reason.FRACTION_LENGTH, 13),
                Arguments.of(Span.DURATION, "P99999999999999999999DT0.0000000000S", Reason.FRACTION_LENGTH, 34),
                Arguments.of(Span.DURATION, "PT9223372036.854775808S", Reason.MAGNITUDE, 2),
                Arguments.of(Span.DURATION, "-P106752D", Reason.MAGNITUDE, 2),
                Arguments.of(Span.DURATION, "P106751DT23H47M16.854775808S", Reason.MAGNITUDE, 15),
                Arguments.of(Span.DURATION, "P106751DT24H", Reason.MAGNITUDE, 9),
                Arguments.of(Span.DURATION, "PT99999999999999999999999H", Reason.MAGNITUDE, 2),
                Arguments.of(Span.PERIOD, "PX", Reason.DIGIT, 1),
                Arguments.of(Span.PERIOD, "P1Yx", Reason.DIGIT, 3),
                Arguments.of(Span.PERIOD, "1Y", Reason.DESIGNATOR, 0),
                Arguments.of(Span.PERIOD, "P1.5Y", Reason.DESIGNATOR, 2),
                Arguments.of(Span.PERIOD, "P1H", Reason.DESIGNATOR, 2),
                Arguments.of(Span.PERIOD, "P2W", Reason.COMPONENT, 2),
                Arguments.of(Span.PERIOD, "P1Y0D", Reason.COMPONENT, 4),
                Arguments.of(Span.PERIOD, "PT1H", Reason.COMPONENT, 1),
                Arguments.of(Span.PERIOD, "P1YT1H", Reason.COMPONENT, 3),
                Arguments.of(Span.PERIOD, "P1Y1Y", Reason.ORDER, 4),
                Arguments.of(Span.PERIOD, "-", Reason.END, 1),
                Arguments.of(Span.PERIOD, "P1", Reason.END, 2),
                Arguments.of(Span.PERIOD, "P1Y1", Reason.END, 4),
                Arguments.of(Span.PERIOD, "P6M1Y", Reason.TRAILING, 3),
                Arguments.of(Span.PERIOD, "P1M15D", Reason.TRAILING, 3),
                Arguments.of(Span.PERIOD, "P", Reason.EMPTY, 1),
                Arguments.of(Span.PERIOD, "-P", Reason.EMPTY, 2),
                Arguments.of(Span.PERIOD, "P2147483648M", Reason.MONTHS_RANGE, 1),
                Arguments.of(Span.PERIOD, "-P2147483649M", Reason.MONTHS_RANGE, 2),
                Arguments.of(Span.PERIOD, "P178956970Y8M", Reason.MONTHS_RANGE, 11),
                Arguments.of(Span.PERIOD, "P99999999999999999999Y", Reason.MONTHS_RANGE, 1));
    }

    @Test
    void theTableCoversEveryReason() {
        Set<Reason> covered = EnumSet.noneOf(Reason.class);
        refusals().forEach(arguments -> covered.add((Reason) arguments.get()[2]));
        assertEquals(EnumSet.allOf(Reason.class), covered);
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void aTextIsRefusedForItsReasonAtItsIndex(Span span, String text, Reason reason, int index) {
        SpanSyntaxException thrown = assertThrows(SpanSyntaxException.class, () -> span.parse(text, 0,
                text.length()));
        assertEquals(reason, thrown.reason(), thrown::getMessage);
        assertEquals(index, thrown.index(), thrown::getMessage);
        assertFalse(span.isValid(text, 0, text.length()));
        assertFalse(span.tryParses(text, 0, text.length()));
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void aRangeOfABufferIsRefusedAtTheIndexIntoTheBuffer(Span span, String text, Reason reason, int index) {
        String buffer = "P1" + text + "D-";
        SpanSyntaxException thrown = assertThrows(SpanSyntaxException.class,
                () -> span.parse(buffer, 2, 2 + text.length()));
        assertEquals(reason, thrown.reason(), thrown::getMessage);
        assertEquals(index + 2, thrown.index(), thrown::getMessage);
        assertFalse(span.isValid(buffer, 2, 2 + text.length()));
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void theMessageQuotesTheTextAndLeadsWithIt(Span span, String text, Reason reason, int index) {
        SpanSyntaxException thrown = assertThrows(SpanSyntaxException.class, () -> span.parse(text, 0,
                text.length()));
        assertTrue(thrown.getMessage().endsWith("\" " + thrown.detail()), thrown::getMessage);
        assertTrue(thrown.detail().startsWith("has ") || thrown.detail().startsWith("ends "), thrown::detail);
        assertTrue(thrown.getMessage().chars().allMatch(c -> c >= 0x20 && c < 0x7F), thrown::getMessage);
    }

    @Test
    void theDetailNamesWhatIsWrong() {
        assertEquals("has 'M' at index 2, a component a duration does not hold: a year and a month have no fixed "
                + "number of seconds", detail(Span.DURATION, "P1M"));
        assertEquals("has 'D' at index 2, a component a period does not hold: a week, a day and a time part are no "
                + "number of months", detail(Span.PERIOD, "P3D"));
        assertEquals("has 'H' at index 5, out of order: a duration's designators are W or D, then T, then H, M and "
                + "S, each at most once", detail(Span.DURATION, "PT1M1H"));
        assertEquals("has 10 fractional-second digits, more than the nine of a nanosecond",
                detail(Span.DURATION, "PT0.0000000000S"));
        assertEquals("ends at index 3, where 'H', 'M', 'S' or '.' belongs", detail(Span.DURATION, "PT1"));
        assertEquals("ends at index 4, where a digit belongs", detail(Span.DURATION, "P1DT"));
        assertEquals("has no component", detail(Span.PERIOD, "P"));
        assertEquals("\"P2147483648M\" has a number of months outside -2147483648 to 2147483647",
                assertThrows(SpanSyntaxException.class, () -> Periods.parse("P2147483648M")).getMessage());
        assertEquals("\"P400000D\" has a magnitude past 9223372036.854775807 seconds, 2^63 - 1 nanoseconds",
                assertThrows(SpanSyntaxException.class, () -> Durations.parse("P400000D")).getMessage());
    }

    private static String detail(Span span, String text) {
        return assertThrows(SpanSyntaxException.class, () -> span.parse(text, 0, text.length())).detail();
    }

    /** A day is 86400 seconds and a week seven days, so every spelling of one value reads to it. */
    @Test
    void theValuesAreTheTextsSums() {
        assertEquals(Duration.ofMinutes(90), Durations.parse("PT90M"));
        assertEquals(Duration.ofMinutes(90), Durations.parse("PT1H30M"));
        assertEquals(Duration.ofMinutes(90), Durations.parse("P0DT5400S"));
        assertEquals(Duration.ofDays(21), Durations.parse("P3W"));
        assertEquals(Duration.ZERO, Durations.parse("-PT0S"));
        assertEquals(Duration.ofMillis(-1500), Durations.parse("-PT1.5S"));
        assertEquals(Duration.ofNanos(Long.MAX_VALUE), Durations.parse("PT9223372036.854775807S"));
        assertEquals(Duration.ofNanos(-Long.MAX_VALUE), Durations.parse("-PT2562047H47M16.854775807S"));
        assertEquals(Period.ofYears(1), Periods.parse("P12M"));
        assertEquals(Period.of(1, 6, 0), Periods.parse("P18M"));
        assertEquals(Period.of(-1, -6, 0), Periods.parse("-P1Y6M"));
        assertEquals(Period.ZERO, Periods.parse("-P0M"));
        assertEquals(Period.of(-178956970, -8, 0), Periods.parse("-P2147483648M"));
    }

    @Test
    void aRangeOutsideTheTextIsRefusedAtEntry() {
        assertThrows(IndexOutOfBoundsException.class, () -> Durations.parse("PT1S", 3, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> Periods.isValid("P1Y", 0, 4));
        assertThrows(IndexOutOfBoundsException.class, () -> Durations.tryParse("x", -1, 1));
        assertEquals("text", assertThrows(NullPointerException.class, () -> Durations.parse(null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class, () -> Periods.tryParse(null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class, () -> Periods.isValid(null)).getMessage());
    }
}
