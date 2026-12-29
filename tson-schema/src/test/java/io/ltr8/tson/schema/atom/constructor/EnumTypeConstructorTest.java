package io.ltr8.tson.schema.atom.constructor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.TextReads;
import io.ltr8.tson.schema.TsonKernel;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.CompiledAtoms;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.atom.constructor.EnumTypeConstructor.BooleanAtom;
import io.ltr8.tson.schema.atom.constructor.EnumTypeConstructor.EnumAtom;
import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.unicode.identifier.Normalization;
import io.ltr8.unicode.units.Quote;
import java.lang.invoke.MethodHandle;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EnumTypeConstructorTest {

    private static final AtomVocabulary VOCABULARY = AtomVocabulary.of(List.of(TsonKernel.LIBRARY.atoms()));

    private static final EnumTypeConstructor ENUMS =
            (EnumTypeConstructor) VOCABULARY.constructor(EnumBody.class).orElseThrow();

    private static final EnumBody BOOLEAN = new EnumBody(List.of("true", "false"));

    private static final EnumBody REVERSED = new EnumBody(List.of("false", "true"));

    /** The forms that admit no spelling of {@code true} or {@code false} but their own. */
    private static final Set<Normalization> CANONICAL = Set.of(Normalization.NONE, Normalization.NFC,
            Normalization.NFD);

    /** Members a form folds: a decomposed {@code é}, a fullwidth digit, a capital. */
    private static final EnumBody FOLDED = new EnumBody(List.of("caf" + "e\u0301", "\uFF15", "Red", "plain"));

    private static final List<String> TEXTS = List.of("true", "false", "TRUE", "True", "maybe", "", " true", "1",
            "0", "caf\u00e9", "caf" + "e\u0301", "CAF\u00c9", "\uFF15", "5", "Red", "red", "RED", "plain", "Plain",
            "\uFF54\uFF52\uFF55\uFF45", "FALSE", "tru\u0065\u0301");

    private static final String DECOMPOSED = "caf" + "e\u0301";

    /** What each text a form folds into a member of {@code true} and {@code false} reads to; other texts are refused. */
    private static final Map<Normalization, Map<String, String>> BOOLEAN_TEXTS = Map.of(
            Normalization.NFKC, Map.of("true", "true", "false", "false", "\uFF54\uFF52\uFF55\uFF45", "true"),
            Normalization.NFKD, Map.of("true", "true", "false", "false", "\uFF54\uFF52\uFF55\uFF45", "true"),
            Normalization.NFKC_CASEFOLD, Map.of("true", "true", "false", "false", "TRUE", "true", "True", "true",
                    "\uFF54\uFF52\uFF55\uFF45", "true", "FALSE", "false"),
            Normalization.ASCII_CASEFOLD, Map.of("true", "true", "false", "false", "TRUE", "true", "True", "true",
                    "FALSE", "false"));

    /** What each text a form folds into a member of {@link #FOLDED} reads to; other texts are refused. */
    private static final Map<Normalization, Map<String, String>> FOLDED_TEXTS = Map.of(
            Normalization.NONE, Map.of("caf\u00e9", "caf\u00e9", DECOMPOSED, DECOMPOSED, "\uFF15", "\uFF15", "Red",
                    "Red", "plain", "plain"),
            Normalization.NFC, Map.of("caf\u00e9", "caf\u00e9", DECOMPOSED, "caf\u00e9", "\uFF15", "\uFF15", "Red",
                    "Red", "plain", "plain"),
            Normalization.NFD, Map.of("caf\u00e9", DECOMPOSED, DECOMPOSED, DECOMPOSED, "\uFF15", "\uFF15", "Red", "Red",
                    "plain", "plain"),
            Normalization.NFKC, Map.of("caf\u00e9", "caf\u00e9", DECOMPOSED, "caf\u00e9", "\uFF15", "5", "5", "5",
                    "Red", "Red", "plain", "plain"),
            Normalization.NFKD, Map.of("caf\u00e9", DECOMPOSED, DECOMPOSED, DECOMPOSED, "\uFF15", "5", "5", "5", "Red",
                    "Red", "plain", "plain"),
            Normalization.NFKC_CASEFOLD, Map.ofEntries(Map.entry("caf\u00e9", "caf\u00e9"),
                    Map.entry(DECOMPOSED, "caf\u00e9"), Map.entry("CAF\u00c9", "caf\u00e9"), Map.entry("\uFF15", "5"),
                    Map.entry("5", "5"), Map.entry("Red", "red"), Map.entry("red", "red"), Map.entry("RED", "red"),
                    Map.entry("plain", "plain"), Map.entry("Plain", "plain")),
            Normalization.ASCII_CASEFOLD, Map.of("caf\u00e9", "caf\u00e9", DECOMPOSED, DECOMPOSED, "\uFF15", "\uFF15",
                    "Red", "red", "red", "red", "RED", "red", "plain", "plain", "Plain", "plain"));

    /** A caller's own value class, read and written through the atom. */
    record Label(String text) {
    }

    private static EnumAtom enumeration(EnumBody body, Normalization form) {
        return (EnumAtom) ENUMS.construct(body, form);
    }

    /** An enum's refusal of {@code text}: the text, what the form reads it as where that differs, and the members. */
    private static String notAMember(EnumBody body, Normalization form, String text) {
        String read = form.apply(text);
        return "AtomValidationException: " + Quote.of(text) + (read.equals(text) ? "" : " (read as " + Quote.of(read)
                + " under " + form + ")") + " is not a member of this enum -- expected one of " + body.members()
                + " | one of (" + String.join(", ", body.members()) + ")";
    }

    private static void readsAsTheTable(EnumBody body, Normalization form, Map<String, String> admitted)
            throws AtomBindException {
        EnumAtom atom = enumeration(body, form);
        for (String text : TEXTS) {
            String expected = admitted.containsKey(text) ? "String " + admitted.get(text)
                    : notAMember(body, form, text);
            assertEquals(expected, Outcome.of(() -> atom.read(text)), form + " " + text);
            assertEquals(expected, Outcome.of(TextReads.bind(atom, String.class), text), form + " " + text);
        }
    }

    /** An enum matches a text in its form, and reads the member's text in that form. */
    @Test
    void everyTextReadsToTheMemberItsFormFoldsItIntoInEveryForm() throws AtomBindException {
        for (Map.Entry<Normalization, Map<String, String>> form : BOOLEAN_TEXTS.entrySet()) {
            readsAsTheTable(BOOLEAN, form.getKey(), form.getValue());
            readsAsTheTable(REVERSED, form.getKey(), form.getValue());
        }
        assertEquals(Set.of(Normalization.values()), FOLDED_TEXTS.keySet());
        for (Map.Entry<Normalization, Map<String, String>> form : FOLDED_TEXTS.entrySet()) {
            readsAsTheTable(FOLDED, form.getKey(), form.getValue());
        }
        assertSame(Normalization.NONE, enumeration(FOLDED, Normalization.NONE).normalization());
    }

    @Test
    void aKnownMemberReadsAndAnUnknownOneIsRefused() {
        EnumAtom colours = enumeration(new EnumBody(List.of("red", "green")), Normalization.NONE);
        assertEquals("red", colours.read("red"));
        assertEquals("green", colours.read("green"));
        assertThrows(AtomValidationException.class, () -> colours.read("maybe"));
        assertThrows(AtomValidationException.class, () -> ENUMS.construct(BOOLEAN).read("maybe"));
    }

    @Test
    void aMemberIsWrittenAsItIs() throws Throwable {
        EnumAtom atom = enumeration(FOLDED, Normalization.NONE);
        for (String member : List.of("plain", "not a member")) {
            StringBuilder sink = new StringBuilder();
            atom.bindWriterTo(String.class).invokeExact(sink, member);
            assertEquals(member, sink.toString());
        }
        StringBuilder sink = new StringBuilder();
        ENUMS.construct(BOOLEAN).bindWriterTo(String.class).invokeExact(sink, "true");
        assertEquals("true", sink.toString());
    }

    @Test
    void theEnumsFacts() {
        EnumAtom atom = enumeration(FOLDED, Normalization.NFKC_CASEFOLD);
        assertSame(String.class, atom.naturalType());
        assertEquals(Set.of(String.class), atom.readTypes());
        assertEquals(Set.of(String.class), atom.writeTypes());
        assertEquals(AtomCarriage.ANY, atom.carriage());
        assertTrue(atom.contains("red"));
        assertFalse(atom.contains("Red"), "a value not in the form is no member, though its text reads");
        assertFalse(atom.contains("blue"));
        assertEquals("text in NFKC_CASEFOLD",
                assertThrows(AtomValidationException.class, () -> atom.validate("Red")).expected());
        AtomValidationException read = assertThrows(AtomValidationException.class, () -> atom.read("blue"));
        AtomValidationException value = assertThrows(AtomValidationException.class, () -> atom.validate("blue"));
        assertEquals(read.getMessage(), value.getMessage());
        assertEquals(read.expected(), value.expected());
        EnumAtom written = enumeration(FOLDED, Normalization.NONE);
        assertEquals(written.identity("caf" + "e\u0301"), written.identity("caf\u00e9"));
    }

    /**
     * {@code true} and {@code false} in either order, under a form that admits no other spelling of them, is the
     * value set {@code boolean} is: it reads those two texts to a {@code Boolean}, and refuses every other.
     */
    @Test
    void booleanIsPickedByTheMembersAndReadsItsTwoTexts() throws Throwable {
        for (EnumBody body : List.of(BOOLEAN, REVERSED)) {
            for (Normalization form : CANONICAL) {
                BooleanAtom atom = assertInstanceOf(BooleanAtom.class, ENUMS.construct(body, form), form.name());
                for (String text : TEXTS) {
                    boolean member = text.equals("true") || text.equals("false");
                    String expected = member ? "Boolean " + text : "AtomValidationException: " + Quote.of(text)
                            + " is not a member of boolean -- expected one of [true, false] | one of (true, false)";
                    assertEquals(expected, Outcome.of(() -> atom.read(text)), form + " " + text);
                    for (Class<?> target : List.of(boolean.class, Boolean.class, Object.class)) {
                        assertEquals(expected, Outcome.of(TextReads.bind(atom, target), text), target + " " + text);
                    }
                    assertEquals(member ? "String " + text : expected,
                            Outcome.of(TextReads.bind(atom, String.class), text), form + " " + text);
                }
            }
        }
        BooleanAtom atom = (BooleanAtom) ENUMS.construct(BOOLEAN);
        StringBuilder sink = new StringBuilder();
        atom.bindWriterTo(boolean.class).invokeExact(sink, true);
        atom.bindWriterTo(Boolean.class).invokeExact(sink, Boolean.FALSE);
        assertEquals("truefalse", sink.toString());
        assertSame(Boolean.class, atom.naturalType());
        assertEquals(Set.of(Boolean.class, boolean.class, String.class), atom.readTypes());
        assertEquals(Set.of(Boolean.class, boolean.class, String.class), atom.writeTypes());
        assertEquals(AtomCarriage.ANY, atom.carriage());
        assertTrue(atom.contains(true));
        assertTrue(atom.contains(false));
        atom.validate(false);
        assertEquals(Boolean.TRUE, atom.identity(true));
        assertEquals(atom.identity(true), atom.identity(Boolean.TRUE));
        assertNotEquals(atom.identity(true), atom.identity(false));
    }

    @Test
    void aBooleanBindsToAStringAsTheTextGiven() throws Throwable {
        BooleanAtom atom = (BooleanAtom) ENUMS.construct(BOOLEAN);
        assertEquals("true", (String) TextReads.bind(atom, String.class).invokeExact((CharSequence) "true"));
        String refused = assertThrows(AtomValidationException.class, () -> atom.read("TRUE")).getMessage();
        MethodHandle asGiven = atom.bindReaderTo(String.class);
        assertEquals(refused, assertThrows(AtomValidationException.class,
                () -> { String unused = (String) asGiven.invokeExact((CharSequence) "TRUE", 0, 4); }).getMessage());

        StringBuilder sink = new StringBuilder("kept ");
        MethodHandle writer = atom.bindWriterTo(String.class);
        writer.invokeExact(sink, "false");
        assertEquals("kept false", sink.toString());
        assertEquals(refused, assertThrows(AtomValidationException.class,
                () -> { writer.invokeExact(sink, "TRUE"); }).getMessage());
        assertEquals("kept false", sink.toString());
    }

    /** A form that folds {@code TRUE} or a full-width spelling into a member admits what {@code boolean} refuses. */
    @Test
    void aFoldingFormKeepsTheEnumsText() {
        for (Normalization form : Normalization.values()) {
            if (!CANONICAL.contains(form)) {
                assertInstanceOf(EnumAtom.class, ENUMS.construct(BOOLEAN, form), form.name());
            }
        }
        assertEquals("true", ENUMS.construct(BOOLEAN, Normalization.NFKC_CASEFOLD).read("TRUE"));
        assertInstanceOf(EnumAtom.class, ENUMS.construct(new EnumBody(List.of("true", "false", "unknown"))));
        assertInstanceOf(EnumAtom.class, ENUMS.construct(new EnumBody(List.of("true"))));
        assertInstanceOf(EnumAtom.class, ENUMS.construct(new EnumBody(List.of("True", "False"))));
    }

    /** The kernel names {@code boolean}'s atom, and its own path picks as the constructor does. */
    @Test
    void booleanIsTheKernelsNamedAtom() {
        RuntimeAtom<?, ?> named = VOCABULARY.instance(TsonKernel.BOOLEAN).orElseThrow();
        assertInstanceOf(BooleanAtom.class, named);
        assertEquals(List.of("true", "false"), ((EnumBody) named.definition()).members());
        assertInstanceOf(BooleanAtom.class, KernelAtoms.forType(BOOLEAN).orElseThrow());
        assertInstanceOf(EnumAtom.class, KernelAtoms.forType(FOLDED).orElseThrow());
    }

    /** A user's own enum of {@code true} and {@code false}, under whatever name, is the {@code Boolean} too. */
    @Test
    void aUsersEnumOfTrueAndFalseIsABoolean() {
        CompiledAtoms compiled = new CompiledAtoms(VOCABULARY);
        RuntimeAtom<?, ?> flag = compiled.atom(new EnumBody(List.of("true", "false")), Normalization.NONE)
                .orElseThrow();
        assertInstanceOf(BooleanAtom.class, flag);
        assertEquals(Boolean.TRUE, flag.read("true"));
        assertEquals(Boolean.TRUE, ENUMS.construct(BOOLEAN).read("true"));
    }

    @Test
    void aCallersClassIsBoundOnItsLibraryAndNotTheKernels() throws Throwable {
        TsonLibrary.Builder kernel = TsonKernel.builder();
        kernel.constructor(EnumTypeConstructor.class)
                .reads(Label.class, (atom, text, begin, end) -> new Label(((EnumAtom) atom)
                        .read(text.subSequence(begin, end))))
                .writes(Label.class, (atom, sink, label) -> ((EnumAtom) atom).write(sink, label.text()));
        TsonLibrary labels = kernel.build();

        EnumTypeConstructor constructor =
                (EnumTypeConstructor) AtomVocabulary.of(List.of(labels.atoms())).constructor(EnumBody.class)
                        .orElseThrow();
        EnumAtom atom = (EnumAtom) constructor.construct(FOLDED, Normalization.NFKC_CASEFOLD);
        assertEquals(new Label("red"), (Label) TextReads.bind(atom, Label.class).invokeExact((CharSequence) "RED"));
        StringBuilder sink = new StringBuilder();
        atom.bindWriterTo(Label.class).invokeExact(sink, new Label("plain"));
        assertEquals("plain", sink.toString());
        assertEquals(Set.of(String.class, Label.class), atom.readTypes());

        assertThrows(AtomBindException.class, () -> TextReads.bind(ENUMS.construct(FOLDED), Label.class));
        RuntimeAtom<?, ?> named = labels.atoms().constructors().construct(FOLDED);
        assertInstanceOf(EnumAtom.class, named);
    }
}
