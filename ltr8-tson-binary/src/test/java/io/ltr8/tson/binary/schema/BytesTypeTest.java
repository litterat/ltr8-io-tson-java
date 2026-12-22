package io.ltr8.tson.binary.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.binary.schema.BytesType.Encoding;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** {@link BytesType}'s coherence ([TSON-SCHEMA] §7.4) and its refinement rule (§5.7). */
class BytesTypeTest {

    private static final Optional<Long> NONE = Optional.empty();

    private static Optional<Long> some(long value) {
        return Optional.of(value);
    }

    private static void assertViolation(List<String> violations, String fragment) {
        assertTrue(violations.stream().anyMatch(v -> v.contains(fragment)),
                () -> "expected a violation containing '" + fragment + "', got " + violations);
    }

    /** The two length facets on text's terms, counting decoded octets rather than code points. */
    @Test
    void aFloorAboveItsCeilingAdmitsNothing() {
        assertViolation(new BytesType(Encoding.BASE64, NONE, some(10), some(3)).coherenceCheck(),
                "min_length 10 is above max_length 3");
        assertEquals(List.of(), new BytesType(Encoding.BASE64, NONE, some(3), some(10)).coherenceCheck());
        assertEquals(List.of(), BytesType.UNCONSTRAINED.coherenceCheck());
    }

    @Test
    void anExactLengthOutsideTheRangeAdmitsNothing() {
        assertViolation(new BytesType(Encoding.HEX, some(8), NONE, some(4)).coherenceCheck(),
                "length 8 is above max_length 4");
        assertViolation(new BytesType(Encoding.HEX, some(2), some(4), NONE).coherenceCheck(),
                "length 2 is below min_length 4");
        assertEquals(List.of(), new BytesType(Encoding.HEX, some(4), some(4), some(4)).coherenceCheck());
    }

    /** An alphabet narrows nothing, so a refinement that changes it claims an IS-A with no narrowing. */
    @Test
    void anEncodingIsNoRefinement() {
        assertViolation(BytesType.UNCONSTRAINED.constraintsCheck(BytesType.in(Encoding.HEX)),
                "encoding HEX replaces the source's own BASE64");
        assertEquals(List.of(), BytesType.UNCONSTRAINED.constraintsCheck(
                new BytesType(Encoding.BASE64, some(32), NONE, NONE)));
    }
}
