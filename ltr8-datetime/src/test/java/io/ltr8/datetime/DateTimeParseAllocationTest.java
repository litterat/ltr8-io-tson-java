package io.ltr8.datetime;

import static io.ltr8.datetime.AllocationProbe.sink;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What a parse of a date, a time or a date-time allocates: on success, beyond the value it returns; on a refusal, by
 * the throwing form and by the forms that do not throw; and what {@code text} allocates beyond the string it returns.
 * The README's table states these figures, and this test holds each.
 *
 * <p>The text is read in place, so a {@code String}, another {@link CharSequence} and a range of a larger buffer cost
 * the same, and each is measured.
 */
class DateTimeParseAllocationTest {

    private static final String DATE = "2026-01-31";
    private static final String DATE_IN_BUFFER = "on 2026-01-31;";
    private static final int DATE_FROM = 3;
    private static final int DATE_TO = DATE_FROM + DATE.length();
    private static final StringBuilder DATE_BUILDER = new StringBuilder(DATE);
    private static final String DATE_REFUSED = "2026-02-30";
    private static final DateParser DATE_CONFIGURED = Dates.parser().min(LocalDate.of(2026, 1, 1))
            .exclusiveMax(LocalDate.of(2027, 1, 1)).build();
    private static final String DATE_OUTSIDE = "2025-12-31";
    private static final LocalDate DATE_VALUE = LocalDate.of(2026, 1, 31);
    private static final char[] DATE_CHARS = DATE.toCharArray();

    private static final ZoneOffset PLUS_FIVE_THIRTY = ZoneOffset.ofHoursMinutes(5, 30);
    private static final String TIME = "10:15:30.25+05:30";
    private static final String TIME_IN_BUFFER = "at 10:15:30.25+05:30;";
    private static final int TIME_FROM = 3;
    private static final int TIME_TO = TIME_FROM + TIME.length();
    private static final StringBuilder TIME_BUILDER = new StringBuilder(TIME);
    private static final String TIME_REFUSED = "10:15:30.25+05:60";
    private static final TimeParser TIME_CONFIGURED = Times.parser().min(OffsetTime.of(4, 0, 0, 0, ZoneOffset.UTC))
            .fractionDigits(3).build();
    private static final String TIME_OUTSIDE = "03:15:30.25Z";
    private static final OffsetTime TIME_VALUE = OffsetTime.of(10, 15, 30, 250_000_000, PLUS_FIVE_THIRTY);
    private static final char[] TIME_CHARS = TIME.toCharArray();

    private static final String DATE_TIME = "2026-01-31T10:15:30.25+05:30";
    private static final String DATE_TIME_IN_BUFFER = "at 2026-01-31T10:15:30.25+05:30;";
    private static final int DATE_TIME_FROM = 3;
    private static final int DATE_TIME_TO = DATE_TIME_FROM + DATE_TIME.length();
    private static final StringBuilder DATE_TIME_BUILDER = new StringBuilder(DATE_TIME);
    private static final String DATE_TIME_REFUSED = "2026-01-31T24:15:30.25+05:30";
    private static final DateTimeParser DATE_TIME_CONFIGURED = DateTimes.parser()
            .min(OffsetDateTime.of(2026, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC)).fractionDigits(3).build();
    private static final String DATE_TIME_OUTSIDE = "2025-12-31T10:15:30.25+05:30";
    private static final OffsetDateTime DATE_TIME_VALUE =
            OffsetDateTime.of(2026, 1, 31, 10, 15, 30, 250_000_000, PLUS_FIVE_THIRTY);
    private static final char[] DATE_TIME_CHARS = DATE_TIME.toCharArray();

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    @Test
    void date() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("Date");
        Runnable value = () -> sink = LocalDate.of(2026, 1, 31);
        ledger.noneBeyond("Dates.parse \"" + DATE + "\"", () -> sink = Dates.parse(DATE), value);
        ledger.noneBeyond("Dates.parse ranged", () -> sink = Dates.parse(DATE_IN_BUFFER, DATE_FROM, DATE_TO), value);
        ledger.noneBeyond("Dates.parse StringBuilder", () -> sink = Dates.parse(DATE_BUILDER), value);
        ledger.beyondAtMost("Dates.tryParse", () -> sink = Dates.tryParse(DATE), value, 24);
        ledger.beyondAtMost("Dates.tryParse ranged", () -> sink = Dates.tryParse(DATE_IN_BUFFER, DATE_FROM, DATE_TO),
                value, 24);
        ledger.atMost("Dates.isValid", () -> sink = Dates.isValid(DATE), 32);
        ledger.atMost("Dates.isValid ranged", () -> sink = Dates.isValid(DATE_IN_BUFFER, DATE_FROM, DATE_TO), 32);
        ledger.throwsAtMost("Dates.parse refused \"" + DATE_REFUSED + "\"", DateTimeSyntaxException.class,
                () -> sink = Dates.parse(DATE_REFUSED), 4104);
        ledger.none("Dates.tryParse refused", () -> sink = Dates.tryParse(DATE_REFUSED));
        ledger.none("Dates.isValid refused", () -> sink = Dates.isValid(DATE_REFUSED));

