package io.ltr8.tson;
import io.ltr8.tson.bundled.TemporalTson;
import io.ltr8.tson.base.ProcessorConfig;

import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.meta.Top;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * This resolver's output against the spec's own published resolver output.
 *
 * <p><b>The fixture asks for exactly this.</b> {@code meta-resolved.tn} carries the instruction in its
 * own {@code @doc}: <i>"Parse the source schema, run the resolver, canonicalise, compare."</i> It is
 * non-normative, but it is the only external statement of what a conforming resolver should produce, and
 * comparing against them is the one check in this repo that is not this implementation marking its own
 * homework.
 *
 * <p><b>Read whole, not entry by entry.</b> An earlier shape of this comparison tree-read the document,
 * wrote each entry back out with {@code toTson} and bound that -- which loses a token's form on the way (a
 * tree holds the decoded {@code String}, so an unquoted {@code REQUIRED} came back quoted) and reported the
 * loss as a difference against this implementation. Binding the document directly re-spells nothing.
 *
 * <p><b>What the assertions are for.</b> Every fixture entry must read back, must have a counterpart here,
 * and must resolve to the same thing: no category of difference is expected or tolerated. What is
 * normalised before comparing -- index order and this model's own source position -- is {@link ResolvedForm}'s to
 * state, and it states it once for this and for the Class 2 conformance
 * runner, which asks the same question of a corpus vector's expected side.
 */
class ResolvedFixtureTest {

    private static Tson tson() {
        return TemporalTson.of(ProcessorConfig.defaults().withDataBindContext(SchemaModelNameBinder.defaultContext()));
    }

    // ── The comparison ───────────────────────────────────────────────────

    private static Map<String, Object> fixtureEntries() throws Exception {
        Map<String, Object> bound = ResolvedForm.readResolved(tson(), ResolvedForm.kernelFixture());
        assertNotNull(bound, "meta-resolved.tn did not read back at all");
        return bound;
    }

    /** The kernel's OWN entries -- the fixture is resolver output, from before an import merged anything in. */
    private static Map<String, Top> ourEntries() {
        return ResolvedForm.ownEntries(tson(), TsonBundledSchemas.META_ID);
    }

    // ── The absolutes ────────────────────────────────────────────────────

    /**
     * Every entry of the fixture binds into this model. Absolute, and the property that was missing for
     * most of this project's life: nothing consumed a resolved document, so the value model had drifted from
     * the schema it mirrors in four separate ways without anything noticing.
     */
    @Test
    void everyFixtureEntryReadsBackIntoTheValueModel() throws Exception {
        Map<String, Object> fixture = fixtureEntries();
        assertTrue(fixture.size() > 0, "meta-resolved.tn bound no entries at all");
        fixture.forEach((name, definition) -> assertNotNull(definition, name + " bound to null"));
    }

    /** And every one of them names something this resolver also produced. */
    @Test
    void everyFixtureEntryHasACounterpartHere() throws Exception {
        var missing = new TreeSet<>(fixtureEntries().keySet());
        missing.removeAll(ourEntries().keySet());
        assertEquals(List.of(), List.copyOf(missing), "the fixture declares entries this resolver does not produce");
    }

    // ── The substance ────────────────────────────────────────────────────

    /** Both directions: neither side declares an entry the other does not. */
    @Test
    void theEntrySetsAreIdentical() throws Exception {
        assertEquals(new TreeSet<>(fixtureEntries().keySet()), new TreeSet<>(ourEntries().keySet()),
                "the two do not declare the same entries");
    }

    /**
     * <b>And every entry resolves to the same thing.</b> No category of difference is expected or tolerated:
     * this resolver's output and the spec's own published resolver output agree, entry for entry, over each
     * value -- its body, its chain and, for a choice, {@code disjoint}. An entry's annotations sit on its
     * schema-map key and on its value, which binding drops, so they are not compared here: {@link
     * #everyKeyCarriesTheSameAnnotations} and {@link #everyValueCarriesTheSameAnnotations} compare them.
     *
     * <p>What the agreement rests on is worth knowing before changing any of it: {@code array}, {@code set}
     * and {@code map} carry no parameter lists ([TSON-SCHEMA] §4.2), so a container form is never an
     * application of one, and every sugar form is the construction written in place at the slot that wrote it,
     * {@code { of: !meta.array { … } }} (§5.3).
     */
    @Test
    void everyEntryResolvesIdentically() throws Exception {
        Map<String, Top> ours = ourEntries();
        fixtureEntries().forEach((name, fixtureDefinition) -> assertEquals(
                ResolvedForm.rendered(fixtureDefinition), ResolvedForm.rendered(ours.get(name)),
                name + " does not resolve to what the fixture records"));
    }

    /**
     * <b>And every entry's key carries the same annotations</b> -- {@code @atom.ordering}, {@code @atom.bounded}, {@code
     * @atom.exact}, {@code @atom.numeric} and the rest, {@code @doc} aside. They sit on the schema-map key, where binding
     * the fixture drops them, so this is the one assertion that reaches them; through the bound document both
     * sides would carry none and agree for the wrong reason, which is how a fixture drifts unnoticed.
     */
    @Test
    void everyKeyCarriesTheSameAnnotations() throws Exception {
        Map<String, List<String>> written = ResolvedForm.fixtureKeyAnnotations(ResolvedForm.kernelFixture());
        assertEquals(written, ResolvedForm.ourKeyAnnotations(tson(), TsonBundledSchemas.META_ID),
                "a key's annotations differ from this resolver's");
        // Non-vacuous: the kernel marks its atoms, so an empty-equals-empty pass is not available.
        assertTrue(written.get("meta.count").contains("@atom.ordering:TOTAL"),
                "meta-resolved.tn marks count @atom.ordering:TOTAL");
    }

    /**
     * <b>And every declared completion states the incomplete entries it closed</b> ([TSON-SCHEMA] §8.1): the kernel's
     * enums complete {@code enum} and its member sets {@code meta.set_type}, which leave the resolved form, so the key
     * annotation is the one record of them.
     */
    @Test
    void everyDeclaredCompletionCarriesWhatItClosed() throws Exception {
        Map<String, List<String>> written = ResolvedForm.markedCompletions(ResolvedForm.kernelFixture());
        assertEquals(written, ResolvedForm.ourCompletions(tson(), TsonBundledSchemas.META_ID),
                "a key's @meta.completion differs from this resolver's");
        assertEquals(List.of("enum"), written.get("boolean"), "meta-resolved.tn marks boolean a completion of enum");
    }

    /**
     * <b>And every entry's value carries the same annotations</b> -- {@code @meta.annotation} on the kernel's
     * annotation types, {@code @atom.ordering}/{@code @atom.bounded} on its atoms -- read from the fixture's text and
     * from this resolver's entry facts, a value's Java shape having no slot for them.
     */
    @Test
    void everyValueCarriesTheSameAnnotations() throws Exception {
        Map<String, List<String>> written = ResolvedForm.fixtureValueAnnotations(ResolvedForm.kernelFixture());
        assertEquals(written, ResolvedForm.ourValueAnnotations(tson(), TsonBundledSchemas.META_ID),
                "a value's annotations differ from this resolver's");
        // Non-vacuous: the kernel marks its annotation types on their values.
        assertTrue(written.get("doc").contains("@meta.annotation"), "meta-resolved.tn marks doc's value @meta.annotation");
    }
}
