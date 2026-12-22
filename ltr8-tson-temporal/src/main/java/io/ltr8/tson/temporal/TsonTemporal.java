package io.ltr8.tson.temporal;

import io.ltr8.tson.temporal.schema.DateType;
import io.ltr8.tson.temporal.schema.TimeType;
import io.ltr8.tson.temporal.schema.DateTimeType;
import io.ltr8.tson.temporal.schema.DurationType;
import io.ltr8.tson.temporal.schema.PeriodType;
import static io.ltr8.tson.schema.atom.AtomLibrary.Content.STRING;

import io.ltr8.tson.schema.TsonLibrary;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Period;
import java.time.ZoneOffset;

/** temporal.tn, the temporal library: its identity, its content-hash digest, and the library it states. */
public final class TsonTemporal {

    /** temporal.tn's published identity, its {@code !!id} without the pin. */
    public static final String ID = "https://tson.io/2027/41/m/temporal.tn";

    /**
     * temporal.tn's published content-hash digest, the {@code ?sha256=} on its {@code !!id} ([TSON-SCHEMA] §10.2),
     * which the packaged text is checked against where it is loaded.
     */
    public static final String SHA256 = "6c915c0e32e627af823d3b1d0ac3bb712ad868232765b8a2cff438291e19dc4d";

    /** temporal.tn's five families and their instances, over its packaged text. */
    public static final TsonLibrary LIBRARY = TsonLibrary.of(ID, SHA256, TsonTemporal.class, "/temporal.tn")
            .family(DateType.class, DateParser::new)
            .family(TimeType.class, TimeParser::new)
            .family(DateTimeType.class, DateTimeParser::new)
            .family(DurationType.class, DurationParser::new)
            .family(PeriodType.class, PeriodParser::new)
            .atom(DateParser.TYPENAME, LocalDate.class, STRING, DateParser.UNCONSTRAINED)
            .atom(TimeParser.TYPENAME, OffsetTime.class, STRING, TimeParser.UNCONSTRAINED)
            // [TSON-SCHEMA] §5.5 makes the offset a spelling: a time is the time of day in UTC and a datetime the
            // instant, where OffsetTime.equals and OffsetDateTime.equals compare the offset too. The text preserves
            // the offset as written, so this is an identity and never what a reader hands back. The time of day
            // wraps: 23:30:00-02:00 is 01:30:00Z, a day later and the same time.
            .identity(OffsetTime.class, clock -> clock.withOffsetSameInstant(ZoneOffset.UTC).toLocalTime())
            .atom(DateTimeParser.TYPENAME, OffsetDateTime.class, STRING, DateTimeParser.UNCONSTRAINED)
            .identity(OffsetDateTime.class, OffsetDateTime::toInstant)
            .atom(DurationParser.TYPENAME, Duration.class, STRING, DurationParser.UNCONSTRAINED)
            .atom(PeriodParser.TYPENAME, Period.class, STRING, PeriodParser.UNCONSTRAINED)
            .build();

    private TsonTemporal() {
    }
}
