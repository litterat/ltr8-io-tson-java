package io.ltr8.tson.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomType;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * http.tn's names read with no schema ([TSON-DATA] §5.5): each token as a reader hands it over, after escape
 * processing, read by name through the library alone, and the value it reads to or the refusal that turns it away.
 */
class HttpValueFormsTest {

    private static final AtomVocabulary ALONE = AtomVocabulary.of(List.of(TsonHttp.LIBRARY.atoms()));

    /** A token outside the atom's grammar is a resolver error, a value outside its value space a validation one (§5.2). */
    private static final Class<AtomParseException> FORM = AtomParseException.class;
    private static final Class<AtomValidationException> CONSTRAINT = AtomValidationException.class;

    static Stream<Arguments> accepted() {
        return Stream.of(
                accepts("media_type", "Application/LD+JSON", "application/ld+json"),
                accepts("media_type", "text/html", "text/html"),
                accepts("media_type", "application/vnd.api+json", "application/vnd.api+json"));
    }

    static Stream<Arguments> refused() {
        return Stream.of(
                refuses("media_type", "text/h\u00E9tml", FORM),
                refuses("media_type", "text/-html", FORM),
                refuses("media_type", "text/*", FORM),
                refuses("media_type", "text/plain;charset=utf-8", CONSTRAINT),
                refuses("media_type", "text", FORM));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("accepted")
    void readsTheValue(String name, String token, Object value) {
        // A media type is one value however it was cased, and a String target receives its canonical text.
        assertEquals(value, read(atom(name), String.class, token));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("refused")
    void refusesTheToken(String name, String token, Class<? extends AtomTypeException> refusal) {
        assertThrows(refusal, () -> atom(name).read(token));
    }

    private static Arguments accepts(String name, String token, Object value) {
        return Arguments.of(name, token, value);
    }

    private static Arguments refuses(String name, String token, Class<? extends AtomTypeException> refusal) {
        return Arguments.of(name, token, refusal);
    }

    private static AtomType<?> atom(String name) {
        return ALONE.forName(name).orElseThrow(() -> new AssertionError("the library names no atom '" + name + "'"));
    }

    private static Object read(AtomType<?> atom, Class<?> target, String token) {
        return atom.boundTo(target).orElseThrow().read(token);
    }
}
