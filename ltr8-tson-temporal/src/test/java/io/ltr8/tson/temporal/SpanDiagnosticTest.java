package io.ltr8.tson.temporal;

import io.ltr8.tson.temporal.schema.DurationType;
import io.ltr8.tson.temporal.schema.PeriodType;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.time.Duration;
import java.time.Period;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The exact words of the duration's and the period's refusals, each with its {@code expected} and its kind. */
class SpanDiagnosticTest {

    private static final AtomConstructors ATOMS = TsonTemporal.LIBRARY.atoms().constructors();
    private static final RuntimeAtom<?, ?> DURATION = ATOMS.instance("duration");
    private static final RuntimeAtom<?, ?> PERIOD = ATOMS.instance("period");

    private static final Optional<Duration> NO_DURATION = Optional.empty();
    private static final Optional<Period> NO_PERIOD = Optional.empty();
    private static final String DURATION_SHAPE = " is not a valid duration -- expected the RFC 3339 Appendix A form "
            + "without Y or month-M components (a month is a period, a minute is PT1M), the week form standing alone "
            + "(§5.5)";
    private static final String PERIOD_SHAPE = " is not a valid period -- expected P with a Y component, an M "
            + "component, or both in that order, and no D, W, T part or fraction (§5.5)";

    private static RuntimeAtom<?, ?> duration(Optional<Duration> min, Optional<Duration> exclusiveMin,
            Optional<Duration> max, Optional<Duration> exclusiveMax, Optional<Long> fractionDigits,
            Optional<Duration> multipleOf) {
        return ATOMS.construct(new DurationType(min, exclusiveMin, max, exclusiveMax, fractionDigits, multipleOf));
    }

    private static RuntimeAtom<?, ?> period(Optional<Period> min, Optional<Period> exclusiveMin,
            Optional<Period> max, Optional<Period> exclusiveMax, Optional<Period> multipleOf) {
        return ATOMS.construct(new PeriodType(min, exclusiveMin, max, exclusiveMax, multipleOf));
    }

    @Test
    void aDurationOutsideEachBoundIsWordedByItsRelation() {
        Optional<Duration> hour = Optional.of(Duration.ofHours(1));
        refused(duration(hour, NO_DURATION, NO_DURATION, NO_DURATION, Optional.empty(), NO_DURATION), "PT59M",
                "\"PT59M\" is not >= PT1H", ">= PT1H", AtomValidationException.class);
        refused(duration(NO_DURATION, hour, NO_DURATION, NO_DURATION, Optional.empty(), NO_DURATION), "PT60M",
                "\"PT60M\" is not > PT1H", "> PT1H", AtomValidationException.class);
        refused(duration(NO_DURATION, NO_DURATION, hour, NO_DURATION, Optional.empty(), NO_DURATION), "P1D",
                "\"P1D\" is not <= PT1H", "<= PT1H", AtomValidationException.class);
        refused(duration(NO_DURATION, NO_DURATION, NO_DURATION, hour, Optional.empty(), NO_DURATION), "PT3600S",
                "\"PT3600S\" is not < PT1H", "< PT1H", AtomValidationException.class);
        refused(duration(Optional.of(Duration.ofMillis(-1500)), NO_DURATION, NO_DURATION, NO_DURATION,
                Optional.empty(), NO_DURATION), "-PT2S", "\"-PT2S\" is not >= PT-1.5S", ">= PT-1.5S",
                AtomValidationException.class);
    }

    @Test
    void aDurationOffItsGridOrStepIsWordedByTheFacet() {
        refused(duration(NO_DURATION, NO_DURATION, NO_DURATION, NO_DURATION, Optional.of(2L), NO_DURATION),
                "PT0.255S", "\"PT0.255S\" is not a whole number of 10^-2 seconds, which is the resolution this duration "
                        + "admits", "a whole number of 10^-2 seconds", AtomValidationException.class);
        refused(duration(NO_DURATION, NO_DURATION, NO_DURATION, NO_DURATION, Optional.empty(),
                Optional.of(Duration.ofMinutes(15))), "-PT20M", "\"-PT20M\" is not a multiple of PT15M",
                "a multiple of PT15M", AtomValidationException.class);
    }

    /** {@code fraction_digits}, then the bounds, then {@code multiple_of}. */
    @Test
    void aDurationBreakingSeveralFacetsIsRefusedForTheFirst() {
        RuntimeAtom<?, ?> all = duration(Optional.of(Duration.ofHours(1)), NO_DURATION, NO_DURATION, NO_DURATION,
                Optional.of(0L), Optional.of(Duration.ofMinutes(15)));
        refused(all, "PT1M0.5S", "\"PT1M0.5S\" is not a whole number of 10^-0 seconds, which is the resolution this "
                + "duration admits", "a whole number of 10^-0 seconds", AtomValidationException.class);
        refused(all, "PT1M", "\"PT1M\" is not >= PT1H", ">= PT1H", AtomValidationException.class);
        refused(all, "PT61M", "\"PT61M\" is not a multiple of PT15M", "a multiple of PT15M",
                AtomValidationException.class);
    }

    @Test
    void aDurationNotOfTheFormIsWordedByItsShape() {
        for (String text : new String[] {"", "-", "1D", "pt1h", "P1Y", "P1M", "P1W2D", "PT1.5H", "PT0,5S", "P1DT1",
            "P1DT", "-P0DT", "P400000DT", "PT1S1H", "PT0.1234567890", " PT1S", "P1H", "PTT1H", "+PT1S", "--PT1S", "P１D"}) {
            refused(DURATION, text, "\"" + text + "\"" + DURATION_SHAPE, "a duration",
                    AtomParseException.class);
        }
        for (String text : new String[] {"P", "PT", "-P", "-PT"}) {
            refused(DURATION, text, "\"" + text + "\" is not a valid duration -- at least one "
                    + "component is required (§5.5)", "a duration", AtomParseException.class);
        }
    }

