package io.ltr8.tson.schema.meta;

import io.ltr8.tson.schema.unicode.TextType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [TSON-SCHEMA] §5.7 over {@code pattern}, whose narrowing rule was unwritten; net.tn's {@code version} and
 * {@code within}/{@code excluding} are {@code NetFacetNarrowingTest}'s.
 *
 * <p><b>Four reasons a facet resists the ordinary rules, and these are the last two.</b> {@code
 * bytes_type.encoding} is refused outright because no change ever narrows; {@code complex_type.component}
 * follows a stated partial order. These are the other two: a facet where narrowing is decidable but not
 * cheaply ({@code pattern}, {@code version} — settable where the source left it unset, restatable, never
 * changed), and a pair of ordinary set facets that narrow in <em>opposite directions</em> ({@code within}
 * shrinks, {@code excluding} grows).
 */
class FacetNarrowingGapsTest {

    private static List<String> refine(Atom source, Atom refined) {
        return source.constraintsCheck(refined);
    }

    private static TextType text(String pattern) {
        return new TextType(Optional.empty(), Optional.empty(), Optional.empty(), Optional.ofNullable(pattern));
    }

    /** Adding a pattern where the source has none narrows — from every string to the ones it matches. */
    @Test
    void aPatternMayBeAddedToAnUnpatternedSource() {
        assertEquals(List.of(), refine(text(null), text("[a-z]+")));
    }

    /** Restating the same one is a no-op and stays permitted. */
    @Test
    void aPatternMayBeRestated() {
        assertEquals(List.of(), refine(text("[a-z]+"), text("[a-z]+")));
    }

    /**
     * Changing one is refused. {@code [a-z]} does contain {@code [a-c]}, so this refusal is conservative
     * rather than exact — it refuses a legal refinement rather than admitting an illegal one, which is the
     * safe direction for a question a schema-load check should not be deciding.
     */
    @Test
    void aPatternMayNotBeChangedEvenWhereItWouldNarrow() {
        List<String> violations = refine(text("[a-z]+"), text("[a-c]+"));
        assertEquals(1, violations.size(), violations.toString());
        assertTrue(violations.getFirst().contains("restated but not changed"), violations.getFirst());
    }
}
