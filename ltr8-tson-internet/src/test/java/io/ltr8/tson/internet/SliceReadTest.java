package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.lang.invoke.MethodHandle;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** A read of the middle of a longer text, as a reader hands a token over in place, is a read of that text alone. */
class SliceReadTest {

    private static final AtomVocabulary ALONE = AtomVocabulary.of(List.of(TsonInternet.LIBRARY.atoms()));

    private static final String BEFORE = "<a=";
    private static final String AFTER = ">,";

    /** Five of these pass 253 octets, a refusal of the whole host and of no character in it. */
    private static final String LABEL_OF_60 = "a".repeat(60);

    static Stream<Arguments> accepted() {
        return Stream.of(Arguments.of("cidr4", "10.0.0.0/8"), Arguments.of("cidr6", "2001:DB8::/32"),
                Arguments.of("email", "A@b.c"), Arguments.of("host", "[::1]"), Arguments.of("hostname", "Example.COM"),
                Arguments.of("ipv4", "192.0.2.1"), Arguments.of("ipv6", "2001:DB8::1"),
                Arguments.of("iri", "https://b\u00FCcher.example/\u00E9"), Arguments.of("iri_reference", "../\u00E4"),
                Arguments.of("mac", "aa:BB:cc:DD:ee:FF"), Arguments.of("uri", "HTTPS://example.com/%7e"),
                Arguments.of("uri_reference", "a/b?c"), Arguments.of("host_port", "Example.COM:080"),
                Arguments.of("uri_template", "/b\u00FCcher/{id}{?q}"), Arguments.of("eui64", "00:1b:63:FF:FE:84:45:e6"));
    }

    static Stream<Arguments> refused() {
        return Stream.of(Arguments.of("cidr4", "10.0.0.1/8"), Arguments.of("cidr4", "10.0.0.0/33"),
                Arguments.of("cidr6", "2001:db8::1/32"), Arguments.of("email", "a@@b"), Arguments.of("host", "a..b"),
                Arguments.of("hostname", "a..example"), Arguments.of("ipv4", "192.0.2.01"),
                Arguments.of("ipv6", "fe80::1%eth0"), Arguments.of("iri", "http://a b/"),
                Arguments.of("iri_reference", "http://a b/"), Arguments.of("mac", "AA-BB:CC-DD:EE-FF"),
                Arguments.of("uri", "http://example.com/\u00E9"), Arguments.of("uri_reference", "http://a b/"),
                Arguments.of("host_port", "::1:80"), Arguments.of("host_port", "a.example:65536"),
                Arguments.of("host_port", (LABEL_OF_60 + ".").repeat(5) + "example:80"),
                Arguments.of("uri_template", "/{a"), Arguments.of("uri_template", "/a b{x}"),
                Arguments.of("eui64", "00-1B-63-84-45-E6"), Arguments.of("eui64", "00-1B-63-FF:FE-84-45-E6"));
    }

    private static RuntimeAtom<?, ?> atom(String name) {
        return ALONE.instance(name).orElseThrow(() -> new AssertionError("the library names no atom '" + name + "'"));
    }

    private static void assertSameRefusal(AtomTypeException expected, AtomTypeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        assertEquals(expected.expected(), actual.expected());
    }

    @ParameterizedTest(name = "[{index}] {0} {1}")
    @MethodSource("accepted")
    void aSliceReadsAsItsTextAlone(String name, String text) throws Throwable {
        RuntimeAtom<?, ?> atom = atom(name);
        String padded = BEFORE + text + AFTER;
        int begin = BEFORE.length();
        int end = begin + text.length();
        assertEquals(atom.read(text), atom.read(padded, begin, end));
        assertEquals(text, (String) atom.bindReaderTo(String.class).invokeExact((CharSequence) padded, begin, end));
    }

    @ParameterizedTest(name = "[{index}] {0} {1}")
    @MethodSource("refused")
    void aSliceIsRefusedAsItsTextAlone(String name, String text) throws Throwable {
        RuntimeAtom<?, ?> atom = atom(name);
        String padded = BEFORE + text + AFTER;
        int begin = BEFORE.length();
        int end = begin + text.length();
        AtomTypeException alone = assertThrows(AtomTypeException.class, () -> atom.read(text));
        assertSameRefusal(alone, assertThrows(AtomTypeException.class, () -> atom.read(padded, begin, end)));
        MethodHandle asText = atom.bindReaderTo(String.class);
        assertSameRefusal(alone, assertThrows(AtomTypeException.class,
                () -> { String unused = (String) asText.invokeExact((CharSequence) padded, begin, end); }));
    }
}
