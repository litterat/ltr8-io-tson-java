package io.ltr8.tson.compiler.reader;

import io.ltr8.tson.compiler.TestDocuments;
import io.ltr8.tson.compiler.TsonCompiledSchema;
import io.ltr8.tson.base.ReadException;
import io.ltr8.tson.compiler.TsonSchemaCompiler;
import io.ltr8.tson.compiler.resolver.KernelBootstrapResolver;
import io.ltr8.tson.schema.TsonLinkedSchema;
import io.ltr8.tson.schema.resolved.TsonResolvedSchema;
import io.ltr8.tson.compiler.TsonSchemaLinker;
import io.ltr8.tson.tree.TsonValue;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The whole pipeline, end to end, through the one entry point a real caller would actually use --
 * everything {@link MetaKernelEndToEndTest} proved piece by piece (a real, fully-registered
 * the kernel schema; every composite kind; every atom family; {@code top}'s own polymorphism),
 * now exercised through a single {@code compiled.get(typeName).read(document.root())} call, the
 * same one-line shape {@code TsonObjectReader.toObject(String, Class)} already offers for Class 1.
 */
class CompiledSchemaTreeReadTest {

    private static TsonCompiledSchema compiled() {
        TsonResolvedSchema raw = KernelBootstrapResolver.kernelSchema();
        TsonLinkedSchema linked = TsonSchemaLinker.linkBootstrap(raw);
        return TsonSchemaCompiler.compile(linked, ValueReaderFactoryRegistry.tree());
    }

    private static Object read(TsonCompiledSchema compiled, String source, String typeName) {
        return Dom.of((TsonValue) compiled.get(typeName).read(TestDocuments.document(source)));
    }

    @Test
    void readsARecordInOneCall() {
        TsonCompiledSchema compiled = compiled();

        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) read(compiled, "{ bits: 32 signed: true }",
                "numeric.integer_size");

        assertEquals(BigInteger.valueOf(32), result.get("bits"));
        assertEquals(true, result.get("signed")); // boolean reads as a real Boolean in tree mode
    }

    @Test
    void topIsAbstractSoABareValueThereIsRefused() {
        TsonCompiledSchema compiled = compiled();

        ReadException refused = assertThrows(ReadException.class, () -> read(compiled, "{}", "meta.top"));

        assertTrue(refused.getMessage().contains("'meta.top' is abstract"), refused.getMessage());
    }

    @Test
    void readsEnumMembersInOneCall() {
        TsonCompiledSchema compiled = compiled();

        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) read(compiled,
                "{ name_type: meta.identifier  members: [true false] }", "meta.enum_type");

        assertEquals(List.of("true", "false"), result.get("members"));
    }

    @Test
    void badDataStillFailsWithAClearError() {
        TsonCompiledSchema compiled = compiled();

        assertThrows(ReadException.class, () -> read(compiled, "{}", "numeric.integer_size"));
    }
}
