package io.ltr8.tson.uuid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * uuid.tn's names read with no schema ([TSON-DATA] §5.5): each token as a reader hands it over, after escape
 * processing, read by name through the library alone, and the value it reads to or the refusal that turns it away.
 */
class UuidValueFormsTest {

    private static final AtomVocabulary ALONE = AtomVocabulary.of(List.of(TsonUuid.LIBRARY.atoms()));

    /** A token outside the atom's grammar is a resolver error, a value outside its value space a validation one (§5.2). */
    private static final Class<AtomParseException> FORM = AtomParseException.class;
    private static final Class<AtomValidationException> CONSTRAINT = AtomValidationException.class;

    static Stream<Arguments> accepted() {
        return Stream.of(
                accepts("uuid", "9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09",
                        UUID.fromString("9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09")),
                accepts("uuid", "9F1C8E2A-4B7D-4E6F-9A3B-2C5D8E7F1A09",
                        UUID.fromString("9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09")));
    }

    static Stream<Arguments> refused() {
        return Stream.of(
                refuses("uuid", "9f1c8e2a4b7d4e6f9a3b2c5d8e7f1a09", FORM),
                refuses("uuid", "1-2-3-4-5", FORM));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("accepted")
    void readsTheValue(String name, String token, Object value) throws Throwable {
        assertEquals(value, read(atom(name), UUID.class, token));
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

    private static RuntimeAtom<?, ?> atom(String name) {
        return ALONE.instance(name).orElseThrow(() -> new AssertionError("the library names no atom '" + name + "'"));
    }

    private static Object read(RuntimeAtom<?, ?> atom, Class<?> target, String token) throws Throwable {
        return TextReads.bind(atom, target).invoke((CharSequence) token);
    }
}
