package io.ltr8.tson;

import io.ltr8.bind.DataBindContext;
import io.ltr8.bind.DataNameBinder;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.bind.AtomContext;
import io.ltr8.tson.base.policy.TokenPolicy;
import io.ltr8.tson.base.source.SchemaAccess;
import io.ltr8.tson.base.source.SchemaSource;
import io.ltr8.tson.compiler.TsonObjectReader;
import io.ltr8.tson.compiler.TsonTreeReader;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A reader over a compiled registry reads under that registry's processor policy, the one its schemas were linked
 * under, however it is built: from the front door, or constructed over the registry directly.
 */
class ReaderPolicyIsTheRegistrysTest {

    private static final String ID = "https://example.test/policy-subject.tn";

    private static final String SCHEMA = """
            !!id:"https://example.test/policy-subject.tn"
            !!import:"https://tson.io/2026/40/m/core.tn"
            !schema {
              person => { name: text }
            }
            """;

    /** A Cyrillic {@code а} in a value: refused by an ASCII-only token policy, read under the default. */
    private static final String DOCUMENT = "!!import:\"" + ID + "\"\n!person { name: \"p\u0430y\" }";

    public record Person(String name) {
    }

    private static Tson tson(boolean strict) {
        ProcessorConfig config = ProcessorConfig.defaults()
                .withSchemaAccess(SchemaAccess.of((SchemaSource) uri -> SCHEMA))
                .withDataBindContext(DataBindContext.builder()
                        .nameBinder(DataNameBinder.ofMap(Map.of("person", Person.class)))
                        .registerAtoms(AtomContext.hostTypes()).build());
        Tson tson = Tson.of(strict ? config.withTokenPolicy(TokenPolicy.asciiOnly()) : config);
        tson.resolve(SCHEMA);
        return tson;
    }

    private static List<Diagnostic.Code> treeCodes(TsonTreeReader reader, String document) {
        List<Diagnostic> problems = new ArrayList<>();
        reader.withDiagnostics(problems::add).read(document);
        return problems.stream().map(Diagnostic::code).toList();
    }

    private static List<Diagnostic.Code> boundCodes(TsonObjectReader reader, String document) {
        List<Diagnostic> problems = new ArrayList<>();
        reader.withDiagnostics(problems::add).read(document, Person.class);
        return problems.stream().map(Diagnostic::code).toList();
    }

    @Test
    void aReaderConstructedOverARegistryReadsUnderItsPolicy() {
        Tson strict = tson(true);
        Tson lax = tson(false);

        assertEquals(List.of(Diagnostic.Code.RESTRICTED_SCRIPT), treeCodes(new TsonTreeReader(strict.treeRegistry()),
                DOCUMENT));
        assertEquals(List.of(Diagnostic.Code.RESTRICTED_SCRIPT),
                boundCodes(new TsonObjectReader(strict.bindRegistry()), DOCUMENT));
        assertEquals(strict.processorPolicy(), new TsonTreeReader(strict.treeRegistry()).processorPolicy());
        assertEquals(strict.processorPolicy(), new TsonObjectReader(strict.bindRegistry()).processorPolicy());
        assertEquals(List.of(), treeCodes(new TsonTreeReader(lax.treeRegistry()), DOCUMENT));
        assertEquals(List.of(), boundCodes(new TsonObjectReader(lax.bindRegistry()), DOCUMENT));
    }

    @Test
    void theFrontDoorsReadersReadUnderItsPolicy() {
        assertEquals(List.of(Diagnostic.Code.RESTRICTED_SCRIPT), treeCodes(tson(true).treeReader(), DOCUMENT));
        assertEquals(List.of(Diagnostic.Code.RESTRICTED_SCRIPT), boundCodes(tson(true).objectReader(), DOCUMENT));
        assertEquals(List.of(), treeCodes(tson(false).treeReader(), DOCUMENT));
        assertEquals(List.of(), boundCodes(tson(false).objectReader(), DOCUMENT));
    }

    /**
     * The bundled schemas are linked under the defaults in the standard library's root, and a {@code Tson} holds them
     * in a fork stating its own config: a read of one is judged under the fork's policy, not the root's.
     */
    @Test
    void aBundledSchemaIsReadUnderTheForksPolicyNotTheRoots() {
        String bundled = "!!import:\"https://tson.io/2026/40/m/core.tn\"\n!text \"p\u0430y\"";
        Tson strict = tson(true);

        assertEquals(List.of(Diagnostic.Code.RESTRICTED_SCRIPT), treeCodes(new TsonTreeReader(strict.treeRegistry()),
                bundled));
        assertEquals(List.of(Diagnostic.Code.RESTRICTED_SCRIPT),
                treeCodes(new TsonTreeReader(strict.fork().treeRegistry()), bundled));
        assertEquals(List.of(), treeCodes(new TsonTreeReader(tson(false).treeRegistry()), bundled));
    }
}
