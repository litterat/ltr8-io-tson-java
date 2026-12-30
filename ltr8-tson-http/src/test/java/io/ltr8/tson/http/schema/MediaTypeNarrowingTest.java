package io.ltr8.tson.http.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** {@link MediaTypeType#constraintsCheck} ([TSON-SCHEMA] §5.7). */
class MediaTypeNarrowingTest {

    private static MediaTypeType facets(boolean refuseParameters, List<String> types, List<String> suffixes) {
        return new MediaTypeType(MediaTypeType.SPEC, refuseParameters, Optional.of(types), Optional.of(suffixes));
    }

    /** {@code types} and {@code suffixes} only shrink, compared without case; {@code refuse_parameters} is only set. */
    @Test
    void theListsOnlyShrinkAndParametersAreOnlyRefused() {
        MediaTypeType source = facets(false, List.of("application", "text"), List.of("json", "xml"));
        assertEquals(List.of(), source.constraintsCheck(facets(true, List.of("Application"), List.of("JSON"))));
        assertFalse(source.constraintsCheck(facets(false, List.of("application", "image"), List.of("json")))
                .isEmpty());
        assertFalse(source.constraintsCheck(facets(false, List.of("text"), List.of("json", "yaml"))).isEmpty());
        assertFalse(facets(true, List.of("text"), List.of("json"))
                .constraintsCheck(facets(false, List.of("text"), List.of("json"))).isEmpty());
    }
}
