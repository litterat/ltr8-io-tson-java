package io.ltr8.tson.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.http.HeldMediaTypes;
import io.ltr8.http.MediaType;
import io.ltr8.http.MediaTypeFormat;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.http.MediaTypeTypeConstructor.MediaTypeAtom;
import io.ltr8.tson.http.schema.MediaTypeType;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MediaTypeTypeConstructorTest {

    /** {@code media_type}, the library's named atom. */
    private static final MediaTypeAtom UNCONSTRAINED =
            (MediaTypeAtom) TsonHttp.LIBRARY.atoms().constructors().instance("media_type");

    private static final MediaTypeType BARE = facets(true, null, null);
    private static final MediaTypeType TYPES = facets(false, List.of("Application", "text"), null);
    private static final MediaTypeType SUFFIXES = facets(false, null, List.of("JSON", "xml"));

    private static MediaTypeType facets(boolean refuseParameters, List<String> types, List<String> suffixes) {
        return new MediaTypeType(MediaTypeType.SPEC, refuseParameters, Optional.ofNullable(types),
                Optional.ofNullable(suffixes));
    }

    /** A caller's own value class, read and written through the atom's format. */
    record Essence(MediaType mediaType) {
    }

    /** http.tn's library, its media type constructor registering the caller's {@link Essence} both ways. */
    private static final TsonLibrary ESSENCES = essences();

    private static TsonLibrary essences() {
        var http = TsonHttp.builder();
        http.constructor(MediaTypeTypeConstructor.class)
                .reads(Essence.class, (atom, text, begin, end) -> new Essence(atom.format().readMediaType(text,
                        begin, end)))
                .writes(Essence.class, (atom, sink, essence) -> atom.format().write(sink, essence.mediaType()));
        return http.build();
    }

    private static MediaTypeAtom atom(MediaTypeType definition) {
        return (MediaTypeAtom) TsonHttp.LIBRARY.atoms().constructors().construct(definition);
    }

    private static MediaType value(String text) {
        return MediaTypeFormat.STANDARD.readMediaType(text);
    }

    private static void assertSameRefusal(RuntimeException expected, RuntimeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
    }

    @Test
    void mediaTypeIsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(MediaTypeAtom.class, UNCONSTRAINED.getClass());
        assertSame(MediaTypeType.UNCONSTRAINED, UNCONSTRAINED.definition());
        assertSame(MediaTypeType.class, MediaTypeTypeConstructor.builder().build().definitionClass());
    }

    @Test
    void theNaturalReadIsTheValueAndACommonOneIsTheInstanceHeld() {
        RuntimeAtom<MediaTypeType, MediaType> any = atom(MediaTypeType.UNCONSTRAINED);
        MediaType read = any.read("TEXT/html; Charset=UTF-8");
        assertEquals("text/html;charset=utf-8", read.toString());
        MediaType json = UNCONSTRAINED.read("application/json");
        assertSame(HeldMediaTypes.COMMON.of("application/json", 0, 16, 11, 16), json);
        assertSame(MediaType.class, any.naturalType());
    }

    @Test
    void theNaturalWriteIsTheCanonicalText() {
        StringBuilder sink = new StringBuilder("t=");
        atom(MediaTypeType.UNCONSTRAINED).write(sink, value("Text/HTML; b=\"x y\"; A=1"));
        assertEquals("t=text/html;a=1;b=\"x y\"", sink.toString());
    }

    @Test
    void aMediaTypePositionBindsTheNaturalReadAndWrite() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, MediaType.class);
        assertEquals(MethodType.methodType(MediaType.class, CharSequence.class), read.type());
        assertEquals(value("text/plain"), (MediaType) read.invokeExact((CharSequence) "Text/Plain"));
        MethodHandle write = UNCONSTRAINED.bindWriterTo(MediaType.class);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, MediaType.class), write.type());
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, value("Text/Plain"));
        assertEquals("text/plain", sink.toString());
    }

    @Test
    void anObjectPositionBindsTheNaturalReadAndWrite() throws Throwable {
        RuntimeAtom<MediaTypeType, MediaType> media = UNCONSTRAINED;
        assertEquals(value("text/plain"),
                (Object) TextReads.bind(media, Object.class).invokeExact((CharSequence) "text/plain"));
        StringBuilder sink = new StringBuilder();
        media.bindWriterTo(Object.class).invokeExact(sink, (Object) value("text/plain"));
        assertEquals("text/plain", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        RuntimeAtom<MediaTypeType, MediaType> media = atom(MediaTypeType.UNCONSTRAINED);
        MethodHandle read = TextReads.bind(media, String.class);
        MethodHandle write = media.bindWriterTo(String.class);
        assertEquals(MethodType.methodType(String.class, CharSequence.class), read.type());
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, String.class), write.type());
        for (String text : List.of("text/plain", "Text/Plain", "text/html; Charset=UTF-8", "a/b;x=\"q\"")) {
            String held = (String) read.invokeExact((CharSequence) text);
            assertEquals(text, held);
            StringBuilder sink = new StringBuilder();
            write.invokeExact(sink, held);
            assertEquals(text, sink.toString());
        }
        assertThrows(AtomParseException.class,
                () -> { String unused = (String) read.invokeExact((CharSequence) "texthtml"); });
        StringBuilder sink = new StringBuilder("t=");
        assertThrows(AtomParseException.class, () -> { write.invokeExact(sink, "texthtml"); });
        assertEquals("t=", sink.toString());
    }

    @Test
    void aRefusedTextIsRefusedAlikeOnReadOnTheBoundReadAndOnTheTextWrite() throws Throwable {
        MediaTypeType none = MediaTypeType.UNCONSTRAINED;
        List<Object[]> cases = List.of(new Object[] {none, "texthtml"}, new Object[] {none, "text/*"},
                new Object[] {none, "text/hétml"}, new Object[] {none, "text/html;a=1;A=2"},
                new Object[] {BARE, "text/plain;charset=utf-8"}, new Object[] {TYPES, "Image/PNG"},
                new Object[] {SUFFIXES, "Application/LD+YAML"}, new Object[] {none, "a/" + "b".repeat(1_100)});
        for (Object[] c : cases) {
            MediaTypeType definition = (MediaTypeType) c[0];
            String text = (String) c[1];
            RuntimeAtom<MediaTypeType, MediaType> media = atom(definition);
            RuntimeException refused = assertThrows(RuntimeException.class, () -> media.read(text), text);
            MethodHandle read = TextReads.bind(media, MediaType.class);
            assertSameRefusal(refused, assertThrows(RuntimeException.class,
                    () -> { MediaType unused = (MediaType) read.invokeExact((CharSequence) text); }));
            MethodHandle write = media.bindWriterTo(String.class);
            StringBuilder sink = new StringBuilder();
            assertSameRefusal(refused, assertThrows(RuntimeException.class,
                    () -> { write.invokeExact(sink, text); }));
            assertEquals(0, sink.length());
        }
        assertThrows(LimitExceededException.class, () -> UNCONSTRAINED.read(
                "a/" + "b".repeat(1_100)));
    }

    @Test
    void aSliceInTheMiddleOfALongerTextReadsAsThatTextAlone() {
        assertSame(UNCONSTRAINED.read("application/json"), UNCONSTRAINED.read("t=application/json;", 2, 18));
        List<Object[]> cases = List.of(new Object[] {MediaTypeType.UNCONSTRAINED, "texthtml"},
                new Object[] {MediaTypeType.UNCONSTRAINED, "text/h\u00e9tml"}, new Object[] {TYPES, "Image/PNG"},
                new Object[] {SUFFIXES, "Application/LD+YAML"});
        for (Object[] c : cases) {
            RuntimeAtom<MediaTypeType, MediaType> media = atom((MediaTypeType) c[0]);
            String text = (String) c[1];
            assertSameRefusal(assertThrows(RuntimeException.class, () -> media.read(text)),
                    assertThrows(RuntimeException.class, () -> media.read("t=" + text + ";", 2, 2 + text.length())));
        }
    }

    @Test
    void aFacetIsRefusedOnWriteAndValidateInTheWordsOfAReadOfTheCanonicalText() throws Throwable {
        List<Object[]> cases = List.of(new Object[] {BARE, "Text/Plain; Charset=UTF-8"},
                new Object[] {TYPES, "Image/PNG"}, new Object[] {SUFFIXES, "Application/LD+YAML"});
        for (Object[] c : cases) {
            MediaTypeType definition = (MediaTypeType) c[0];
            MediaType value = value((String) c[1]);
            RuntimeAtom<MediaTypeType, MediaType> media = atom(definition);
            RuntimeException read = assertThrows(RuntimeException.class, () -> media.read(value.toString()));
            assertSameRefusal(read, assertThrows(AtomValidationException.class, () -> media.validate(value)));
            assertFalse(media.contains(value));
            MethodHandle write = media.bindWriterTo(MediaType.class);
            StringBuilder sink = new StringBuilder("t=");
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> { write.invokeExact(sink, value); }));
            assertEquals("t=", sink.toString());
        }
        assertTrue(atom(TYPES).contains(value("TEXT/plain; a=b")));
        assertTrue(UNCONSTRAINED.contains(value("text/plain")));
    }

    /**
     * {@code MediaTypeType}'s coherence refuses each at schema load, so an atom is never built from one; an empty list,
     * which admits nothing there and every media type to the library, is refused rather than passed on to widen.
     */
    @Test
    void aFacetNoMediaTypeMeetsIsAnInvariantBroken() {
        assertThrows(IllegalStateException.class, () -> atom(facets(true, List.of(), null)));
        assertThrows(IllegalStateException.class, () -> atom(facets(true, null, List.of("a+b"))));
        for (MediaTypeType incoherent : List.of(facets(false, List.of(), null), facets(false, null, List.of()),
                facets(false, List.of("*"), null), facets(false, null, List.of("-json")),
                facets(false, null, List.of("json;")), facets(false, null, List.of("ld+json")))) {
            assertThrows(IllegalStateException.class, () -> atom(incoherent), incoherent::toString);
        }
    }

    @Test
    void theAtomHoldsTheDefinitionItWasBuiltFrom() {
        MediaTypeType json = facets(false, List.of("application"), List.of("json"));
        assertEquals(json, atom(json).definition());
    }

    @Test
    void twoSpellingsOfOneMediaTypeAreOneValue() {
        RuntimeAtom<MediaTypeType, MediaType> media = atom(MediaTypeType.UNCONSTRAINED);
        assertEquals(media.identity(media.read("Text/HTML; Charset=UTF-8")),
                media.identity(media.read("text/html;charset=\"utf-8\"")));
        assertEquals(media.identity(media.read("Text/HTML")), media.identity(media.read("text/html")));
        assertNotEquals(media.identity(media.read("text/html")), media.identity(media.read("text/html;level=1")));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        RuntimeAtom<MediaTypeType, MediaType> media = UNCONSTRAINED;
        assertEquals(Set.of(MediaType.class, String.class), media.readTypes());
        assertEquals(Set.of(MediaType.class, String.class), media.writeTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(media, Integer.class));
        assertThrows(AtomBindException.class, () -> media.bindWriterTo(byte[].class));
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(media, Integer.class)).getMessage();
        assertTrue(refusal.contains("io.ltr8.http.MediaType") && refusal.contains("java.lang.String"), refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        RuntimeAtom<MediaTypeType, MediaType> media = UNCONSTRAINED;
        assertEquals(AtomCarriage.STRING, media.carriage());
    }

    @Test
    void theNamedAtomCarriesTheRegistrationAndTheLibrarysConstantDoesNot() throws Throwable {
        RuntimeAtom<?, ?> named = ESSENCES.atoms().constructors().instance("media_type");
        assertSame(MediaTypeAtom.class, named.getClass());
        assertSame(MediaTypeType.UNCONSTRAINED, named.definition());
        assertEquals(Set.of(MediaType.class, String.class, Essence.class), named.readTypes());
        assertEquals(Set.of(MediaType.class, String.class, Essence.class), named.writeTypes());
        Essence essence = (Essence) TextReads.bind(named, Essence.class).invokeExact((CharSequence) "Text/Plain");
        assertEquals(value("text/plain"), essence.mediaType());
        StringBuilder sink = new StringBuilder();
        named.bindWriterTo(Essence.class).invokeExact(sink, essence);
        assertEquals("text/plain", sink.toString());
        RuntimeAtom<?, ?> constant = TsonHttp.LIBRARY.atoms().constructors().instance("media_type");
        assertSame(MediaTypeType.UNCONSTRAINED, constant.definition());
        assertEquals(Set.of(MediaType.class, String.class), constant.readTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(constant, Essence.class));
        assertThrows(AtomBindException.class, () -> constant.bindWriterTo(Essence.class));
    }
}
