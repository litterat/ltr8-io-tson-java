package io.ltr8.tson.schema.atom.constructor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.schema.TextReads;
import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.IdentifierGrammar;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.constructor.IdentifierTypeConstructor.IdentifierAtom;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.unicode.TextType;
import io.ltr8.unicode.identifier.IdentifierProfile.Base;
import io.ltr8.unicode.identifier.Normalization;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class IdentifierTypeConstructorTest {

    private static final AtomVocabulary VOCABULARY = AtomVocabulary.of(List.of(TsonKernel.LIBRARY.atoms()));

    private static final AtomTypeConstructor<IdentifierType, ?> CONSTRUCTOR =
            VOCABULARY.constructor(IdentifierType.class).orElseThrow();

    private static final RuntimeAtom<IdentifierType, String> IDENTIFIER = atom(IdentifierType.IDENTIFIER);

    /** A lowercase profile under NFKC_CASEFOLD, which admits a name cased any way. */
    private static final IdentifierType HEADER = new IdentifierType(IdentifierType.SPEC, Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Base.NONE, Base.NONE,
            Optional.of("abcdefghijklmnopqrstuvwxyz"), Optional.of("abcdefghijklmnopqrstuvwxyz-"),
            Optional.empty(), Optional.empty(), Normalization.NFKC_CASEFOLD);

    private static final IdentifierType DIRECTIONS = IdentifierType.IDENTIFIER.withTextConstraints(
            new TextType(Optional.empty(), Optional.of(5L), Optional.empty(), Optional.of("[a-z]+"),
                    Optional.of(List.of("north", "south", "Heads"))));

    /** A caller's own value class, read and written through the atom. */
    record Name(String value) {
    }

    /** The kernel, its identifier constructor registering a {@link Name} both ways. */
    private static final TsonLibrary NAMES = names();

    private static TsonLibrary names() {
        TsonLibrary.Builder kernel = TsonKernel.builder();
        kernel.constructor(IdentifierTypeConstructor.class)
                .reads(Name.class, (atom, text, begin, end) -> new Name(atom.read(text.subSequence(begin, end))))
                .writes(Name.class, (atom, sink, name) -> atom.write(sink, name.value()));
        return kernel.build();
    }

    @SuppressWarnings("unchecked") // the family's atom reads and writes a String
    private static RuntimeAtom<IdentifierType, String> atom(IdentifierType definition) {
        return (RuntimeAtom<IdentifierType, String>) CONSTRUCTOR.construct(definition);
    }

    @SuppressWarnings("unchecked") // the family's atom reads and writes a String
    private static RuntimeAtom<IdentifierType, String> registered(IdentifierType definition) {
        return (RuntimeAtom<IdentifierType, String>) NAMES.atoms().constructors().construct(definition);
    }

    private static final String NO_DIGIT_FIRST = "AtomParseException: '2fast': U+0032 at index 0 cannot start an "
            + "identifier -- an identifier never begins with a digit or a sign | an identifier";

    private static final String NO_UNDERSCORE = "'content_type': U+005F at index 7 cannot appear in an identifier";

    private static final String NOT_A_DIRECTION = "AtomValidationException: \"east\" is not a member of this type -- "
            + "expected one of [north, south, Heads] | one of (north, south, Heads)";

    private static final String LONGER_THAN_FIVE = "AtomValidationException: \"northern\" is 8 characters, more than "
            + "the maximum 5 | at most 5 characters";

    /** Each text a definition refuses, with the refusal: the grammar's, a facet's, or a limit of the library's. */
    private static final List<Object[]> REFUSED = List.of(
            new Object[] {IdentifierType.IDENTIFIER, "2fast", NO_DIGIT_FIRST},
            new Object[] {IdentifierType.IDENTIFIER, "", "AtomParseException: an identifier may not be empty | an "
                    + "identifier"},
            new Object[] {IdentifierType.IDENTIFIER, "a b", "AtomParseException: 'a b': U+0020 at index 1 cannot "
                    + "appear in an identifier | an identifier"},
            new Object[] {IdentifierType.IDENTIFIER, "a\uD800", "AtomParseException: 'a\uD800': U+D800 at index 1 "
                    + "cannot appear in an identifier | an identifier"},
            new Object[] {HEADER, "content_type", "AtomParseException: " + NO_UNDERSCORE + " | an identifier"},
            new Object[] {HEADER, "Content_Type", "AtomParseException: \"Content_Type\" (read as \"content_type\" "
                    + "under NFKC_CASEFOLD): " + NO_UNDERSCORE + " | an identifier"},
            new Object[] {DIRECTIONS, "east", NOT_A_DIRECTION},
            new Object[] {DIRECTIONS, "North", "AtomValidationException: \"North\" does not match the required "
                    + "pattern [a-z]+ | matching [a-z]+"},
            new Object[] {DIRECTIONS, "northern", LONGER_THAN_FIVE},
            new Object[] {DIRECTIONS, "Heads", "AtomValidationException: \"Heads\" does not match the required "
                    + "pattern [a-z]+ | matching [a-z]+"},
            new Object[] {IdentifierType.IDENTIFIER, "a".repeat(2_049), "LimitExceededException: an identifier longer "
                    + "than this processor reads (2048 code points once normalized); the document is not being judged "
                    + "| at most 2048 code points once normalized | 2048"},
            new Object[] {IdentifierType.IDENTIFIER, "a".repeat(10_000), "LimitExceededException: an identifier past "
                    + "what this processor reads (at most 8192 code points); the document is not being judged | at "
                    + "most 8192 code points | 8192"},
            new Object[] {IdentifierType.IDENTIFIER, "a" + "\u0301".repeat(40), "LimitExceededException: an "
                    + "identifier past what this processor reads (at most 30 marks in a row); the document is not "
                    + "being judged | at most 30 marks in a row | 30"});

    /** What {@code DIRECTIONS} refuses a value with, as a read of its text refuses it. */
    private static final Map<String, String> NO_DIRECTION = Map.of("east", NOT_A_DIRECTION, "northern",
            LONGER_THAN_FIVE, "2fast", NO_DIGIT_FIRST);

    @Test
    void theConstructorIsFoundByItsRecordAndHoldsTheKernelsIdentifier() {
        assertSame(IdentifierType.class, CONSTRUCTOR.definitionClass());
        assertSame(IdentifierType.IDENTIFIER, IDENTIFIER.definition());
        assertTrue(VOCABULARY.instance("identifier").isEmpty());
    }

    @Test
    void theNaturalReadIsTheNormalizedIdentifier() {
        assertEquals("order_id", IDENTIFIER.read("order_id"));
        assertEquals("caf\u00e9", IDENTIFIER.read("cafe\u0301"));
        assertEquals("content-type", atom(HEADER).read("Content-Type"));
        assertSame(String.class, IDENTIFIER.naturalType());
    }

    @Test
    void theNaturalWriteAppendsTheValue() {
        StringBuilder sink = new StringBuilder("n=");
        IDENTIFIER.write(sink, "caf\u00e9");
        assertEquals("n=caf\u00e9", sink.toString());
        sink.setLength(0);
        IDENTIFIER.write(sink, "anything");
        assertEquals("anything", sink.toString());
    }

    @Test
    void aStringPositionIsTheValueAndNeverTheTextAsGiven() throws Throwable {
        MethodHandle read = TextReads.bind(atom(HEADER), String.class);
        assertEquals(MethodType.methodType(String.class, CharSequence.class), read.type());
        assertEquals("content-type", (String) read.invokeExact((CharSequence) "Content-Type"));
        assertEquals("caf\u00e9",
                (String) TextReads.bind(IDENTIFIER, String.class).invokeExact((CharSequence) "cafe\u0301"));
        MethodHandle write = IDENTIFIER.bindWriterTo(String.class);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, String.class), write.type());
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, "order_id");
        assertEquals("order_id", sink.toString());
        assertEquals(Set.of(String.class), IDENTIFIER.readTypes());
        assertEquals(Set.of(String.class), IDENTIFIER.writeTypes());
    }

    @Test
    void aSupertypeOfStringBindsTheNaturalReadAndWrite() throws Throwable {
        assertEquals("caf\u00e9", (CharSequence) TextReads.bind(IDENTIFIER, CharSequence.class)
                .invokeExact((CharSequence) "cafe\u0301"));
        assertEquals("x", (Object) TextReads.bind(IDENTIFIER, Object.class).invokeExact((CharSequence) "x"));
        StringBuilder sink = new StringBuilder();
        IDENTIFIER.bindWriterTo(Object.class).invokeExact(sink, (Object) "x");
        assertEquals("x", sink.toString());
    }

    @Test
    void aRefusedTextIsRefusedAsItsRuleWordsIt() throws Throwable {
        for (Object[] c : REFUSED) {
            RuntimeAtom<IdentifierType, String> identifier = atom((IdentifierType) c[0]);
            String text = (String) c[1];
            assertEquals(c[2], Outcome.of(() -> identifier.read(text)), text);
            assertEquals(c[2], Outcome.of(TextReads.bind(identifier, String.class), text), text);
        }
        assertThrows(AtomParseException.class, () -> IDENTIFIER.read("2fast"));
        assertThrows(LimitExceededException.class, () -> IDENTIFIER.read("a".repeat(10_000)));
    }

    /** The profile's own message travels, so the position adds a verdict and not a second explanation. */
    @Test
    void aNameTheProfileRefusesIsAParseFailureInTheProfilesWords() {
        AtomParseException refused = assertThrows(AtomParseException.class, () -> IDENTIFIER.read("2fast"));
        assertEquals("an identifier", refused.expected());
        assertEquals(IdentifierGrammar.validate("2fast").orElseThrow(), refused.getMessage());
    }

    /** A naming convention is a {@code pattern} facet, asked of a name the grammar already admits. */
    @Test
    void aPatternFacetNarrowsTheNamesAdmitted() {
        RuntimeAtom<IdentifierType, String> snakeCase = atom(IdentifierType.IDENTIFIER.withTextConstraints(
                new TextType(Optional.empty(), Optional.empty(), Optional.empty(), Optional.of("[a-z][a-z0-9_]*"),
                        Optional.empty())));
        assertEquals("order_id", snakeCase.read("order_id"));
        assertThrows(AtomTypeException.class, () -> snakeCase.read("orderId"));
    }

    /** The grammar is refused as a grammar even where a facet would also refuse it. */
    @Test
    void theGrammarIsCheckedBeforeTheFacets() {
        RuntimeAtom<IdentifierType, String> closed = atom(IdentifierType.IDENTIFIER.withTextConstraints(
                new TextType(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                        Optional.of(List.of("north", "south")))));
        assertEquals("north", closed.read("north"));
        assertThrows(AtomTypeException.class, () -> closed.read("east"));
        assertEquals("an identifier", assertThrows(AtomParseException.class, () -> closed.read("2fast")).expected());
        assertEquals(NO_DIGIT_FIRST, Outcome.of(() -> atom(DIRECTIONS).read("2fast")));
    }

    @Test
    void aValueIsJudgedOnWriteAndValidateAsAReadOfItIs() throws Throwable {
        RuntimeAtom<IdentifierType, String> directions = atom(DIRECTIONS);
        for (Map.Entry<String, String> refused : NO_DIRECTION.entrySet()) {
            String value = refused.getKey();
            assertEquals(refused.getValue(), Outcome.of(() -> {
                directions.validate(value);
                return null;
            }), value);
            assertFalse(directions.contains(value));
            MethodHandle write = directions.bindWriterTo(String.class);
            StringBuilder sink = new StringBuilder("n=");
            assertEquals(refused.getValue(), Outcome.of(() -> {
                write.invokeExact(sink, value);
                return null;
            }), value);
            assertEquals("n=", sink.toString());
        }
        assertTrue(directions.contains("north"));
    }

    @Test
    void aValueNotInTheProfilesFormIsNoValue() {
        AtomValidationException refused = assertThrows(AtomValidationException.class,
                () -> IDENTIFIER.validate("cafe\u0301"));
        assertEquals("text in NFC", refused.expected());
        assertFalse(atom(HEADER).contains("Content-Type"));
        assertTrue(atom(HEADER).contains("content-type"));
        StringBuilder sink = new StringBuilder();
        assertThrows(AtomValidationException.class, () -> atom(HEADER).write(sink, "Content-Type"));
        assertEquals(0, sink.length());
    }

    @Test
    void identityIsNfc() {
        RuntimeAtom<IdentifierType, String> identifier = IDENTIFIER;
        assertEquals(identifier.identity(identifier.read("cafe\u0301")), identifier.identity(identifier.read("caf\u00e9")));
        assertEquals(identifier.identity("cafe\u0301"), identifier.identity("caf\u00e9"));
        assertNotEquals(identifier.identity("a"), identifier.identity("b"));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        assertThrows(AtomBindException.class, () -> TextReads.bind(IDENTIFIER, Integer.class));
        assertThrows(AtomBindException.class, () -> IDENTIFIER.bindWriterTo(char[].class));
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(IDENTIFIER, Integer.class))
                .getMessage();
        assertTrue(refusal.contains("java.lang.String"), refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        assertEquals(AtomCarriage.STRING, IDENTIFIER.carriage());
    }

    @Test
    void anIncoherentProfileIsRefusedAtConstruction() {
        IdentifierType medial = new IdentifierType(IdentifierType.SPEC, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Base.XID, Base.XID, Optional.empty(),
                Optional.of("-"), Optional.of("a"), Optional.empty(), Normalization.NFC);
        IllegalStateException refused = assertThrows(IllegalStateException.class, () -> atom(medial));
        assertEquals("an incoherent identifier profile: U+0061 is medial and also Start or Continue",
                refused.getCause().getMessage());
    }

    @Test
    void theFormatIsTheOneTheAtomReadsThrough() {
        IdentifierAtom header = assertInstanceOf(IdentifierAtom.class, atom(HEADER));
        assertEquals(2_048, header.format().maxLength());
        assertEquals("content-type", header.format().readIdentifier("Content-Type"));
        assertEquals("AtomParseException: " + NO_UNDERSCORE + " | an identifier",
                Outcome.of(() -> header.format().readIdentifier("content_type")));
    }

    @Test
    void theLibrarysAtomCarriesTheRegistrationAndTheKernelsDoesNot() throws Throwable {
        assertNull(NAMES.atoms().constructors().instance("identifier"));
        RuntimeAtom<IdentifierType, String> identifier = registered(IdentifierType.IDENTIFIER);
        assertSame(IdentifierAtom.class, identifier.getClass());
        assertEquals(Set.of(String.class, Name.class), identifier.readTypes());
        assertEquals(Set.of(String.class, Name.class), identifier.writeTypes());
        MethodHandle read = TextReads.bind(identifier, Name.class);
        assertEquals(new Name("caf\u00e9"), (Name) read.invokeExact((CharSequence) "cafe\u0301"));
        assertEquals(NO_DIGIT_FIRST, Outcome.of(read, "2fast"));
        MethodHandle write = registered(DIRECTIONS).bindWriterTo(Name.class);
        StringBuilder sink = new StringBuilder("n=");
        write.invokeExact(sink, new Name("north"));
        assertEquals("n=north", sink.toString());
        assertEquals(NOT_A_DIRECTION, Outcome.of(() -> {
            write.invokeExact(sink, new Name("east"));
            return null;
        }));
        assertEquals("n=north", sink.toString());

        assertEquals(Set.of(String.class), IDENTIFIER.readTypes());
        assertEquals(Set.of(String.class), IDENTIFIER.writeTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(IDENTIFIER, Name.class));
        assertThrows(AtomBindException.class, () -> IDENTIFIER.bindWriterTo(Name.class));
    }
}
