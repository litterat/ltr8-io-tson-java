package io.ltr8.tson.compiler.atom;

import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.schema.atom.AtomRefusal;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.temporal.TsonTemporal;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The one place an atom's refusal becomes a diagnostic code.
 *
 * <p>What is asserted is [TSON-DATA] §8.1's split, over the same token faced by the same family: a token the
 * grammar rejects is a <b>resolver</b> error and a parsed value outside the family's range is a
 * <b>validation</b> error. Both used to carry {@code ATOM_CONSTRAINT_VIOLATION}, which put a resolver error
 * in the validation category — the mapping the conformance corpus asserts against.
 */
class AtomRefusalTest {

    /** {@code int8}, so both refusals are reachable from one family with one target. */
    private static final AtomType<?> INT8 = BundledLibraries.VOCABULARY.forName("int8").orElseThrow();

    private static final AtomVocabulary TEMPORAL = AtomVocabulary.of(List.of(TsonTemporal.LIBRARY.atoms()));

    private static AtomRefusal refusing(String text) {
        RuntimeException failure = assertThrows(RuntimeException.class, () -> INT8
                .boundTo(byte.class).orElseThrow().read(text));
        return AtomRefusal.of(failure, text, byte.class);
    }

    @Test
    void a_token_the_grammar_rejects_is_a_resolver_error() {
        // §8.1: "the structural parser has already accepted the document before an atom contract is
        // consulted, so contract failures resolve, they do not parse."
        AtomRefusal refusal = refusing("twelve");

        assertEquals(Diagnostic.Code.ATOM_FORM_INVALID, refusal.code());
        assertEquals("an integer or based-integer form", refusal.expected());
        assertEquals("twelve", refusal.actual());
    }

    @Test
    void a_value_outside_the_range_is_a_validation_error() {
        AtomRefusal refusal = refusing("200");

        assertEquals(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, refusal.code());
        assertEquals(">= -128 and <= 127", refusal.expected());
    }

    /**
     * The pair that motivated the split: one family, one target, two tokens, and nothing but the code to
     * tell a consumer which category §8.1 puts each in — the messages are equally "the atom said no".
     */
    @Test
    void the_two_are_told_apart_by_the_code_and_by_nothing_else() {
        assertTrue(refusing("twelve").code() != refusing("200").code());
        assertTrue(refusing("twelve").code().verdict(), "both are verdicts on the document");
        assertTrue(refusing("200").code().verdict(), "both are verdicts on the document");
    }

    @Test
    void a_target_the_family_does_not_reach_is_settled_before_any_value() {
        // `number` reads an approximate value and no integral target can hold one -- a fact about the two
        // types rather than about a token, so it is answered where the reader is built and there is no
        // refusal to classify. This is what closes the numeric route into TYPE_MISMATCH: the
        // IllegalArgumentException that fed it was NumberNarrowing being handed a target it does not reach,
        // which boundTo now refuses first.
        AtomType<?> number = BundledLibraries.VOCABULARY.forName("number").orElseThrow();
        assertTrue(number.boundTo(int.class).isEmpty());

        // What a numeric family still refuses at the read is a value outside the target's range, which is a
        // verdict on the token and files as one.
        AtomType<?> int32 = BundledLibraries.VOCABULARY.forName("int32").orElseThrow();
        RuntimeException failure = assertThrows(RuntimeException.class,
                () -> int32.boundTo(byte.class).orElseThrow().read("300"));
        assertEquals(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, AtomRefusal.of(failure, "300", byte.class).code());
    }

    @Test
    void a_value_the_family_admits_and_the_target_cannot_hold_is_a_constraint() {
        // `integer` is unbounded, so the range check passes and the narrowing is what fails.
        AtomType<?> integer = BundledLibraries.VOCABULARY.forNumberContent(BigInteger.class).orElseThrow();
        RuntimeException failure = assertThrows(RuntimeException.class, () -> integer
                .boundTo(byte.class).orElseThrow().read("200"));

        AtomRefusal refusal = AtomRefusal.of(failure, "200", byte.class);
        assertEquals(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, refusal.code());
        assertEquals("a value that fits byte", refusal.expected());
    }

    /** A period outside its range is a verdict, as a duration past its magnitude is: the range is the spec's. */
    @Test
    void a_period_outside_its_range_is_a_constraint_violation() {
        AtomType<?> period = TEMPORAL.forName("period").orElseThrow();
        RuntimeException failure = assertThrows(RuntimeException.class, () -> period.read("P2147483648M"));

        AtomRefusal refusal = AtomRefusal.of(failure, "P2147483648M", Object.class);
        assertEquals(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, refusal.code());
        assertTrue(refusal.code().verdict());
        assertEquals("<= P2147483647M", refusal.expected());
        assertEquals("P2147483648M", refusal.actual());
    }

    /** A refusal this does not recognise is a fault, and reporting one as a verdict would hide a bug. */
    @Test
    void anything_else_is_rethrown() {
        RuntimeException fault = new IllegalStateException("an invariant broke");

        assertSame(fault, assertThrows(IllegalStateException.class,
                () -> AtomRefusal.of(fault, "x", String.class)));
    }

    /** The entry name leads the sentence and stays out of the constraint, which is the atom's alone. */
    @Test
    void naming_the_entry_touches_the_message_and_not_the_expectation() {
        AtomRefusal named = refusing("200").named("my_percentage");

        assertTrue(named.message().startsWith("'my_percentage': "), named.message());
        assertEquals(">= -128 and <= 127", named.expected());
        assertEquals(refusing("200").code(), named.code());
    }

    /**
     * A value {@code java.net.URI} cannot hold, read by a URI family bound to it, is a binding failure: the value is
     * valid, and the component's class cannot represent it.
     */
    @Test
    void a_uri_java_net_uri_cannot_hold_is_a_type_mismatch_with_its_reason() {
        refusedAsJavaUri("uri", "http://[v7.abc]/");
    }

    @Test
    void an_iri_java_net_uri_cannot_hold_is_a_type_mismatch_with_its_reason() {
        refusedAsJavaUri("iri", "http://[v7.abc]/\u3000\u00e9");
    }

    private static void refusedAsJavaUri(String family, String malformedIpv6) {
        AtomType<?> asUri = BundledLibraries.VOCABULARY.forName(family).orElseThrow().boundTo(URI.class).orElseThrow();
        for (String[] row : new String[][] {
                {"https://", "Expected authority"},
                {"a:", "Expected scheme-specific part"},
                {malformedIpv6, "Malformed IPv6 address"}}) {
            IllegalArgumentException refused = assertThrows(IllegalArgumentException.class, () -> asUri.read(row[0]));
            assertEquals("java.net.URI cannot hold it (" + row[1] + ")", refused.getMessage());
            AtomRefusal refusal = AtomRefusal.of(refused, row[0], URI.class);
            assertEquals(Diagnostic.Code.TYPE_MISMATCH, refusal.code());
            assertEquals("cannot bind \"" + row[0] + "\" to URI: java.net.URI cannot hold it (" + row[1] + ")",
                    refusal.message());
        }
    }
}
