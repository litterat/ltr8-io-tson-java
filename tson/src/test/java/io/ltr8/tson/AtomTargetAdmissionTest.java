package io.ltr8.tson;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.base.BindMismatchException;
import io.ltr8.tson.base.ReadException;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A family binds the target its component wants, where the reader is built.
 *
 * <p>{@code AtomTypeReader.boundTo} is the seam -- this family reading into a given class, or empty where no
 * value of it ever reaches one. It is asked once, where the field is wired, so a read carries no target at
 * all and a component the family cannot fill is reported before any document exists rather than by a cast
 * failing inside a constructor, unclassified and past a collecting receiver.
 *
 * <p><b>The wire class, never the declared one.</b> A bridged component is reached by whatever its bridge
 * takes, so that is what the family has to produce; asking about the declared class would refuse every
 * bridged component, Java enums included.
 *
 * <p>The default binds nothing and refuses nothing, which is what lets this be added to an interface an
 * application may implement: a family that has not stated its targets is judged at the read exactly as
 * before, and only one that answers empty is refused at compile.
 */
class AtomTargetAdmissionTest {

    private static final String ID = "https://example.test/a-1.tn";

    private static Tson tson(String decls, Class<?> bound) {
        String schema = """
                !!id:"https://example.test/a-1.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema {
                %s
                }
                """.formatted(decls);
        DataNameBinder binder = name -> "t".equals(name) ? bound : BundledLibraries.MODEL_BINDER.resolve(name);
        SchemaSource source = uri -> schema;
        return BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(source))
                .withDataBindContext(DataBindContext.builder().nameBinder(binder).build()));
    }

    private static String doc(String body) {
        return "!!import:\"https://example.test/a-1.tn\"\n" + body;
    }

    // ── uri, the first family to state its targets ───────────────────────

    public record UriAsUri(URI u) {
    }

    public record UriAsText(String u) {
    }

    @Test
    void uriReadsToItsOwnHostType() {
        UriAsUri t = tson("  t => { u: uri }", UriAsUri.class).objectReader()
                .read(doc("!t { u: \"https://x.test/p\" }"), UriAsUri.class);
        assertEquals(URI.create("https://x.test/p"), t.u());
    }

    /**
     * A {@code uri}'s wire form is text and {@code URI.toString} hands back what it was built from, so a
     * component keeping the validated spelling loses nothing. It is still validated: the family reads the
     * URI first and only then renders it.
     */
    @Test
    void uriAlsoReadsToTheTextItWasWrittenAs() {
        UriAsText t = tson("  t => { u: uri }", UriAsText.class).objectReader()
                .read(doc("!t { u: \"https://x.test/p\" }"), UriAsText.class);
        assertEquals("https://x.test/p", t.u());
    }

    @Test
    void aTextTargetDoesNotSkipTheFamilysOwnValidation() {
        ReadException e = assertThrows(ReadException.class, () -> tson("  t => { u: uri }", UriAsText.class)
                .objectReader().read(doc("!t { u: \"https://x.test/a b\" }"), UriAsText.class));
        assertTrue(e.getMessage().contains("not a valid URI"), e.getMessage());
    }

    /** A facet is measured on the text either way -- the target chooses the representation, not the rules. */
    @Test
    void aFacetStillAppliesAtATextTarget() {
        assertThrows(ReadException.class, () -> tson("  short_uri => !uri ^ { max_length: 8 }\n"
                + "  t => { u: short_uri }", UriAsText.class)
                .objectReader().read(doc("!t { u: \"https://x.test/p\" }"), UriAsText.class));
    }

    public record UriAsNumber(Integer u) {
    }

    /**
     * A target the family rules out is refused where the schema meets the class, not by the first document.
     * {@code Integer} is the case that reaches this: it binds perfectly well, so nothing before
     * {@code boundTo} has an opinion about it.
     */
    @Test
    void uriRefusesATargetItCannotProduceAtCompile() {
        BindMismatchException thrown = assertThrows(BindMismatchException.class,
                () -> tson("  t => { u: uri }", UriAsNumber.class).bindRegistry().get(ID));
        assertTrue(thrown.getMessage().contains("cannot produce java.lang.Integer"), thrown.getMessage());
    }

    /**
     * {@code java.net.URL} never reaches the atom: {@code ltr8-bind} finds no conversion for it and
     * refuses the class outright, a layer earlier. Worth pinning because the reason it is not admitted is a
     * different and older one than the reason it should not be -- {@code URI.toURL} is partial over this
     * family's value space, a {@code urn:}, a relative reference and a bare fragment all being valid
     * {@code uri}s and none a URL, so which documents bound would depend on the protocol handlers a JVM
     * happens to carry. The uri atom offers no read of one; this states that nothing asks it --
     * and that the refusal names the enclosing type rather than the component that caused it, the class
     * having failed to resolve as a whole, when the schema is compiled to bind.
     */
    public record UriAsUrl(java.net.URL u) {
    }

    @Test
    void aUrlComponentIsRefusedBeforeAdmitsIsAsked() {
        BindMismatchException e = assertThrows(BindMismatchException.class,
                () -> tson("  t => { u: uri }", UriAsUrl.class).bindRegistry().get(ID));
        assertEquals("'t' of example.test/a-1.tn binds " + UriAsUrl.class.getName() + ", which cannot be analysed: "
                + "Unable to find a valid data conversion for class: class java.net.URL. Bind 't' to a class this bind "
                + "context can describe, or leave it out of the binding map", e.getMessage());
    }

    /**
     * A class that cannot be described fails the bind compile alone: resolving the schema, and reading or validating
     * a document as a tree, never describe the consumer's classes.
     */
    @Test
    void aClassThatCannotBeDescribedFailsNoResolutionAndNoTreeRead() {
        Tson tson = tson("  t => { u: uri }", UriAsUrl.class);

        assertEquals(ID, tson.loader().resolveLinked(ID).id());
        assertEquals(List.of(), tson.validate(doc("!t { u: \"https://x.test/p\" }")));
        assertNotNull(tson.treeReader().read(doc("!t { u: \"https://x.test/p\" }")));
    }

    // ── a FIXED value arrives the way a written one does ─────────────────

    public record FixedSpec(String spec) {
    }

    private static final String FIXED_SCHEMA = "  t => { spec?: uri = \"https://x.test/v1\" }";

    /**
     * A FIXED value is the schema's, not the document's, but it still reaches the component the way a
     * written one does -- through the family bound to that component.
     */
    @Test
    void aFixedValueReachesTheComponentThroughTheFamily() {
        FixedSpec t = tson(FIXED_SCHEMA, FixedSpec.class).objectReader()
                .read(doc("!t {}"), FixedSpec.class);
        assertEquals("https://x.test/v1", t.spec());
    }

    /** And a document that states the same value still agrees with the schema's own. */
    @Test
    void aStatedFixedValueIsCheckedAgainstTheSchemasOwn() {
        FixedSpec t = tson(FIXED_SCHEMA, FixedSpec.class).objectReader()
                .read(doc("!t { spec: \"https://x.test/v1\" }"), FixedSpec.class);
        assertEquals("https://x.test/v1", t.spec());
    }

    /** A contradicting one is still the §5.2 error it was, decoded on the terms both sides share. */
    @Test
    void aContradictingFixedValueIsStillRefused() {
        assertThrows(ReadException.class, () -> tson(FIXED_SCHEMA, FixedSpec.class).objectReader()
                .read(doc("!t { spec: \"https://x.test/v2\" }"), FixedSpec.class));
    }

    public record FixedUuid(String id) {
    }

    /**
     * A FIXED {@code uuid} at a {@code String} component: a conversion only the family knows, and the case
     * that separates asking it from consulting a table of conversions, which answers for the families
     * someone listed and silently fails the rest.
     */
    @Test
    void aFixedValueConvertsForAFamilyNoTableEverListed() {
        FixedUuid t = tson("  t => { id?: uuid = \"f81d4fae-7dec-11d0-a765-00a0c91e6bf6\" }", FixedUuid.class)
                .objectReader().read(doc("!t {}"), FixedUuid.class);
        assertEquals("f81d4fae-7dec-11d0-a765-00a0c91e6bf6", t.id());
    }

    /**
     * Whether the document stated a FIXED value decides nothing about what the field holds (§5.2), so an
     * omitted one and a stated one hand over the same object. A {@code uuid} at a {@code String} component
     * is where the two would part: the contradiction check decodes the written token on its own pre-rebind
     * terms, and that value is not what the field holds.
     */
    @Test
    void aStatedFixedValueMatchesWhatOmittingItWouldHaveGiven() {
        String schema = "  t => { id?: uuid = \"f81d4fae-7dec-11d0-a765-00a0c91e6bf6\" }";
        FixedUuid omitted = tson(schema, FixedUuid.class).objectReader().read(doc("!t {}"), FixedUuid.class);
        FixedUuid stated = tson(schema, FixedUuid.class).objectReader()
                .read(doc("!t { id: \"f81d4fae-7dec-11d0-a765-00a0c91e6bf6\" }"), FixedUuid.class);
        assertEquals(omitted, stated);
        assertEquals("f81d4fae-7dec-11d0-a765-00a0c91e6bf6", stated.id());
    }

    // ── what a family that states nothing still does ─────────────────────

    public record IntAsInt(int n) {
    }

    public record IntAsBig(BigInteger n) {
    }

    public record IntAsString(String n) {
    }

    @Test
    void anIntegerFamilyStillNarrowsToItsTargetsPrimitive() {
        assertEquals(5, tson("  t => { n: int32 }", IntAsInt.class).objectReader()
                .read(doc("!t { n: 5 }"), IntAsInt.class).n());
    }

    /** And widens: the family reaches a target wider than its own natural type. */
    @Test
    void anIntegerFamilyAlsoReachesAWiderTarget() {
        assertEquals(BigInteger.valueOf(5), tson("  t => { n: int32 }", IntAsBig.class).objectReader()
                .read(doc("!t { n: 5 }"), IntAsBig.class).n());
    }

    /** A text target holds a value as the document wrote it, once its type has judged it. */
    @Test
    void anIntegerFamilyBindsATextTargetAsWritten() {
        assertEquals("0x50", tson("  t => { n: int32 }", IntAsString.class).objectReader()
                .read(doc("!t { n: 0x50 }"), IntAsString.class).n());
    }

    public record FloatsAsDecimals(java.util.List<java.math.BigDecimal> n) {
    }

    /**
     * A value bound as another class than its atom's natural type compares as its atom compares its own value: a
     * float read into a {@code BigDecimal} is the float it reads to, so two spellings of one {@code float64} are one
     * element however their decimals differ.
     */
    @Test
    void aFloatBoundToBigDecimalIsUniqueAsTheFloatItReadsTo() {
        Tson tson = tson("  prices => !meta.array { element_type: float64  unique_items: true }\n  t => { n: prices }",
                FloatsAsDecimals.class);
        assertEquals(2, tson.objectReader().read(doc("!t { n: [ 1.0 2.0 ] }"), FloatsAsDecimals.class).n().size());
        assertThrows(ReadException.class,
                () -> tson.objectReader().read(doc("!t { n: [ 1.0 1.00 ] }"), FloatsAsDecimals.class));
        assertThrows(ReadException.class, () -> tson.objectReader()
                .read(doc("!t { n: [ 0.1 0.10000000000000001 ] }"), FloatsAsDecimals.class));
    }

    public record IrisAsText(java.util.List<String> n) {
    }

    /**
     * And a text read from an {@code iri} compares as the {@code iri} atom compares an IRI, by its characters as
     * written (RFC 3987 §5.3.1): a composed and a decomposed spelling of one IRI are two elements, as in the tree,
     * though text would fold them under NFC.
     */
    @Test
    void anIriBoundToTextIsUniqueAsTheIriAtomComparesIt() {
        Tson tson = tson("  links => !meta.array { element_type: iri  unique_items: true }\n  t => { n: links }",
                IrisAsText.class);
        String both = doc("!t { n: [ \"https://x.test/caf\u00e9\" \"https://x.test/cafe\u0301\" ] }");
        assertEquals(2, tson.objectReader().read(both, IrisAsText.class).n().size());
        assertTrue(tson.validate(both).isEmpty(), "the tree reads two elements as well");
    }
}
