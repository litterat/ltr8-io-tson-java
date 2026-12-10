package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.binary.BytesType;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code ltr8-bytes}' builder refuses exactly the length facets {@link BytesType#coherenceCheck} refuses, so a body
 * that passed coherence always builds a parser, and one the builder refuses never reaches a reader.
 */
class BytesCoherenceTest {

    @Test
    void theLibraryRefusesExactlyWhatCoherenceRefuses() {
        Random random = new Random(7);
        int coherent = 0;
        for (int n = 0; n < 20_000; n++) {
            BytesType type = new BytesType(BytesType.Encoding.values()[random.nextInt(4)], draw(random), draw(random),
                    draw(random));
            if (type.coherenceCheck().isEmpty()) {
                new BytesParser(type);
                coherent++;
            } else {
                assertThrows(IllegalStateException.class, () -> new BytesParser(type), type::toString);
            }
        }
        assertTrue(coherent > 2_000 && coherent < 18_000, String.valueOf(coherent));
        assertEquals(BytesParser.BASE64, new BytesParser(BytesType.UNCONSTRAINED));
    }

    private static Optional<Long> draw(Random random) {
        return random.nextInt(3) == 0 ? Optional.empty() : Optional.of((long) random.nextInt(12) - 2);
    }
}
