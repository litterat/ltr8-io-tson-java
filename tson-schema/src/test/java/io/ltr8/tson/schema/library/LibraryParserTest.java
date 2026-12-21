package io.ltr8.tson.schema.library;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomLibrary;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomTypeParser;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.LengthRefusal;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * A library states an atom whose parser is written outside the atom contract's package, with the contract's public
 * types alone: what a library in a module of its own has.
 */
class LibraryParserTest {

    /** A four-digit year, read to {@link Year}. */
    static final class YearParser implements AtomTypeParser<Year> {

        @Override
        public Year read(String text) {
            if (text.length() > 4) {
                throw LengthRefusal.of("year", 4);
            }
            if (!text.matches("[0-9]{4}")) {
                throw new AtomParseException("'" + text + "' is not a year", "four digits");
            }
            return Year.of(Integer.parseInt(text));
        }

        @Override
        public String write(Year value) {
            return String.format("%04d", value.getValue());
        }

        @Override
        public Optional<AtomType<?>> boundTo(Class<?> target) {
            return AtomTypeParser.isTextTarget(target) ? asWrittenText() : natural(Year.class, target);
        }
    }

    private static final TsonLibrary LIBRARY = TsonLibrary.of("https://example.test/year.tn", "0".repeat(64), () -> "")
            .atom("year", Year.class, AtomLibrary.Content.STRING, new YearParser())
            .build();

    private static final AtomVocabulary ATOMS = AtomVocabulary.of(List.of(LIBRARY.atoms()));

    @Test
    void theLibrarysAtomReadsByNameAndByHostClass() {
        assertEquals(Year.of(2026), ATOMS.forName("year").orElseThrow().read("2026"));
        assertTrue(ATOMS.forStringContent(Year.class).isPresent());
        assertEquals(List.of(Year.class), LIBRARY.scalars());
    }

    @Test
    void theAtomBindsToItsHostClassAndToTheTextItRead() {
        AtomType<?> year = ATOMS.forName("year").orElseThrow();

        assertEquals(Year.of(2026), year.boundTo(Year.class).orElseThrow().read("2026"));
        assertEquals("2026", year.boundTo(String.class).orElseThrow().read("2026"));
        assertThrows(AtomParseException.class, () -> year.boundTo(String.class).orElseThrow().read("soon"));
        assertTrue(year.boundTo(Integer.class).isEmpty());
    }

    @Test
    void anOverLongTextIsRefusedAsALimitAndNotJudged() {
        LimitExceededException refusal = assertThrows(LimitExceededException.class,
                () -> ATOMS.forName("year").orElseThrow().read("20261"));

        assertEquals(4, refusal.limit());
    }
}
