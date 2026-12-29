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
import io.ltr8.tson.internet.IriTypeConstructor.IriAtom;
import io.ltr8.tson.internet.schema.IriType;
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

class IriTypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonInternet.LIBRARY.atoms().constructors();

    private static final IriAtom UNCONSTRAINED = (IriAtom) ATOMS.instance("iri");
    private static final IriAtom REFERENCE = (IriAtom) ATOMS.instance("iri_reference");

    private static final IriType HTTPS = facets(null, null, null, List.of("HTTPS"), true, false);
    private static final IriType NO_FRAGMENT = facets(null, null, null, null, false, true);
    private static final IriType SHORT = facets(20L, null, null, null, false, false);
    private static final IriType PATHS = facets(null, null, "/.*", null, false, false);

    private static IriType facets(Long maxLength, Long length, String pattern, List<String> schemes,
            boolean refuseRelative, boolean refuseFragment) {
        return new IriType(IriType.SPEC, Optional.empty(), Optional.ofNullable(maxLength), Optional.ofNullable(length),
                Optional.ofNullable(pattern), Optional.empty(), Optional.ofNullable(schemes), refuseRelative,
                refuseFragment, Normalization.NONE);
    }

    private static IriAtom atom(IriType definition) {
        return (IriAtom) ATOMS.construct(definition);
    }

    private static Iri reference(String text) {
        return IriFormat.STANDARD.readIri(text);
    }

    private static <T extends Throwable> T readRefusal(Class<T> type, IriType definition, String text) {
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
    void iriAndIriReferenceAreFoundByNameAndTheirConstructorByItsRecord() {
        assertSame(IriAtom.class, ATOMS.instance("iri").getClass());
        assertSame(IriAtom.class, ATOMS.instance("iri_reference").getClass());
        assertSame(IriType.IRI, UNCONSTRAINED.definition());
        assertSame(IriType.REFERENCE, REFERENCE.definition());
        assertSame(IriType.class, IriTypeConstructor.builder().build().definitionClass());
    }

    @Test
    void theNaturalReadIsTheReferenceAndTheWriteItsText() {
        for (String text : List.of("https://例え.テスト/パス?q=ü#片", "urn:isbn:0451450523", "HTTP://Example.COM/é",
                "http://bücher.example/", "http://xn--bcher-kva.example/", "http://BÜCHER.example/",
                "http://[::1]:80/", "a:b?\uE000", "https://\u4F8B\u3048.jp/\u30D1\u30B9?q=\u00E9#\u00E7")) {
            Iri read = UNCONSTRAINED.read(text);
            assertEquals(reference(text), read);
            StringBuilder sink = new StringBuilder();
            UNCONSTRAINED.write(sink, read);
            assertEquals(text, sink.toString());
        }
        assertEquals("\u4F8B\u3048.jp", UNCONSTRAINED.read("https://\u4F8B\u3048.jp/\u30D1\u30B9?q=\u00E9#\u00E7")
                .authority().orElseThrow().host().text());
        assertEquals(reference("../ä"), REFERENCE.read("../ä"));
        StringBuilder relative = new StringBuilder();
        REFERENCE.write(relative, REFERENCE.read("caf\u00E9/men\u00FC"));
        assertEquals("caf\u00E9/men\u00FC", relative.toString());
        assertSame(Iri.class, UNCONSTRAINED.naturalType());
    }

    @Test
    void anIriPositionAndAnObjectPositionBindTheNaturalReadAndWrite() throws Throwable {
        IriAtom iri = UNCONSTRAINED;
        MethodHandle read = TextReads.bind(iri, Iri.class);
        assertEquals(MethodType.methodType(Iri.class, CharSequence.class), read.type());
        assertEquals(reference("a:é"), (Iri) read.invokeExact((CharSequence) "a:é"));
        assertEquals(reference("a:é"), (Object) TextReads.bind(iri, Object.class).invokeExact((CharSequence) "a:é"));
        StringBuilder sink = new StringBuilder();
        iri.bindWriterTo(Iri.class).invokeExact(sink, reference("a:é"));
        iri.bindWriterTo(Object.class).invokeExact(sink, (Object) reference("c:d"));
        assertEquals("a:éc:d", sink.toString());
        StringBuilder accented = new StringBuilder();
        iri.write(accented, reference("http://example.com/\u00E9"));
        assertEquals("http://example.com/\u00E9", accented.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, String.class);
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        String held = (String) read.invokeExact((CharSequence) "HTTPS://bücher.example/%7e");
        assertEquals("HTTPS://bücher.example/%7e", held);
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
                "http://example.com/\uE000", AtomParseException.class, "/relative", AtomValidationException.class,
                "http://[::1/", AtomParseException.class, "", AtomValidationException.class,
                "http://[fe80::1%25eth0]/", AtomParseException.class);
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        texts.forEach((text, kind) -> {
            AtomTypeException read = readRefusal(kind, IriType.IRI, text);
            assertSameRefusal(read, assertThrows(kind, () -> { write.invokeExact(new StringBuilder(), text); }));
        });
    }

    @Test
    void aTextPastTheLibrarysLengthIsALimit() {
        readRefusal(LimitExceededException.class, IriType.IRI, "a:" + "é".repeat(9_000));
    }

    /** {@code iprivate} is admitted in the query and nowhere else, and a noncharacter nowhere. */
    @Test
    void aPrivateUseCharacterOutsideTheQueryAndANoncharacterAreParseErrors() {
        assertEquals("an IRI",
                readRefusal(AtomParseException.class, IriType.IRI, "https://example.com/\uE000").expected());
        readRefusal(AtomParseException.class, IriType.IRI, "https://example.com/a#\uE000");
        readRefusal(AtomParseException.class, IriType.IRI, "https://example.com/\uFDD0");
        readRefusal(AtomParseException.class, IriType.IRI, "https://example.com/a b");
    }

    /**
     * A {@code ucschar} that {@code java.net.URI} reads as a space is still an IRI. The value is its text as
     * written, so the percent-encoded spelling is another value; a {@code URI} component holds it percent-encoded,
     * which is the one spelling {@code java.net.URI} can hold.
     */
    @Test
    void aSpaceCharacterInUcscharIsAValueAndBindsPercentEncoded() throws Throwable {
        Iri value = UNCONSTRAINED.read("https://example.com/a\u3000b");
        assertEquals("https://example.com/a\u3000b", value.text());
        assertNotEquals(value, UNCONSTRAINED.read("https://example.com/a%E3%80%80b"));
        assertEquals(URI.create("https://example.com/a%E3%80%80b"),
                (URI) TextReads.bind(UNCONSTRAINED, URI.class).invokeExact((CharSequence) "https://example.com/a\u3000b"));
    }

    /** An IRI's lengths count code points, as the {@code text_type} facets it composes say. */
    @Test
    void anIrisLengthCountsCodePoints() {
        String iri = "https://a.example/\uD83D\uDE00";
        IriType upTo19 = new IriType(IriType.SPEC, Optional.empty(), Optional.of(19L), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), true, false, Normalization.NONE);
        assertEquals(19, iri.codePointCount(0, iri.length()));
        assertEquals(reference(iri), atom(upTo19).read(iri));
        readRefusal(AtomValidationException.class, upTo19, iri + "x");
    }

    @Test
    void eachFacetIsRefusedAlikeOnReadWriteAndValidate() throws Throwable {
        Map<IriType, String> refused = Map.of(HTTPS, "http://bücher.example/", NO_FRAGMENT, "https://a/#片",
                SHORT, "https://bücher.example/abcdefgh", PATHS, "https://bücher.example/");
        for (Map.Entry<IriType, String> each : refused.entrySet()) {
            IriAtom iri = atom(each.getKey());
            String text = each.getValue();
            AtomValidationException read = readRefusal(AtomValidationException.class, each.getKey(), text);
            StringBuilder sink = new StringBuilder("u=");
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> iri.write(sink, reference(text))));
            MethodHandle write = iri.bindWriterTo(String.class);
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> { write.invokeExact(sink, text); }));
            assertEquals("u=", sink.toString());
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> iri.validate(reference(text))));
            assertFalse(iri.contains(reference(text)));
        }
        assertEquals(reference("HTTPS://ä/"), atom(HTTPS).read("HTTPS://ä/"));
        assertEquals(reference("/ä"), atom(PATHS).read("/ä"));
    }

    @Test
    void aJavaUriHoldsTheReferenceAsTheLibraryConvertsIt() throws Throwable {
        IriAtom iri = UNCONSTRAINED;
        MethodHandle read = TextReads.bind(iri, URI.class);
        assertEquals(MethodType.methodType(URI.class, CharSequence.class), read.type());
        for (String text : List.of("https://example.com/é", "http://bücher.example/", "a:b\u3000c")) {
            assertEquals(reference(text).toJavaUri(), (URI) read.invokeExact((CharSequence) text));
        }
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> { URI unused = (URI) read.invokeExact((CharSequence) "https://"); });
        assertTrue(refused.getMessage().contains("java.net.URI cannot hold it"), refused.getMessage());
        MethodHandle write = iri.bindWriterTo(URI.class);
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, new URI("https://example.com/\u00e9%20b"));
        assertEquals("https://example.com/é%20b", sink.toString());
    }

    private static URI javaUri(String path, String query, String fragment) {
        try {
            return new URI("http", null, "example.com", -1, path, query, fragment);
        } catch (URISyntaxException e) {
            throw new AssertionError(e);
        }
    }

    /** A {@code java.net.URI} and the text it is written as, which RFC 3987 admits. */
    static Stream<Arguments> javaUris() {
        return Stream.of(
                Arguments.of(URI.create("https://example.com/a?b=c#d"), "https://example.com/a?b=c#d"),
                Arguments.of(javaUri("/\u00E9", null, null), "http://example.com/\u00E9"),
                Arguments.of(URI.create("http://b\u00FCcher.example/"), "http://b\u00FCcher.example/"),
                Arguments.of(javaUri("/", "q=\u00E9", "\u00FC"), "http://example.com/?q=\u00E9#\u00FC"),
                Arguments.of(URI.create("http://example.com/\u65E5\u672C"), "http://example.com/\u65E5\u672C"),
                Arguments.of(URI.create("http://e/e\u0301\u00AD\u200B"), "http://e/e\u0301\u00AD\u200B"),
                Arguments.of(javaUri("/a b[c]", null, null), "http://example.com/a%20b%5Bc%5D"),
                Arguments.of(URI.create("http://example.com/a%C3%A9"), "http://example.com/a%C3%A9"),
                Arguments.of(URI.create("http://example.com/a%c3%a9"), "http://example.com/a%c3%a9"),
                Arguments.of(javaUri("/a\u3000b\u00A0", null, null), "http://example.com/a%E3%80%80b%C2%A0"),
                Arguments.of(URI.create("mailto:a@b"), "mailto:a@b"),
                Arguments.of(URI.create("urn:\u00E9"), "urn:\u00E9"),
                Arguments.of(URI.create("http://example.com"), "http://example.com"),
                Arguments.of(URI.create("http://[::1]:8080/"), "http://[::1]:8080/"),
                Arguments.of(URI.create("http://a_b/"), "http://a_b/"),
                Arguments.of(URI.create("http://e/?\uE000"), "http://e/?\uE000"));
    }

    /**
     * {@code URI.equals} compares a character beyond US-ASCII as itself and an escaped octet as its octet, so the
     * text written holds the character, and reads back to an equal {@code URI}.
     */
    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("javaUris")
    void aJavaUriIsWrittenAsTextTheAtomReadsBackToIt(URI value, String text) throws Throwable {
        StringBuilder sink = new StringBuilder();
        UNCONSTRAINED.bindWriterTo(URI.class).invokeExact(sink, value);
        assertEquals(text, sink.toString());
        assertEquals(value, (URI) TextReads.bind(UNCONSTRAINED, URI.class).invokeExact((CharSequence) text));
    }

    /**
     * A {@code ucschar} that {@code java.net.URI} reads as a space is held percent-encoded, so the IRI written
     * holds the octets, and reads back to the same {@code URI}.
     */
    @Test
    void aSpaceLikeUcscharReadAsOctetsIsWrittenAsOctets() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, URI.class);
        URI value = (URI) read.invokeExact((CharSequence) "https://example.com/a\u3000b");
        StringBuilder sink = new StringBuilder();
        UNCONSTRAINED.bindWriterTo(URI.class).invokeExact(sink, value);
        assertEquals("https://example.com/a%E3%80%80b", sink.toString());
        assertEquals(value, (URI) read.invokeExact((CharSequence) sink.toString()));
    }

    @Test
    void aJavaUriTheGrammarDoesNotWriteIsRefusedInTheWordsOfAReadOfItsText() throws Throwable {
        MethodHandle write = UNCONSTRAINED.bindWriterTo(URI.class);
        AtomParseException read = readRefusal(AtomParseException.class, IriType.IRI, "http://a:b/");
        StringBuilder sink = new StringBuilder("u=");
        assertSameRefusal(read, assertThrows(AtomParseException.class,
                () -> { write.invokeExact(sink, new URI("http://a:b/")); }));
        assertEquals("u=", sink.toString());
        AtomValidationException scheme = readRefusal(AtomValidationException.class, HTTPS, "http://ä/");
        MethodHandle https = atom(HTTPS).bindWriterTo(URI.class);
        assertSameRefusal(scheme, assertThrows(AtomValidationException.class,
                () -> { https.invokeExact(new StringBuilder(), new URI("http://ä/")); }));
    }

    @Test
    void anEmptySchemeListIsAnInvariantBroken() {
        assertThrows(IllegalStateException.class, () -> atom(facets(null, null, null, List.of(), false, false)));
    }

    @Test
    void aReferenceIsItsText() {
        IriAtom iri = UNCONSTRAINED;
        assertEquals(iri.identity(iri.read("a:é")), iri.identity(reference("a:é")));
        assertNotEquals(iri.identity(iri.read("http://bücher.example/")),
                iri.identity(iri.read("http://xn--bcher-kva.example/")));
        assertNotEquals(iri.identity(iri.read("a:é")), iri.identity(iri.read("a:%C3%A9")));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        IriAtom iri = UNCONSTRAINED;
        assertEquals(Set.of(Iri.class, String.class, URI.class), iri.readTypes());
        assertEquals(Set.of(Iri.class, String.class, URI.class), iri.writeTypes());
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(iri, java.net.URL.class))
                .getMessage();
        assertTrue(refusal.contains("io.ltr8.internet.Iri") && refusal.contains("java.net.URI"), refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        IriAtom iri = UNCONSTRAINED;
        assertEquals(AtomCarriage.STRING, iri.carriage());
    }

    @Test
    void aCallersTypeIsBoundOnEachOfTheBuiltLibrarysNamedAtomsAlone() throws Throwable {
        for (IriType definition : List.of(IriType.IRI, IriType.REFERENCE)) {
            CallerRegistration.registers(IriTypeConstructor.class,
                    (atom, text, begin, end) -> {
                        atom.read(text, begin, end);
                        return new Held(text.subSequence(begin, end).toString());
                    },
                    (atom, sink, held) -> atom.format().write(sink, held.text()),
                    definition == IriType.IRI ? "iri" : "iri_reference", definition,
                    "HTTPS://bücher.example/%7e", "http://a b/");
        }
    }
}
