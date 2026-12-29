package io.ltr8.tson.temporal;

import io.ltr8.tson.temporal.schema.DateType;
import io.ltr8.tson.temporal.schema.TimeType;
import io.ltr8.tson.temporal.schema.DateTimeType;
import io.ltr8.tson.temporal.schema.DurationType;
import io.ltr8.tson.temporal.schema.PeriodType;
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
    public static final String SHA256 = "5e147103ce35a7debd0fc724fc09253e8f06634e94a306313c45444adeeb8b21";

    /** temporal.tn's five families and their instances, over its packaged text. */
    public static final TsonLibrary LIBRARY = builder().build();

    private TsonTemporal() {
    }

    /**
     * A builder of {@link #LIBRARY}, each call a new one, for a caller to register its own reads and writes on before
     * it builds.
     */
    public static TsonLibrary.Builder builder() {
        return TsonLibrary.of(ID, SHA256, TsonTemporal.class, "/temporal.tn")
                .binds(DateType.class)
                .binds(TimeType.class)
                .binds(DateTimeType.class)
                .binds(DurationType.class)
                .binds(PeriodType.class)
                .scalar(LocalDate.class)
                .constructor(DateTypeConstructor.builder())
                .instance("date", DateType.UNCONSTRAINED)
                .scalar(OffsetTime.class)
                // [TSON-SCHEMA] §5.5 makes the offset a spelling: a time is the time of day in UTC and a datetime the
                // instant, where OffsetTime.equals and OffsetDateTime.equals compare the offset too. The text preserves
                // the offset as written, so this is an identity and never what a reader hands back. The time of day
                // wraps: 23:30:00-02:00 is 01:30:00Z, a day later and the same time.
                .identity(OffsetTime.class, clock -> clock.withOffsetSameInstant(ZoneOffset.UTC).toLocalTime())
                .constructor(TimeTypeConstructor.builder())
                .instance("time", TimeType.UNCONSTRAINED)
                .scalar(OffsetDateTime.class)
                .identity(OffsetDateTime.class, OffsetDateTime::toInstant)
                .constructor(DateTimeTypeConstructor.builder())
                .instance("datetime", DateTimeType.UNCONSTRAINED)
                .scalar(Duration.class)
                .constructor(DurationTypeConstructor.builder())
                .instance("duration", DurationType.UNCONSTRAINED)
                .scalar(Period.class)
                .constructor(PeriodTypeConstructor.builder())
                .instance("period", PeriodType.UNCONSTRAINED);
    }
}