        ledger.noneBeyond("DateParser.ANY.parse", () -> sink = DateParser.ANY.parse(DATE), value);
        ledger.noneBeyond("DateParser.ANY.parse ranged", () -> sink = DateParser.ANY.parse(DATE_IN_BUFFER, DATE_FROM,
                DATE_TO), value);
        ledger.beyondAtMost("DateParser.ANY.tryParse", () -> sink = DateParser.ANY.tryParse(DATE), value, 24);
        ledger.atMost("DateParser.ANY.isValid", () -> sink = DateParser.ANY.isValid(DATE), 32);
        ledger.throwsAtMost("DateParser.ANY.parse refused", DateTimeSyntaxException.class,
                () -> sink = DateParser.ANY.parse(DATE_REFUSED), 4104);
        ledger.none("DateParser.ANY.tryParse refused", () -> sink = DateParser.ANY.tryParse(DATE_REFUSED));
        ledger.none("DateParser.ANY.isValid refused", () -> sink = DateParser.ANY.isValid(DATE_REFUSED));

        ledger.noneBeyond("bounded parser .parse", () -> sink = DATE_CONFIGURED.parse(DATE), value);
        ledger.beyondAtMost("bounded parser .tryParse", () -> sink = DATE_CONFIGURED.tryParse(DATE), value, 24);
        ledger.atMost("bounded parser .isValid", () -> sink = DATE_CONFIGURED.isValid(DATE), 32);
        ledger.throwsAtMost("bounded parser .parse refused \"" + DATE_OUTSIDE + "\"", DateConstraintException.class,
                () -> sink = DATE_CONFIGURED.parse(DATE_OUTSIDE), 4000);
        ledger.atMost("bounded parser .tryParse refused", () -> sink = DATE_CONFIGURED.tryParse(DATE_OUTSIDE), 32);
        ledger.atMost("bounded parser .isValid refused", () -> sink = DATE_CONFIGURED.isValid(DATE_OUTSIDE), 32);

