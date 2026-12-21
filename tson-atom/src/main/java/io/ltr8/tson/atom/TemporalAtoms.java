package io.ltr8.tson.atom;

import static io.ltr8.tson.atom.AtomLibrary.Content.STRING;

import io.ltr8.tson.atom.parser.DateParser;
import io.ltr8.tson.atom.parser.DateTimeParser;
import io.ltr8.tson.atom.parser.DurationParser;
import io.ltr8.tson.atom.parser.PeriodParser;
import io.ltr8.tson.atom.parser.TimeParser;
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

/** {@code temporal.tn}'s atoms. */
final class TemporalAtoms {

    static final AtomLibrary LIBRARY = AtomLibrary.declaredBy("temporal.tn")
            .family(DateType.class, DateParser::new)
            .family(TimeType.class, TimeParser::new)
            .family(DateTimeType.class, DateTimeParser::new)
            .family(DurationType.class, DurationParser::new)
            .family(PeriodType.class, PeriodParser::new)
            .atom(DateParser.TYPENAME, LocalDate.class, STRING, DateParser.UNCONSTRAINED)
            .atom(TimeParser.TYPENAME, OffsetTime.class, STRING, TimeParser.UNCONSTRAINED)
            .atom(DateTimeParser.TYPENAME, OffsetDateTime.class, STRING, DateTimeParser.UNCONSTRAINED)
            .atom(DurationParser.TYPENAME, Duration.class, STRING, DurationParser.UNCONSTRAINED)
            .atom(PeriodParser.TYPENAME, Period.class, STRING, PeriodParser.UNCONSTRAINED)
            .build();

    private TemporalAtoms() {
    }
}
