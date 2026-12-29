package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.internet.Host;
import io.ltr8.internet.HostFormat;
import io.ltr8.internet.HostName;
import io.ltr8.internet.Ipv6AddressFormat;
import io.ltr8.tson.internet.CallerRegistration.Held;
import io.ltr8.tson.internet.HostTypeConstructor.HostAtom;
import io.ltr8.tson.internet.schema.HostType;
import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.net.Inet6Address;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HostTypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonInternet.LIBRARY.atoms().constructors();

    private static final HostAtom UNCONSTRAINED = (HostAtom) ATOMS.instance("host");

    private static Host host(String text) {
        return HostFormat.STANDARD.readHost(text);
    }

    private static Host.Address scoped(String text, int scope) throws Exception {
        return new Host.Address(Inet6Address.getByAddress(null,
                Ipv6AddressFormat.STANDARD.readInet6Address(text).getAddress(), scope));
    }

    private static AtomParseException readRefusal(String text) {
        return assertThrows(AtomParseException.class, () -> UNCONSTRAINED.read(text), text);
    }

    private static void assertSameRefusal(AtomTypeException expected, AtomTypeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        assertEquals(expected.expected(), actual.expected());
    }

    @Test
    void hostIsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(HostAtom.class, ATOMS.instance("host").getClass());
        assertSame(HostType.UNCONSTRAINED, UNCONSTRAINED.definition());
        assertSame(HostType.class, HostTypeConstructor.builder().build().definitionClass());
    }

    @Test
    void theNaturalReadIsTheHostAndTheWriteItsMembersCanonicalText() {
        HostAtom hostAtom = UNCONSTRAINED;
        Map<String, String> written = Map.of("Example.COM", "example.com", "xn--bcher-kva.example", "bücher.example",
                "192.0.2.1", "192.0.2.1", "[::1]", "::1", "0:0::1", "::1", "::ffff:127.0.0.1", "::ffff:127.0.0.1",
                "[2001:DB8::1]", "2001:db8::1", "localhost", "localhost");
        written.forEach((text, canonical) -> {
            Host read = hostAtom.read(text);
            assertEquals(host(text), read);
            StringBuilder sink = new StringBuilder();
            hostAtom.write(sink, read);
            assertEquals(canonical, sink.toString(), text);
        });
        assertInstanceOf(HostName.class, hostAtom.read("Example.COM"));
        assertInstanceOf(Host.Address.class, hostAtom.read("[::1]"));
        StringBuilder sink = new StringBuilder("h=");
        hostAtom.write(sink, host("[2001:DB8::1]"));
        hostAtom.write(sink, host("xn--bcher-kva.example"));
        assertEquals("h=2001:db8::1bücher.example", sink.toString());
        assertSame(Host.class, hostAtom.naturalType());
    }

    @Test
    void aHostPositionAndAnObjectPositionBindTheNaturalReadAndWrite() throws Throwable {
        HostAtom hostAtom = UNCONSTRAINED;
        MethodHandle read = TextReads.bind(hostAtom, Host.class);
        assertEquals(MethodType.methodType(Host.class, CharSequence.class), read.type());
        assertEquals(host("::1"), (Host) read.invokeExact((CharSequence) "[::1]"));
        assertEquals(host("a.example"), (Object) TextReads.bind(hostAtom, Object.class)
                .invokeExact((CharSequence) "A.example"));
        StringBuilder sink = new StringBuilder();
        hostAtom.bindWriterTo(Host.class).invokeExact(sink, host("A.example"));
        hostAtom.bindWriterTo(Object.class).invokeExact(sink, (Object) host("[::2]"));
        assertEquals("a.example::2", sink.toString());
    }

    @Test
    void anAddressIsWrittenByTheWriteOfTheHostItIsACaseOf() throws Throwable {
        HostAtom hostAtom = UNCONSTRAINED;
        MethodHandle write = hostAtom.bindWriterTo(Host.Address.class);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, Host.Address.class), write.type());
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, (Host.Address) host("[0::1]"));
        write.invokeExact(sink, (Host.Address) host("192.0.2.1"));
        assertEquals("::1192.0.2.1", sink.toString());
        assertThrows(AtomBindException.class, () -> TextReads.bind(hostAtom, Host.Address.class));
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, String.class);
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        for (String text : List.of("[::1]", "Example.COM", "0:0:0:0:0:0:0:1", "xn--bcher-kva.example")) {
            String held = (String) read.invokeExact((CharSequence) text);
            assertEquals(text, held);
            StringBuilder sink = new StringBuilder();
            write.invokeExact(sink, held);
            assertEquals(text, sink.toString());
        }
        StringBuilder refused = new StringBuilder("h=");
        assertThrows(AtomParseException.class, () -> { write.invokeExact(refused, "[::1"); });
        assertEquals("h=", refused.toString());
    }

    @Test
    void aMalformedTextIsRefusedOnTheTextWriteAsOnRead() throws Throwable {
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        for (String text : List.of("", "-a.example", "a..b", "fe80::1%eth0", "[fe80::1%25eth0]", "1.2.3", "[::1",
                "a_b.example", "%41.example", "example.", "[192.0.2.1]", "bÜcher.example", "1::2::3")) {
            assertSameRefusal(readRefusal(text), assertThrows(AtomParseException.class,
                    () -> { write.invokeExact(new StringBuilder(), text); }));
        }
    }

    @Test
    void aScopedAddressIsRefusedAsAParseErrorNamingItsZone() throws Throwable {
        Host.Address scoped = scoped("fe80::1", 3);
        HostAtom hostAtom = UNCONSTRAINED;
        StringBuilder sink = new StringBuilder("h=");
        AtomParseException refused = assertThrows(AtomParseException.class, () -> hostAtom.write(sink, scoped));
        assertEquals("the value is not a host: it carries a zone identifier, which is local to one machine and not "
                + "part of a host", refused.getMessage());
        assertEquals(readRefusal("fe80::1%3").expected(), refused.expected());
        MethodHandle write = hostAtom.bindWriterTo(Host.Address.class);
        assertSameRefusal(refused, assertThrows(AtomParseException.class, () -> { write.invokeExact(sink, scoped); }));
        assertEquals("h=", sink.toString());
        assertSameRefusal(refused, assertThrows(AtomParseException.class, () -> hostAtom.validate(scoped)));
        assertFalse(hostAtom.contains(scoped));
        assertTrue(hostAtom.contains(host("fe80::1")));
        assertTrue(hostAtom.contains(host("example.com")));
    }

    @Test
    void aNameComparesByNameAndAnAddressByItsFamilyAndOctets() {
        HostAtom hostAtom = UNCONSTRAINED;
        assertEquals(hostAtom.identity(hostAtom.read("[::1]")), hostAtom.identity(hostAtom.read("0:0:0:0:0:0:0:1")));
        assertEquals(hostAtom.identity(hostAtom.read("xn--bcher-kva.example")),
                hostAtom.identity(hostAtom.read("bücher.example")));
        assertEquals(hostAtom.identity(hostAtom.read("Example.COM")), hostAtom.identity(host("example.com")));
        assertNotEquals(hostAtom.identity(hostAtom.read("127.0.0.1")),
                hostAtom.identity(hostAtom.read("::ffff:127.0.0.1")));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        HostAtom hostAtom = UNCONSTRAINED;
        assertEquals(Set.of(Host.class, String.class), hostAtom.readTypes());
        assertEquals(Set.of(Host.class, Host.Address.class, String.class), hostAtom.writeTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(hostAtom, HostName.class));
        assertThrows(AtomBindException.class, () -> hostAtom.bindWriterTo(java.net.InetAddress.class));
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(hostAtom, Integer.class))
                .getMessage();
        assertTrue(refusal.contains("io.ltr8.internet.Host") && refusal.contains("java.lang.String"), refusal);
    }

    /** An address is written as the host it is, so a binding holding the address class finds the host atom. */
    @Test
    void anAddressIsWrittenAsTheHostItIs() throws Throwable {
        Host address = UNCONSTRAINED.read("[::1]");
        StringBuilder sink = new StringBuilder();
        UNCONSTRAINED.bindWriterTo(Host.Address.class).invokeExact(sink, (Host.Address) address);
        StringBuilder host = new StringBuilder();
        UNCONSTRAINED.write(host, address);
        assertEquals(host.toString(), sink.toString());
    }

    @Test
    void theFactsFollowTheDefinition() {
        HostAtom hostAtom = UNCONSTRAINED;
        assertEquals(AtomCarriage.STRING, hostAtom.carriage());
    }

    @Test
    void aCallersTypeIsBoundOnTheBuiltLibrarysNamedAtomAlone() throws Throwable {
        CallerRegistration.registers(HostTypeConstructor.class,
                (atom, text, begin, end) -> new Held(atom.format().readString(text, begin, end)),
                (atom, sink, held) -> atom.format().write(sink, held.text()), "host", HostType.UNCONSTRAINED,
                "Example.COM", "a..b");
    }
}
