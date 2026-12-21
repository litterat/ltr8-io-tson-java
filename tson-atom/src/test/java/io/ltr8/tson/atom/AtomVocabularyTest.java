package io.ltr8.tson.atom;

import static io.ltr8.tson.atom.AtomLibrary.Content.NUMBER;
import static io.ltr8.tson.atom.AtomLibrary.Content.STRING;
import static io.ltr8.tson.atom.AtomLibrary.Content.TYPED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.atom.parser.TextParser;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.EnumBody;
import io.ltr8.tson.schema.meta.RefBody;
import io.ltr8.tson.schema.meta.VoidType;
import io.ltr8.tson.schema.unicode.TextType;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class AtomVocabularyTest {

    /** The kernel's own shapes, which {@code AtomParsers} reads by more than the body. */
    private static final Set<Class<?>> NOT_FAMILIES = Set.of(VoidType.class, EnumBody.class, RefBody.class);

    private static final AtomType<?> PARSER = TextParser.UNCONSTRAINED;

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
    void a_family_declared_twice_is_refused() {
        refusesTwice(TextType.class.getName(),
                library -> library.family(TextType.class, TextParser::new));
    }

    @Test
    void a_host_class_given_two_identities_is_refused() {
        refusesTwice("identity of host class 'java.lang.String'", library -> library.identity(String.class, text -> text));
    }

    @Test
    void a_name_declared_twice_is_refused() {
        refusesTwice("'text'", library -> library.name("text", PARSER));
    }

    @Test
    void a_string_content_host_class_read_twice_is_refused() {
        refusesTwice("string-content host class 'java.lang.String'",
                library -> library.reads(String.class, STRING, PARSER));
    }

    @Test
    void a_number_content_host_class_read_twice_is_refused() {
        refusesTwice("number-content host class 'java.lang.String'",
                library -> library.reads(String.class, NUMBER, PARSER));
    }

    @Test
    void a_typed_position_host_class_read_twice_is_refused() {
        refusesTwice("typed-position host class 'java.lang.String'",
                library -> library.reads(String.class, TYPED, PARSER));
    }

    @Test
    void a_class_read_from_a_string_and_at_a_typed_position_is_refused_within_one_library() {
        AtomLibrary library = AtomLibrary.declaredBy("one.tn")
                .reads(String.class, STRING, PARSER).reads(String.class, TYPED, PARSER).build();
        IllegalStateException refusal = assertThrows(IllegalStateException.class,
                () -> AtomVocabulary.of(List.of(library)));
        assertTrue(refusal.getMessage().contains("typed-position host class 'java.lang.String'"), refusal::getMessage);
    }

    @Test
    void a_host_class_written_twice_is_refused() {
        refusesTwice("written host class 'java.lang.String'", library -> library.writes(String.class, "text", PARSER));
    }

    @Test
    void every_atom_family_is_declared_by_a_standard_library() {
        List<String> undeclared = Arrays.stream(Atom.class.getPermittedSubclasses())
                .filter(body -> !NOT_FAMILIES.contains(body))
                .filter(body -> AtomVocabulary.STANDARD.family(body).isEmpty())
                .map(Class::getName)
                .toList();
        assertEquals(List.of(), undeclared, "an atom family with no AtomLibrary declaring it");
    }
}
