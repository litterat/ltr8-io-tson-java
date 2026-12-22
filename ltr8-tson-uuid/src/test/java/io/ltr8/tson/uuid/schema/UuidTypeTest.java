package io.ltr8.tson.uuid.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.meta.Atom;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** {@link UuidType}'s coherence ([TSON-SCHEMA] §7.4) and its refinement rule (§5.7). */
class UuidTypeTest {

    private static UuidType version(long value) {
        return new UuidType(Optional.of(value));
    }

    private static void assertViolation(Atom atom, String fragment) {
        List<String> violations = atom.coherenceCheck();
        assertTrue(violations.stream().anyMatch(v -> v.contains(fragment)),
                () -> "expected a violation containing '" + fragment + "', got " + violations);
    }

    @Test
    void aVersionLiesInTheFourBitField() {
        assertViolation(version(16), "version 16 is outside the family range 0-15");
        assertViolation(version(99), "version 99 is outside the family range 0-15");
        assertViolation(version(-1), "version -1 is outside the family range 0-15");
        assertEquals(List.of(), UuidType.UNCONSTRAINED.coherenceCheck());
        assertEquals(List.of(), version(0).coherenceCheck());
        assertEquals(List.of(), version(4).coherenceCheck());
        assertEquals(List.of(), version(15).coherenceCheck());
    }

    /** A version names a layout, not a bound: no v7 UUID is a v4 UUID, so a change claims a false IS-A. */
    @Test
    void aVersionIsSettableOnceAndThenFixed() {
        assertEquals(List.of(), UuidType.UNCONSTRAINED.constraintsCheck(version(4)));
        assertEquals(List.of(), version(4).constraintsCheck(version(4)));
        assertFalse(version(4).constraintsCheck(version(7)).isEmpty());
    }
}
