package io.ltr8.tson.jsonpointer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.jsonpointer.JsonPointer;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.jsonpointer.JsonPointerTypeConstructor.JsonPointerAtom;
import io.ltr8.tson.jsonpointer.schema.JsonPointerType;
import io.ltr8.tson.jsonpointer.schema.JsonPointerType.Form;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class JsonPointerTypeConstructorTest {

    /** {@code json_pointer}, the library's named atom. */
    private static final JsonPointerAtom TEXT =
            (JsonPointerAtom) TsonJsonPointer.LIBRARY.atoms().constructors().instance("json_pointer");

    private static final JsonPointerAtom FRAGMENT = atom(Form.FRAGMENT, null, null);

    private static final String BEFORE = "<a=";
    private static final String AFTER = ">,";

    /** A caller's own value class, read through the atom's format. */
    record Depth(int tokens) {
    }

    private static JsonPointerAtom atom(Form form, Long min, Long max) {
        return (JsonPointerAtom) TsonJsonPointer.LIBRARY.atoms().constructors().construct(new JsonPointerType(
                JsonPointerType.SPEC, form, Optional.ofNullable(min), Optional.ofNullable(max)));
    }

    private static String written(RuntimeAtom<JsonPointerType, JsonPointer> atom, JsonPointer pointer) {
        StringBuilder sink = new StringBuilder();
        atom.write(sink, pointer);
        return sink.toString();
    }

    private static void assertSameRefusal(RuntimeException expected, RuntimeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        if (expected instanceof AtomTypeException typed) {
            assertEquals(typed.expected(), ((AtomTypeException) actual).expected());
        }
    }

    @Test
    void jsonPointerIsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(JsonPointerAtom.class, TEXT.getClass());
        assertSame(JsonPointerType.UNCONSTRAINED, TEXT.definition());
        assertSame(JsonPointerType.class, JsonPointerTypeConstructor.builder().build().definitionClass());
        assertSame(JsonPointer.class, TEXT.naturalType());
        assertEquals(AtomCarriage.STRING, TEXT.carriage());
    }

    @Test
    void theTextFormReadsTheTokensWithTheirEscapes() {
        assertEquals(JsonPointer.of("a/b", "~"), TEXT.read("/a~1b/~0"));
        assertEquals(JsonPointer.of("~1"), TEXT.read("/~01"));
        assertEquals(JsonPointer.of("a b", "\u00E9", "%61"), TEXT.read("/a b/\u00E9/%61"));
        assertEquals(JsonPointer.EMPTY, TEXT.read(""));
        assertEquals(JsonPointer.of(""), TEXT.read("/"));
        assertEquals(JsonPointer.of("", ""), TEXT.read("//"));
    }

    @Test
    void theFragmentFormPercentDecodesInEitherCaseAndWhereNoEncodingIsNeeded() {
        assertEquals(JsonPointer.of("a/b", "~"), FRAGMENT.read("/a~1b/~0"));
        assertEquals(JsonPointer.of("a"), FRAGMENT.read("/%61"));
        assertEquals(JsonPointer.of("~"), FRAGMENT.read("/%7E0"));
        assertEquals(JsonPointer.of("~"), FRAGMENT.read("/%7e%30"));
        assertEquals(JsonPointer.of("\u00E9"), FRAGMENT.read("/%C3%A9"));
        assertEquals(JsonPointer.of("\u00E9"), FRAGMENT.read("/%c3%a9"));
        assertEquals(JsonPointer.of("a b"), FRAGMENT.read("/a%20b"));
        assertEquals(JsonPointer.of("a"), FRAGMENT.read("%2Fa"));
        assertEquals(JsonPointer.EMPTY, FRAGMENT.read(""));
    }

    @Test
    void theTextFormWritesThePointersOneText() {
        assertEquals("/a~1b/~0", written(TEXT, JsonPointer.of("a/b", "~")));
        assertEquals("/a b/\u00E9", written(TEXT, JsonPointer.of("a b", "\u00E9")));
        assertEquals("", written(TEXT, JsonPointer.EMPTY));
        assertEquals("/", written(TEXT, JsonPointer.of("")));
        StringBuilder sink = new StringBuilder("p=");
        TEXT.write(sink, TEXT.read("/~01"));
        assertEquals("p=/~01", sink.toString());
    }

    @Test
    void theFragmentFormWritesTheFewestEncodingsInUpperCase() {
        assertEquals("/a%20b/%C3%A9/~0~1", written(FRAGMENT, JsonPointer.of("a b", "\u00E9", "~/")));
        assertEquals("/a", written(FRAGMENT, FRAGMENT.read("/%61")));
        assertEquals("/~0", written(FRAGMENT, FRAGMENT.read("/%7e%30")));
        assertEquals("", written(FRAGMENT, JsonPointer.EMPTY));
    }

    /** The forms are two languages: each admits a text the other refuses. */
    @Test
    void eachFormRefusesATextTheOtherReads() {
        for (String text : List.of("/a b", "/\u00E9", "/a#")) {
            TEXT.read(text);
            assertThrows(AtomParseException.class, () -> FRAGMENT.read(text), text);
        }
        assertEquals(JsonPointer.of("a"), FRAGMENT.read("%2Fa"));
        assertThrows(AtomParseException.class, () -> TEXT.read("%2Fa"));
        assertEquals(JsonPointer.of("%61"), TEXT.read("/%61"));
        assertEquals(JsonPointer.of("a"), FRAGMENT.read("/%61"));
    }

    /** {@code JsonPointer} is equal by its tokens, so every spelling of one pointer in a form is one value. */
    @Test
    void twoSpellingsOfOnePointerAreOneValue() {
        assertEquals(FRAGMENT.identity(FRAGMENT.read("/a")), FRAGMENT.identity(FRAGMENT.read("/%61")));
        assertEquals(FRAGMENT.identity(FRAGMENT.read("/~0")), FRAGMENT.identity(FRAGMENT.read("/%7e%30")));
        assertEquals(FRAGMENT.identity(FRAGMENT.read("/a/b")), FRAGMENT.identity(FRAGMENT.read("/a%2Fb")));
        assertNotEquals(TEXT.identity(TEXT.read("/a")), TEXT.identity(TEXT.read("/%61")));
        assertNotEquals(TEXT.identity(TEXT.read("/a~1b")), TEXT.identity(TEXT.read("/a/b")));
        assertNotEquals(TEXT.identity(TEXT.read("")), TEXT.identity(TEXT.read("/")));
    }

    @Test
    void aPointerPositionBindsTheNaturalReadAndWrite() throws Throwable {
        MethodHandle read = TextReads.bind(TEXT, JsonPointer.class);
        assertEquals(MethodType.methodType(JsonPointer.class, CharSequence.class), read.type());
        assertEquals(JsonPointer.of("a/b"), (JsonPointer) read.invokeExact((CharSequence) "/a~1b"));
        MethodHandle write = TEXT.bindWriterTo(JsonPointer.class);
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, JsonPointer.of("a/b"));
        assertEquals("/a~1b", sink.toString());
        assertEquals(JsonPointer.of("a/b"), (Object) TextReads.bind(TEXT, Object.class).invokeExact((CharSequence) "/a~1b"));
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        for (JsonPointerAtom atom : List.of(TEXT, FRAGMENT)) {
            MethodHandle read = TextReads.bind(atom, String.class);
            MethodHandle write = atom.bindWriterTo(String.class);
            for (String text : List.of("", "/", "/a~1b/~0", "/~01")) {
                String held = (String) read.invokeExact((CharSequence) text);
                assertEquals(text, held);
                StringBuilder sink = new StringBuilder();
                write.invokeExact(sink, held);
                assertEquals(text, sink.toString());
            }
        }
        MethodHandle read = TextReads.bind(FRAGMENT, String.class);
        assertEquals("/%7e%30", (String) read.invokeExact((CharSequence) "/%7e%30"));
        MethodHandle write = FRAGMENT.bindWriterTo(String.class);
        StringBuilder sink = new StringBuilder("p=");
        assertThrows(AtomParseException.class, () -> { write.invokeExact(sink, "/a b"); });
        assertEquals("p=", sink.toString());
        assertThrows(AtomParseException.class,
                () -> { String unused = (String) TextReads.bind(TEXT, String.class).invokeExact((CharSequence) "a"); });
    }

    @Test
    void aMalformedTextIsRefusedInTheFamilysOwnWordsOnEveryReadAndOnTheTextWrite() throws Throwable {
        AtomParseException refused = assertThrows(AtomParseException.class, () -> TEXT.read("/a~2"));
        assertEquals("\"/a~2\" is not a JSON Pointer (RFC 6901 §3): it has a '~' at index 2 not followed by '0' or "
                + "'1': a '~' in a token is written '~0' and a '/' '~1'", refused.getMessage());
        assertEquals("a JSON Pointer", refused.expected());
        MethodHandle read = TextReads.bind(TEXT, JsonPointer.class);
        assertSameRefusal(refused, assertThrows(AtomParseException.class,
                () -> { JsonPointer unused = (JsonPointer) read.invokeExact((CharSequence) "/a~2"); }));
        MethodHandle write = TEXT.bindWriterTo(String.class);
        assertSameRefusal(refused, assertThrows(AtomParseException.class,
                () -> { write.invokeExact(new StringBuilder(), "/a~2"); }));
    }

    @Test
    void eachReasonIsWorded() {
        assertEquals("\"a\" is not a JSON Pointer (RFC 6901 §3): it has 'a' at index 0 where '/' is due: a pointer "
                + "is empty or begins with '/'", assertThrows(AtomParseException.class, () -> TEXT.read("a"))
                .getMessage());
        assertTrue(assertThrows(AtomParseException.class, () -> TEXT.read("/\uD800")).getMessage()
                .endsWith("it has a surrogate at index 1 that is not half of a pair"));
        AtomParseException character = assertThrows(AtomParseException.class, () -> FRAGMENT.read("/a b"));
        assertEquals("\"/a b\" is not a JSON Pointer's URI fragment (RFC 6901 §6): it has U+0020 at index 2, which "
                + "a URI fragment does not admit: write it percent-encoded", character.getMessage());
        assertEquals("a JSON Pointer's URI fragment", character.expected());
        assertTrue(assertThrows(AtomParseException.class, () -> FRAGMENT.read("#/a")).getMessage()
                .endsWith("it has '#' at index 0: a fragment is written without the '#' before it"));
        assertTrue(assertThrows(AtomParseException.class, () -> FRAGMENT.read("/a#")).getMessage()
                .endsWith("it has '#' at index 2, which a URI fragment does not admit: write it percent-encoded"));
        assertTrue(assertThrows(AtomParseException.class, () -> FRAGMENT.read("/%G1")).getMessage()
                .endsWith("it has '%' at index 1 without two hexadecimal digits after it"));
        assertTrue(assertThrows(AtomParseException.class, () -> FRAGMENT.read("/%C3")).getMessage()
                .endsWith("it has a percent-encoded octet at index 1 that is not part of well-formed UTF-8"));
        assertTrue(assertThrows(AtomParseException.class, () -> FRAGMENT.read("/%7E2")).getMessage()
                .endsWith("it has a '~' at index 1 not followed by '0' or '1': a '~' in a token is written '~0' and "
                        + "a '/' '~1'"));
    }

    /** Each refusal the format can give, with the index the hub reports for the text alone. */
    static Stream<Arguments> refused() {
        return Stream.of(
                Arguments.of(Form.TEXT, "a", "index 0"),
                Arguments.of(Form.TEXT, "x/a", "index 0"),
                Arguments.of(Form.TEXT, "/a~", "index 2"),
                Arguments.of(Form.TEXT, "/a~2", "index 2"),
                Arguments.of(Form.TEXT, "/a\uD800", "index 2"),
                Arguments.of(Form.TEXT, "/\uDC00b", "index 1"),
                Arguments.of(Form.FRAGMENT, "a", "index 0"),
                Arguments.of(Form.FRAGMENT, "#/a", "index 0"),
                Arguments.of(Form.FRAGMENT, "/a b", "index 2"),
                Arguments.of(Form.FRAGMENT, "/\u00E9", "index 1"),
                Arguments.of(Form.FRAGMENT, "/%G1", "index 1"),
                Arguments.of(Form.FRAGMENT, "/a%2", "index 2"),
                Arguments.of(Form.FRAGMENT, "/%C3", "index 1"),
                Arguments.of(Form.FRAGMENT, "/a%FF", "index 2"),
                Arguments.of(Form.FRAGMENT, "/%C3%28", "index 1"),
                Arguments.of(Form.FRAGMENT, "/%ED%A0%80", "index 1"),
                Arguments.of(Form.FRAGMENT, "/%7E2", "index 1"),
                Arguments.of(Form.FRAGMENT, "/a~", "index 2"));
    }

    /** The index is the token's own, never the larger text's, so a slice is refused as its text alone. */
    @ParameterizedTest(name = "[{index}] {0} {1}")
    @MethodSource("refused")
    void aSliceIsRefusedAsItsTextAlone(Form form, String text, String index) {
        JsonPointerAtom atom = form == Form.TEXT ? TEXT : FRAGMENT;
        AtomParseException alone = assertThrows(AtomParseException.class, () -> atom.read(text));
        assertTrue(alone.getMessage().contains(" at " + index), alone.getMessage());
        String padded = BEFORE + text + AFTER;
        assertSameRefusal(alone, assertThrows(AtomParseException.class,
                () -> atom.read(padded, BEFORE.length(), BEFORE.length() + text.length())));
        assertSameRefusal(alone, assertThrows(AtomParseException.class,
                () -> atom.bindReaderTo(String.class).invoke((CharSequence) padded, BEFORE.length(),
                        BEFORE.length() + text.length())));
    }

    /** A length refusal names no index, and a slice is held to its own length. */
    @Test
    void aLengthIsRefusedFromASliceAsItsTextAlone() {
        JsonPointerAtom bounded = atom(Form.TEXT, 3L, 5L);
        for (String text : List.of("/a", "/abcde")) {
            AtomValidationException alone = assertThrows(AtomValidationException.class, () -> bounded.read(text));
            String padded = BEFORE + text + AFTER;
            assertSameRefusal(alone, assertThrows(AtomValidationException.class,
                    () -> bounded.read(padded, BEFORE.length(), BEFORE.length() + text.length())));
        }
        String longest = "/" + "a".repeat(1_024);
        LimitExceededException alone = assertThrows(LimitExceededException.class, () -> TEXT.read(longest));
        String padded = BEFORE + longest + AFTER;
        assertSameRefusal(alone, assertThrows(LimitExceededException.class,
                () -> TEXT.read(padded, BEFORE.length(), BEFORE.length() + longest.length())));
        assertEquals(JsonPointer.of("a".repeat(1_023)), TEXT.read(padded, BEFORE.length(), padded.length() - 3));
    }

    static Stream<Arguments> accepted() {
        return Stream.of(Arguments.of(Form.TEXT, ""), Arguments.of(Form.TEXT, "/a~1b/~0"),
                Arguments.of(Form.TEXT, "/\u00E9/a b"), Arguments.of(Form.FRAGMENT, "/%7e%30/%C3%A9"),
                Arguments.of(Form.FRAGMENT, "%2Fa"), Arguments.of(Form.FRAGMENT, ""));
    }

    @ParameterizedTest(name = "[{index}] {0} {1}")
    @MethodSource("accepted")
    void aSliceReadsAsItsTextAlone(Form form, String text) throws Throwable {
        JsonPointerAtom atom = form == Form.TEXT ? TEXT : FRAGMENT;
        String padded = BEFORE + text + AFTER;
        int begin = BEFORE.length();
        int end = begin + text.length();
        assertEquals(atom.read(text), atom.read(padded, begin, end));
        assertEquals(text, (String) atom.bindReaderTo(String.class).invokeExact((CharSequence) padded, begin, end));
    }

    @Test
    void theLengthFacetsCountCodePointsAsWritten() {
        JsonPointerAtom bounded = atom(Form.TEXT, 3L, 5L);
        assertEquals(JsonPointer.of("~"), bounded.read("/~0"));
        assertEquals(JsonPointer.of("\uD83D\uDE00\uD83D\uDE00"), bounded.read("/\uD83D\uDE00\uD83D\uDE00"));
        AtomValidationException shorter = assertThrows(AtomValidationException.class, () -> bounded.read("/a"));
        assertEquals("\"/a\" is 2 code points long, less than the minimum 3", shorter.getMessage());
        assertEquals("at least 3 code points", shorter.expected());
        AtomValidationException longer = assertThrows(AtomValidationException.class, () -> bounded.read("/abcde"));
        assertEquals("\"/abcde\" is 6 code points long, more than the maximum 5", longer.getMessage());
        assertEquals("at most 5 code points", longer.expected());
        JsonPointerAtom fragment = atom(Form.FRAGMENT, null, 7L);
        assertEquals(JsonPointer.of("\u00E9"), fragment.read("/%C3%A9"));
        assertThrows(AtomValidationException.class, () -> fragment.read("/%C3%A9a"));
    }

    @Test
    void aWriteIsHeldToTheLengthFacetsAndLeavesTheSinkAsItWas() {
        JsonPointerAtom bounded = atom(Form.TEXT, 3L, 5L);
        StringBuilder sink = new StringBuilder("p=");
        AtomValidationException longer = assertThrows(AtomValidationException.class,
                () -> bounded.write(sink, JsonPointer.of("abcde")));
        assertEquals("the value written is 6 code points long, more than the maximum 5", longer.getMessage());
        assertEquals("p=", sink.toString());
        assertThrows(AtomValidationException.class, () -> bounded.write(sink, JsonPointer.of("a")));
        assertEquals("p=", sink.toString());
        assertFalse(bounded.contains(JsonPointer.of("a")));
        assertTrue(bounded.contains(JsonPointer.of("ab")));
        assertSameRefusal(longer, assertThrows(AtomValidationException.class,
                () -> bounded.validate(JsonPointer.of("abcde"))));
    }

    /**
     * Where no {@code max_length} is given the bound is the library's, a §9.1 refusal and no verdict, on a read and a
     * write alike; a facet's is a verdict.
     */
    @Test
    void theFormsDefaultMaximumIsALimitAndAFacetsAVerdict() {
        String longest = "/" + "a".repeat(1_023);
        assertEquals(1, TEXT.read(longest).size());
        LimitExceededException limit = assertThrows(LimitExceededException.class, () -> TEXT.read(longest + "a"));
        assertTrue(limit.getMessage().contains("a json_pointer longer than this processor reads (1024 code points)"),
                limit.getMessage());
        assertThrows(LimitExceededException.class, () -> TEXT.write(new StringBuilder(), JsonPointer.of("a".repeat(1_024))));
        assertEquals(1, FRAGMENT.read("/" + "a".repeat(8_191)).size());
        assertThrows(LimitExceededException.class, () -> FRAGMENT.read("/" + "a".repeat(8_192)));
        JsonPointerAtom raised = atom(Form.TEXT, null, 8_192L);
        assertEquals(1, raised.read(longest + "a").size());
        assertThrows(AtomValidationException.class, () -> raised.read("/" + "a".repeat(8_192)));
    }

    /**
     * A fragment's length is of its text as written, and the write's spelling is the shortest, so a pointer read under
     * a {@code min_length} is not always one written under it ({@code ltr8-jsonpointer}'s rule).
     */
    @Test
    void aFragmentReadUnderAMinimumMayBeWrittenShorterThanIt() {
        JsonPointerAtom atLeastFour = atom(Form.FRAGMENT, 4L, null);
        JsonPointer read = atLeastFour.read("/%61");
        assertEquals(JsonPointer.of("a"), read);
        assertThrows(AtomValidationException.class, () -> atLeastFour.write(new StringBuilder(), read));
        assertFalse(atLeastFour.contains(read));
    }

    /** {@code JsonPointerType}'s coherence refuses each at schema load, so an atom is never built from one. */
    @Test
    void aBoundTheFormatRefusesIsAnInvariantBroken() {
        assertThrows(IllegalStateException.class, () -> atom(Form.TEXT, -1L, null));
        assertThrows(IllegalStateException.class, () -> atom(Form.TEXT, 5L, 4L));
        assertThrows(IllegalStateException.class, () -> atom(Form.TEXT, null, 8_193L));
        assertThrows(IllegalStateException.class, () -> atom(Form.TEXT, 1_025L, null));
        assertThrows(IllegalStateException.class, () -> atom(Form.FRAGMENT, null, 65_537L));
        atom(Form.FRAGMENT, null, 65_536L);
        atom(Form.FRAGMENT, 8_192L, null);
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        assertEquals(Set.of(JsonPointer.class, String.class), TEXT.readTypes());
        assertEquals(Set.of(JsonPointer.class, String.class), TEXT.writeTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(TEXT, Integer.class));
        assertThrows(AtomBindException.class, () -> TEXT.bindWriterTo(byte[].class));
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(TEXT, List.class)).getMessage();
        assertTrue(refusal.contains("io.ltr8.jsonpointer.JsonPointer") && refusal.contains("java.lang.String"),
                refusal);
    }

    @Test
    void theNamedAtomCarriesARegistrationAndTheLibrarysConstantDoesNot() throws Throwable {
        TsonLibrary.Builder library = TsonJsonPointer.builder();
        library.constructor(JsonPointerTypeConstructor.class)
                .reads(Depth.class, (atom, text, begin, end) -> new Depth(atom.format().readJsonPointer(text, begin,
                        end).size()));
        RuntimeAtom<?, ?> named = library.build().atoms().constructors().instance("json_pointer");
        assertEquals(Set.of(JsonPointer.class, String.class, Depth.class), named.readTypes());
        assertEquals(new Depth(2), (Depth) TextReads.bind(named, Depth.class).invokeExact((CharSequence) "/a/b"));
        assertThrows(AtomBindException.class, () -> TextReads.bind(TEXT, Depth.class));
    }
}
