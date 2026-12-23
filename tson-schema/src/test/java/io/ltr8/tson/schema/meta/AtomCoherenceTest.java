package io.ltr8.tson.schema.meta;

import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.unicode.RegexType;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.Normalization;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Atom#coherenceCheck} per family -- does a single declared body's own facets contradict each
 * other? The {@code constraintsCheck} tests in {@code DefinitionResolverTest} ask the other question
 * (does this refinement tighten its source?); these need no source, no resolver and no schema, so
 * they pin each family's rule directly rather than through the pipeline that calls it. {@code
 * DefinitionResolverTest} covers the wiring.
 *
 * <p>Every test asserts the coherent case too. A check that fires on a valid body is worse than one
 * that never fires, since it rejects schemas that were always fine -- so "which shapes must NOT be
 * reported" is pinned alongside "which must".
 */
class AtomCoherenceTest {

    private static Optional<Long> some(long value) {
        return Optional.of(value);
    }

    private static final Optional<Long> NONE = Optional.empty();

    private static void assertCoherent(Atom atom) {
        assertEquals(List.of(), atom.coherenceCheck(), atom + " should be coherent");
    }

    private static void assertViolation(Atom atom, String fragment) {
        List<String> violations = atom.coherenceCheck();
        assertTrue(violations.stream().anyMatch(v -> v.contains(fragment)),
                () -> "expected a violation containing '" + fragment + "', got " + violations);
    }

    // ── Nothing stated contradicts nothing ───────────────────────────────────

    /**
     * The property that keeps this check silent on every real schema: an incoherence needs two
     * present facets, so every unconstrained instance in the package -- the bodies the libraries' own
     * atoms all resolve to -- is coherent by construction.
     */
    @Test
    void everyUnconstrainedInstanceIsCoherent() {
        assertCoherent(TextType.UNCONSTRAINED);
        assertCoherent(RegexType.UNCONSTRAINED);
        assertCoherent(new VoidType());
        assertCoherent(IdentifierType.IDENTIFIER);
        assertCoherent(CountType.UNCONSTRAINED);
    }

    /** One end alone is a half-open range, which is the normal way to write a floor or a ceiling. */
    @Test
    void oneBoundAloneIsNeverIncoherent() {
        assertCoherent(new TextType(some(1), NONE, NONE, Optional.empty()));
        assertCoherent(new TextType(NONE, some(1), NONE, Optional.empty()));
    }

    // ── The count ────────────────────────────────────────────────────────────

    /** A count's bounds are inclusive, so a floor above its ceiling admits nothing and one at it admits one. */
    @Test
    void aCountRejectsAFloorAboveItsCeilingAndANegativeBound() {
        assertViolation(new CountType(some(5), some(3)), "min 5 is above max 3");
        assertCoherent(new CountType(some(3), some(3)));
        assertViolation(new CountType(some(-1), NONE), "min -1 is negative");
        assertViolation(new CountType(NONE, some(-1)), "max -1 is negative");
    }

    /** §5.7: a refinement raises the floor and lowers the ceiling, and a count refines a count alone. */
    @Test
    void aCountRefinementMayOnlyNarrow() {
        CountType source = new CountType(some(1), some(10));

        assertEquals(List.of(), source.constraintsCheck(new CountType(some(2), some(9))));
        assertEquals(List.of(), source.constraintsCheck(source));
        assertEquals(List.of("min 0 is below the source's own 1"), source.constraintsCheck(new CountType(some(0),
                some(10))));
        assertEquals(List.of("max 11 is above the source's own 10"), source.constraintsCheck(new CountType(some(1),
                some(11))));
        assertEquals(List.of(), CountType.UNCONSTRAINED.constraintsCheck(new CountType(some(0), some(Long.MAX_VALUE))));
        assertEquals(List.of("refines a count with TextType"), source.constraintsCheck(TextType.UNCONSTRAINED));
    }

