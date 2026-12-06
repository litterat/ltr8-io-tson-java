package io.ltr8.tson;
import io.ltr8.bind.annotation.Annotation;
import io.ltr8.bind.annotation.Annotations;
import io.ltr8.tson.base.ProcessorConfig;

import io.ltr8.tson.compiler.TsonObjectWriter;
import io.ltr8.tson.compiler.config.SchemaModelNameBinder;
import io.ltr8.tson.schema.TsonBundledSchemas;
import io.ltr8.tson.schema.meta.Alias;
import io.ltr8.tson.schema.meta.RecordBody;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeRef;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A reference keeps the wire annotations written on the reference itself.
 *
 * <p>§6 lets an annotation precede any value, and a reference at a field's type position is one:
 * {@code type: @doc:"..." token} annotates the <em>reference</em>, not the field around it, so {@link
 * TypeRef} is where it has to live, and a read keeps it and a write produces it.
 */
class TypeRefAnnotationTest {

    private static Top read(String document) {
        return Tson.of(ProcessorConfig.defaults().withDataBindContext(SchemaModelNameBinder.defaultContext()))
                .objectReader().withSchema(TsonBundledSchemas.META_ID)
                .readAs(document, "meta.top", Top.class);
    }

    private static TypeRef fieldType(Top definition) {
        return assertInstanceOf(TypeRef.class,
                assertInstanceOf(RecordBody.class, definition).fields().values().iterator().next().typeExpr());
    }

    /** An annotation written on the reference itself, read off a document. */
    @Test
    void anAnnotationOnATypeRefIsKept() {
        TypeRef type = fieldType(read("""
                !meta.record { fields: {
                  n => !meta.record_field { type: @doc:"the token itself" text }
                } }"""));

        assertEquals("text", type.name());
        assertEquals("the token itself", type.annotations().get("doc").orElseThrow().value().orElseThrow());
    }

    /** At a slot typed {@code meta.type_ref} itself, not the {@code meta.type_expr} choice a field's type is. */
    @Test
    void anAnnotationOnATypeRefAtAKindSlotIsKept() {
        Alias alias = assertInstanceOf(Alias.class, read("!meta.alias { target: @doc:\"the target itself\" text }"));

        assertEquals("text", alias.target().name());
        assertEquals("the target itself",
                alias.target().annotations().get("doc").orElseThrow().value().orElseThrow());
    }

    /** A reference with nothing written on it carries an empty carrier, not null. */
    @Test
    void anUnannotatedTypeRefCarriesNothing() {
        assertTrue(fieldType(read("""
                !meta.record { fields: {
                  n => !meta.record_field { type: text }
                } }""")).annotations().values().isEmpty());
    }

    /** And it writes back out, so a resolved-form round trip does not quietly drop it. */
    @Test
    void anAnnotatedTypeRefWritesBackAsOne() {
        TypeRef type = fieldType(read("""
                !meta.record { fields: {
                  n => !meta.record_field { type: @doc:"the token itself" text }
                } }"""));

        String written = new TsonObjectWriter(SchemaModelNameBinder.defaultContext()).toTson(type);

        assertTrue(written.contains("@doc"), written);
        assertTrue(written.contains("the token itself"), written);
    }

    /**
     * An annotation does not change what a reference <em>is</em>. §8.2 keys entry identity on where a
     * reference points, and two use sites of one type differ only in what the author wrote around it, so
     * equality and hashing exclude the carrier — the same call {@code RecordField} already makes.
     */
    @Test
    void anAnnotationIsNotPartOfAReferencesIdentity() {
        TypeRef plain = TypeRef.of("token");
        TypeRef annotated = plain.withAnnotations(
                new Annotations.Builder()
                        .add(new Annotation("doc", java.util.Optional.of("a token")))
                        .build());

        assertEquals(plain, annotated);
        assertEquals(plain.hashCode(), annotated.hashCode());
        assertEquals("a token", annotated.annotations().get("doc").orElseThrow().value().orElseThrow());
    }
}
