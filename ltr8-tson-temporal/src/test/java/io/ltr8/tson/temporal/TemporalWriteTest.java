package io.ltr8.tson.temporal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.RuntimeAtom;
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

    private static final AtomConstructors ATOMS = TsonTemporal.LIBRARY.atoms().constructors();
    private static final RuntimeAtom<?, ?> DATETIME = ATOMS.instance("datetime");
    private static final RuntimeAtom<?, ?> DATE = ATOMS.instance("date");
    private static final RuntimeAtom<?, ?> TIME = ATOMS.instance("time");

    private static final ZoneOffset PLUS_FIVE_THIRTY = ZoneOffset.ofHoursMinutes(5, 30);
    private static final ZoneOffset MINUS_EIGHT = ZoneOffset.ofHours(-8);

    static Stream<Arguments> written() {
        return Stream.of(
                Arguments.of(DATE, LocalDate.of(2026, 1, 1), "2026-01-01"),
                Arguments.of(DATE, LocalDate.of(0, 1, 1), "0000-01-01"),
                Arguments.of(DATE, LocalDate.of(1, 2, 3), "0001-02-03"),
                Arguments.of(DATE, LocalDate.of(9999, 12, 31), "9999-12-31"),
                Arguments.of(TIME, OffsetTime.of(10, 15, 0, 0, ZoneOffset.UTC), "10:15:00Z"),
                Arguments.of(TIME, OffsetTime.of(0, 0, 0, 0, ZoneOffset.UTC), "00:00:00Z"),
                Arguments.of(TIME, OffsetTime.of(10, 15, 0, 0, PLUS_FIVE_THIRTY),
                        "10:15:00+05:30"),
                Arguments.of(TIME, OffsetTime.of(10, 15, 30, 0, MINUS_EIGHT), "10:15:30-08:00"),
                Arguments.of(TIME, OffsetTime.of(12, 0, 0, 500_000_000, ZoneOffset.UTC),
                        "12:00:00.5Z"),
                Arguments.of(TIME, OffsetTime.of(12, 0, 0, 123_000_000, ZoneOffset.UTC),
                        "12:00:00.123Z"),
                Arguments.of(TIME, OffsetTime.of(12, 0, 0, 123_400_000, ZoneOffset.UTC),
                        "12:00:00.1234Z"),
                Arguments.of(TIME, OffsetTime.of(12, 0, 0, 123_456_000, ZoneOffset.UTC),
                        "12:00:00.123456Z"),
                Arguments.of(TIME, OffsetTime.of(12, 0, 0, 123_456_789, ZoneOffset.UTC),
                        "12:00:00.123456789Z"),
                Arguments.of(TIME, OffsetTime.of(12, 0, 0, 1, ZoneOffset.UTC),
                        "12:00:00.000000001Z"),
                Arguments.of(TIME, OffsetTime.of(23, 59, 59, 120_000_000, PLUS_FIVE_THIRTY),
                        "23:59:59.12+05:30"),
                Arguments.of(DATETIME, OffsetDateTime.of(2026, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC),
                        "2026-01-01T00:00:00Z"),
                Arguments.of(DATETIME, OffsetDateTime.of(2026, 1, 1, 0, 0, 0, 0, MINUS_EIGHT),
                        "2026-01-01T00:00:00-08:00"),
                Arguments.of(DATETIME,
                        OffsetDateTime.of(2026, 6, 30, 12, 0, 0, 500_000_000, PLUS_FIVE_THIRTY),
                        "2026-06-30T12:00:00.5+05:30"),
                Arguments.of(DATETIME,
                        OffsetDateTime.of(1, 1, 1, 9, 5, 7, 123_456_789, ZoneOffset.UTC),
                        "0001-01-01T09:05:07.123456789Z"),
                Arguments.of(DATETIME,
                        OffsetDateTime.of(9999, 12, 31, 23, 59, 59, 999_999_999, ZoneOffset.UTC),
                        "9999-12-31T23:59:59.999999999Z"));
    }

    @ParameterizedTest
    @MethodSource("written")
    void aValueIsWrittenAsTextItsAtomReadsBackToIt(RuntimeAtom<?, ?> atom, Object value, String text) {
        assertEquals(text, written(atom, value));
        assertEquals(value, atom.read(written(atom, value)));
    }

    static Stream<Arguments> unwritable() {
        ZoneOffset withSeconds = ZoneOffset.ofHoursMinutesSeconds(1, 0, 30);
        return Stream.of(
                Arguments.of(DATE, LocalDate.of(-1, 12, 31)),
                Arguments.of(DATE, LocalDate.of(10_000, 1, 1)),
                Arguments.of(DATETIME,
                        OffsetDateTime.of(-1, 12, 31, 4, 0, 0, 0, ZoneOffset.UTC)),
                Arguments.of(DATETIME,
                        OffsetDateTime.of(10_000, 1, 1, 19, 0, 0, 0, ZoneOffset.UTC)),
                Arguments.of(TIME, OffsetTime.of(10, 0, 0, 0, withSeconds)),
                Arguments.of(DATETIME, OffsetDateTime.of(2026, 1, 1, 10, 0, 0, 0, withSeconds)));
    }

    /** No RFC 3339 text states a year outside 0000 to 9999 or an offset with seconds, so none is written. */
    @ParameterizedTest
    @MethodSource("unwritable")
    void aValueTheFormCannotSpellIsRefused(RuntimeAtom<?, ?> atom, Object value) {
        assertThrows(WriteException.class, () -> written(atom, value), () -> "written: " + written(atom, value));
    }

    /** A value read at UTC, its offset beyond what the host holds, is written at UTC, or refused for its year. */
    @ParameterizedTest
    @MethodSource("readAtUtc")
    void aValueReadAtUtcIsWrittenAtUtcOrRefused(String text, String written) {
        OffsetDateTime value = (OffsetDateTime) DATETIME.read(text);
        if (written == null) {
            assertThrows(WriteException.class, () -> written(DATETIME, value),
                    () -> "written: " + written(DATETIME, value));
        } else {
            assertEquals(written, written(DATETIME, value));
        }
    }

    static Stream<Arguments> readAtUtc() {
        return Stream.of(
                Arguments.of("2026-01-01T20:00:00+20:00", "2026-01-01T00:00:00Z"),
                Arguments.of("0000-01-01T00:00:00+01:00", "0000-01-01T00:00:00+01:00"),
                Arguments.of("0000-01-01T00:00:00+20:00", null),
                Arguments.of("9999-12-31T23:00:00-20:00", null));
    }

    @SuppressWarnings("unchecked") // each source pairs an atom with a value of its natural type
    private static <T> String written(RuntimeAtom<?, T> atom, Object value) {
        StringBuilder sink = new StringBuilder();
        atom.write(sink, (T) value);
        return sink.toString();
    }
}
