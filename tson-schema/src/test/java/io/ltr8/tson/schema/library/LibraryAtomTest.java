package io.ltr8.tson.schema.library;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.LengthRefusal;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.schema.meta.Atom;
import io.ltr8.tson.schema.meta.TypeChain;
import java.time.Year;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A library states an atom whose constraint record, constructor and atom are written outside the atom contract's
 * package, with the contract's public types alone: what a library in a module of its own has.
 */
class LibraryAtomTest {

    /** A four-digit year's constraint record, with no facets. */
    public record YearType(TypeChain chain) implements Atom {

        @Override
        public YearType withChain(TypeChain chain) {
            return new YearType(chain);
        }
    }

    /** A four-digit year, read to {@link Year}. */
    public static final class YearAtom extends RuntimeAtom<YearType, Year> {

        static final AtomMethods<YearAtom> METHODS = AtomMethods.stated(YearAtom.class).atom(YearAtom.class, Year.class);

        YearAtom(YearType definition, AtomMethods<YearAtom> methods) {
            super(definition, methods);
        }

        @Override
        public Year read(CharSequence written, int begin, int end) {
            String text = written.subSequence(begin, end).toString();
            if (text.length() > 4) {
                throw LengthRefusal.of("year", 4);
            }
            if (!text.matches("[0-9]{4}")) {
                throw new AtomParseException("'" + text + "' is not a year", "four digits");
            }
            return Year.of(Integer.parseInt(text));
        }

        @Override
        public void write(StringBuilder sink, Year value) {
            sink.append(String.format("%04d", value.getValue()));
        }
    }

    public static final class YearTypeConstructor extends AtomTypeConstructor<YearType, YearAtom> {

        private YearTypeConstructor(AtomMethods<YearAtom> methods) {
            super(YearType.class, methods);
        }

        static Builder<YearType, YearAtom> builder() {
            return builder(YearAtom.METHODS, YearTypeConstructor::new);
        }

        @Override
        public YearAtom construct(YearType definition) {
            return new YearAtom(definition, methods());
        }
    }

    private static final TsonLibrary LIBRARY = TsonLibrary.of("https://example.test/year.tn", "0".repeat(64), () -> "")
            .constructor(YearTypeConstructor.builder())
            .instance("year", new YearType(TypeChain.EMPTY))
            .scalar(Year.class)
            .build();

    private static final AtomVocabulary ATOMS = AtomVocabulary.of(List.of(LIBRARY.atoms()));

    private static RuntimeAtom<?, ?> year() {
        return ATOMS.instance("year").orElseThrow();
    }

    @Test
    void theLibrarysAtomReadsByNameAndItsHostClassIsAScalar() {
        assertEquals(Year.of(2026), year().read("2026"));
        assertEquals(List.of(Year.class), LIBRARY.scalars());
    }

    @Test
    void theAtomBindsToItsHostClassAndNoTypeItDoesNotOffer() throws Throwable {
        assertEquals(Year.of(2026), (Year) year().bindReaderTo(Year.class).invokeExact((CharSequence) "2026", 0, 4));
        assertThrows(AtomParseException.class,
                () -> { Year unused = (Year) year().bindReaderTo(Year.class).invokeExact((CharSequence) "soon", 0, 4); });
        assertEquals("No reader reaches java.lang.String: the format reads java.time.Year",
                assertThrows(AtomBindException.class, () -> year().bindReaderTo(String.class)).getMessage());
        assertThrows(AtomBindException.class, () -> year().bindReaderTo(Integer.class));
    }

    @Test
    void anOverLongTextIsRefusedAsALimitAndNotJudged() {
        LimitExceededException refusal = assertThrows(LimitExceededException.class, () -> year().read("20261"));

        assertEquals(4, refusal.limit());
    }
}
