package io.ltr8.tson.atom;

import static io.ltr8.tson.schema.atom.AtomLibrary.Content.STRING;

import io.ltr8.tson.atom.parser.DateParser;
import io.ltr8.tson.atom.parser.DateTimeParser;
import io.ltr8.tson.atom.parser.DurationParser;
import io.ltr8.tson.atom.parser.PeriodParser;
import io.ltr8.tson.atom.parser.TimeParser;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.temporal.DateTimeType;
import io.ltr8.tson.schema.temporal.DateType;
import io.ltr8.tson.schema.temporal.DurationType;
import io.ltr8.tson.schema.temporal.PeriodType;
import io.ltr8.tson.schema.temporal.TimeType;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Period;
import java.time.ZoneOffset;

/** {@code temporal.tn}'s atoms. */
final class TemporalAtoms {

    static final TsonLibrary LIBRARY = TsonLibrary.of(TsonBundledSchemas.TEMPORAL_ID, TsonBundledSchemas.TEMPORAL_SHA256,
                () -> TsonBundledSchemas.fetch(TsonBundledSchemas.TEMPORAL_ID))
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

    private TemporalAtoms() {
    }
}
