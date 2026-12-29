package io.ltr8.tson.compiler.atom;

import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.binary.TsonBinary;
import io.ltr8.tson.binary.schema.BytesType;
import io.ltr8.tson.numeric.schema.DecimalType;
import io.ltr8.tson.numeric.schema.FloatType;
import io.ltr8.tson.numeric.schema.IntegerSize;
import io.ltr8.tson.numeric.schema.IntegerType;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.CompiledAtoms;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.tson.temporal.TsonTemporal;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link AtomTypeException#expected()} across every shape its own Javadoc admits -- an ordering bound, a
 * membership, a length, a pattern, a grammar, a prohibition. These are pinned here rather than left to each
 * atom's own test because the value of the field is that it is *one* vocabulary: a consumer that learns
 * {@code <= 100} from an integer must read the same thing off a decimal, and a site inventing a seventh
 * phrase is the failure mode, not a wrong bound at one site.
 *
 * <p>The paired assertion on {@code getMessage()} is the point of the split: the sentence is for a person,
 * {@code expected()} is the constraint standing alone, and neither is the other's prefix.
 */
class AtomTypeExceptionTest {

    private static final AtomVocabulary TEMPORAL = AtomVocabulary.of(List.of(TsonTemporal.LIBRARY.atoms()));

    private static final AtomVocabulary BINARY = AtomVocabulary.of(List.of(TsonBinary.LIBRARY.atoms()));

    private static RuntimeAtom<?, ?> atom(Top body) {
        return new CompiledAtoms(BundledLibraries.VOCABULARY).atom(body, Normalization.NONE).orElseThrow();
    }

    private static AtomTypeException rejecting(RuntimeAtom<?, ?> atom, String text) {
        return assertThrows(AtomTypeException.class, () -> atom.read(text));
    }

    // ── An ordering bound ────────────────────────────────────────────────

    @Test
    void anInclusiveBoundIsAComparison() {
        assertEquals("<= 100", rejecting(atom(IntegerType.ofMax(BigInteger.valueOf(100))), "101").expected());
        assertEquals(">= 1", rejecting(atom(IntegerType.ofMin(BigInteger.ONE)), "0").expected());
    }

    /** A width-bounded integer states both ends at once -- one constraint, not two the caller must pair up. */
    @Test
    void anIntegerLadderWidthIsATwoSidedRange() {
        assertEquals(">= -128 and <= 127",
                rejecting(atom(new IntegerType(new IntegerSize(8, true))), "128").expected());
        assertEquals(">= 0 and <= 255",
                rejecting(atom(new IntegerType(new IntegerSize(8, false))), "-1").expected());
    }

    /** The same phrases off a different numeric atom -- the vocabulary is the exception's, not each atom's. */
    @Test
    void aDecimalStatesItsBoundTheSameWayAnIntegerDoes() {
        RuntimeAtom<?, ?> type = atom(new DecimalType(Optional.empty(), Optional.empty(),
                Optional.of(new BigDecimal("100")), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty()));
        AtomTypeException rejection = rejecting(type, "100.5");

        assertEquals("<= 100", rejection.expected());
        assertEquals("\"100.5\" is greater than the maximum 100", rejection.getMessage());
    }

    // ── A membership ─────────────────────────────────────────────────────

    @Test
    void anEnumListsItsMembers() {
        AtomTypeException rejection =
                rejecting(atom(new EnumBody(List.of("PENDING", "SHIPPED", "DELIVERED"))), "CANCELLED");

        assertEquals("one of (PENDING, SHIPPED, DELIVERED)", rejection.expected());
        assertEquals("\"CANCELLED\" is not a member of this enum -- expected one of [PENDING, SHIPPED, DELIVERED]",
                rejection.getMessage());
    }

    // ── A length ─────────────────────────────────────────────────────────

    @Test
    void aLengthFacetCountsCharacters() {
        RuntimeAtom<?, ?> exact = atom(new TextType(Optional.empty(), Optional.empty(), Optional.of(5L),
                Optional.empty()));
        RuntimeAtom<?, ?> atLeast = atom(new TextType(Optional.of(3L), Optional.empty(), Optional.empty(),
                Optional.empty()));
        RuntimeAtom<?, ?> atMost = atom(new TextType(Optional.empty(), Optional.of(3L), Optional.empty(),
                Optional.empty()));

        assertEquals("exactly 5 characters", rejecting(exact, "hi").expected());
        assertEquals("at least 3 characters", rejecting(atLeast, "ab").expected());
        assertEquals("at most 3 characters", rejecting(atMost, "abcd").expected());
    }

    /** A binary atom's length is bytes, and says so -- the decoded length, not the encoded token's. */
    @Test
    void aBinaryLengthCountsBytes() {
        RuntimeAtom<?, ?> type = new CompiledAtoms(BINARY).atom(new BytesType(BytesType.Encoding.BASE16,
                Optional.empty(), Optional.of(4L), Optional.empty()), Normalization.NONE).orElseThrow();
        assertEquals("at least 4 bytes", rejecting(type, "aabb").expected());
    }

    // ── A pattern ────────────────────────────────────────────────────────

    /**
     * The pattern verbatim, unquoted and unescaped: it is already the schema's own text, and a consumer
     * feeding it back to a regex engine must not have to strip a layer of this library's own quoting.
     */
    @Test
    void aPatternIsCarriedVerbatim() {
        RuntimeAtom<?, ?> type = atom(new TextType(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of("[A-Z]{3}")));
        assertEquals("matching [A-Z]{3}", rejecting(type, "abc").expected());
    }

    // ── A grammar (the parse half) ───────────────────────────────────────

    /**
     * A parse failure is the one case where {@code expected} names a shape rather than a facet, because a
     * shape is exactly what was expected -- there is no bound to state about a token that never became a
     * value.
     */
    @Test
    void aParseFailureNamesTheProductionTheTokenHadToSatisfy() {
        assertEquals("an RFC 3339 full-date",
                rejecting(TEMPORAL.instance("date").orElseThrow(), "not-a-date").expected());
        assertEquals("an integer or based-integer form",
                rejecting(atom(IntegerType.UNCONSTRAINED), "twelve").expected());
        assertEquals("a UUID", rejecting(BundledLibraries.VOCABULARY.instance("uuid").orElseThrow(), "nope").expected());
        assertEquals("an EUI-48 MAC address",
                rejecting(BundledLibraries.VOCABULARY.instance("mac").orElseThrow(), "nope").expected());
    }

    // ── A prohibition ────────────────────────────────────────────────────

    /** A {@code refuse_} facet is a boolean, so the constraint it violates is a negation, not a bound. */
    @Test
    void aRefusedSpecialValueIsANegation() {
        RuntimeAtom<?, ?> noNan = float64(true, false);
        RuntimeAtom<?, ?> noInfinity = float64(false, true);

        assertEquals("not NaN", rejecting(noNan, ".nan").expected());
        assertEquals("a finite value", rejecting(noInfinity, ".inf").expected());
    }

    private static RuntimeAtom<?, ?> float64(boolean refuseNan, boolean refuseInfinity) {
        return atom(new FloatType(FloatType.Format.BINARY64, Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), refuseNan, refuseInfinity, false, false, false));
    }
}
