package io.ltr8.tson;
import io.ltr8.tson.base.ProcessorConfig;

import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.schema.meta.Namespace;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.bundled.BundledTson;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [TSON-SCHEMA] §3.3.3 on the schema side, under one namespace per schema (§3.3): a schema document's
 * annotations resolve in its own namespace, its entries and its whole import closure. An annotation type an import declares
 * binds its value through that schema's compiled reader; one this document declares itself binds it too, the annotated entry
 * waiting on the type being ready ([TSON-SCHEMA] §3.4.1's wait order), whichever is written first; a name nowhere in the
 * closure is the author's error.
 *
 * <p><b>Every case is loud.</b> An annotation kept by name with its value quietly discarded is the worst outcome:
 * the schema loads clean and the metadata is not there. Every case asserts a value bound or a diagnostic naming the
 * declaration.
 */
class SchemaAnnotationScopeTest {

    private static final String LIB_ID = "https://example.test/annotation-lib.tn";
    private static final String LIB = """
            !!id:"https://example.test/annotation-lib.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
            !schema {
              status => @meta.annotation int32
            }
            """;

    /** The §3.3.3 remedy: the annotation type in a vocabulary schema the user schema imports. */
    private static final String META_HTTP_ID = "https://example.test/meta-http.tn";
    private static final String META_HTTP = """
            !!id:"https://example.test/meta-http.tn"
            !!import:"https://tson.io/2027/41/m/meta.tn"
            !schema {
              method => @meta.annotation text
            }
            """;

    private static Tson tson() {
        return BundledTson.of(ProcessorConfig.defaults().withSchemaAccess(SchemaAccess.of(source())));
    }

    private static SchemaSource source() {
        return uri -> {
            if (SchemaReference.parse(uri).sameDocument(SchemaReference.parse(LIB_ID))) {
                return LIB;
            }
            if (SchemaReference.parse(uri).sameDocument(SchemaReference.parse(META_HTTP_ID))) {
                return META_HTTP;
            }
            throw new IllegalStateException("unexpected fetch: " + uri);
        };
    }

    private static List<Diagnostic> validate(String schema) {
        return tson().validateSchema(schema);
    }

    /**
     * {@code method} is this schema's own declaration, so reading {@code @method:"POST"} waits on it being ready -- on
     * the name side of {@code =>} and on the definition side alike, the two §6 keeps separate -- and binds, whether
     * the type is written before its uses or after.
     */
    @Test
    void aLocallyDeclaredAnnotationTypeBindsItsValueAtEveryUseSite() {
        for (String body : List.of("""
                  method => @meta.annotation text
                  @method:"POST" order => { id: int32 }
                  item => @method:"GET" { id: int32 }
                """, """
                  @method:"POST" order => { id: int32 }
                  item => @method:"GET" { id: int32 }
                  method => @meta.annotation text
                """)) {
            Tson tson = tson();
            assertEquals(List.of(), tson.validateSchema("""
                    !!id:"https://example.test/local-annotations.tn"
                    !!import:"https://tson.io/2027/41/m/meta.tn"
                    !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                    !schema {
                    %s}
                    """.formatted(body)));

            var local = tson.schemaRegistry().get("https://example.test/local-annotations.tn").orElseThrow();
            assertEquals(Optional.of("POST"), local.entries().getAnnotations("order").value("method", String.class));
            assertEquals(Optional.of("GET"),
                    local.entries().get("item").facts().annotations().value("method", String.class));
        }
    }

    /** A value that is no value of a locally declared annotation type is the author's error, as for an import's. */
    @Test
    void aLocallyDeclaredAnnotationTypeJudgesItsValue() {
        List<Diagnostic> problems = validate("""
                !!id:"https://example.test/local-annotation-value.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema {
                  status => @meta.annotation int32
                  order => @status:"created" { id: int32 }
                }
                """);

        assertEquals(1, problems.size(), problems.toString());
        assertEquals(Diagnostic.Code.SCHEMA_ERROR, problems.getFirst().code(), problems.toString());
        assertEquals("/order", problems.getFirst().schemaPointer().orElseThrow());
        assertTrue(problems.getFirst().message().contains("'@status'"), problems.getFirst().message());
    }

    /** An annotation type an {@code !!import} declares is in the namespace, and its value binds. */
    @Test
    void anImportedAnnotationTypeBindsItsValue() {
        Tson tson = tson();
        assertEquals(List.of(), tson.validateSchema("""
                !!id:"https://example.test/imported-annotations.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !!import:"https://example.test/annotation-lib.tn"
                !schema {
                  order => @status:201 { id: int32 }
                }
                """));

        var schema = tson.schemaRegistry().get("https://example.test/imported-annotations.tn").orElseThrow();
        assertEquals(Optional.of(201), schema.entries().get("order").facts().annotations().value("status", Integer.class));
    }

    /** A name nowhere in the closure is the author's error. */
    @Test
    void anAnnotationTypeThatExistsNowhereIsReportedToo() {
        List<Diagnostic> problems = validate("""
                !!id:"https://example.test/unknown-annotation.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema {
                  order => @no_such_annotation:"x" { id: int32 }
                }
                """);

        assertEquals(1, problems.size(), problems.toString());
        assertTrue(problems.getFirst().message().contains("'@no_such_annotation'"),
                problems.getFirst().message());
        assertEquals(Diagnostic.Code.SCHEMA_ERROR, problems.getFirst().code());
    }

    /**
     * A bare marker names a type too ({@code @T} is {@code @T:_}, §6), so it waits like a valued one and is read
     * against its type: a marker of a {@code void} type is admitted, one of a type {@code _} is no value of refused.
     */
    @Test
    void aValuelessMarkerIsCheckedAsWell() {
        String marker = """
                !!id:"https://example.test/marker-annotation.tn"
                !!import:"https://tson.io/2027/41/m/meta.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema {
                  reviewed => @meta.annotation %s
                  order => @reviewed { id: int32 }
                }
                """;
        assertEquals(List.of(), validate(marker.formatted("void")));

        List<Diagnostic> problems = validate(marker.formatted("text"));
        assertEquals(1, problems.size(), problems.toString());
        assertTrue(problems.getFirst().message().contains("'@reviewed'"), problems.getFirst().message());
        assertEquals(Diagnostic.Code.SCHEMA_ERROR, problems.getFirst().code());
    }

    /**
     * {@code method} declared in a vocabulary schema of annotation types alone binds its value, on both sides of
     * {@code =>}, as through any import.
     */
    @Test
    void anAnnotationTypeInAnImportedVocabularyBindsItsValue() {
        Tson tson = tson();
        String schema = """
                !!id:"https://example.test/meta-governed.tn"
                !!import:"https://example.test/meta-http.tn"
                !!import:"https://tson.io/2027/41/io/ltr8/test/libraries.tn"
                !schema {
                  @method:"POST" order => { id: int32 }
                  item => @method:"GET" { id: int32 }
                }
                """;

        assertEquals(List.of(), tson.validateSchema(schema));

        var importing = tson.schemaRegistry().get("https://example.test/meta-governed.tn").orElseThrow();
        Namespace<Top> entries = importing.asSchemaValue();
        assertEquals(Optional.of("POST"), entries.getAnnotations("order").value("method", String.class));
        assertEquals(Optional.of("GET"),
                importing.entries().get("item").facts().annotations().value("method", String.class));
    }
}
