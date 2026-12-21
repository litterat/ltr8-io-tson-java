package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.temporal.DateTimeType;
import org.junit.jupiter.api.Test;
import java.time.OffsetDateTime;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DateTimeParserTest {

    private static String token(String text) {
        return text;
    }

    @Test
    void acceptsUtcDateTime() {
        assertEquals(OffsetDateTime.parse("2025-03-13T10:15:30Z"),
                DateTimeParser.UNCONSTRAINED.read(token("2025-03-13T10:15:30Z")));
    }

    @Test
    void acceptsLowercaseTAndZ() {
        // RFC 3339 §5.6 allows lowercase 't' and 'z'.
        assertEquals(OffsetDateTime.parse("2025-03-13T10:15:30Z"),
                DateTimeParser.UNCONSTRAINED.read(token("2025-03-13t10:15:30z")));
    }

    @Test
    void acceptsNumericOffset() {
        assertEquals(OffsetDateTime.parse("2025-03-13T10:15:30+05:30"),
                DateTimeParser.UNCONSTRAINED.read(token("2025-03-13T10:15:30+05:30")));
    }

    @Test
    void extendedYearFormatIsRejectedEvenThoughOffsetDateTimeParseAcceptsIt() {
        assertThrows(AtomParseException.class,
                () -> DateTimeParser.UNCONSTRAINED.read(token("+12025-03-13T10:00:00Z")));
    }

    @Test
    void missingOffsetIsRejected() {
        assertThrows(AtomParseException.class, () -> DateTimeParser.UNCONSTRAINED.read(token("2025-03-13T10:15:30")));
    }

    @Test
    void spaceInsteadOfTIsRejected() {
        assertThrows(AtomParseException.class, () -> DateTimeParser.UNCONSTRAINED.read(token("2025-03-13 10:15:30Z")));
    }

    @Test
    void nonDateTimeTokenIsAParseError() {
        assertThrows(AtomParseException.class, () -> DateTimeParser.UNCONSTRAINED.read(token("not-a-datetime")));
    }

    @Test
    void minRejectsEarlierDateTime() {
        DateTimeParser type = new DateTimeParser(Optional.of(OffsetDateTime.parse("2025-01-01T00:00:00Z")), Optional.empty());
        assertEquals(OffsetDateTime.parse("2025-01-01T00:00:00Z"), type.read(token("2025-01-01T00:00:00Z")));
        assertThrows(AtomValidationException.class, () -> type.read(token("2024-12-31T23:59:59Z")));
    }

    @Test
    void maxRejectsLaterDateTime() {
        DateTimeParser type = new DateTimeParser(Optional.empty(), Optional.of(OffsetDateTime.parse("2025-01-01T00:00:00Z")));
        assertEquals(OffsetDateTime.parse("2025-01-01T00:00:00Z"), type.read(token("2025-01-01T00:00:00Z")));
        assertThrows(AtomValidationException.class, () -> type.read(token("2025-01-01T00:00:01Z")));
    }

    @Test
    void exclusiveMinRefusesItsOwnInstantAndEveryEarlierOne() {
        DateTimeParser type = new DateTimeParser(new DateTimeType(Optional.empty(),
                Optional.of(OffsetDateTime.parse("2025-01-01T00:00:00Z")), Optional.empty(), Optional.empty(),
                Optional.empty()));
        AtomValidationException at = assertThrows(AtomValidationException.class,
                () -> type.read("2025-01-01T00:00:00Z"));
        assertEquals("> 2025-01-01T00:00Z", at.expected());
        assertEquals(OffsetDateTime.parse("2025-01-01T00:00:01Z"), type.read("2025-01-01T00:00:01Z"));
        assertThrows(AtomValidationException.class, () -> type.read("2024-12-31T23:59:59Z"));
    }

    @Test
    void exclusiveMaxRefusesItsOwnInstantAndEveryLaterOne() {
        DateTimeParser type = new DateTimeParser(new DateTimeType(Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.of(OffsetDateTime.parse("2025-01-01T00:00:00Z")), Optional.empty()));
        AtomValidationException at = assertThrows(AtomValidationException.class,
                () -> type.read("2025-01-01T00:00:00Z"));
        assertEquals("< 2025-01-01T00:00Z", at.expected());
        assertEquals(OffsetDateTime.parse("2024-12-31T23:59:59Z"), type.read("2024-12-31T23:59:59Z"));
        assertThrows(AtomValidationException.class, () -> type.read("2025-01-01T00:00:01Z"));
    }

    /** The offset is a spelling (§5.5): the bound's own instant written in another offset is still the bound. */
    @Test
    void anExclusiveBoundExcludesItsInstantInAnyOffset() {
        DateTimeParser type = new DateTimeParser(new DateTimeType(Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.of(OffsetDateTime.parse("2025-01-01T00:00:00Z")), Optional.empty()));
        assertThrows(AtomValidationException.class, () -> type.read("2025-01-01T01:00:00+01:00"));
        assertEquals(OffsetDateTime.parse("2025-01-01T00:59:59+01:00"), type.read("2025-01-01T00:59:59+01:00"));
    }

    /** An offset beyond the host's ±18:00 is read to the same instant at UTC, and written back at {@code Z}. */
    @Test
    void anOffsetBeyondEighteenHoursIsReadAndWrittenAtUtc() {
        assertEquals("2026-01-01T00:00:15Z",
                DateTimeParser.UNCONSTRAINED.write(DateTimeParser.UNCONSTRAINED.read("2026-01-01T20:00:15+20:00")));
    }

    @Test
    void writeRoundTripsThroughRead() {
        assertEquals("2025-03-13T10:15:30Z",
                DateTimeParser.UNCONSTRAINED.write(DateTimeParser.UNCONSTRAINED.read(token("2025-03-13T10:15:30Z"))));
    }

    /**
     * <b>{@code fraction_digits} constrains the value, not the spelling</b> (§5.5) -- the same rule {@code
     * TimeParser} applies, inherited from the same {@code full-time} production: an instant that is a whole
     * number of 10⁻ᴺ seconds, however many digits an encoding spelled it with. Exact either way; an instant
     * off the grid is refused rather than rounded onto it.
     */
    @Test
    void fractionDigitsConstrainsTheValueNotTheSpelling() {
        DateTimeParser type = new DateTimeParser(new DateTimeType(Optional.empty(), Optional.empty(),
                Optional.of(3L)));
        assertEquals(OffsetDateTime.parse("2025-03-13T10:15:30Z"), type.read(token("2025-03-13T10:15:30Z")));
        assertEquals(OffsetDateTime.parse("2025-03-13T10:15:30.100Z"),
                type.read(token("2025-03-13T10:15:30.100Z")));
        assertEquals(OffsetDateTime.parse("2025-03-13T10:15:30.100000Z"),
                type.read(token("2025-03-13T10:15:30.100000Z")));
        assertThrows(AtomValidationException.class, () -> type.read(token("2025-03-13T10:15:30.1234Z")));
    }

    /**
     * A fraction finer than a nanosecond is refused <b>by name</b>. {@code java.time} stops at nine digits
     * on its own, so the cap was always enforced -- but as a shape error quoting a character index, which
     * says the timestamp is malformed rather than that it is finer than the format carries.
     */
    @Test
    void aFractionFinerThanANanosecondIsNamedAsSuch() {
        AtomParseException refused = assertThrows(AtomParseException.class,
                () -> DateTimeParser.UNCONSTRAINED.read(token("2025-03-13T10:15:30.1234567890Z")));
        assertTrue(refused.getMessage().contains("fractional-second digits"), refused.getMessage());
        assertEquals("at most 9 fractional-second digits", refused.expected());
    }

    /** {@code fraction_digits: 0} admits no fractional part at all (§5.5). */
    @Test
    void fractionDigitsZeroAdmitsNoFraction() {
        DateTimeParser type = new DateTimeParser(new DateTimeType(Optional.empty(), Optional.empty(),
                Optional.of(0L)));
        assertEquals(OffsetDateTime.parse("2025-03-13T10:15:30Z"), type.read(token("2025-03-13T10:15:30Z")));
        assertThrows(AtomValidationException.class, () -> type.read(token("2025-03-13T10:15:30.1Z")));
    }
}