    @Test
    void aDurationFinerThanANanosecondIsWordedByItsDigits() {
        refused(DURATION, "PT0.0000000001S", "\"PT0.0000000001S\" states 10 fractional-second "
                + "digits, where a duration carries at most 9 -- one nanosecond is the finest resolution the value "
                + "space admits (§5.5)", "at most 9 fractional-second digits", AtomParseException.class);
        refused(DURATION, "P99999999999DT1.000000000000S", "\"P99999999999DT1.000000000000S\" "
                + "states 12 fractional-second digits, where a duration carries at most 9 -- one nanosecond is the "
                + "finest resolution the value space admits (§5.5)", "at most 9 fractional-second digits",
                AtomParseException.class);
    }

    @Test
    void aDurationPastTheCeilingIsAValidationError() {
        for (String text : new String[] {"PT9223372036.854775808S", "-PT9223372036.854775808S", "P400000D",
            "P99999999999999999999999999W", "PT2562047H47M16.854775808S"}) {
            refused(DURATION, text, "\"" + text + "\" is longer than 9223372036.854775807 seconds, "
                    + "the widest magnitude a duration carries -- a span this long is a calendar span (a period) or a "
                    + "quantity in a unit a schema names (§5.5)", "a magnitude of at most 9223372036.854775807 "
                    + "seconds", AtomValidationException.class);
        }
    }

    @Test
    void aPeriodOutsideEachBoundIsWordedByItsRelation() {
        Optional<Period> year = Optional.of(Period.ofYears(1));
        refused(period(year, NO_PERIOD, NO_PERIOD, NO_PERIOD, NO_PERIOD), "P11M", "\"P11M\" is not >= P1Y", ">= P1Y",
                AtomValidationException.class);
        refused(period(NO_PERIOD, year, NO_PERIOD, NO_PERIOD, NO_PERIOD), "P12M", "\"P12M\" is not > P1Y", "> P1Y",
                AtomValidationException.class);
        refused(period(NO_PERIOD, NO_PERIOD, Optional.of(Period.ofMonths(18)), NO_PERIOD, NO_PERIOD), "P2Y",
                "\"P2Y\" is not <= P18M", "<= P18M", AtomValidationException.class);
        refused(period(NO_PERIOD, NO_PERIOD, NO_PERIOD, year, NO_PERIOD), "P1Y0M", "\"P1Y0M\" is not < P1Y", "< P1Y",
                AtomValidationException.class);
    }

    @Test
    void aPeriodOffItsStepIsWordedByTheFacet() {
        refused(period(NO_PERIOD, NO_PERIOD, NO_PERIOD, NO_PERIOD, Optional.of(Period.ofMonths(3))), "-P4M",
                "\"-P4M\" is not a multiple of P3M", "a multiple of P3M", AtomValidationException.class);
        refused(period(Optional.of(Period.ofMonths(6)), NO_PERIOD, NO_PERIOD, NO_PERIOD,
                Optional.of(Period.ofMonths(3))), "P4M", "\"P4M\" is not >= P6M", ">= P6M",
                AtomValidationException.class);
    }

    @Test
    void aPeriodNotOfTheFormIsWordedByItsShape() {
        for (String text : new String[] {"", "-", "1Y", "p1Y", "P1M15D", "P2W", "P1YT1H", "P1Y0D", "P6M1Y", "P1.5Y",
            "P1D", "PT1H", "P1Y1Y", " P1Y", "P1", "P1Y1"}) {
            refused(PERIOD, text, "\"" + text + "\"" + PERIOD_SHAPE, "a period",
                    AtomParseException.class);
        }
        for (String text : new String[] {"P", "-P"}) {
            refused(PERIOD, text, "\"" + text + "\" is not a valid period -- at least one of the "
                    + "Y and M components is required (§5.5)", "a period", AtomParseException.class);
        }
    }

    /** Outside a signed 32-bit number of months, a value rule as a duration's magnitude is, lopsided by one. */
    @Test
    void aPeriodOutsideItsRangeIsAValidationError() {
        assertEquals(Period.ofMonths(Integer.MIN_VALUE).normalized(), PERIOD.read("-P2147483648M"));
        assertEquals(Period.ofMonths(Integer.MAX_VALUE).normalized(), PERIOD.read("P2147483647M"));
        for (String text : new String[] {"P2147483648M", "-P2147483649M", "P178956971Y", "P9999999999999999999999Y"}) {
            boolean negative = text.startsWith("-");
            refused(PERIOD, text, "\"" + text + "\" is a period of a number of months past "
                    + (negative ? "-2147483648" : "2147483647") + ", the end of the range a period carries -- a span "
                    + "this long is a quantity in a unit a schema names (§5.4)",
                    negative ? ">= -P2147483648M" : "<= P2147483647M", AtomValidationException.class);
        }
    }

    private static void refused(RuntimeAtom<?, ?> type, String text, String message, String expected,
            Class<? extends AtomTypeException> kind) {
        AtomTypeException thrown = assertThrows(AtomTypeException.class, () -> type.read(text), text);
        assertEquals(message, thrown.getMessage());
        assertEquals(expected, thrown.expected());
        assertEquals(kind, thrown.getClass(), text);
    }
}
