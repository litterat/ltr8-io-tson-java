package io.ltr8.tson.schema.atom;

import static io.ltr8.tson.schema.atom.AtomLibrary.Content.NUMBER;
import static io.ltr8.tson.schema.atom.AtomLibrary.Content.STRING;
import static io.ltr8.tson.schema.atom.AtomLibrary.Content.TYPED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.constructor.CountTypeConstructor;
import io.ltr8.tson.schema.atom.constructor.IdentifierTypeConstructor;
import io.ltr8.tson.schema.atom.constructor.TextTypeConstructor;
import io.ltr8.tson.schema.meta.CountType;
import io.ltr8.tson.schema.unicode.IdentifierType;
import io.ltr8.tson.schema.unicode.RegexType;
import io.ltr8.tson.schema.unicode.TextType;
import java.math.BigInteger;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class AtomVocabularyTest {

    private static void refusesTwice(String subject, UnaryOperator<AtomLibrary.Builder> statement) {
        AtomLibrary first = statement.apply(AtomLibrary.declaredBy("first.tn")).build();
        AtomLibrary second = statement.apply(AtomLibrary.declaredBy("second.tn")).build();
        IllegalStateException refusal = assertThrows(IllegalStateException.class,
                () -> AtomVocabulary.of(List.of(first, second)));
        assertTrue(refusal.getMessage().contains(subject), refusal::getMessage);
        assertTrue(refusal.getMessage().contains("first.tn") && refusal.getMessage().contains("second.tn"),
                refusal::getMessage);
    }

    @Test
    void a_host_class_given_two_identities_is_refused() {
        refusesTwice("identity of host class 'java.lang.String'", library -> library.identity(String.class, text -> text));
    }

    @Test
    void a_host_class_given_two_unnamed_defaults_is_refused() {
        AtomLibrary.Builder first = AtomLibrary.declaredBy("first.tn");
        first.constructors().constructor(TextTypeConstructor.builder());
        AtomLibrary.Builder second = AtomLibrary.declaredBy("second.tn");
        second.constructors().constructor(IdentifierTypeConstructor.builder());
        AtomLibrary texts = first.defaultFor(String.class, TextType.UNCONSTRAINED).build();
        AtomLibrary names = second.defaultFor(String.class, IdentifierType.IDENTIFIER).build();
        assertEquals("the default atom of host class 'java.lang.String' is declared twice, by first.tn and by "
                + "second.tn", assertThrows(IllegalStateException.class,
                () -> AtomVocabulary.of(List.of(texts, names))).getMessage());
    }

    @Test
    void a_constructor_held_by_two_libraries_is_refused() {
        refusesTwice("the constructor of '" + TextType.class.getName() + "'", library -> {
            library.constructors().constructor(TextTypeConstructor.builder());
            return library;
        });
    }

    @Test
    void an_atom_named_by_two_libraries_is_refused() {
        AtomLibrary.Builder first = AtomLibrary.declaredBy("first.tn");
        first.constructors().constructor(TextTypeConstructor.builder()).instance("text", TextType.UNCONSTRAINED);
        AtomLibrary.Builder second = AtomLibrary.declaredBy("second.tn");
        second.constructors().constructor(IdentifierTypeConstructor.builder())
                .instance("text", IdentifierType.IDENTIFIER);
        IllegalStateException refusal = assertThrows(IllegalStateException.class,
                () -> AtomVocabulary.of(List.of(first.build(), second.build())));
        assertEquals("the instance name 'text' is declared twice, by first.tn and by second.tn",
                refusal.getMessage());
    }

    /** Two counts, each holding a Long: neither the one candidate nor the one whose natural type it is. */
    private static AtomLibrary.Builder counts(String document) {
        AtomLibrary.Builder library = AtomLibrary.declaredBy(document);
        library.constructors().constructor(CountTypeConstructor.builder())
                .instance("count", CountType.UNCONSTRAINED)
                .instance("positive", new CountType(Optional.of(1L), Optional.empty()));
        return library;
    }

    @Test
    void a_declared_default_decides_between_two_atoms_holding_one_class_and_its_primitive() {
        AtomVocabulary vocabulary = AtomVocabulary.of(List.of(counts("counts.tn").defaultFor(long.class, "count")
                .build()));
        for (Class<?> host : List.of(long.class, Long.class)) {
            AtomVocabulary.HostAtom found = vocabulary.atomReading(host).orElseThrow();
            assertEquals(Optional.of("count"), found.name());
            assertEquals(AtomVocabulary.Decided.DECLARED, found.decided());
            assertEquals(Optional.of("count"), vocabulary.atomWriting(host).orElseThrow().name());
        }
        AtomVocabulary.HostAtom found = vocabulary.atomReading(Long.class).orElseThrow();
        assertSame(vocabulary.instance("count").orElseThrow(), found.atom());
        assertTrue(found.admits(NUMBER));
        assertFalse(found.admits(STRING), "a count is carried as a number");
        assertTrue(found.admits(TYPED));
    }

    @Test
    void two_atoms_holding_one_class_with_no_default_are_refused_naming_both() {
        AtomVocabulary vocabulary = AtomVocabulary.of(List.of(counts("counts.tn").build()));
        IllegalStateException refusal = assertThrows(IllegalStateException.class,
                () -> vocabulary.atomReading(Long.class));
        assertEquals("no atom is decided for reading java.lang.Long: count, positive read it, and more than one has it "
                + "as its natural type, and no library declares its default: declare one with defaultFor(Long.class, "
                + "name) on the library that registers it", refusal.getMessage());
        assertTrue(assertThrows(IllegalStateException.class, () -> vocabulary.atomReading(BigInteger.class))
                .getMessage().contains("count, positive read it, and none has it as its natural type"));
        assertTrue(vocabulary.atomReading(Double.class).isEmpty(), "no named atom reads it");
    }

    @Test
    void a_default_is_refused_where_the_library_names_no_such_atom_or_the_atom_does_not_hold_the_class() {
        assertEquals("names.tn declares 'missing' the default for java.lang.Long, and names no atom of that name: "
                + "name one it registers with instance(name, definition)", assertThrows(IllegalArgumentException.class,
                () -> counts("names.tn").defaultFor(Long.class, "missing").build()).getMessage());
        assertEquals("names.tn declares 'count' the default for java.lang.Integer, and that atom neither reads nor "
                + "writes java.lang.Integer", assertThrows(IllegalArgumentException.class,
                () -> counts("names.tn").defaultFor(int.class, "count").build()).getMessage());
        assertEquals("names.tn declares a default for java.lang.Long twice", assertThrows(
                IllegalArgumentException.class, () -> counts("names.tn").defaultFor(long.class, "count")
                        .defaultFor(Long.class, "positive").build()).getMessage());
    }

    /** An atom the library names nowhere, built from a definition its own constructor holds. */
    @Test
    void a_default_stated_against_a_definition_answers_an_atom_with_no_name() {
        AtomLibrary.Builder library = AtomLibrary.declaredBy("unnamed.tn");
        library.constructors().constructor(CountTypeConstructor.builder());
        AtomVocabulary vocabulary = AtomVocabulary.of(List.of(library.defaultFor(Long.class, CountType.UNCONSTRAINED)
                .build()));
        for (Class<?> host : List.of(long.class, Long.class)) {
            for (AtomVocabulary.HostAtom found : List.of(vocabulary.atomReading(host).orElseThrow(),
                    vocabulary.atomWriting(host).orElseThrow())) {
                assertEquals(Optional.empty(), found.name());
                assertEquals(AtomVocabulary.Decided.DECLARED, found.decided());
                assertEquals(CountType.UNCONSTRAINED, found.atom().definition());
            }
        }
        assertTrue(vocabulary.instances().isEmpty());
        assertTrue(vocabulary.defaulted().contains(Long.class));
    }

    /** The natural-type step is asked first, so an unnamed default answers only where no named atom does. */
    @Test
    void a_named_atom_whose_natural_type_the_class_is_answers_before_an_unnamed_default() {
        AtomLibrary.Builder library = AtomLibrary.declaredBy("text.tn");
        library.constructors().constructor(TextTypeConstructor.builder()).instance("text", TextType.UNCONSTRAINED);
        AtomVocabulary vocabulary = AtomVocabulary.of(List.of(library.defaultFor(String.class,
                new TextType(Optional.empty(), Optional.empty(), Optional.of(1L), Optional.empty(), Optional.empty()))
                .build()));
        AtomVocabulary.HostAtom found = vocabulary.atomReading(String.class).orElseThrow();
        assertEquals(Optional.of("text"), found.name());
        assertEquals(AtomVocabulary.Decided.NATURAL_TYPE, found.decided());
    }

    @Test
    void an_unnamed_default_is_refused_where_no_constructor_builds_it_or_its_atom_does_not_hold_the_class() {
        AtomLibrary.Builder none = AtomLibrary.declaredBy("none.tn");
        assertEquals("No type constructor of " + CountType.class.getName() + " is held", assertThrows(
                IllegalArgumentException.class, () -> none.defaultFor(Long.class, CountType.UNCONSTRAINED).build())
                .getMessage());
        AtomLibrary.Builder counts = AtomLibrary.declaredBy("counts.tn");
        counts.constructors().constructor(CountTypeConstructor.builder());
        assertEquals("counts.tn declares an unnamed " + CountType.UNCONSTRAINED + " the default for java.util.UUID, "
                + "and that atom neither reads nor writes java.util.UUID", assertThrows(
                IllegalArgumentException.class, () -> counts.defaultFor(UUID.class, CountType.UNCONSTRAINED).build())
                .getMessage());
    }

    @Test
    void a_default_declared_by_two_libraries_is_refused() {
        AtomLibrary first = counts("first.tn").defaultFor(long.class, "count").build();
        AtomLibrary.Builder second = AtomLibrary.declaredBy("second.tn");
        second.constructors().constructor(TextTypeConstructor.builder()).instance("text", TextType.UNCONSTRAINED);
        AtomLibrary declaring = second.defaultFor(String.class, "text").build();
        AtomLibrary.Builder third = AtomLibrary.declaredBy("third.tn");
        third.constructors().constructor(IdentifierTypeConstructor.builder())
                .instance("name", IdentifierType.IDENTIFIER);
        AtomLibrary rival = third.defaultFor(String.class, "name").build();
        AtomVocabulary.of(List.of(first, declaring));
        assertEquals("the default atom of host class 'java.lang.String' is declared twice, by second.tn and by "
                + "third.tn", assertThrows(IllegalStateException.class,
                () -> AtomVocabulary.of(List.of(first, declaring, rival))).getMessage());
    }

    @Test
    void each_library_answers_for_its_own_constructors_and_names() {
        AtomLibrary.Builder text = AtomLibrary.declaredBy("text.tn");
        text.constructors().constructor(TextTypeConstructor.builder()).instance("text", TextType.UNCONSTRAINED);
        AtomLibrary.Builder names = AtomLibrary.declaredBy("names.tn");
        names.constructors().constructor(IdentifierTypeConstructor.builder());
        AtomLibrary held = text.build();
        AtomVocabulary vocabulary = AtomVocabulary.of(List.of(held, names.build()));
        assertSame(held.constructors().instance("text"), vocabulary.instance("text").orElseThrow());
        assertSame(IdentifierType.class,
                vocabulary.constructor(IdentifierType.class).orElseThrow().definitionClass());
        assertTrue(vocabulary.constructor(RegexType.class).isEmpty());
        assertTrue(vocabulary.instance("identifier").isEmpty());
    }
}
