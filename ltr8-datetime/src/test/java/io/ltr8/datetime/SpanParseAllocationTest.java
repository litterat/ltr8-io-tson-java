package io.ltr8.datetime;

import static io.ltr8.datetime.AllocationProbe.sink;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.time.Duration;
import java.time.Period;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What a parse of a duration or a period allocates: on success, beyond the value it returns; on a refusal, by the
 * throwing form and by the forms that do not throw; and what {@code text} allocates beyond the string it returns.
 * The README's table states these figures, and this test holds each.
 *
 * <p>The text is read in place, so a {@code String}, another {@link CharSequence} and a range of a larger buffer cost
 * the same, and each is measured.
 */
class SpanParseAllocationTest {

    private static final String DURATION = "P1DT1H30M0.5S";
    private static final String DURATION_IN_BUFFER = "for P1DT1H30M0.5S;";
    private static final int DURATION_FROM = 4;
    private static final int DURATION_TO = DURATION_FROM + DURATION.length();
    private static final StringBuilder DURATION_BUILDER = new StringBuilder(DURATION);
    private static final String DURATION_REFUSED = "P1DT1H30M0.5H";
    private static final DurationParser DURATION_CONFIGURED = Durations.parser().min(Duration.ZERO)
            .max(Duration.ofDays(7)).fractionDigits(3).multipleOf(Duration.ofMillis(500)).build();
    private static final String DURATION_OUTSIDE = "P1DT1H30M0.25S";
    private static final Duration DURATION_VALUE = Duration.ofSeconds(91_800, 500_000_000);
    private static final char[] DURATION_CHARS = Durations.text(DURATION_VALUE).toCharArray();

    private static final String PERIOD = "P1Y6M";
    private static final String PERIOD_IN_BUFFER = "for P1Y6M;";
    private static final int PERIOD_FROM = 4;
    private static final int PERIOD_TO = PERIOD_FROM + PERIOD.length();
    private static final StringBuilder PERIOD_BUILDER = new StringBuilder(PERIOD);
    private static final String PERIOD_REFUSED = "P1Y6D";
    private static final PeriodParser PERIOD_CONFIGURED = Periods.parser().min(Period.ZERO).max(Period.ofYears(10))
            .multipleOf(Period.ofMonths(3)).build();
    private static final String PERIOD_OUTSIDE = "P1Y7M";
    private static final Period PERIOD_VALUE = Period.of(1, 6, 0);
    private static final char[] PERIOD_CHARS = PERIOD.toCharArray();

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    @Test
    void duration() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("Duration");
        Runnable value = () -> sink = Duration.ofSeconds(91_800, 500_000_000);
        ledger.noneBeyond("Durations.parse \"" + DURATION + "\"", () -> sink = Durations.parse(DURATION), value);
        ledger.noneBeyond("Durations.parse ranged", () -> sink = Durations.parse(DURATION_IN_BUFFER, DURATION_FROM,
                DURATION_TO), value);
        ledger.noneBeyond("Durations.parse StringBuilder", () -> sink = Durations.parse(DURATION_BUILDER), value);
        ledger.beyondAtMost("Durations.tryParse", () -> sink = Durations.tryParse(DURATION), value, 24);
        ledger.beyondAtMost("Durations.tryParse ranged", () -> sink = Durations.tryParse(DURATION_IN_BUFFER,
                DURATION_FROM, DURATION_TO), value, 24);
        ledger.atMost("Durations.isValid", () -> sink = Durations.isValid(DURATION), 32);
        ledger.atMost("Durations.isValid ranged", () -> sink = Durations.isValid(DURATION_IN_BUFFER, DURATION_FROM,
                DURATION_TO), 32);
        ledger.throwsAtMost("Durations.parse refused \"" + DURATION_REFUSED + "\"", SpanSyntaxException.class,
                () -> sink = Durations.parse(DURATION_REFUSED), 4000);
        ledger.none("Durations.tryParse refused", () -> sink = Durations.tryParse(DURATION_REFUSED));
        ledger.none("Durations.isValid refused", () -> sink = Durations.isValid(DURATION_REFUSED));

        ledger.noneBeyond("DurationParser.ANY.parse", () -> sink = DurationParser.ANY.parse(DURATION), value);
        ledger.noneBeyond("DurationParser.ANY.parse ranged", () -> sink = DurationParser.ANY.parse(DURATION_IN_BUFFER,
                DURATION_FROM, DURATION_TO), value);
        ledger.beyondAtMost("DurationParser.ANY.tryParse", () -> sink = DurationParser.ANY.tryParse(DURATION), value,
                24);
        ledger.atMost("DurationParser.ANY.isValid", () -> sink = DurationParser.ANY.isValid(DURATION), 32);
        ledger.throwsAtMost("DurationParser.ANY.parse refused", SpanSyntaxException.class,
                () -> sink = DurationParser.ANY.parse(DURATION_REFUSED), 4000);
        ledger.none("DurationParser.ANY.tryParse refused", () -> sink = DurationParser.ANY.tryParse(DURATION_REFUSED));
        ledger.none("DurationParser.ANY.isValid refused", () -> sink = DurationParser.ANY.isValid(DURATION_REFUSED));

