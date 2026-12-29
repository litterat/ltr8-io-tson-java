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
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.CompiledAtoms;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.Top;
import io.ltr8.tson.schema.meta.TypeChain;
import io.ltr8.bind.annotation.Typename;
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
 * atom the registry's constructor builds, a schemaless read finds a type-ref's name and compares its map keys in the
 * registry's vocabulary, and a writer writes the host classes its vocabulary declares. Each vocabulary here differs from the
 * standard one in exactly what the case observes.
 */
class RegistryVocabularyTest {

    /** A host class the standard vocabulary knows nothing of. */
    public record Word(String text) {
    }

    /** The definition a {@code word} is an instance of. */
    @Typename(name = "word_type")
    public record WordType(TypeChain chain) implements Atom {

        @Override
        public WordType withChain(TypeChain chain) {
            return new WordType(chain);
        }
    }

    public static final class WordConstructor extends AtomTypeConstructor<WordType, WordAtom> {

        private WordConstructor(AtomMethods<WordAtom> methods) {
            super(WordType.class, methods);
        }

        static Builder<WordType, WordAtom> builder() {
            return builder(AtomMethods.stated(WordAtom.class).atom(WordAtom.class, Word.class), WordConstructor::new);
        }

        @Override
        public WordAtom construct(WordType definition) {
            return new WordAtom(definition, methods());
        }
    }

    public static final class WordAtom extends RuntimeAtom<WordType, Word> {

        private WordAtom(WordType definition, AtomMethods<WordAtom> methods) {
            super(definition, methods);
        }

        @Override
        public Word read(CharSequence text, int begin, int end) {
            return new Word(text.subSequence(begin, end).toString());
        }

        @Override
        public void write(StringBuilder sink, Word value) {
            sink.append(value.text());
        }
    }

    /** An identifier family whose names compare as one where they differ only in case. */
    public static final class CaselessConstructor extends AtomTypeConstructor<IdentifierType, CaselessAtom> {

        private CaselessConstructor(AtomMethods<CaselessAtom> methods) {
            super(IdentifierType.class, methods);
        }

        static Builder<IdentifierType, CaselessAtom> builder() {
            return builder(AtomMethods.stated(CaselessAtom.class).atom(CaselessAtom.class, String.class),
                    CaselessConstructor::new);
        }

        @Override
        public CaselessAtom construct(IdentifierType definition) {
            return new CaselessAtom(definition, methods());
        }
    }

    public static final class CaselessAtom extends RuntimeAtom<IdentifierType, String> {

        private CaselessAtom(IdentifierType definition, AtomMethods<CaselessAtom> methods) {
            super(definition, methods);
        }

        @Override
        public String read(CharSequence text, int begin, int end) {
            return text.subSequence(begin, end).toString();
        }

        @Override
        public void write(StringBuilder sink, String value) {
            sink.append(value);
        }

        @Override
        protected Object key(String value) {
            return value.toLowerCase(Locale.ROOT);
        }
    }

    /** {@code word} names {@link Word}, and two words compare as one where they differ only in case. */
    private static final TsonLibrary WORDS_LIBRARY = TsonLibrary.of("https://example.test/words.tn", "0".repeat(64),
                    () -> {
                        throw new AssertionError("no root is linked from this library");
                    })
            .scalar(Word.class)
            .constructor(WordConstructor.builder())
            .instance("word", new WordType(TypeChain.EMPTY))
            .identity(Word.class, word -> word.text().toLowerCase(Locale.ROOT))
            .build();

    private static TsonCompiledVocabularyRegistry core(TsonLibrary library) {
        return new TsonCompiledVocabularyRegistry(new TsonSchemaRegistry(ProcessorConfig.defaults(), List.of(library)));
    }

    @Test
    void anEnumsMembersAreOneIdentifierWhereTheirNameTypesAtomComparesThemAsOne() {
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
        AtomLibrary.Builder library = AtomLibrary.declaredBy("caseless.tn");
        library.constructors().constructor(CaselessConstructor.builder());
        AtomVocabulary caseless = AtomVocabulary.of(List.of(library.build()));
        Map<String, Top> merged = linked.asSchemaValue().entries();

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
