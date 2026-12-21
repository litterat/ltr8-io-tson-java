package io.ltr8.tson.atom.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.base.WriteException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.ZoneOffset;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** What {@code write} gives is text the same atom reads back to an equal value, or a {@link WriteException}. */
class TemporalWriteTest {

    private static final ZoneOffset PLUS_FIVE_THIRTY = ZoneOffset.ofHoursMinutes(5, 30);
    private static final ZoneOffset MINUS_EIGHT = ZoneOffset.ofHours(-8);

    static Stream<Arguments> written() {
        return Stream.of(
                Arguments.of(DateParser.UNCONSTRAINED, LocalDate.of(2026, 1, 1), "2026-01-01"),
                Arguments.of(DateParser.UNCONSTRAINED, LocalDate.of(0, 1, 1), "0000-01-01"),
                Arguments.of(DateParser.UNCONSTRAINED, LocalDate.of(1, 2, 3), "0001-02-03"),
                Arguments.of(DateParser.UNCONSTRAINED, LocalDate.of(9999, 12, 31), "9999-12-31"),
                Arguments.of(TimeParser.UNCONSTRAINED, OffsetTime.of(10, 15, 0, 0, ZoneOffset.UTC), "10:15:00Z"),
                Arguments.of(TimeParser.UNCONSTRAINED, OffsetTime.of(0, 0, 0, 0, ZoneOffset.UTC), "00:00:00Z"),
                Arguments.of(TimeParser.UNCONSTRAINED, OffsetTime.of(10, 15, 0, 0, PLUS_FIVE_THIRTY),
                        "10:15:00+05:30"),
                Arguments.of(TimeParser.UNCONSTRAINED, OffsetTime.of(10, 15, 30, 0, MINUS_EIGHT), "10:15:30-08:00"),
                Arguments.of(TimeParser.UNCONSTRAINED, OffsetTime.of(12, 0, 0, 500_000_000, ZoneOffset.UTC),
                        "12:00:00.5Z"),
                Arguments.of(TimeParser.UNCONSTRAINED, OffsetTime.of(12, 0, 0, 123_000_000, ZoneOffset.UTC),
                        "12:00:00.123Z"),
                Arguments.of(TimeParser.UNCONSTRAINED, OffsetTime.of(12, 0, 0, 123_400_000, ZoneOffset.UTC),
                        "12:00:00.1234Z"),
                Arguments.of(TimeParser.UNCONSTRAINED, OffsetTime.of(12, 0, 0, 123_456_000, ZoneOffset.UTC),
                        "12:00:00.123456Z"),
                Arguments.of(TimeParser.UNCONSTRAINED, OffsetTime.of(12, 0, 0, 123_456_789, ZoneOffset.UTC),
                        "12:00:00.123456789Z"),
                Arguments.of(TimeParser.UNCONSTRAINED, OffsetTime.of(12, 0, 0, 1, ZoneOffset.UTC),
                        "12:00:00.000000001Z"),
                Arguments.of(TimeParser.UNCONSTRAINED, OffsetTime.of(23, 59, 59, 120_000_000, PLUS_FIVE_THIRTY),
                        "23:59:59.12+05:30"),
                Arguments.of(DateTimeParser.UNCONSTRAINED, OffsetDateTime.of(2026, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC),
                        "2026-01-01T00:00:00Z"),
                Arguments.of(DateTimeParser.UNCONSTRAINED, OffsetDateTime.of(2026, 1, 1, 0, 0, 0, 0, MINUS_EIGHT),
                        "2026-01-01T00:00:00-08:00"),
                Arguments.of(DateTimeParser.UNCONSTRAINED,
                        OffsetDateTime.of(2026, 6, 30, 12, 0, 0, 500_000_000, PLUS_FIVE_THIRTY),
                        "2026-06-30T12:00:00.5+05:30"),
                Arguments.of(DateTimeParser.UNCONSTRAINED,
                        OffsetDateTime.of(1, 1, 1, 9, 5, 7, 123_456_789, ZoneOffset.UTC),
                        "0001-01-01T09:05:07.123456789Z"),
                Arguments.of(DateTimeParser.UNCONSTRAINED,
                        OffsetDateTime.of(9999, 12, 31, 23, 59, 59, 999_999_999, ZoneOffset.UTC),
                        "9999-12-31T23:59:59.999999999Z"));
    }

