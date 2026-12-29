package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.internet.CallerRegistration.Held;
import io.ltr8.tson.internet.MacTypeConstructor.MacAtom;
import io.ltr8.tson.internet.schema.MacType;
import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MacTypeConstructorTest {

    private static final AtomConstructors ATOMS = TsonInternet.LIBRARY.atoms().constructors();

    private static final MacAtom UNCONSTRAINED = (MacAtom) ATOMS.instance("mac");

    private static final MacAtom EUI_64 = (MacAtom) ATOMS.instance("eui64");

    private static void assertSameRefusal(AtomTypeException expected, AtomTypeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        assertEquals(expected.expected(), actual.expected());
    }

    @Test
    void macIsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(MacAtom.class, ATOMS.instance("mac").getClass());
        assertSame(MacType.UNCONSTRAINED, UNCONSTRAINED.definition());
        assertSame(MacType.class, MacTypeConstructor.builder().build().definitionClass());
        assertEquals(MacType.UNCONSTRAINED, ATOMS.construct(MacType.UNCONSTRAINED).definition());
        assertSame(MacType.EUI_64, EUI_64.definition());
    }

    @Test
    void theNaturalReadAndWriteAreTheTextAsWritten() {
        MacAtom mac = UNCONSTRAINED;
        for (String text : List.of("AA-BB-CC-DD-EE-FF", "aa:bb:cc:dd:ee:ff", "00-1a-2B-3c-4D-5e", "00:00:00:00:00:00",
                "00-1B-63-84-45-E6", "00:1B:63:84:45:E6", "Aa-bB-Cc-dD-Ee-fF", "FF:FF:FF:FF:FF:FF",
                "00-00-00-00-00-00", "aa-BB-cc-DD-ee-FF")) {
            assertEquals(text, mac.read(text));
            StringBuilder sink = new StringBuilder();
            mac.write(sink, text);
            assertEquals(text, sink.toString());
        }
        assertSame(String.class, mac.naturalType());
    }

    @Test
    void aTextPositionAndAnObjectPositionBindTheNaturalReadAndWrite() throws Throwable {
        MacAtom mac = UNCONSTRAINED;
        MethodHandle read = TextReads.bind(mac, String.class);
        assertEquals(MethodType.methodType(String.class, CharSequence.class), read.type());
        assertEquals("aa:BB:cc:DD:ee:FF", (String) read.invokeExact((CharSequence) "aa:BB:cc:DD:ee:FF"));
        assertEquals("aa-bb-cc-dd-ee-ff",
                (Object) TextReads.bind(mac, Object.class).invokeExact((CharSequence) "aa-bb-cc-dd-ee-ff"));
        MethodHandle write = mac.bindWriterTo(String.class);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, String.class), write.type());
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, "aa:bb:cc:dd:ee:ff");
        mac.bindWriterTo(Object.class).invokeExact(sink, (Object) "11-22-33-44-55-66");
        assertEquals("aa:bb:cc:dd:ee:ff11-22-33-44-55-66", sink.toString());
    }

    @Test
    void aMalformedTextIsRefusedAlikeOnReadWriteAndValidate() throws Throwable {
        MacAtom mac = UNCONSTRAINED;
        MethodHandle write = mac.bindWriterTo(String.class);
        for (String text : List.of("AA-BB:CC-DD:EE-FF", "AA-BB-CC-DD-EE", "AA-BB-CC-DD-EE-FF-00-11", "AABBCCDDEEFF",
                "GG-BB-CC-DD-EE-FF", "AA.BB.CC.DD.EE.FF", "a-bb-cc-dd-ee-ff", "", "00-1B-63-84-45",
                "00-1B-63-84-45-E6-77", "00-1B-63-84-45-E", "00-1B-63-84-45-E66", "001B.6384.45E6", "00 1B 63 84 45 E6",
                "GG-1B-63-84-45-E6", "001B638445E6")) {
            AtomParseException read = assertThrows(AtomParseException.class, () -> mac.read(text), text);
            StringBuilder sink = new StringBuilder("m=");
            assertSameRefusal(read, assertThrows(AtomParseException.class, () -> { write.invokeExact(sink, text); }));
            assertEquals("m=", sink.toString());
            assertSameRefusal(read, assertThrows(AtomParseException.class, () -> mac.validate(text)));
            assertFalse(mac.contains(text));
        }
        assertTrue(mac.contains("AA-BB-CC-DD-EE-FF"));
    }

    @Test
    void twoSpellingsOfOneAddressAreOneValue() {
        MacAtom mac = UNCONSTRAINED;
        Object one = mac.identity(mac.read("AA-BB-CC-DD-EE-FF"));
        for (String text : List.of("aa-bb-cc-dd-ee-ff", "AA:BB:CC:DD:EE:FF", "aa:BB:cc:DD:ee:FF")) {
            assertEquals(one, mac.identity(mac.read(text)), text);
            assertEquals(one.hashCode(), mac.identity(mac.read(text)).hashCode(), text);
        }
        assertNotEquals(one, mac.identity(mac.read("AA-BB-CC-DD-EE-FE")));
    }

    @Test
    void anEui48AndAnEui64AreNeverOneValue() {
        MacAtom eui64 = EUI_64;
        assertNotEquals(UNCONSTRAINED.identity("00-00-5E-00-53-01"), eui64.identity("00-00-00-00-5E-00-53-01"));
        assertNotEquals(UNCONSTRAINED.identity("00-00-5E-00-53-01"), eui64.identity("00-00-5E-FF-FE-00-53-01"));
        assertEquals(eui64.identity("00-00-5e-ff-fe-00-53-01"), eui64.identity("00:00:5E:FF:FE:00:53:01"));
    }

    @Test
    void eui64ReadsAndWritesItsTextAsWritten() {
        for (String text : List.of("00-1B-63-FF-FE-84-45-E6", "00:1b:63:ff:fe:84:45:e6")) {
            assertEquals(text, EUI_64.read(text));
            StringBuilder sink = new StringBuilder();
            EUI_64.write(sink, text);
            assertEquals(text, sink.toString());
        }
        assertThrows(AtomParseException.class, () -> EUI_64.read("00-1B-63-84-45-E6"));
        assertThrows(AtomParseException.class, () -> EUI_64.write(new StringBuilder(), "00-1B-63-84-45-E6"));
        assertThrows(AtomParseException.class, () -> UNCONSTRAINED.read("00-1B-63-FF-FE-84-45-E6"));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        MacAtom mac = UNCONSTRAINED;
        assertEquals(Set.of(String.class), mac.readTypes());
        assertEquals(Set.of(String.class), mac.writeTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(mac, long.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(mac, byte[].class));
        assertThrows(AtomBindException.class, () -> mac.bindWriterTo(byte[].class));
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(mac, Long.class)).getMessage();
        assertTrue(refusal.contains("java.lang.String"), refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        MacAtom mac = UNCONSTRAINED;
        assertEquals(AtomCarriage.STRING, mac.carriage());
    }

    @Test
    void aCallersTypeIsBoundOnTheBuiltLibrarysNamedAtomAlone() throws Throwable {
        CallerRegistration.registers(MacTypeConstructor.class,
                (atom, text, begin, end) -> new Held(atom.read(text.subSequence(begin, end))),
                (atom, sink, held) -> atom.write(sink, held.text()), "mac", MacType.UNCONSTRAINED,
                "aa:BB:cc:DD:ee:FF", "AA-BB:CC-DD:EE-FF");
    }
}
