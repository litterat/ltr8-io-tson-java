package io.ltr8.tson;

import io.ltr8.tson.bundled.TemporalTson;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** A date, a time and a date-time written by the object writer read back through the object reader as written. */
class TemporalWriteRoundTripTest {

    public record Moments(LocalDate on, OffsetTime at, OffsetDateTime when) {
    }

    @Test
    void wholeSecondsAndShortFractionsRoundTrip() {
        Tson tson = TemporalTson.standard();
        Moments moments = new Moments(LocalDate.of(0, 1, 1), OffsetTime.of(10, 15, 0, 500_000_000, ZoneOffset.UTC),
                OffsetDateTime.of(2026, 1, 1, 0, 0, 0, 0, ZoneOffset.ofHours(-8)));

        String written = tson.objectWriter().toTson(moments);

        assertEquals("{ on: !date \"0000-01-01\" at: !time \"10:15:00.5Z\" when: !datetime "
                + "\"2026-01-01T00:00:00-08:00\" }", written);
        assertEquals(moments, tson.objectReader().readWithoutSchema(written, Moments.class));
    }
}