    // ── Length families ──────────────────────────────────────────────────────

    @Test
    void textRejectsAFloorAboveItsCeiling() {
        assertViolation(new TextType(some(10), some(3), NONE, Optional.empty()),
                "min_length 10 is above max_length 3");
        assertCoherent(new TextType(some(3), some(10), NONE, Optional.empty()));
    }

    /**
     * The case a pairwise floor-vs-ceiling check alone would miss: neither stated facet contradicts
     * the other, but the exact {@code length} between them falls outside what they leave.
     */
    @Test
    void textRejectsAnExactLengthOutsideItsOwnBounds() {
        assertViolation(new TextType(NONE, some(3), some(5), Optional.empty()), "length 5 is above max_length 3");
        assertViolation(new TextType(some(7), NONE, some(5), Optional.empty()), "min_length 7 is above length 5");
        assertCoherent(new TextType(some(1), some(10), some(5), Optional.empty()));
    }

    /** A range admitting exactly one length is a legitimate way to pin a fixed-width text, not an incoherence. */
    @Test
    void textAcceptsARangePinningASingleLength() {
        assertCoherent(new TextType(some(5), some(5), some(5), Optional.empty()));
    }

    @Test
    void everyLengthFacetMustBeNonNegative() {
        assertViolation(new TextType(some(-1), NONE, NONE, Optional.empty()), "min_length -1 is negative");
        assertViolation(new TextType(NONE, some(-1), NONE, Optional.empty()), "max_length -1 is negative");
        assertViolation(new TextType(NONE, NONE, some(-1), Optional.empty()), "length -1 is negative");
    }

    /** A family composing {@code text_type}'s facets delegates rather than restating the rule. */
    @Test
    void theTextComposingFamiliesInheritTheSameLengthRule() {
        assertViolation(new RegexType("s", some(10), some(3), NONE, Optional.empty(), Optional.empty(),
                        Normalization.NONE),
                "min_length 10 is above max_length 3");
    }

    /** The IPv6 twin, over the 128 bits its own {@code @doc} names -- where a /40 is perfectly ordinary. */

    /** RFC 9562's version field is four bits, so a version past them admits no UUID. */

    // ── Families with nothing orderable to contradict ─────────────────────────

    /**
     * A selector picks among unordered alternatives, so no two selections contradict -- the same
     * reason numeric.tn's {@code ComplexType} records for leaving them out of the narrowing check. These families
     * keep the permissive default, and a facet the wire can carry is never enough on its own.
     */
    @Test
    void selectorOnlyFamiliesHaveNothingToContradict() {
        assertCoherent(new EnumBody(List.of("A", "B")));
    }

    /** A wider exclusion covers it too -- containment, not equality, is what empties the pair. */

    /** One tile short, and the type is inhabited again -- the rule is cover, not "several exclusions". */

    /** Cover has to be reached in every {@code within} entry: one uncovered entry inhabits the type. */

    /** No {@code within} is the whole address space, so excluding it wholesale still empties the body. */

    /** A list is the set it holds: an empty {@code within} admits nothing, and an empty {@code excluding} is none. */

    /** The same walk over sixteen octets. */

    /** And the address family is not troubled by it: an uncovered address is a value there. */

    /** A member no value can reach: the grammar refuses {@code 2fast} before the member set is asked. */
    @Test
    void anIdentifierMemberOutsideTheGrammarIsIncoherent() {
        IdentifierType names = IdentifierType.IDENTIFIER.withTextConstraints(new TextType(Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(List.of("north", "2fast"))));
        assertViolation(names, "member '2fast' is not an identifier");
        assertEquals(1, names.coherenceCheck().size(), names.coherenceCheck().toString());
    }

    @Test
    void identifierMembersInsideTheGrammarAreCoherent() {
        assertCoherent(IdentifierType.IDENTIFIER.withTextConstraints(new TextType(Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(List.of("north", "south")))));
    }

}
