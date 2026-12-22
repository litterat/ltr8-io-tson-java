package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.tson.internet.schema.MediaTypeType;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The reader of {@code media_type}, built from facets coherence has already admitted. */
class MediaTypeParserTest {

    private static MediaTypeType facets(Optional<List<String>> types, Optional<List<String>> suffixes) {
        return new MediaTypeType(MediaTypeType.SPEC, true, types, suffixes);
    }

    /**
     * {@code MediaTypeType}'s coherence refuses each at schema load, so a reader never sees one; an empty list, which
     * admits nothing there and every media type to the library, is refused rather than passed on to widen.
     */
    @Test
    void anIncoherentFacetIsAnInvariantBrokenWhenItReachesAReader() {
        for (MediaTypeType incoherent : List.of(
                facets(Optional.of(List.of()), Optional.empty()),
                facets(Optional.empty(), Optional.of(List.of())),
                facets(Optional.of(List.of("*")), Optional.empty()),
                facets(Optional.empty(), Optional.of(List.of("-json"))),
                facets(Optional.empty(), Optional.of(List.of("json;"))),
                facets(Optional.empty(), Optional.of(List.of("ld+json"))))) {
            assertThrows(IllegalStateException.class, () -> new MediaTypeParser(incoherent), incoherent::toString);
        }
    }

    @Test
    void equalFacetsAreEqualParsers() {
        MediaTypeType json = facets(Optional.of(List.of("application")), Optional.of(List.of("json")));
        assertEquals(new MediaTypeParser(json), new MediaTypeParser(json));
        assertEquals(new MediaTypeParser(json).hashCode(), new MediaTypeParser(json).hashCode());
        assertEquals(json, new MediaTypeParser(json).constraints());
        assertEquals(MediaTypeParser.UNCONSTRAINED, new MediaTypeParser(MediaTypeType.UNCONSTRAINED));
    }
}
