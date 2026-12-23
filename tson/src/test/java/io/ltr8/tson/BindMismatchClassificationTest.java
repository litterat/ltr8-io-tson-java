package io.ltr8.tson;
import io.ltr8.tson.base.ProcessorConfig;

import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.bundled.BundledLibraries;
import io.ltr8.tson.bundled.BundledTson;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A schema type nothing in the bind context resolves to a Java class is a <b>wiring</b> problem, and the
 * schema pipeline says so wherever it meets one.
 *
 * <p><b>Three answers to one condition is what this pins against.</b> {@code MissingBindingException}
 * exists to stop a missing binding reading as <i>this library cannot do that</i> -- its Javadoc records a
 * downstream service turning that shape into a 501 -- and a bind read honours it by throwing the exception
 * unwrapped. The schema pipeline used to undo that twice over: {@code bindAnnotationValue}'s catch-all
 * relabelled it {@code UnsupportedOperationException}, so it reported {@code NOT_IMPLEMENTED}; and the loop
 * for annotations written before the declared name reported {@code ofSchemaError} whatever the type, so the
 * same annotation moved across the {@code =>} reported {@code SCHEMA_ERROR} and exited 1 instead of 70.
 *
 * <p>{@code BIND_MISMATCH} is the answer to both, and to the constructor case beside them: neither <i>your
 * schema is wrong</i> nor <i>this could not be checked</i>, but <i>this application is wired wrong</i>, with
 * the message naming one of the caller's own classes.
 *
 * <p><b>Position-independence is the property, not the code.</b> A correct classification does not depend on
 * where in a declaration the construct was written, which is what {@link #anAuthorErrorIsTheSameWhereverItIsWritten}
 * asserts alongside: the contrast is what makes the annotation pair evidence of a bug rather than of a
 * convention.
 */
class BindMismatchClassificationTest {

    private static final String META_X = "https://example.test/meta-bindmismatch.tn";

    /** A vocabulary schema declaring a record held in a namespace type of its own -- and no Java class for it. */
    private static final String META_SCHEMA = """
            !!id:"https://example.test/meta-bindmismatch.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !schema {
              notification  => { path: text }
              notifications => !meta.namespace { key_type: meta.identifier  value_type: notification }
            }
            """;

    private static final String IMPORTING_HEADER = """
            !!id:"https://example.test/api-bindmismatch.tn"
            !!import:"https://example.test/meta-bindmismatch.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema
            """;

    private static final String ORDINARY_HEADER = """
            !!id:"https://example.test/bindmismatch.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema
            """;

    private static Tson tson() {
        return BundledTson.of(ProcessorConfig.defaults()
                .withSchemaAccess(SchemaAccess.of(SchemaSource.ofMap(Map.of(META_X, META_SCHEMA))))
                .withDataBindContext(BundledLibraries.schemaModelContext()));
    }

    private static Diagnostic only(String document) {
        List<Diagnostic> problems = tson().validateSchema(document);
        assertEquals(1, problems.size(), problems::toString);
        return problems.getFirst();
    }

    /**
     * {@code @sum} names the kernel's own {@code sum} base kind, which is abstract ([TSON-SCHEMA] §4.1): a
     * value there names the subtype it is, so an untagged one is the author's error rather than a wiring
     * problem -- a type nothing can build is never reached. §6 puts an annotation written before the name on
     * the <em>name</em> and one after the arrow on the <em>definition</em>, and both are one problem.
     */
    @Test
    void anAnnotationTypedByAnAbstractBaseKindIsTheSameProblemInEitherPosition() {
        Diagnostic beforeTheName = only(ORDINARY_HEADER + "{\n@meta.sum:_ foo => text\n}\n");
        Diagnostic afterTheArrow = only(ORDINARY_HEADER + "{\nfoo => @meta.sum:_ text\n}\n");

        assertEquals(Diagnostic.Code.SCHEMA_ERROR, beforeTheName.code(), beforeTheName::message);
        assertEquals(beforeTheName.code(), afterTheArrow.code(),
                "the same annotation, moved across the arrow, is the same problem");
        for (Diagnostic d : List.of(beforeTheName, afterTheArrow)) {
            assertEquals("/foo", d.schemaPointer().orElseThrow(), "located at the declaration");
            assertTrue(d.message().contains("'meta.sum' is abstract and has no direct instances, so a value here must name "
                    + "its type"), d::message);
        }
    }

    /**
     * A value entry of a type the consumer binds no class for -- {@code pings => !notifications { ... }}, whose
     * values are {@code notification} records -- is held as a tree: the schema loads and validates. Obtained to
     * bind, it is refused, <b>per entry, with a position</b>: the {@code BIND_MISMATCH} names the entry and carries
     * the line the author can open.
     */
    @Test
    void anUnboundValueEntryValidatesAndIsRefusedWhereTheSchemaIsBound() {
        Tson tson = tson();
        assertEquals(List.of(), tson.validateSchema(
                IMPORTING_HEADER + "{\npings => !notifications { ping => { path: \"/ping\" } }\n}\n"));

        List<Diagnostic> problems = new java.util.ArrayList<>();
        assertNull(tson.bindRegistry().get("https://example.test/api-bindmismatch.tn", problems::add));
        assertEquals(1, problems.size(), problems::toString);
        Diagnostic d = problems.getFirst();
        assertEquals(Diagnostic.Code.BIND_MISMATCH, d.code());
        assertEquals("/pings", d.schemaPointer().orElseThrow());
        assertTrue(d.schemaPosition().isPresent(), "and carries the line the author can open");
        assertTrue(d.message().contains("binds no class for it"), d::message);
    }

    /** The contrast: a name the schema's namespace does not hold is the author's error, in either position. */
    @Test
    void anAuthorErrorIsTheSameWhereverItIsWritten() {
        assertEquals(Diagnostic.Code.SCHEMA_ERROR,
                only(ORDINARY_HEADER + "{\n@nosuchthing foo => text\n}\n").code());
        assertEquals(Diagnostic.Code.SCHEMA_ERROR,
                only(ORDINARY_HEADER + "{\nfoo => @nosuchthing text\n}\n").code());
    }
}
