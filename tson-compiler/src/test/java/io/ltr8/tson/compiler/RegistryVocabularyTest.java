package io.ltr8.tson.compiler;

import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.base.DiagnosticsReceiver;
import io.ltr8.tson.base.ProcessorConfig;
import io.ltr8.tson.base.ReadException;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.TsonSchema;
import io.ltr8.tson.schema.TsonSchemaRegistry;
import io.ltr8.tson.schema.atom.AtomLibrary;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.CompiledAtoms;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.tree.TsonAtom;
import io.ltr8.tson.tree.TsonValue;
import io.ltr8.tson.bundled.BundledLibraries;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Each engine asks the vocabulary it was given, never the standard one: a linker check judges two values by the
 * registry's identities, a schemaless read finds a type-ref's name and compares its map keys in the registry's
 * vocabulary, and a writer writes the host classes its vocabulary declares. Each vocabulary here differs from the
 * standard one in exactly what the case observes.
 */
class RegistryVocabularyTest {

    /** A host class the standard vocabulary knows nothing of. */
    record Word(String text) {
    }

    private static final AtomType<Word> WORD = new AtomType<>() {

        @Override
        public Optional<AtomType<?>> boundTo(Class<?> target) {
            return target == Word.class ? Optional.of(this) : Optional.empty();
        }

        @Override
        public Word read(String text) {
            return new Word(text);
        }

        @Override
        public String write(Word value) {
            return value.text();
        }
    };

    private static final AtomType<String> TEXT = new AtomType<>() {

        @Override
        public Optional<AtomType<?>> boundTo(Class<?> target) {
            return target == String.class ? Optional.of(this) : Optional.empty();
        }

        @Override
        public String read(String text) {
            return text;
        }

        @Override
        public String write(String value) {
            return value;
        }
    };

    /** {@code word} names {@link Word}, and two words compare as one where they differ only in case. */
    private static final TsonLibrary WORDS_LIBRARY = TsonLibrary.of("https://example.test/words.tn", "0".repeat(64),
                    () -> {
                        throw new AssertionError("no root is linked from this library");
                    })
            .atom("word", Word.class, AtomLibrary.Content.STRING, WORD)
            .identity(Word.class, word -> word.text().toLowerCase(Locale.ROOT))
            .build();

    private static TsonCompiledVocabularyRegistry core(TsonLibrary library) {
        return new TsonCompiledVocabularyRegistry(new TsonSchemaRegistry(ProcessorConfig.defaults(), List.of(library)));
    }

    @Test
    void anEnumsMembersAreOneIdentifierWhereTheVocabularyComparesThemAsOne() {
        String id = "https://example.test/colours.tn";
        TsonSchema linked = BundledLibraries.registry(BundledLibraries.schemaModelContext(),
                uri -> {
                    if (SchemaReference.parse(uri).sameDocument(SchemaReference.parse(id))) {
                        return """
                                !!id:"https://example.test/colours.tn"
                                !!import:"https://tson.io/2027/41/m/meta.tn"
                                !schema
                                {
                                  colour => !enum [ red Red ]
                                }
                                """;
                    }
                    throw new IllegalStateException("unexpected fetch: " + uri);
                }).resolveLinked(id);
        AtomVocabulary caseless = AtomVocabulary.of(List.of(AtomLibrary.declaredBy("caseless.tn")
                .family(IdentifierType.class, body -> TEXT)
                .identity(String.class, text -> text.toLowerCase(Locale.ROOT))
                .build()));
        Map<String, Top> merged = linked.entries().entries();

        List<EnumLabels.Violation> violations = EnumLabels.check(new CompiledAtoms(caseless), merged, Map.of(),
                Set.of("colour"), merged::get);

        assertEquals(1, violations.size(), violations.toString());
        assertTrue(violations.getFirst().message().contains("members 'red' and 'Red' are one identifier"),
                violations.getFirst().message());
    }

    @Test
    void aSchemalessReadFindsATypeRefInTheRegistrysVocabulary() {
        TsonTreeReader reader = new TsonTreeReader(TsonCompiledSchemaRegistry.tree(core(WORDS_LIBRARY)));

        TsonAtom atom = assertInstanceOf(TsonAtom.class, reader.read("!word Hello"));

        assertEquals(new Word("Hello"), atom.value());
    }

    @Test
    void aSchemalessReadComparesMapKeysInTheRegistrysVocabulary() {
        List<Diagnostic> problems = new ArrayList<>();
        DiagnosticsReceiver collecting = problems::add;
        TsonTreeReader reader = new TsonTreeReader(TsonCompiledSchemaRegistry.tree(core(WORDS_LIBRARY)))
                .withDiagnostics(collecting);

        TsonValue read = reader.read("{ !word hello => 1, !word HELLO => 2 }");

        assertEquals(List.of(Diagnostic.Code.DUPLICATE_MAP_KEY), problems.stream().map(Diagnostic::code).toList(),
                problems.toString());
        assertNull(read);
    }

    @Test
    void theStandardVocabularyNamesNoWord() {
        ReadException refused = assertThrows(ReadException.class,
                () -> BundledLibraries.treeReader().read("!word Hello"));

        assertEquals(Diagnostic.Code.UNKNOWN_TYPE_REF, refused.diagnostic().code());
    }

    @Test
    void aTreeWriterWritesTheHostClassesItsRegistrysVocabularyDeclares() {
        TsonAtom word = new TsonAtom(new Word("hello"), Optional.empty(), List.of());

        TsonTreeWriter writer = new TsonTreeWriter(TsonCompiledSchemaRegistry.tree(core(WORDS_LIBRARY)));

        assertEquals("!word \"hello\"", writer.toTson(word));
    }
}