    @ParameterizedTest
    @MethodSource("written")
    <T> void aValueIsWrittenAsTextItsAtomReadsBackToIt(AtomType<T> atom, T value, String text) {
        assertEquals(text, atom.write(value));
        assertEquals(value, atom.read(atom.write(value)));
    }

    static Stream<Arguments> unwritable() {
        ZoneOffset withSeconds = ZoneOffset.ofHoursMinutesSeconds(1, 0, 30);
        return Stream.of(
                Arguments.of(DateParser.UNCONSTRAINED, LocalDate.of(-1, 12, 31)),
                Arguments.of(DateParser.UNCONSTRAINED, LocalDate.of(10_000, 1, 1)),
                Arguments.of(DateTimeParser.UNCONSTRAINED,
                        OffsetDateTime.of(-1, 12, 31, 4, 0, 0, 0, ZoneOffset.UTC)),
                Arguments.of(DateTimeParser.UNCONSTRAINED,
                        OffsetDateTime.of(10_000, 1, 1, 19, 0, 0, 0, ZoneOffset.UTC)),
                Arguments.of(TimeParser.UNCONSTRAINED, OffsetTime.of(10, 0, 0, 0, withSeconds)),
                Arguments.of(DateTimeParser.UNCONSTRAINED, OffsetDateTime.of(2026, 1, 1, 10, 0, 0, 0, withSeconds)));
    }

    /** No RFC 3339 text states a year outside 0000 to 9999 or an offset with seconds, so none is written. */
    @ParameterizedTest
    @MethodSource("unwritable")
    <T> void aValueTheFormCannotSpellIsRefused(AtomType<T> atom, T value) {
        assertThrows(WriteException.class, () -> atom.write(value), () -> "written: " + atom.write(value));
    }

    /** A value read at UTC, its offset beyond what the host holds, is written at UTC, or refused for its year. */
    @ParameterizedTest
    @MethodSource("readAtUtc")
    void aValueReadAtUtcIsWrittenAtUtcOrRefused(String text, String written) {
        OffsetDateTime value = DateTimeParser.UNCONSTRAINED.read(text);
        if (written == null) {
            assertThrows(WriteException.class, () -> DateTimeParser.UNCONSTRAINED.write(value),
                    () -> "written: " + DateTimeParser.UNCONSTRAINED.write(value));
        } else {
            assertEquals(written, DateTimeParser.UNCONSTRAINED.write(value));
        }
    }

    @Test
    void theRefusalNamesTheValueAndWhatRfc3339CannotWrite() {
        assertEquals("'+10000-01-01' cannot be written as a date (§5.4): RFC 3339 writes a year as four digits, "
                + "0000 to 9999", assertThrows(WriteException.class,
                        () -> DateParser.UNCONSTRAINED.write(LocalDate.of(10_000, 1, 1))).getMessage());
        assertEquals("'10:00+01:00:30' cannot be written as a time (§5.4): RFC 3339 writes an offset in hours and "
                + "minutes, and this one has seconds", assertThrows(WriteException.class,
                        () -> TimeParser.UNCONSTRAINED.write(OffsetTime.of(10, 0, 0, 0,
                                ZoneOffset.ofHoursMinutesSeconds(1, 0, 30)))).getMessage());
    }

    static Stream<Arguments> readAtUtc() {
        return Stream.of(
                Arguments.of("2026-01-01T20:00:00+20:00", "2026-01-01T00:00:00Z"),
                Arguments.of("0000-01-01T00:00:00+01:00", "0000-01-01T00:00:00+01:00"),
                Arguments.of("0000-01-01T00:00:00+20:00", null),
                Arguments.of("9999-12-31T23:00:00-20:00", null));
    }
}