        ledger.noneBeyond("configured parser .parse", () -> sink = DURATION_CONFIGURED.parse(DURATION), value);
        ledger.beyondAtMost("configured parser .tryParse", () -> sink = DURATION_CONFIGURED.tryParse(DURATION), value,
                24);
        ledger.atMost("configured parser .isValid", () -> sink = DURATION_CONFIGURED.isValid(DURATION), 32);
        ledger.throwsAtMost("configured parser .parse refused \"" + DURATION_OUTSIDE + "\"",
                DurationConstraintException.class, () -> sink = DURATION_CONFIGURED.parse(DURATION_OUTSIDE), 4040);
        ledger.atMost("configured parser .tryParse refused", () -> sink = DURATION_CONFIGURED.tryParse(
                DURATION_OUTSIDE), 32);
        ledger.atMost("configured parser .isValid refused", () -> sink = DURATION_CONFIGURED.isValid(
                DURATION_OUTSIDE), 32);

        ledger.beyondAtMost("Durations.text", () -> sink = Durations.text(DURATION_VALUE),
                () -> sink = new String(DURATION_CHARS), 56);
    }

    @Test
    void period() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("Period");
        Runnable value = () -> sink = Period.of(1, 6, 0);
        ledger.noneBeyond("Periods.parse \"" + PERIOD + "\"", () -> sink = Periods.parse(PERIOD), value);
        ledger.noneBeyond("Periods.parse ranged", () -> sink = Periods.parse(PERIOD_IN_BUFFER, PERIOD_FROM,
                PERIOD_TO), value);
        ledger.noneBeyond("Periods.parse StringBuilder", () -> sink = Periods.parse(PERIOD_BUILDER), value);
        ledger.beyondAtMost("Periods.tryParse", () -> sink = Periods.tryParse(PERIOD), value, 24);
        ledger.beyondAtMost("Periods.tryParse ranged", () -> sink = Periods.tryParse(PERIOD_IN_BUFFER, PERIOD_FROM,
                PERIOD_TO), value, 24);
        ledger.atMost("Periods.isValid", () -> sink = Periods.isValid(PERIOD), 32);
        ledger.atMost("Periods.isValid ranged", () -> sink = Periods.isValid(PERIOD_IN_BUFFER, PERIOD_FROM,
                PERIOD_TO), 32);
        ledger.throwsAtMost("Periods.parse refused \"" + PERIOD_REFUSED + "\"", SpanSyntaxException.class,
                () -> sink = Periods.parse(PERIOD_REFUSED), 4152);
        ledger.none("Periods.tryParse refused", () -> sink = Periods.tryParse(PERIOD_REFUSED));
        ledger.none("Periods.isValid refused", () -> sink = Periods.isValid(PERIOD_REFUSED));

        ledger.noneBeyond("PeriodParser.ANY.parse", () -> sink = PeriodParser.ANY.parse(PERIOD), value);
        ledger.noneBeyond("PeriodParser.ANY.parse ranged", () -> sink = PeriodParser.ANY.parse(PERIOD_IN_BUFFER,
                PERIOD_FROM, PERIOD_TO), value);
        ledger.beyondAtMost("PeriodParser.ANY.tryParse", () -> sink = PeriodParser.ANY.tryParse(PERIOD), value, 24);
        ledger.atMost("PeriodParser.ANY.isValid", () -> sink = PeriodParser.ANY.isValid(PERIOD), 32);
        ledger.throwsAtMost("PeriodParser.ANY.parse refused", SpanSyntaxException.class,
                () -> sink = PeriodParser.ANY.parse(PERIOD_REFUSED), 4152);
        ledger.none("PeriodParser.ANY.tryParse refused", () -> sink = PeriodParser.ANY.tryParse(PERIOD_REFUSED));
        ledger.none("PeriodParser.ANY.isValid refused", () -> sink = PeriodParser.ANY.isValid(PERIOD_REFUSED));

        ledger.noneBeyond("configured parser .parse", () -> sink = PERIOD_CONFIGURED.parse(PERIOD), value);
        ledger.beyondAtMost("configured parser .tryParse", () -> sink = PERIOD_CONFIGURED.tryParse(PERIOD), value,
                24);
        ledger.atMost("configured parser .isValid", () -> sink = PERIOD_CONFIGURED.isValid(PERIOD), 32);
        ledger.throwsAtMost("configured parser .parse refused \"" + PERIOD_OUTSIDE + "\"",
                PeriodConstraintException.class, () -> sink = PERIOD_CONFIGURED.parse(PERIOD_OUTSIDE), 4000);
        ledger.atMost("configured parser .tryParse refused", () -> sink = PERIOD_CONFIGURED.tryParse(PERIOD_OUTSIDE),
                32);
        ledger.atMost("configured parser .isValid refused", () -> sink = PERIOD_CONFIGURED.isValid(PERIOD_OUTSIDE),
                32);

        ledger.beyondAtMost("Periods.text", () -> sink = Periods.text(PERIOD_VALUE),
                () -> sink = new String(PERIOD_CHARS), 40);
    }
}
