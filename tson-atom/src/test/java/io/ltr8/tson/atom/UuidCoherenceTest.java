package io.ltr8.tson.atom;

import io.ltr8.tson.schema.net.UuidType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link AtomParsers#coherenceCheck} of a {@code uuid_type}: the sentence for each version no UUID can have, at every
 * width of a count.
 */
class UuidCoherenceTest {

    private static List<String> coherence(long version) {
        return AtomParsers.coherenceCheck(new UuidType(Optional.of(version)));
    }

    @Test
    void aVersionOutsideTheFieldIsRefusedInOneSentence() {
        for (long version : new long[] {16, 99, -1, 2_147_483_648L, -2_147_483_649L, Long.MAX_VALUE,
                Long.MIN_VALUE}) {
            assertEquals(List.of("version " + version + " is outside the family range 0-15"), coherence(version));
        }
    }

    @Test
    void everyVersionOfTheFieldAndNoVersionAreCoherent() {
        for (long version = 0; version <= 15; version++) {
            assertEquals(List.of(), coherence(version), "" + version);
        }
        assertEquals(List.of(), AtomParsers.coherenceCheck(UuidType.UNCONSTRAINED));
    }
}
