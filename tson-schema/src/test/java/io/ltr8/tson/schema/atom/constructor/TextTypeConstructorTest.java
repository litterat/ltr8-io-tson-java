package io.ltr8.tson.schema.atom.constructor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.TextReads;
import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.constructor.TextTypeConstructor.TextAtom;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.Normalization;
import java.lang.invoke.MethodHandle;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TextTypeConstructorTest {

    private static final AtomVocabulary VOCABULARY = AtomVocabulary.of(List.of(TsonKernel.LIBRARY.atoms()));

    /** The decomposed spelling of {@code é}: {@code e} and a combining acute. */
    private static final String DECOMPOSED = "caf" + "e\u0301";

    /** {@code text => !unicode.text_type {}}, as the kernel names it. */
    private static final RuntimeAtom<?, ?> NAMED = VOCABULARY.instance(TsonKernel.TEXT).orElseThrow();

    /** A caller's own value class, read and written through the atom. */
    record Word(String text) {
    }

    /** The kernel, its text constructor registering a {@link Word} both ways. */
    private static final TsonLibrary WORDS = words();

    private static TsonLibrary words() {
        TsonLibrary.Builder kernel = TsonKernel.builder();
        kernel.constructor(TextTypeConstructor.class)
                .reads(Word.class, (atom, text, begin, end) -> new Word(atom.read(text.subSequence(begin, end))))
                .writes(Word.class, (atom, sink, word) -> atom.write(sink, word.text()));
        return kernel.build();
    }

    @SuppressWarnings("unchecked") // the family's atom reads and writes a String
    private static RuntimeAtom<TextType, String> text(TextType definition) {
        return (RuntimeAtom<TextType, String>) VOCABULARY.constructor(TextType.class).orElseThrow()
                .construct(definition);
    }

    @SuppressWarnings("unchecked") // the kernel names text's atom
    private static RuntimeAtom<TextType, String> named() {
        return (RuntimeAtom<TextType, String>) NAMED;
    }

    private static TextType maxLength(long max) {
        return new TextType(Optional.empty(), Optional.of(max), Optional.empty(), Optional.empty());
    }

    private static TextType minLength(long min) {
        return new TextType(Optional.of(min), Optional.empty(), Optional.empty(), Optional.empty());
    }

    private static TextType exactLength(long length) {
        return new TextType(Optional.empty(), Optional.empty(), Optional.of(length), Optional.empty());
    }

    private static TextType pattern(String pattern) {
        return new TextType(Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(pattern));
    }

    @Test
    void textIsFoundByNameAndReadIntoAString() throws Throwable {
        assertSame(TsonKernel.LIBRARY.atoms().constructors().instance(TsonKernel.TEXT), NAMED);
        assertSame(TextType.UNCONSTRAINED, NAMED.definition());
        MethodHandle read = TextReads.bind(NAMED, String.class);
        assertEquals("plain", (String) read.invokeExact((CharSequence) "plain"));
        assertEquals("plain", (CharSequence) TextReads.bind(NAMED, CharSequence.class).invokeExact((CharSequence) "plain"));
        assertThrows(AtomBindException.class, () -> TextReads.bind(NAMED, int.class));
    }

    @Test
    void unconstrainedTextReadsAnyText() {
        assertEquals("hello", named().read("hello"));
        assertEquals("", named().read(""));
        assertEquals("Content-Type", named().read("Content-Type"), "no form keeps the text as written");
    }

    @Test
    void eachLengthFacetRefusesTheTextItExcludes() {
        assertEquals("hello", text(exactLength(5)).read("hello"));
        assertThrows(AtomValidationException.class, () -> text(exactLength(5)).read("hi"));
        assertEquals("abc", text(minLength(3)).read("abc"));
        assertThrows(AtomValidationException.class, () -> text(minLength(3)).read("ab"));
        assertEquals("abc", text(maxLength(3)).read("abc"));
        assertThrows(AtomValidationException.class, () -> text(maxLength(3)).read("abcd"));
    }

    /** A length counts code points: a character outside the Basic Multilingual Plane is one, not two UTF-16 units. */
    @Test
    void aLengthCountsCodePoints() {
        String grin = "\uD83D\uDE00";
        assertEquals(grin, text(maxLength(1)).read(grin));
        assertThrows(AtomValidationException.class, () -> text(maxLength(1)).read("a" + grin));
        assertEquals("a" + grin, text(exactLength(2)).read("a" + grin));
        assertThrows(AtomValidationException.class, () -> text(minLength(2)).read(grin));
    }

    /** The pattern is matched through {@code ltr8-iregex}, so a category class has I-Regexp's {@code \p} meaning. */
    @Test
    void aPatternRefusesTheTextItDoesNotMatch() {
        assertEquals("abc", text(pattern("[a-z]+")).read("abc"));
        assertThrows(AtomValidationException.class, () -> text(pattern("[a-z]+")).read("ABC"));
        assertEquals("2026", text(pattern("\\p{Nd}+")).read("2026"));
        assertThrows(AtomValidationException.class, () -> text(pattern("\\p{Nd}+")).read("12a"));
    }

    @Test
    void aRefusedTextIsQuotedAsTheSubjectOfItsFacet() {
        String message = assertThrows(AtomValidationException.class, () -> text(maxLength(1)).read("a\u0007"))
                .getMessage();
        assertTrue(message.startsWith("\"a\\u0007\" is 2 characters"), message);
    }

    @Test
    void aWriteRoundTripsARead() {
        StringBuilder sink = new StringBuilder();
        named().write(sink, named().read("hello"));
        assertEquals("hello", sink.toString());
    }

    @Test
    void theFactsAreTheKernels() {
        RuntimeAtom<TextType, String> text = named();
        assertSame(String.class, text.naturalType());
        assertEquals(Set.of(String.class), text.readTypes());
        assertEquals(Set.of(String.class), text.writeTypes());
        assertEquals(AtomCarriage.STRING, text.carriage());
    }

    @Test
    void aMaximumLengthCountsAValuesCodePoints() {
        String face = "a\uD83D\uDE00b";
        assertEquals(4, face.length());
        assertTrue(text(maxLength(3)).contains(face));
        assertFalse(text(maxLength(2)).contains(face));
    }

    /** An unconverted family's slice read is its whole-text read of the slice, so the two cannot disagree. */
    @Test
    void theSliceReadOfTheMiddleOfATextIsTheReadOfThatText() {
        RuntimeAtom<TextType, String> folded = text(new TextType(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Normalization.NFC));
        String written = "[" + DECOMPOSED + "]";
        assertEquals(folded.read(DECOMPOSED), folded.read(written, 1, written.length() - 1));
        assertEquals("caf\u00e9", folded.read(written, 1, written.length() - 1));
        assertThrows(AtomValidationException.class, () -> text(maxLength(3)).read(written, 1, written.length() - 1));
    }

    @Test
    void membershipRefusesWhatTheFacetsExcludeWithTheDiagnosticOfARead() {
        RuntimeAtom<TextType, String> short3 = text(maxLength(3));
        AtomValidationException value = assertThrows(AtomValidationException.class, () -> short3.validate("abcd"));
        AtomValidationException read = assertThrows(AtomValidationException.class, () -> short3.read("abcd"));
        assertEquals(read.getMessage(), value.getMessage());
        assertEquals(read.expected(), value.expected());
    }

    @Test
    void aValueNotInTheTypesFormIsNoMemberThoughItsTextReads() {
        TextType nfc = new TextType(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Normalization.NFC);
        RuntimeAtom<TextType, String> folded = text(nfc);
        assertEquals("caf\u00e9", folded.read(DECOMPOSED));
        assertFalse(folded.contains(DECOMPOSED));
        assertTrue(folded.contains("caf\u00e9"));
        assertEquals("text in NFC", assertThrows(AtomValidationException.class, () -> folded.validate(DECOMPOSED))
                .expected());
    }

    @Test
    void twoSpellingsEqualUnderNfcAreOneValueWhateverTheForm() {
        RuntimeAtom<TextType, String> text = named();
        assertEquals(DECOMPOSED, text.read(DECOMPOSED));
        assertEquals(text.identity(DECOMPOSED), text.identity("caf\u00e9"));
        assertNotEquals(text.identity("Cafe"), text.identity("cafe"));
    }

    @Test
    void theWriteIsTheValueAsItIs() {
        StringBuilder sink = new StringBuilder();
        text(maxLength(2)).write(sink, "longer than two");
        assertEquals("longer than two", sink.toString());
    }

    @Test
    void theFacetsJudgeTheValueInTheTypesFormAndAMemberSetIsJudgedLast() {
        TextType folded = new TextType(Optional.of(2L), Optional.of(6L), Optional.empty(),
                Optional.of("[a-z\u00e9]+"), Optional.of(List.of("Caf\u00e9", "plain", "ab")),
                Normalization.NFKC_CASEFOLD);
        RuntimeAtom<TextType, String> atom = text(folded);
        assertEquals("caf\u00e9", atom.read("CAF\u00c9"));
        AtomValidationException member = assertThrows(AtomValidationException.class, () -> atom.read("CAFE"));
        assertEquals("one of (caf\u00e9, plain, ab)", member.expected());
        AtomValidationException pattern = assertThrows(AtomValidationException.class, () -> atom.read("ab1"));
        assertEquals("matching [a-z\u00e9]+", pattern.expected());
    }

    /** The value is the text in the type's form, and the facets judge that value ([TSON-SCHEMA] §5.5). */
    @Test
    void theValueIsTheTextInTheTypesNormalizationForm() {
        RuntimeAtom<TextType, String> charset = text(new TextType(Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.of("[a-z0-9-]+"), Optional.of(List.of("UTF-8", "us-ascii")),
                Normalization.NFKC_CASEFOLD));
        assertEquals("utf-8", charset.read("Utf-8"));
        assertEquals("us-ascii", charset.read("US-ASCII"));
        assertThrows(AtomValidationException.class, () -> charset.read("Latin1"));
    }

    @Test
    void theNamedAtomCarriesTheRegistrationAndTheLibrarysDoesNot() throws Throwable {
        RuntimeAtom<?, ?> named = WORDS.atoms().constructors().instance(TsonKernel.TEXT);
        assertSame(TextAtom.class, named.getClass());
        assertSame(TextType.UNCONSTRAINED, named.definition());
        assertEquals(Set.of(String.class, Word.class), named.readTypes());
        assertEquals(Set.of(String.class, Word.class), named.writeTypes());
        assertEquals(new Word(DECOMPOSED), (Word) TextReads.bind(named, Word.class).invokeExact((CharSequence) DECOMPOSED));
        StringBuilder sink = new StringBuilder("w=");
        named.bindWriterTo(Word.class).invokeExact(sink, new Word("plain"));
        assertEquals("w=plain", sink.toString());

        assertSame(TextAtom.class, NAMED.getClass());
        assertEquals(Set.of(String.class), NAMED.readTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(NAMED, Word.class));
        assertThrows(AtomBindException.class, () -> NAMED.bindWriterTo(Word.class));
    }

    @Test
    void aRegisteredReadIsRefusedInTheWordsOfTheNaturalRead() throws Throwable {
        @SuppressWarnings("unchecked") // the family's atom reads and writes a String
        RuntimeAtom<TextType, String> short3 = (RuntimeAtom<TextType, String>) WORDS.atoms().constructors()
                .construct(maxLength(3));
        MethodHandle read = TextReads.bind(short3, Word.class);
        AtomValidationException natural = assertThrows(AtomValidationException.class, () -> short3.read("abcd"));
        AtomValidationException registered = assertThrows(AtomValidationException.class,
                () -> { Word unused = (Word) read.invokeExact((CharSequence) "abcd"); });
        assertEquals(natural.getMessage(), registered.getMessage());
        assertEquals(natural.expected(), registered.expected());
        assertEquals(new Word("abc"), (Word) read.invokeExact((CharSequence) "abc"));
    }
}