        ledger.beyondAtMost("Dates.text", () -> sink = Dates.text(DATE_VALUE), () -> sink = new String(DATE_CHARS),
                56);
    }

    @Test
    void time() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("Time");
        Runnable value = () -> sink = OffsetTime.of(10, 15, 30, 250_000_000, PLUS_FIVE_THIRTY);
        ledger.noneBeyond("Times.parse \"" + TIME + "\"", () -> sink = Times.parse(TIME), value);
        ledger.noneBeyond("Times.parse ranged", () -> sink = Times.parse(TIME_IN_BUFFER, TIME_FROM, TIME_TO), value);
        ledger.noneBeyond("Times.parse StringBuilder", () -> sink = Times.parse(TIME_BUILDER), value);
        ledger.beyondAtMost("Times.tryParse", () -> sink = Times.tryParse(TIME), value, 24);
        ledger.beyondAtMost("Times.tryParse ranged", () -> sink = Times.tryParse(TIME_IN_BUFFER, TIME_FROM, TIME_TO),
                value, 24);
        ledger.atMost("Times.isValid", () -> sink = Times.isValid(TIME), 64);
        ledger.atMost("Times.isValid ranged", () -> sink = Times.isValid(TIME_IN_BUFFER, TIME_FROM, TIME_TO), 64);
        ledger.throwsAtMost("Times.parse refused \"" + TIME_REFUSED + "\"", DateTimeSyntaxException.class,
                () -> sink = Times.parse(TIME_REFUSED), 4016);
        ledger.none("Times.tryParse refused", () -> sink = Times.tryParse(TIME_REFUSED));
        ledger.none("Times.isValid refused", () -> sink = Times.isValid(TIME_REFUSED));

        ledger.noneBeyond("TimeParser.ANY.parse", () -> sink = TimeParser.ANY.parse(TIME), value);
        ledger.noneBeyond("TimeParser.ANY.parse ranged", () -> sink = TimeParser.ANY.parse(TIME_IN_BUFFER, TIME_FROM,
                TIME_TO), value);
        ledger.beyondAtMost("TimeParser.ANY.tryParse", () -> sink = TimeParser.ANY.tryParse(TIME), value, 24);
        ledger.atMost("TimeParser.ANY.isValid", () -> sink = TimeParser.ANY.isValid(TIME), 64);
        ledger.throwsAtMost("TimeParser.ANY.parse refused", DateTimeSyntaxException.class,
                () -> sink = TimeParser.ANY.parse(TIME_REFUSED), 4016);
        ledger.none("TimeParser.ANY.tryParse refused", () -> sink = TimeParser.ANY.tryParse(TIME_REFUSED));
        ledger.none("TimeParser.ANY.isValid refused", () -> sink = TimeParser.ANY.isValid(TIME_REFUSED));

        ledger.noneBeyond("bounded parser .parse", () -> sink = TIME_CONFIGURED.parse(TIME), value);
        ledger.beyondAtMost("bounded parser .tryParse", () -> sink = TIME_CONFIGURED.tryParse(TIME), value, 24);
        ledger.atMost("bounded parser .isValid", () -> sink = TIME_CONFIGURED.isValid(TIME), 64);
        ledger.throwsAtMost("bounded parser .parse refused \"" + TIME_OUTSIDE + "\"", TimeConstraintException.class,
                () -> sink = TIME_CONFIGURED.parse(TIME_OUTSIDE), 4032);
        ledger.atMost("bounded parser .tryParse refused", () -> sink = TIME_CONFIGURED.tryParse(TIME_OUTSIDE), 64);
        ledger.atMost("bounded parser .isValid refused", () -> sink = TIME_CONFIGURED.isValid(TIME_OUTSIDE), 64);

        ledger.beyondAtMost("Times.text", () -> sink = Times.text(TIME_VALUE), () -> sink = new String(TIME_CHARS),
                72);
    }

    @Test
    void dateTime() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("Date-time");
        Runnable value = () -> sink = OffsetDateTime.of(2026, 1, 31, 10, 15, 30, 250_000_000, PLUS_FIVE_THIRTY);
        ledger.noneBeyond("DateTimes.parse \"" + DATE_TIME + "\"", () -> sink = DateTimes.parse(DATE_TIME), value);
        ledger.noneBeyond("DateTimes.parse ranged", () -> sink = DateTimes.parse(DATE_TIME_IN_BUFFER, DATE_TIME_FROM,
                DATE_TIME_TO), value);
        ledger.noneBeyond("DateTimes.parse StringBuilder", () -> sink = DateTimes.parse(DATE_TIME_BUILDER), value);
        ledger.beyondAtMost("DateTimes.tryParse", () -> sink = DateTimes.tryParse(DATE_TIME), value, 24);
        ledger.beyondAtMost("DateTimes.tryParse ranged", () -> sink = DateTimes.tryParse(DATE_TIME_IN_BUFFER,
                DATE_TIME_FROM, DATE_TIME_TO), value, 24);
        ledger.atMost("DateTimes.isValid", () -> sink = DateTimes.isValid(DATE_TIME), 120);
        ledger.atMost("DateTimes.isValid ranged", () -> sink = DateTimes.isValid(DATE_TIME_IN_BUFFER, DATE_TIME_FROM,
                DATE_TIME_TO), 120);
        ledger.throwsAtMost("DateTimes.parse refused \"" + DATE_TIME_REFUSED + "\"", DateTimeSyntaxException.class,
                () -> sink = DateTimes.parse(DATE_TIME_REFUSED), 4024);
        ledger.none("DateTimes.tryParse refused", () -> sink = DateTimes.tryParse(DATE_TIME_REFUSED));
        ledger.none("DateTimes.isValid refused", () -> sink = DateTimes.isValid(DATE_TIME_REFUSED));

        ledger.noneBeyond("DateTimeParser.ANY.parse", () -> sink = DateTimeParser.ANY.parse(DATE_TIME), value);
        ledger.noneBeyond("DateTimeParser.ANY.parse ranged", () -> sink = DateTimeParser.ANY.parse(
                DATE_TIME_IN_BUFFER, DATE_TIME_FROM, DATE_TIME_TO), value);
        ledger.beyondAtMost("DateTimeParser.ANY.tryParse", () -> sink = DateTimeParser.ANY.tryParse(DATE_TIME), value,
                24);
        ledger.atMost("DateTimeParser.ANY.isValid", () -> sink = DateTimeParser.ANY.isValid(DATE_TIME), 120);
        ledger.throwsAtMost("DateTimeParser.ANY.parse refused", DateTimeSyntaxException.class,
                () -> sink = DateTimeParser.ANY.parse(DATE_TIME_REFUSED), 4024);
        ledger.none("DateTimeParser.ANY.tryParse refused", () -> sink = DateTimeParser.ANY.tryParse(
                DATE_TIME_REFUSED));
        ledger.none("DateTimeParser.ANY.isValid refused", () -> sink = DateTimeParser.ANY.isValid(DATE_TIME_REFUSED));

        ledger.noneBeyond("bounded parser .parse", () -> sink = DATE_TIME_CONFIGURED.parse(DATE_TIME), value);
        ledger.beyondAtMost("bounded parser .tryParse", () -> sink = DATE_TIME_CONFIGURED.tryParse(DATE_TIME), value,
                24);
        ledger.atMost("bounded parser .isValid", () -> sink = DATE_TIME_CONFIGURED.isValid(DATE_TIME), 120);
        ledger.throwsAtMost("bounded parser .parse refused \"" + DATE_TIME_OUTSIDE + "\"",
                DateTimeConstraintException.class, () -> sink = DATE_TIME_CONFIGURED.parse(DATE_TIME_OUTSIDE), 4200);
        ledger.atMost("bounded parser .tryParse refused", () -> sink = DATE_TIME_CONFIGURED.tryParse(
                DATE_TIME_OUTSIDE), 120);
        ledger.atMost("bounded parser .isValid refused", () -> sink = DATE_TIME_CONFIGURED.isValid(DATE_TIME_OUTSIDE),
                120);

        ledger.beyondAtMost("DateTimes.text", () -> sink = DateTimes.text(DATE_TIME_VALUE),
                () -> sink = new String(DATE_TIME_CHARS), 96);
    }
}
