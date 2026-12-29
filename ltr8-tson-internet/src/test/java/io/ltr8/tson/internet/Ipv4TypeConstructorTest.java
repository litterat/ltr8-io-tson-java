package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.internet.CidrInet4Network;
import io.ltr8.internet.Ipv4NetworkFormat;
import io.ltr8.internet.Ipv4AddressFormat;
import io.ltr8.tson.internet.CallerRegistration.Held;
import io.ltr8.tson.internet.Ipv4TypeConstructor.Ipv4Atom;
import io.ltr8.tson.internet.schema.Ipv4Type;
import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.net.Inet4Address;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class Ipv4TypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonInternet.LIBRARY.atoms().constructors();

    private static final Ipv4Atom UNCONSTRAINED = (Ipv4Atom) ATOMS.instance("ipv4");

    private static final Ipv4Type PRIVATE = facets(List.of("10.0.0.0/8"), List.of());
    private static final Ipv4Type NOT_LOOPBACK = facets(null, List.of("127.0.0.0/8"));

    private static Ipv4Type facets(List<String> within, List<String> excluding) {
        return new Ipv4Type("https://www.rfc-editor.org/rfc/rfc3986",
                Optional.ofNullable(within).map(Ipv4TypeConstructorTest::networks), networks(excluding));
    }

    private static List<CidrInet4Network> networks(List<String> texts) {
        return texts.stream().map(Ipv4NetworkFormat.STANDARD::readCidrInet4Network).toList();
    }

    private static Ipv4Atom atom(Ipv4Type definition) {
        return (Ipv4Atom) ATOMS.construct(definition);
    }

    private static Inet4Address address(String text) {
        return Ipv4AddressFormat.STANDARD.readInet4Address(text);
    }

    private static <T extends Throwable> T readRefusal(Class<T> type, Ipv4Atom ipv4, String text) {
        return assertThrows(type, () -> ipv4.read(text), text);
    }

    private static void assertSameRefusal(AtomTypeException expected, AtomTypeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        assertEquals(expected.expected(), actual.expected());
    }

    @Test
    void ipv4IsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(Ipv4Atom.class, ATOMS.instance("ipv4").getClass());
        assertSame(Ipv4Type.UNCONSTRAINED, UNCONSTRAINED.definition());
        assertSame(Ipv4Type.class, Ipv4TypeConstructor.builder().build().definitionClass());
    }

    @Test
    void theNaturalReadIsTheAddress() {
        Inet4Address read = UNCONSTRAINED.read("192.0.2.1");
        assertEquals(address("192.0.2.1"), read);
        assertSame(Inet4Address.class, UNCONSTRAINED.naturalType());
    }

    @Test
    void theNaturalWriteIsTheDottedQuad() {
        StringBuilder sink = new StringBuilder("a=");
        UNCONSTRAINED.write(sink, address("192.0.2.1"));
        assertEquals("a=192.0.2.1", sink.toString());
        // Inet4Address#toString() prepends a "/".
        StringBuilder read = new StringBuilder();
        UNCONSTRAINED.write(read, UNCONSTRAINED.read("192.168.0.1"));
        assertEquals("192.168.0.1", read.toString());
    }

    @Test
    void anAddressPositionBindsTheNaturalReadAndWrite() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, Inet4Address.class);
        assertEquals(MethodType.methodType(Inet4Address.class, CharSequence.class), read.type());
        assertEquals(address("10.1.2.3"), (Inet4Address) read.invokeExact((CharSequence) "10.1.2.3"));
        MethodHandle write = UNCONSTRAINED.bindWriterTo(Inet4Address.class);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, Inet4Address.class), write.type());
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, address("10.1.2.3"));
        assertEquals("10.1.2.3", sink.toString());
    }

    @Test
    void anObjectPositionBindsTheNaturalReadAndWrite() throws Throwable {
        Ipv4Atom ipv4 = UNCONSTRAINED;
        assertEquals(address("10.1.2.3"),
                (Object) TextReads.bind(ipv4, Object.class).invokeExact((CharSequence) "10.1.2.3"));
        StringBuilder sink = new StringBuilder();
        ipv4.bindWriterTo(Object.class).invokeExact(sink, (Object) address("10.1.2.3"));
        assertEquals("10.1.2.3", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, String.class);
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        String held = (String) read.invokeExact((CharSequence) "192.0.2.1");
        assertEquals("192.0.2.1", held);
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, held);
        assertEquals("192.0.2.1", sink.toString());
        assertThrows(AtomParseException.class,
                () -> { String unused = (String) read.invokeExact((CharSequence) "192.0.2"); });
        StringBuilder refused = new StringBuilder("a=");
        assertThrows(AtomParseException.class, () -> { write.invokeExact(refused, "192.0.2"); });
        assertEquals("a=", refused.toString());
    }

    @Test
    void aMalformedTextIsRefusedOnTheTextWriteAsOnRead() throws Throwable {
        for (String text : List.of("192.0.2", "192.0.2.01", "256.0.0.1", "::1", "", "1.2.3.4.5")) {
            AtomParseException read = readRefusal(AtomParseException.class, UNCONSTRAINED, text);
            MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
            assertSameRefusal(read, assertThrows(AtomParseException.class,
                    () -> { write.invokeExact(new StringBuilder(), text); }));
        }
    }

    @Test
    void withinAndExcludingAreRefusedAlikeOnReadAndOnWrite() throws Throwable {
        for (Ipv4Type definition : List.of(PRIVATE, NOT_LOOPBACK)) {
            String text = definition == PRIVATE ? "192.0.2.1" : "127.0.0.1";
            Ipv4Atom ipv4 = atom(definition);
            AtomValidationException read = readRefusal(AtomValidationException.class, ipv4, text);
            MethodHandle readString = TextReads.bind(ipv4, String.class);
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> { String unused = (String) readString.invokeExact((CharSequence) text); }));
            StringBuilder sink = new StringBuilder("a=");
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> ipv4.write(sink, address(text))));
            MethodHandle write = ipv4.bindWriterTo(String.class);
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> { write.invokeExact(sink, text); }));
            assertEquals("a=", sink.toString());
        }
        assertEquals(address("10.9.8.7"), atom(PRIVATE).read("10.9.8.7"));
        assertEquals(address("10.9.8.7"), atom(NOT_LOOPBACK).read("10.9.8.7"));
    }

    @Test
    void membershipIsTheFormatsVerdictWithTheDiagnosticOfARead() {
        Ipv4Atom ipv4 = atom(PRIVATE);
        assertFalse(ipv4.contains(address("192.0.2.1")));
        assertTrue(ipv4.contains(address("10.0.0.1")));
        assertTrue(UNCONSTRAINED.contains(address("0.0.0.0")));
        AtomValidationException value = assertThrows(AtomValidationException.class,
                () -> ipv4.validate(address("192.0.2.1")));
        assertSameRefusal(assertThrows(AtomValidationException.class, () -> ipv4.read("192.0.2.1")), value);
    }

    @Test
    void anEmptyWithinIsAnInvariantBroken() {
        assertThrows(IllegalStateException.class, () -> atom(facets(List.of(), List.of())));
    }

    @Test
    void oneAddressReadTwiceIsOneValue() {
        Ipv4Atom ipv4 = UNCONSTRAINED;
        assertEquals(ipv4.identity(ipv4.read("192.0.2.1")), ipv4.identity(ipv4.read("192.0.2.1")));
        assertEquals(ipv4.identity(ipv4.read("192.0.2.1")), ipv4.identity(address("192.0.2.1")));
        assertNotEquals(ipv4.identity(ipv4.read("192.0.2.1")), ipv4.identity(ipv4.read("192.0.2.2")));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        Ipv4Atom ipv4 = UNCONSTRAINED;
        assertEquals(Set.of(Inet4Address.class, String.class), ipv4.readTypes());
        assertEquals(Set.of(Inet4Address.class, String.class), ipv4.writeTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(ipv4, int.class));
        assertThrows(AtomBindException.class, () -> ipv4.bindWriterTo(byte[].class));
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(ipv4, Integer.class)).getMessage();
        assertTrue(refusal.contains("java.net.Inet4Address") && refusal.contains("java.lang.String"), refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        Ipv4Atom ipv4 = UNCONSTRAINED;
        assertEquals(AtomCarriage.STRING, ipv4.carriage());
    }

    @Test
    void aCallersTypeIsBoundOnTheBuiltLibrarysNamedAtomAlone() throws Throwable {
        CallerRegistration.registers(Ipv4TypeConstructor.class,
                (atom, text, begin, end) -> new Held(atom.format().readString(text, begin, end)),
                (atom, sink, held) -> atom.format().write(sink, held.text()), "ipv4", Ipv4Type.UNCONSTRAINED,
                "192.0.2.1", "192.0.2.01");
    }
}
