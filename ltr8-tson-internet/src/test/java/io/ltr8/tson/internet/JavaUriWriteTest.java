package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.internet.Iri;
import io.ltr8.internet.IriFormat;
import io.ltr8.tson.internet.IriTypeConstructor.IriAtom;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.AtomVocabulary.HostAtom;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * What net.tn writes a {@code java.net.URI} as, under the tag {@code iri_reference} whatever the value: text that atom
 * reads back to an equal {@code URI}, or a refusal worded as a read of the text. {@code URI.equals} compares a character
 * beyond US-ASCII as itself and an escaped octet as its octet, so no US-ASCII text reads back to a {@code URI} holding
 * the character: under the URI grammar that value has no spelling.
 */
class JavaUriWriteTest {

    private static final AtomVocabulary VOCABULARY = AtomVocabulary.of(List.of(TsonInternet.LIBRARY.atoms()));

    private static final IriAtom IRI_REFERENCE = (IriAtom) VOCABULARY.instance("iri_reference").orElseThrow();

    private static String written(URI value) {
        StringBuilder sink = new StringBuilder();
        try {
            IRI_REFERENCE.bindWriterTo(URI.class).invokeExact(sink, value);
        } catch (RuntimeException | Error refused) {
            throw refused;
        } catch (Throwable e) {
            throw new AssertionError(e);
        }
        return sink.toString();
    }

    private static URI uri(String scheme, String host, String path, String query, String fragment) {
        try {
            return new URI(scheme, null, host, -1, path, query, fragment);
        } catch (URISyntaxException e) {
            throw new AssertionError(e);
        }
    }

    /** A value, its text under the URI grammar and under the IRI grammar, null where that grammar refuses it. */
    static Stream<Arguments> values() {
        return Stream.of(
                Arguments.of(URI.create("https://example.com/a?b=c#d"), "https://example.com/a?b=c#d",
                        "https://example.com/a?b=c#d"),
                Arguments.of(uri("http", "example.com", "/\u00E9", null, null), null, "http://example.com/\u00E9"),
                Arguments.of(URI.create("http://[fe80::1%eth0]/"), null, null),
                Arguments.of(URI.create("http://[fe80::1%25eth0]/"), null, null),
                Arguments.of(URI.create("http://b\u00FCcher.example/"), null, "http://b\u00FCcher.example/"),
                Arguments.of(uri("http", "example.com", "/", "q=\u00E9", "\u00FC"), null,
                        "http://example.com/?q=\u00E9#\u00FC"),
                Arguments.of(URI.create("http://example.com/\u65E5\u672C"), null, "http://example.com/\u65E5\u672C"),
                Arguments.of(URI.create("http://e/e\u0301\u00AD\u200B"), null, "http://e/e\u0301\u00AD\u200B"),
                Arguments.of(uri("http", "example.com", "/a b[c]", null, null), "http://example.com/a%20b%5Bc%5D",
                        "http://example.com/a%20b%5Bc%5D"),
                Arguments.of(URI.create("http://example.com/a%C3%A9"), "http://example.com/a%C3%A9",
                        "http://example.com/a%C3%A9"),
                Arguments.of(URI.create("http://example.com/a%c3%a9"), "http://example.com/a%c3%a9",
                        "http://example.com/a%c3%a9"),
                Arguments.of(uri("http", "example.com", "/a\u3000b\u00A0", null, null),
                        "http://example.com/a%E3%80%80b%C2%A0", "http://example.com/a%E3%80%80b%C2%A0"),
                Arguments.of(URI.create("mailto:a@b"), "mailto:a@b", "mailto:a@b"),
                Arguments.of(URI.create("urn:\u00E9"), null, "urn:\u00E9"),
                Arguments.of(URI.create("http://example.com"), "http://example.com", "http://example.com"),
                Arguments.of(URI.create("http://[::1]:8080/"), "http://[::1]:8080/", "http://[::1]:8080/"),
                Arguments.of(URI.create("http://a_b/"), "http://a_b/", "http://a_b/"),
                Arguments.of(URI.create("http://e/\uE000"), null, null),
                Arguments.of(URI.create("http://e/?\uE000"), null, "http://e/?\uE000"),
                Arguments.of(URI.create("http://e/\uFFFE"), null, null),
                Arguments.of(URI.create("http://a:b/"), null, null),
                Arguments.of(URI.create("http://e/?a[b]"), null, null));
    }

    /** Relative references, which only the two {@code _reference} atoms read. */
    static Stream<Arguments> relative() {
        return Stream.of(
                Arguments.of(URI.create("a/b?c"), "a/b?c", "a/b?c"),
                Arguments.of(URI.create(""), "", ""),
                Arguments.of(URI.create("#f"), "#f", "#f"),
                Arguments.of(URI.create("caf\u00E9"), null, "caf\u00E9"));
    }

    static Stream<Arguments> underIriReference() {
        return Stream.concat(values(), relative()).map(row -> Arguments.of(row.get()[0], row.get()[2]));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("underIriReference")
    void aValueIsWrittenAsTextIriReferenceReadsBackToItOrRefused(URI value, String text) throws Throwable {
        if (text == null) {
            assertThrows(AtomParseException.class, () -> written(value), () -> "written: " + written(value));
        } else {
            assertEquals(text, written(value));
            assertEquals(value,
                    (URI) TextReads.bind(IRI_REFERENCE, URI.class).invokeExact((CharSequence) written(value)));
        }
    }

    /** The tag is the class's: every {@code URI} and every {@code Iri} is written under {@code iri_reference}. */
    @Test
    void bothClassesAreWrittenAsIriReference() {
        for (Class<?> host : List.of(URI.class, Iri.class)) {
            HostAtom writing = VOCABULARY.atomWriting(host).orElseThrow();
            assertEquals(Optional.of("iri_reference"), writing.name(), host.getName());
            assertSame(IRI_REFERENCE, writing.atom(), host.getName());
        }
    }

    @Test
    void theRefusalNamesTheValueAndWhatTheGrammarCannotHold() {
        assertEquals("\"http://[fe80::1%eth0]/\" is not a valid IRI (RFC 3987): it has \"[fe80::1%eth0]\", "
                + "which is not an IPv6 address (RFC 3986 \u00A73.2.2)", assertThrows(
                AtomParseException.class, () -> written(URI.create("http://[fe80::1%eth0]/"))).getMessage());
    }

    /** An {@link Iri} is a record a caller can build with any text; its text is written only where RFC 3987 admits it. */
    @Test
    void anIriIsWrittenOnlyWhereTheGrammarAdmitsItsText() {
        Iri accented = IriFormat.STANDARD.readIri("http://example.com/\u00E9");
        StringBuilder sink = new StringBuilder();
        IRI_REFERENCE.write(sink, accented);
        assertEquals("http://example.com/\u00E9", sink.toString());
        Iri built = new Iri("http://example.com/a b", Optional.of("http"), Optional.empty(), "/a b",
                Optional.empty(), Optional.empty());
        assertThrows(AtomParseException.class, () -> IRI_REFERENCE.write(new StringBuilder(), built));
    }
}
