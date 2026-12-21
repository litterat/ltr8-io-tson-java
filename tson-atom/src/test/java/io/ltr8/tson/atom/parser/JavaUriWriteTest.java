package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomTypeParser;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.internet.Iri;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.base.WriteException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * What a {@code java.net.URI}'s {@code write} gives is text the same atom reads back to an equal {@code URI}, or a
 * {@link WriteException}. {@code URI.equals} compares a character beyond US-ASCII as itself and an escaped octet as
 * its octet, so no US-ASCII text reads back to a {@code URI} holding the character: under the URI grammar that value
 * has no spelling.
 */
class JavaUriWriteTest {

    private static final AtomType<URI> URI_ATOM = asJavaUri(UriParser.UNCONSTRAINED);
    private static final AtomType<URI> URI_REFERENCE = asJavaUri(UriParser.REFERENCE);
    private static final AtomType<URI> IRI_ATOM = asJavaUri(IriParser.UNCONSTRAINED);
    private static final AtomType<URI> IRI_REFERENCE = asJavaUri(IriParser.REFERENCE);

    @SuppressWarnings("unchecked")
    private static AtomType<URI> asJavaUri(AtomTypeParser<?> family) {
        return (AtomType<URI>) family.boundTo(URI.class).orElseThrow();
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
                Arguments.of(uri("http", "example.com", "/é", null, null), null, "http://example.com/é"),
                Arguments.of(URI.create("http://[fe80::1%eth0]/"), null, null),
                Arguments.of(URI.create("http://[fe80::1%25eth0]/"), null, null),
                Arguments.of(URI.create("http://bücher.example/"), null, "http://bücher.example/"),
                Arguments.of(uri("http", "example.com", "/", "q=é", "ü"), null,
                        "http://example.com/?q=é#ü"),
                Arguments.of(URI.create("http://example.com/日本"), null, "http://example.com/日本"),
                Arguments.of(URI.create("http://e/é­​"), null, "http://e/é­​"),
                Arguments.of(uri("http", "example.com", "/a b[c]", null, null), "http://example.com/a%20b%5Bc%5D",
                        "http://example.com/a%20b%5Bc%5D"),
                Arguments.of(URI.create("http://example.com/a%C3%A9"), "http://example.com/a%C3%A9",
                        "http://example.com/a%C3%A9"),
                Arguments.of(URI.create("http://example.com/a%c3%a9"), "http://example.com/a%c3%a9",
                        "http://example.com/a%c3%a9"),
                Arguments.of(uri("http", "example.com", "/a　b ", null, null),
                        "http://example.com/a%E3%80%80b%C2%A0", "http://example.com/a%E3%80%80b%C2%A0"),
                Arguments.of(URI.create("mailto:a@b"), "mailto:a@b", "mailto:a@b"),
                Arguments.of(URI.create("urn:é"), null, "urn:é"),
                Arguments.of(URI.create("http://example.com"), "http://example.com", "http://example.com"),
                Arguments.of(URI.create("http://[::1]:8080/"), "http://[::1]:8080/", "http://[::1]:8080/"),
                Arguments.of(URI.create("http://a_b/"), "http://a_b/", "http://a_b/"),
                Arguments.of(URI.create("http://e/"), null, null),
                Arguments.of(URI.create("http://e/?"), null, "http://e/?"),
                Arguments.of(URI.create("http://e/￾"), null, null),
                Arguments.of(URI.create("http://a:b/"), null, null),
                Arguments.of(URI.create("http://e/?a[b]"), null, null));
    }

    /** Relative references, which only the two {@code _reference} atoms read. */
    static Stream<Arguments> relative() {
        return Stream.of(
                Arguments.of(URI.create("a/b?c"), "a/b?c", "a/b?c"),
                Arguments.of(URI.create(""), "", ""),
                Arguments.of(URI.create("#f"), "#f", "#f"),
                Arguments.of(URI.create("café"), null, "café"));
    }

    static Stream<Arguments> absoluteUnderEveryAtom() {
        List<Arguments> rows = new ArrayList<>();
        values().forEach(row -> {
            Object[] a = row.get();
            rows.add(Arguments.of("uri", URI_ATOM, a[0], a[1]));
            rows.add(Arguments.of("uri_reference", URI_REFERENCE, a[0], a[1]));
            rows.add(Arguments.of("iri", IRI_ATOM, a[0], a[2]));
            rows.add(Arguments.of("iri_reference", IRI_REFERENCE, a[0], a[2]));
        });
        relative().forEach(row -> {
            Object[] a = row.get();
            rows.add(Arguments.of("uri_reference", URI_REFERENCE, a[0], a[1]));
            rows.add(Arguments.of("iri_reference", IRI_REFERENCE, a[0], a[2]));
        });
        return rows.stream();
    }

    @ParameterizedTest(name = "{0} {2}")
    @MethodSource("absoluteUnderEveryAtom")
    void aValueIsWrittenAsTextItsAtomReadsBackToItOrRefused(String atomName, AtomType<URI> atom, URI value,
            String text) {
        if (text == null) {
            assertThrows(WriteException.class, () -> atom.write(value), () -> "written: " + atom.write(value));
        } else {
            assertEquals(text, atom.write(value));
            assertEquals(value, atom.read(atom.write(value)));
        }
    }

    /**
     * A {@code ucschar} that {@code java.net.URI} reads as a space is held percent-encoded, so the IRI written
     * holds the octets, and reads back to the same {@code URI}.
     */
    @Test
    void aSpaceLikeUcscharReadAsOctetsIsWrittenAsOctets() {
        URI value = IRI_ATOM.read("https://example.com/a　b");
        assertEquals("https://example.com/a%E3%80%80b", IRI_ATOM.write(value));
        assertEquals(value, IRI_ATOM.read(IRI_ATOM.write(value)));
    }

    /**
     * {@code allow_relative} is a facet, judged on read as every atom's facets are, and a writer judges the form
     * alone: a relative reference is written under {@code uri} and refused when read.
     */
    @Test
    void aFacetIsJudgedOnReadAndNotOnWrite() {
        assertEquals("a/b", URI_ATOM.write(URI.create("a/b")));
        assertThrows(AtomValidationException.class, () -> URI_ATOM.read(URI_ATOM.write(URI.create("a/b"))));
    }

    @Test
    void theRefusalNamesTheValueAndWhatTheGrammarCannotHold() {
        assertEquals("\"http://example.com/é\" cannot be written as a URI (RFC 3986): it has U+00E9 at index 19, "
                + "beyond the US-ASCII of a URI (RFC 3986 §2); an IRI is written !iri", assertThrows(
                        WriteException.class, () -> URI_ATOM.write(uri("http", "example.com", "/é", null, null)))
                        .getMessage());
        assertEquals("\"http://[fe80::1%eth0]/\" cannot be written as an IRI (RFC 3987): it has \"[fe80::1%eth0]\", "
                + "which is not an IPv6 address (RFC 3986 §3.2.2)", assertThrows(
                WriteException.class, () -> IRI_ATOM.write(URI.create("http://[fe80::1%eth0]/"))).getMessage());
    }

    /**
     * An {@link Iri} is a record a caller can build with any text, and one read under the IRI grammar may be handed
     * to the URI family: its text is written only where the family's grammar admits it.
     */
    @Test
    void anIriIsWrittenOnlyWhereTheFamilysGrammarAdmitsItsText() {
        Iri accented = Iri.parse("http://example.com/é", Iri.Grammar.IRI);
        assertEquals("http://example.com/é", IriParser.UNCONSTRAINED.write(accented));
        assertThrows(WriteException.class, () -> UriParser.UNCONSTRAINED.write(accented),
                () -> "written: " + UriParser.UNCONSTRAINED.write(accented));
        Iri built = new Iri("http://example.com/a b", Optional.of("http"), Optional.empty(), "/a b",
                Optional.empty(), Optional.empty());
        for (AtomTypeParser<Iri> family : List.of(UriParser.REFERENCE, IriParser.REFERENCE)) {
            assertThrows(WriteException.class, () -> family.write(built), () -> "written: " + family.write(built));
        }
    }
}
