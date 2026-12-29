package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.internet.CidrInet6Network;
import io.ltr8.internet.Ipv6NetworkFormat;
import io.ltr8.internet.Ipv6AddressFormat;
import io.ltr8.tson.internet.CallerRegistration.Held;
import io.ltr8.tson.internet.Ipv6TypeConstructor.Ipv6Atom;
import io.ltr8.tson.internet.schema.Ipv6Type;
import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.net.Inet6Address;
import java.net.UnknownHostException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class Ipv6TypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonInternet.LIBRARY.atoms().constructors();

    private static final Ipv6Atom UNCONSTRAINED = (Ipv6Atom) ATOMS.instance("ipv6");

    private static final Ipv6Type DOCUMENTATION = facets(List.of("2001:db8::/32"), List.of());
    private static final Ipv6Type NOT_LOOPBACK = facets(null, List.of("::1/128"));

    private static Ipv6Type facets(List<String> within, List<String> excluding) {
        return new Ipv6Type("https://www.rfc-editor.org/rfc/rfc4291",
                Optional.ofNullable(within).map(Ipv6TypeConstructorTest::networks), networks(excluding));
    }

    private static List<CidrInet6Network> networks(List<String> texts) {
        return texts.stream().map(Ipv6NetworkFormat.STANDARD::readCidrInet6Network).toList();
    }

    private static Ipv6Atom atom(Ipv6Type definition) {
        return (Ipv6Atom) ATOMS.construct(definition);
    }

    private static Inet6Address address(String text) {
        return Ipv6AddressFormat.STANDARD.readInet6Address(text);
    }

    private static Inet6Address scoped(String text, int scope) throws UnknownHostException {
        return Inet6Address.getByAddress(null, address(text).getAddress(), scope);
    }

    private static Inet6Address literal(String hex) throws UnknownHostException {
        return Inet6Address.getByAddress(null, HexFormat.of().parseHex(hex), -1);
    }

    private static <T extends Throwable> T readRefusal(Class<T> type, Ipv6Atom ipv6, String text) {
        return assertThrows(type, () -> ipv6.read(text), text);
    }

    private static void assertSameRefusal(AtomTypeException expected, AtomTypeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        assertEquals(expected.expected(), actual.expected());
    }

    @Test
    void ipv6IsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(Ipv6Atom.class, ATOMS.instance("ipv6").getClass());
        assertSame(Ipv6Type.UNCONSTRAINED, UNCONSTRAINED.definition());
        assertSame(Ipv6Type.class, Ipv6TypeConstructor.builder().build().definitionClass());
    }

    @Test
    void theNaturalReadIsTheAddressAndTheWriteItsRfc5952Text() {
        Ipv6Atom ipv6 = UNCONSTRAINED;
        Map<String, String> written = Map.of("2001:DB8::1", "2001:db8::1", "0:0:0:0:0:0:0:1", "::1",
                "::ffff:192.0.2.1", "::ffff:192.0.2.1", "1:0:0:2:0:0:0:3", "1:0:0:2::3",
                "2001:db8:0:0:1:0:0:1", "2001:db8::1:0:0:1", "::", "::", "::192.0.2.1", "::c000:201");
        written.forEach((text, rfc5952) -> {
            Inet6Address read = ipv6.read(text);
            assertEquals(address(text), read);
            StringBuilder sink = new StringBuilder();
            ipv6.write(sink, read);
            assertEquals(rfc5952, sink.toString(), text);
        });
        StringBuilder sink = new StringBuilder("a=");
        ipv6.write(sink, address("2001:DB8:0:0:0:0:0:1"));
        assertEquals("a=2001:db8::1", sink.toString());
        assertSame(Inet6Address.class, ipv6.naturalType());
    }

    @Test
    void eachFormOfTheTextRepresentationReadsToItsOctets() throws UnknownHostException {
        Map<String, String> octets = Map.of("1::", "00010000000000000000000000000000",
                "1:2::4:5:6:7:8", "00010002000000040005000600070008",
                "0000:0000:0000:0000:0000:0000:0000:0001", "00000000000000000000000000000001",
                "1:2:3:4:5:6:1.2.3.4", "00010002000300040005000601020304");
        for (Map.Entry<String, String> each : octets.entrySet()) {
            assertEquals(literal(each.getValue()), UNCONSTRAINED.read(each.getKey()), each.getKey());
        }
    }

    @Test
    void anAddressPositionAndAnObjectPositionBindTheNaturalReadAndWrite() throws Throwable {
        Ipv6Atom ipv6 = UNCONSTRAINED;
        MethodHandle read = TextReads.bind(ipv6, Inet6Address.class);
        assertEquals(MethodType.methodType(Inet6Address.class, CharSequence.class), read.type());
        assertEquals(address("::1"), (Inet6Address) read.invokeExact((CharSequence) "0::1"));
        assertEquals(address("::1"), (Object) TextReads.bind(ipv6, Object.class).invokeExact((CharSequence) "::1"));
        MethodHandle write = ipv6.bindWriterTo(Inet6Address.class);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, Inet6Address.class), write.type());
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, address("::1"));
        ipv6.bindWriterTo(Object.class).invokeExact(sink, (Object) address("fe80::1"));
        assertEquals("::1fe80::1", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, String.class);
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        String held = (String) read.invokeExact((CharSequence) "2001:DB8:0:0:0:0:0:1");
        assertEquals("2001:DB8:0:0:0:0:0:1", held);
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, held);
        assertEquals("2001:DB8:0:0:0:0:0:1", sink.toString());
        StringBuilder refused = new StringBuilder("a=");
        assertThrows(AtomParseException.class, () -> { write.invokeExact(refused, "fe80::1%eth0"); });
        assertEquals("a=", refused.toString());
    }

    @Test
    void aMalformedTextIsRefusedOnTheTextWriteAsOnRead() throws Throwable {
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        for (String text : List.of("1::2::3", "fe80::1%eth0", "::ffff:192.0.2.01", "12345::", "[::1]", "", "1.2.3.4",
                "1:::2", "1:2:3:4:5:6:7", "1:2:3:4:5:6:7:8:9", "1:2:3:4:5:6:7::8", "1.2.3.4::5", "::ffff:192.0.02.1",
                "192.168.0.1")) {
            AtomParseException read = readRefusal(AtomParseException.class, UNCONSTRAINED, text);
            assertSameRefusal(read, assertThrows(AtomParseException.class,
                    () -> { write.invokeExact(new StringBuilder(), text); }));
        }
    }

    @Test
    void withinAndExcludingAreRefusedAlikeOnReadWriteAndValidate() throws Throwable {
        for (Ipv6Type definition : List.of(DOCUMENTATION, NOT_LOOPBACK)) {
            String text = definition == DOCUMENTATION ? "2001:db9::1" : "::1";
            Ipv6Atom ipv6 = atom(definition);
            AtomValidationException read = readRefusal(AtomValidationException.class, ipv6, text);
            MethodHandle readString = TextReads.bind(ipv6, String.class);
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> { String unused = (String) readString.invokeExact((CharSequence) text); }));
            StringBuilder sink = new StringBuilder("a=");
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> ipv6.write(sink, address(text))));
            MethodHandle write = ipv6.bindWriterTo(String.class);
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> { write.invokeExact(sink, text); }));
            assertEquals("a=", sink.toString());
            assertSameRefusal(read, assertThrows(AtomValidationException.class,
                    () -> ipv6.validate(address(text))));
            assertFalse(ipv6.contains(address(text)));
        }
        assertEquals(address("2001:db8::7"), atom(DOCUMENTATION).read("2001:DB8::7"));
        assertEquals(address("::2"), atom(NOT_LOOPBACK).read("::2"));
    }

    @Test
    void aScopedAddressIsRefusedAsAParseErrorNamingItsZone() throws Throwable {
        Inet6Address scoped = scoped("fe80::1", 3);
        Ipv6Atom ipv6 = UNCONSTRAINED;
        StringBuilder sink = new StringBuilder("a=");
        AtomParseException refused = assertThrows(AtomParseException.class, () -> ipv6.write(sink, scoped));
        assertEquals("the value is not a valid IPv6 address -- it has a zone identifier, which RFC 4291 §2.2's text "
                + "representation has none of (§5.5)", refused.getMessage());
        assertEquals(readRefusal(AtomParseException.class, ipv6, "fe80::1%3").expected(), refused.expected());
        MethodHandle write = ipv6.bindWriterTo(Inet6Address.class);
        assertSameRefusal(refused, assertThrows(AtomParseException.class, () -> { write.invokeExact(sink, scoped); }));
        assertEquals("a=", sink.toString());
        assertSameRefusal(refused, assertThrows(AtomParseException.class, () -> ipv6.validate(scoped)));
        assertFalse(ipv6.contains(scoped));
        assertTrue(ipv6.contains(address("fe80::1")));
    }

    @Test
    void anEmptyWithinIsAnInvariantBroken() {
        assertThrows(IllegalStateException.class, () -> atom(facets(List.of(), List.of())));
    }

    @Test
    void everySpellingOfOneAddressIsOneValue() {
        Ipv6Atom ipv6 = UNCONSTRAINED;
        assertEquals(ipv6.identity(ipv6.read("::1")), ipv6.identity(ipv6.read("0:0:0:0:0:0:0:1")));
        assertEquals(ipv6.identity(ipv6.read("2001:DB8::1")), ipv6.identity(address("2001:db8::1")));
        assertNotEquals(ipv6.identity(ipv6.read("::1")), ipv6.identity(ipv6.read("::2")));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        Ipv6Atom ipv6 = UNCONSTRAINED;
        assertEquals(Set.of(Inet6Address.class, String.class), ipv6.readTypes());
        assertEquals(Set.of(Inet6Address.class, String.class), ipv6.writeTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(ipv6, java.net.Inet4Address.class));
        assertThrows(AtomBindException.class, () -> ipv6.bindWriterTo(byte[].class));
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(ipv6, Integer.class)).getMessage();
        assertTrue(refusal.contains("java.net.Inet6Address") && refusal.contains("java.lang.String"), refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        Ipv6Atom ipv6 = UNCONSTRAINED;
        assertEquals(AtomCarriage.STRING, ipv6.carriage());
    }

    @Test
    void aCallersTypeIsBoundOnTheBuiltLibrarysNamedAtomAlone() throws Throwable {
        CallerRegistration.registers(Ipv6TypeConstructor.class,
                (atom, text, begin, end) -> new Held(atom.format().readString(text, begin, end)),
                (atom, sink, held) -> atom.format().write(sink, held.text()), "ipv6", Ipv6Type.UNCONSTRAINED,
                "2001:DB8::1", "fe80::1%eth0");
    }
}
