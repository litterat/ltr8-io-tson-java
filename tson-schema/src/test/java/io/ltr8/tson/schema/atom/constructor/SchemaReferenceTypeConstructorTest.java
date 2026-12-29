package io.ltr8.tson.schema.atom.constructor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.schema.TextReads;
import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.AtomVocabulary.HostAtom;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.constructor.SchemaReferenceTypeConstructor.SchemaReferenceAtom;
import io.ltr8.tson.schema.meta.SchemaReferenceType;
import java.lang.invoke.MethodHandle;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SchemaReferenceTypeConstructorTest {

    private static final AtomVocabulary VOCABULARY = AtomVocabulary.of(List.of(TsonKernel.LIBRARY.atoms()));

    private static final String PIN = "a".repeat(64);

    /** Spellings of one reference, a pin, and texts no import may be. */
    private static final List<String> TEXTS = List.of("https://example.com/order.tn", "http://Example.COM/order.tn",
            "HTTPS://example.com/order.tn", "https://EXAMPLE.com/order.tn", "file:///m/order.tn",
            "http://example.com/order.tn?sha256=" + PIN, "mailto:a@example.com", "ftp://example.com/order.tn",
            "order.tn", "//example.com/order.tn", "https://example.com/order.tn#order",
            "https://example.com:8443/order.tn", "https://example.com/order.tn?v=1",
            "https://example.com/order.tn?sha256=" + PIN.toUpperCase(), "");

    /** A caller's own value class, read and written through the atom. */
    record Source(SchemaReference reference) {
    }

    private static SchemaReferenceAtom atom() {
        return (SchemaReferenceAtom) VOCABULARY.constructor(SchemaReferenceType.class).orElseThrow()
                .construct(new SchemaReferenceType());
    }

    @Test
    void everySpellingOfOneReferenceReadsToOneValue() {
        SchemaReferenceAtom atom = atom();
        SchemaReference canonical = atom.read("https://example.com/order.tn");
        for (String spelling : List.of("http://Example.COM/order.tn", "HTTPS://example.com/order.tn",
                "https://EXAMPLE.com/order.tn")) {
            assertEquals(canonical, atom.read(spelling), spelling);
        }
        assertEquals("/m/order.tn", atom.read("file:///m/order.tn").toString());
    }

    @Test
    void thePinIsPartOfTheValueAndWrittenBack() {
        SchemaReferenceAtom atom = atom();
        SchemaReference pinned = atom.read("http://example.com/order.tn?sha256=" + PIN);
        StringBuilder sink = new StringBuilder();
        atom.write(sink, pinned);
        assertEquals("https://example.com/order.tn?sha256=" + PIN, sink.toString());
        assertFalse(pinned.equals(atom.read("https://example.com/order.tn")));
    }

    /** What an IRI-reference admits and no schema reference is: outside the family's grammar, a parse failure. */
    @Test
    void aTextNoImportMayBeIsOutsideTheGrammar() {
        SchemaReferenceAtom atom = atom();
        for (String text : List.of("mailto:a@example.com", "ftp://example.com/order.tn", "order.tn",
                "//example.com/order.tn", "https://example.com/order.tn#order", "https://example.com:8443/order.tn",
                "https://example.com/order.tn?v=1", "https://example.com/order.tn?sha256=" + PIN.toUpperCase())) {
            AtomParseException refused = assertThrows(AtomParseException.class, () -> atom.read(text), text);
            assertEquals("a schema reference", refused.expected(), text);
            assertTrue(refused.getMessage().contains("no schema reference"), refused.getMessage());
        }
    }

    /**
     * Every bound read refuses as the natural read does, a value target receives its value, and a text target the
     * text as given.
     */
    @Test
    void everyBoundReadAgreesWithTheNaturalRead() throws Throwable {
        SchemaReferenceAtom atom = atom();
        for (String text : TEXTS) {
            String natural = Outcome.of(() -> atom.read(text));
            for (Class<?> target : List.of(SchemaReference.class, Object.class)) {
                assertEquals(natural, Outcome.of(TextReads.bind(atom, target), text), target + " " + text);
            }
            String given = Outcome.of(() -> {
                atom.read(text);
                return text;
            });
            for (Class<?> target : List.of(String.class, CharSequence.class)) {
                assertEquals(given, Outcome.of(TextReads.bind(atom, target), text), target + " " + text);
            }
        }
        assertEquals("http://Example.COM/order.tn",
                (String) TextReads.bind(atom, String.class).invokeExact((CharSequence) "http://Example.COM/order.tn"));
    }

    /** The kernel names no schema-reference atom, and declares one the default for the class it reads. */
    @Test
    void theClassIsReadAndWrittenAsAnAtomWithNoName() {
        for (Optional<HostAtom> host : List.of(VOCABULARY.atomReading(SchemaReference.class),
                VOCABULARY.atomWriting(SchemaReference.class))) {
            HostAtom answered = host.orElseThrow();
            assertEquals(Optional.empty(), answered.name());
            assertEquals(AtomVocabulary.Decided.DECLARED, answered.decided());
            assertInstanceOf(SchemaReferenceAtom.class, answered.atom());
            assertEquals(SchemaReferenceType.UNCONSTRAINED, answered.atom().definition());
        }
        assertTrue(VOCABULARY.instances().values().stream().noneMatch(SchemaReferenceAtom.class::isInstance));
    }

    /** A reference is written canonical, and a text as it is given, once it reads. */
    @Test
    void aReferenceIsWrittenCanonicalAndATextAsGivenOnceItReads() throws Throwable {
        SchemaReferenceAtom atom = atom();
        StringBuilder sink = new StringBuilder();
        atom.bindWriterTo(SchemaReference.class).invokeExact(sink,
                SchemaReference.parse("http://example.com/order.tn?sha256=" + PIN));
        assertEquals("https://example.com/order.tn?sha256=" + PIN, sink.toString());
        for (Class<?> type : List.of(String.class, CharSequence.class)) {
            sink.setLength(0);
            atom.bindWriterTo(type).invoke(sink, "http://Example.COM/order.tn");
            assertEquals("http://Example.COM/order.tn", sink.toString(), type.toString());
            sink.setLength(0);
            MethodHandle write = atom.bindWriterTo(type);
            assertThrows(AtomParseException.class, () -> write.invoke(sink, "not a reference"), type.toString());
            assertEquals("", sink.toString(), type.toString());
        }
    }

    @Test
    void theFactsAreTheKernels() {
        SchemaReferenceAtom atom = atom();
        assertSame(SchemaReference.class, atom.naturalType());
        assertEquals(Set.of(SchemaReference.class, String.class), atom.readTypes());
        assertEquals(Set.of(SchemaReference.class, CharSequence.class), atom.writeTypes());
        assertEquals(AtomCarriage.STRING, atom.carriage());
        SchemaReference canonical = atom.read("https://example.com/order.tn");
        assertTrue(atom.contains(canonical));
        assertEquals(atom.identity(canonical), atom.identity(atom.read("http://Example.COM/order.tn")));
        assertEquals(atom.identity(canonical), atom.identity(atom.read("HTTPS://example.com/order.tn")));
        assertNotEquals(atom.identity(canonical), atom.identity(atom.read("https://example.com/order.tn?sha256=" + PIN)));
        assertThrows(AtomBindException.class, () -> TextReads.bind(atom, URI.class));
    }

    @Test
    void aCallersClassIsBoundOnItsLibraryAndNotTheKernels() throws Throwable {
        TsonLibrary.Builder kernel = TsonKernel.builder();
        kernel.constructor(SchemaReferenceTypeConstructor.class)
                .reads(Source.class, (atom, text, begin, end) -> new Source(atom.read(text.subSequence(begin, end))))
                .writes(Source.class, (atom, sink, source) -> atom.write(sink, source.reference()));
        TsonLibrary sources = kernel.build();

        RuntimeAtom<?, ?> atom = sources.atoms().constructors().construct(new SchemaReferenceType());
        Source read = (Source) TextReads.bind(atom, Source.class).invokeExact((CharSequence) "http://example.com/a.tn");
        assertEquals("https://example.com/a.tn", read.reference().toString());
        StringBuilder sink = new StringBuilder();
        atom.bindWriterTo(Source.class).invokeExact(sink, read);
        assertEquals("https://example.com/a.tn", sink.toString());

        assertThrows(AtomBindException.class, () -> TextReads.bind(atom(), Source.class));
    }
}
