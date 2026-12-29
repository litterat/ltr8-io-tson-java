package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.internet.Iri;
import io.ltr8.internet.IriFormat;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.internet.CallerRegistration.Held;
import io.ltr8.tson.internet.UriTypeConstructor.UriAtom;
import io.ltr8.tson.internet.schema.UriType;
import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.unicode.identifier.Normalization;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class UriTypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonInternet.LIBRARY.atoms().constructors();

    private static final UriAtom UNCONSTRAINED = (UriAtom) ATOMS.instance("uri");
    private static final UriAtom REFERENCE = (UriAtom) ATOMS.instance("uri_reference");

    private static final IriFormat URI_GRAMMAR = IriFormat.builder().grammar(Iri.Grammar.URI).build();

    private static final UriType HTTPS = facets(null, null, null, null, List.of("HTTPS"), true, false);
    private static final UriType NO_FRAGMENT = facets(null, null, null, null, null, false, true);
    private static final UriType SHORT = facets(null, 20L, null, null, null, false, false);
    private static final UriType PATHS = facets(null, null, null, "/.*", null, false, false);

    private static UriType facets(Long minLength, Long maxLength, Long length, String pattern, List<String> schemes,
            boolean refuseRelative, boolean refuseFragment) {
        return new UriType(UriType.SPEC, Optional.ofNullable(minLength), Optional.ofNullable(maxLength),
                Optional.ofNullable(length), Optional.ofNullable(pattern), Optional.empty(),
                Optional.ofNullable(schemes), refuseRelative, refuseFragment, Normalization.NONE);
    }

    private static UriAtom atom(UriType definition) {
        return (UriAtom) ATOMS.construct(definition);
    }

    private static Iri reference(String text) {
        return URI_GRAMMAR.readIri(text);
    }

    private static <T extends Throwable> T readRefusal(Class<T> type, UriType definition, String text) {
        return assertThrows(type, () -> atom(definition).read(text), text);
    }

    private static void assertSameRefusal(RuntimeException expected, RuntimeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        if (expected instanceof AtomTypeException refusal) {
            assertEquals(refusal.expected(), ((AtomTypeException) actual).expected());
        }
    }

    @Test
    void uriAndUriReferenceAreFoundByNameAndTheirConstructorByItsRecord() {
        assertSame(UriAtom.class, ATOMS.instance("uri").getClass());
        assertSame(UriAtom.class, ATOMS.instance("uri_reference").getClass());
        assertSame(UriType.URI, UNCONSTRAINED.definition());
        assertSame(UriType.REFERENCE, REFERENCE.definition());
        assertSame(UriType.class, UriTypeConstructor.builder().build().definitionClass());
    }

    @Test
    void theNaturalReadIsTheReferenceAndTheWriteItsText() {
        for (String text : List.of("https://example.com/a?b#c", "urn:isbn:0451450523", "HTTP://Example.COM",
                "https://example.com/a/b?x=1#frag")) {
            Iri read = UNCONSTRAINED.read(text);
            assertEquals(reference(text), read);
            StringBuilder sink = new StringBuilder();
            UNCONSTRAINED.write(sink, read);
            assertEquals(text, sink.toString());
        }
        assertEquals(reference("../a"), REFERENCE.read("../a"));
        assertEquals(reference("https://example.com/caf%C3%A9"), REFERENCE.read("https://example.com/caf%C3%A9"));
        assertEquals("https://www.rfc-editor.org/rfc/rfc3986", UNCONSTRAINED.definition().spec());
        assertSame(Iri.class, UNCONSTRAINED.naturalType());
    }

    @Test
    void anIriPositionAndAnObjectPositionBindTheNaturalReadAndWrite() throws Throwable {
        UriAtom uri = UNCONSTRAINED;
        MethodHandle read = TextReads.bind(uri, Iri.class);
        assertEquals(MethodType.methodType(Iri.class, CharSequence.class), read.type());
        assertEquals(reference("a:b"), (Iri) read.invokeExact((CharSequence) "a:b"));
        assertEquals(reference("a:b"), (Object) TextReads.bind(uri, Object.class).invokeExact((CharSequence) "a:b"));
        StringBuilder sink = new StringBuilder();
        uri.bindWriterTo(Iri.class).invokeExact(sink, reference("a:b"));
        uri.bindWriterTo(Object.class).invokeExact(sink, (Object) reference("c:d"));
        assertEquals("a:bc:d", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, String.class);
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        String held = (String) read.invokeExact((CharSequence) "HTTPS://example.com/%7e");
        assertEquals("HTTPS://example.com/%7e", held);
        assertEquals("https://", (String) read.invokeExact((CharSequence) "https://"));
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, held);
        assertEquals(held, sink.toString());
        StringBuilder refused = new StringBuilder("u=");
        assertThrows(AtomValidationException.class, () -> { write.invokeExact(refused, "/relative"); });
        assertThrows(AtomParseException.class, () -> { write.invokeExact(refused, "http://a b/"); });
        assertEquals("u=", refused.toString());
    }

    @Test
    void aRefusedTextIsRefusedOnTheTextWriteAsOnRead() throws Throwable {
        Map<String, Class<? extends AtomTypeException>> texts = Map.of("http://a b/", AtomParseException.class,
                "http://example.com/é", AtomParseException.class, "/relative", AtomValidationException.class,
                "http://[::1/", AtomParseException.class, "", AtomValidationException.class);
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        texts.forEach((text, kind) -> {
            AtomTypeException read = readRefusal(kind, UriType.URI, text);
            assertSameRefusal(read, assertThrows(kind, () -> { write.invokeExact(new StringBuilder(), text); }));
        });
    }

    @Test
    void aTextPastTheLibrarysLengthIsALimit() {
        readRefusal(LimitExceededException.class, UriType.URI, "a:" + "b".repeat(9_000));
    }

    /** RFC 3986 §3: a URI has a scheme, so a relative reference is a valid token outside the value space. */
    @Test
    void uriRefusesARelativeReference() {
        assertEquals("an RFC 3986 URI",
                readRefusal(AtomValidationException.class, UriType.URI, "foo/bar?x=1").expected());
    }

    @Test
    void eachFacetAdmitsWhatItDoesNotRefuse() {
        assertEquals(reference("https://example.com/"),
                atom(facets(20L, null, null, null, null, false, false)).read("https://example.com/"));
        assertEquals(reference("urn:x"), atom(facets(null, 6L, null, null, null, false, false)).read("urn:x"));
        assertEquals(reference("https://example.com/"),
                atom(facets(null, null, null, "https://.*", null, false, false)).read("https://example.com/"));
        assertEquals(reference("https://example.com"),
                atom(facets(null, null, 19L, null, null, false, false)).read("https://example.com"));
    }

    @Test
    void schemesAdmitAnyMemberWhateverItsCaseAndRefuseTheRest() {
        UriType https = facets(null, null, null, null, List.of("https"), false, false);
        assertEquals(reference("https://example.com/"), atom(https).read("https://example.com/"));
        readRefusal(AtomValidationException.class, https, "http://example.com/");
        readRefusal(AtomValidationException.class, https, "foo/bar");
        // RFC 3986 §3.1: a scheme is compared case-insensitively.
        UriType web = facets(null, null, null, null, List.of("http", "https"), true, false);
        assertEquals(reference("HTTPS://example.com/"), atom(web).read("HTTPS://example.com/"));
        assertEquals(reference("http://example.com/"), atom(web).read("http://example.com/"));
        assertEquals("scheme one of (http, https)",
                readRefusal(AtomValidationException.class, web, "ftp://example.com/").expected());
    }

    /** {@code refuse_fragment} refuses a fragment, an empty one included. */
    @Test
    void refuseFragmentRefusesAFragment() {
        UriType none = facets(null, null, null, null, null, true, true);
        assertEquals(reference("https://example.com/a?x=1"), atom(none).read("https://example.com/a?x=1"));
        assertEquals("no fragment",
                readRefusal(AtomValidationException.class, none, "https://example.com/a#top").expected());
        readRefusal(AtomValidationException.class, none, "https://example.com/a#");
    }

    @Test
    void eachFacetIsRefusedAlikeOnReadWriteAndValidate() throws Throwable {
        Map<UriType, String> refused = Map.of(HTTPS, "http://example.com/", NO_FRAGMENT, "https://example.com/#a",
                SHORT, "https://example.com/abcdefgh", PATHS, "https://example.com/");
        for (Map.Entry<UriType, String> each : refused.entrySet()) {
            UriAtom uri = atom(each.getKey());
            String text = each.getValue();
            AtomValidationException read = readRefusal(AtomValidationException.class, each.getKey(), text);
            StringBuilder sink = new StringBuilder("u=");
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> uri.write(sink, reference(text))));
            MethodHandle write = uri.bindWriterTo(String.class);
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> { write.invokeExact(sink, text); }));
            assertEquals("u=", sink.toString());
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> uri.validate(reference(text))));
            assertFalse(uri.contains(reference(text)));
        }
        assertEquals(reference("HTTPS://a/"), atom(HTTPS).read("HTTPS://a/"));
        assertEquals(reference("/a"), atom(PATHS).read("/a"));
    }

    @Test
    void aJavaUriHoldsWhatRfc2396Can() throws Throwable {
        UriAtom uri = UNCONSTRAINED;
        MethodHandle read = TextReads.bind(uri, URI.class);
        assertEquals(MethodType.methodType(URI.class, CharSequence.class), read.type());
        assertEquals(URI.create("https://example.com/a"), (URI) read.invokeExact((CharSequence) "https://example.com/a"));
        assertEquals(URI.create("mailto:a@example.com"), (URI) read.invokeExact((CharSequence) "mailto:a@example.com"));
        // java.net.URI is a binding target and never the judge: a reference it cannot hold is refused at that
        // component as a binding failure, its validity unchanged.
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> { URI unused = (URI) read.invokeExact((CharSequence) "https://"); });
        assertTrue(refused.getMessage().contains("java.net.URI cannot hold it"), refused.getMessage());
        MethodHandle write = uri.bindWriterTo(URI.class);
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, URI.create("https://example.com/a%20b"));
        assertEquals("https://example.com/a%20b", sink.toString());
    }

    private static URI javaUri(String path) {
        try {
            return new URI("http", null, "example.com", -1, path, null, null);
        } catch (URISyntaxException e) {
            throw new AssertionError(e);
        }
    }

    /** A {@code java.net.URI} and the text it is written as, which RFC 3986 admits. */
    static Stream<Arguments> javaUris() {
        return Stream.of(
                Arguments.of(URI.create("https://example.com/a?b=c#d"), "https://example.com/a?b=c#d"),
                Arguments.of(javaUri("/a b[c]"), "http://example.com/a%20b%5Bc%5D"),
                Arguments.of(URI.create("http://example.com/a%C3%A9"), "http://example.com/a%C3%A9"),
                Arguments.of(URI.create("http://example.com/a%c3%a9"), "http://example.com/a%c3%a9"),
                Arguments.of(javaUri("/a\u3000b\u00A0"), "http://example.com/a%E3%80%80b%C2%A0"),
                Arguments.of(URI.create("mailto:a@b"), "mailto:a@b"),
                Arguments.of(URI.create("http://example.com"), "http://example.com"),
                Arguments.of(URI.create("http://[::1]:8080/"), "http://[::1]:8080/"),
                Arguments.of(URI.create("http://a_b/"), "http://a_b/"));
    }

    /** Relative references, which only {@code uri_reference} reads. */
    static Stream<Arguments> relativeJavaUris() {
        return Stream.of(Arguments.of(URI.create("a/b?c"), "a/b?c"), Arguments.of(URI.create(""), ""),
                Arguments.of(URI.create("#f"), "#f"));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("javaUris")
    void aJavaUriIsWrittenAsTextEachAtomReadsBackToIt(URI value, String text) throws Throwable {
        for (UriAtom uri : List.of(UNCONSTRAINED, REFERENCE)) {
            StringBuilder sink = new StringBuilder();
            uri.bindWriterTo(URI.class).invokeExact(sink, value);
            assertEquals(text, sink.toString());
            assertEquals(value, (URI) TextReads.bind(uri, URI.class).invokeExact((CharSequence) text));
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("relativeJavaUris")
    void aRelativeJavaUriIsWrittenAsTextUriReferenceReadsBackToIt(URI value, String text) throws Throwable {
        StringBuilder sink = new StringBuilder();
        REFERENCE.bindWriterTo(URI.class).invokeExact(sink, value);
        assertEquals(text, sink.toString());
        assertEquals(value, (URI) TextReads.bind(REFERENCE, URI.class).invokeExact((CharSequence) text));
    }

    @Test
    void aJavaUriTheGrammarDoesNotWriteIsRefusedInTheWordsOfAReadOfItsText() throws Throwable {
        MethodHandle write = UNCONSTRAINED.bindWriterTo(URI.class);
        for (String text : List.of("http://a:b/", "http://example.com/\u00e9")) {
            AtomParseException read = readRefusal(AtomParseException.class, UriType.URI, text);
            StringBuilder sink = new StringBuilder("u=");
            assertSameRefusal(read, assertThrows(AtomParseException.class,
                    () -> { write.invokeExact(sink, new URI(text)); }));
            assertEquals("u=", sink.toString());
        }
        AtomValidationException scheme = readRefusal(AtomValidationException.class, HTTPS, "http://a/");
        MethodHandle https = atom(HTTPS).bindWriterTo(URI.class);
        assertSameRefusal(scheme, assertThrows(AtomValidationException.class,
                () -> { https.invokeExact(new StringBuilder(), URI.create("http://a/")); }));
    }

    @Test
    void anEmptySchemeListIsAnInvariantBroken() {
        assertThrows(IllegalStateException.class, () -> atom(facets(null, null, null, null, List.of(), false, false)));
    }

    @Test
    void aReferenceIsItsText() {
        UriAtom uri = UNCONSTRAINED;
        assertEquals(uri.identity(uri.read("a:b")), uri.identity(reference("a:b")));
        assertNotEquals(uri.identity(uri.read("http://a/")), uri.identity(uri.read("HTTP://a/")));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        UriAtom uri = UNCONSTRAINED;
        assertEquals(Set.of(Iri.class, String.class, URI.class), uri.readTypes());
        assertEquals(Set.of(Iri.class, String.class, URI.class), uri.writeTypes());
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(uri, java.net.URL.class))
                .getMessage();
        assertTrue(refusal.contains("io.ltr8.internet.Iri") && refusal.contains("java.net.URI"), refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        UriAtom uri = UNCONSTRAINED;
        assertEquals(AtomCarriage.STRING, uri.carriage());
    }

    @Test
    void aCallersTypeIsBoundOnEachOfTheBuiltLibrarysNamedAtomsAlone() throws Throwable {
        for (UriType definition : List.of(UriType.URI, UriType.REFERENCE)) {
            CallerRegistration.registers(UriTypeConstructor.class,
                    (atom, text, begin, end) -> {
                        atom.read(text, begin, end);
                        return new Held(text.subSequence(begin, end).toString());
                    },
                    (atom, sink, held) -> atom.format().write(sink, held.text()),
                    definition == UriType.URI ? "uri" : "uri_reference", definition,
                    "HTTPS://example.com/%7e", "http://a b/");
        }
    }
}
