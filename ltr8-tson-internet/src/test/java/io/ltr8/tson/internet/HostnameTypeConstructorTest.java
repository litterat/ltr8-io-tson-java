package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.internet.HostName;
import io.ltr8.internet.HostNameFormat;
import io.ltr8.tson.internet.CallerRegistration.Held;
import io.ltr8.tson.internet.HostnameTypeConstructor.HostnameAtom;
import io.ltr8.tson.internet.schema.HostnameType;
import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HostnameTypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonInternet.LIBRARY.atoms().constructors();

    private static final HostnameAtom UNCONSTRAINED = (HostnameAtom) ATOMS.instance("hostname");

    private static final HostnameType ASCII = new HostnameType(HostnameType.SPEC, false);

    private static HostnameAtom atom(HostnameType definition) {
        return (HostnameAtom) ATOMS.construct(definition);
    }

    private static HostName name(String text) {
        return HostNameFormat.STANDARD.readHostName(text);
    }

    private static <T extends Throwable> T readRefusal(Class<T> type, HostnameType definition, String text) {
        return assertThrows(type, () -> atom(definition).read(text), text);
    }

    private static void assertSameRefusal(AtomTypeException expected, AtomTypeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        assertEquals(expected.expected(), actual.expected());
    }

    @Test
    void hostnameIsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(HostnameAtom.class, ATOMS.instance("hostname").getClass());
        assertSame(HostnameType.UNCONSTRAINED, UNCONSTRAINED.definition());
        assertSame(HostnameType.class, HostnameTypeConstructor.builder().build().definitionClass());
    }

    @Test
    void theNaturalReadIsTheNameAndTheWriteItsUnicodeText() {
        HostnameAtom hostname = UNCONSTRAINED;
        Map<String, String> written = Map.of("Example.COM", "example.com", "xn--bcher-kva.example", "bücher.example",
                "bücher.example", "bücher.example");
        written.forEach((text, unicode) -> {
            HostName read = hostname.read(text);
            assertEquals(name(text), read);
            StringBuilder sink = new StringBuilder();
            hostname.write(sink, read);
            assertEquals(unicode, sink.toString(), text);
        });
        StringBuilder sink = new StringBuilder("h=");
        hostname.write(sink, name("xn--bcher-kva.example"));
        assertEquals("h=bücher.example", sink.toString());
        assertSame(HostName.class, hostname.naturalType());
    }

    @Test
    void aNamePositionAndAnObjectPositionBindTheNaturalReadAndWrite() throws Throwable {
        HostnameAtom hostname = UNCONSTRAINED;
        MethodHandle read = TextReads.bind(hostname, HostName.class);
        assertEquals(MethodType.methodType(HostName.class, CharSequence.class), read.type());
        assertEquals(name("example.com"), (HostName) read.invokeExact((CharSequence) "EXAMPLE.com"));
        assertEquals(name("example.com"),
                (Object) TextReads.bind(hostname, Object.class).invokeExact((CharSequence) "example.COM"));
        StringBuilder sink = new StringBuilder();
        hostname.bindWriterTo(HostName.class).invokeExact(sink, name("A.example"));
        hostname.bindWriterTo(Object.class).invokeExact(sink, (Object) name("B.example"));
        assertEquals("a.exampleb.example", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, String.class);
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        for (String text : List.of("Example.COM", "xn--bcher-kva.example")) {
            String held = (String) read.invokeExact((CharSequence) text);
            assertEquals(text, held);
            StringBuilder sink = new StringBuilder();
            write.invokeExact(sink, held);
            assertEquals(text, sink.toString());
        }
        StringBuilder refused = new StringBuilder("h=");
        assertThrows(AtomParseException.class, () -> { write.invokeExact(refused, "-a.example"); });
        assertEquals("h=", refused.toString());
    }

    @Test
    void aMalformedTextIsRefusedOnTheTextWriteAsOnRead() throws Throwable {
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        for (String text : List.of("-a.example", "a..example", "example.", "a.123", "bÜcher.example", "")) {
            AtomParseException read = readRefusal(AtomParseException.class, HostnameType.UNCONSTRAINED, text);
            assertSameRefusal(read, assertThrows(AtomParseException.class,
                    () -> { write.invokeExact(new StringBuilder(), text); }));
        }
    }

    @Test
    void allowIdnIsRefusedAlikeAndAWrittenNameIsQuotedByItsUnicodeText() throws Throwable {
        HostnameAtom ascii = atom(ASCII);
        for (String text : List.of("bücher.example", "xn--bcher-kva.example")) {
            AtomValidationException read = readRefusal(AtomValidationException.class, ASCII, text);
            MethodHandle write = ascii.bindWriterTo(String.class);
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> { write.invokeExact(new StringBuilder(), text); }));
        }
        AtomValidationException unicode = readRefusal(AtomValidationException.class, ASCII, "bücher.example");
        StringBuilder sink = new StringBuilder("h=");
        assertSameRefusal(unicode, assertThrows(AtomValidationException.class,
                () -> ascii.write(sink, name("xn--bcher-kva.example"))));
        assertEquals("h=", sink.toString());
        assertSameRefusal(unicode, assertThrows(AtomValidationException.class,
                () -> ascii.validate(name("xn--bcher-kva.example"))));
        assertFalse(ascii.contains(name("bücher.example")));
        assertTrue(ascii.contains(name("example.com")));
        assertEquals(name("example.com"), ascii.read("Example.com"));
    }

    @Test
    void twoSpellingsOfOneNameAreOneValue() {
        HostnameAtom hostname = UNCONSTRAINED;
        assertEquals(hostname.identity(hostname.read("xn--bcher-kva.example")),
                hostname.identity(hostname.read("bücher.example")));
        assertEquals(hostname.identity(hostname.read("Example.COM")), hostname.identity(hostname.read("example.com")));
        assertNotEquals(hostname.identity(hostname.read("a.example")), hostname.identity(hostname.read("b.example")));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        HostnameAtom hostname = UNCONSTRAINED;
        assertEquals(Set.of(HostName.class, String.class), hostname.readTypes());
        assertEquals(Set.of(HostName.class, String.class), hostname.writeTypes());
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(hostname, Integer.class))
                .getMessage();
        assertTrue(refusal.contains("io.ltr8.internet.HostName") && refusal.contains("java.lang.String"), refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        HostnameAtom hostname = UNCONSTRAINED;
        assertEquals(AtomCarriage.STRING, hostname.carriage());
    }

    @Test
    void aCallersTypeIsBoundOnTheBuiltLibrarysNamedAtomAlone() throws Throwable {
        CallerRegistration.registers(HostnameTypeConstructor.class,
                (atom, text, begin, end) -> new Held(atom.format().readString(text, begin, end)),
                (atom, sink, held) -> atom.format().write(sink, held.text()), "hostname",
                HostnameType.UNCONSTRAINED, "Example.COM", "a..example");
    }
}
