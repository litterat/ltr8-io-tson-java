package io.ltr8.tson.temporal.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** {@link DateType#constraintsCheck} ([TSON-SCHEMA] §5.7) over its upper bound group. */
class DateTypeRefinementTest {

    private static final Optional<LocalDate> NONE = Optional.empty();

    private static Optional<LocalDate> day(String text) {
        return Optional.of(LocalDate.parse(text));
    }

    private static DateType upper(Optional<LocalDate> max, Optional<LocalDate> exclusiveMax) {
        return new DateType(NONE, NONE, max, exclusiveMax);
    }

    /** An upper bound is one of {@code max} and {@code exclusive_max}, and an exclusive one excludes its own day. */
    @Test
    void anUpperBoundIsOneOfMaxOrExclusiveMaxAndMovesOnlyInward() {
        assertThrows(IllegalArgumentException.class, () -> upper(day("2026-12-31"), day("2026-12-31")));

        DateType beforeNewYear = upper(NONE, day("2027-01-01"));
        assertEquals(List.of(), beforeNewYear.constraintsCheck(upper(NONE, day("2026-12-31"))));
        assertEquals(List.of(), beforeNewYear.constraintsCheck(upper(day("2026-12-31"), NONE)));
        assertFalse(beforeNewYear.constraintsCheck(upper(day("2027-01-01"), NONE)).isEmpty());
        assertFalse(beforeNewYear.constraintsCheck(upper(NONE, day("2027-01-02"))).isEmpty());
    }
}
