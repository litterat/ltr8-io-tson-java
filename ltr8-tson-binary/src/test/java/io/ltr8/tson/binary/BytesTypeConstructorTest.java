package io.ltr8.tson.binary;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.binary.BytesTypeConstructor.BytesAtom;
import io.ltr8.tson.binary.schema.BytesType;
import io.ltr8.tson.binary.schema.BytesType.Encoding;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BytesTypeConstructorTest {

    private static final byte[] MAN = "Man".getBytes(StandardCharsets.US_ASCII);

    /** {@code bytes}, the library's named atom. */
    private static final BytesAtom BASE64 =
            (BytesAtom) TsonBinary.LIBRARY.atoms().constructors().instance("bytes");

    /** A caller's own value class, read and written through the atom's format. */
    record Digest(byte[] octets) {
    }

    /** binary.tn's library, its bytes constructor registering the caller's {@link Digest} both ways. */
    private static final TsonLibrary DIGESTS = digests();

    private static TsonLibrary digests() {
        var binary = TsonBinary.builder();
        binary.constructor(BytesTypeConstructor.class)
                .reads(Digest.class, (atom, text, begin, end) -> new Digest(atom.format().readBytes(text, begin, end)))
                .writes(Digest.class, (atom, sink, digest) -> atom.format().write(sink, digest.octets()));
        return binary.build();
    }

    private static BytesAtom atom(BytesType definition) {
        return (BytesAtom) TsonBinary.LIBRARY.atoms().constructors().construct(definition);
    }

    private static BytesType of(Encoding encoding, Long length, Long minLength, Long maxLength) {
        return new BytesType(encoding, Optional.ofNullable(length), Optional.ofNullable(minLength),
                Optional.ofNullable(maxLength));
    }

    private static void assertSameRefusal(RuntimeException expected, RuntimeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
    }

    /** The read's refusal of {@code text}, or empty where the alphabet admits it. */
    private static Optional<RuntimeException> refusal(RuntimeAtom<BytesType, byte[]> bytes, String text) {
        try {
            bytes.read(text);
            return Optional.empty();
        } catch (RuntimeException refused) {
            return Optional.of(refused);
        }
    }

    @Test
    void bytesIsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(BytesAtom.class, BASE64.getClass());
        assertSame(BytesType.UNCONSTRAINED, BASE64.definition());
        assertSame(BytesType.class, BytesTypeConstructor.builder().build().definitionClass());
    }

    @Test
    void theNaturalReadIsTheOctetsInEachAlphabet() {
        assertArrayEquals(MAN, BASE64.read("TWFu"));
        assertArrayEquals(MAN, atom(BytesType.in(Encoding.BASE16)).read("4D616E"));
        assertArrayEquals("foobar".getBytes(StandardCharsets.US_ASCII),
                atom(BytesType.in(Encoding.BASE32)).read("MZXW6YTBOI======"));
        byte[] url = {(byte) 0xFB, (byte) 0xFF, (byte) 0xBE};
        assertArrayEquals(url, atom(BytesType.in(Encoding.BASE64URL)).read(Base64.getUrlEncoder().encodeToString(url)));
        assertSame(byte[].class, BASE64.naturalType());
    }

    @Test
    void theNaturalWriteAppendsASpellingThatReadsBack() {
        byte[] value = {0, 1, 2, (byte) 0xFF, (byte) 0x80, 127, -128};
        for (Encoding encoding : Encoding.values()) {
            RuntimeAtom<BytesType, byte[]> bytes = atom(BytesType.in(encoding));
            StringBuilder sink = new StringBuilder("b=");
            bytes.write(sink, value);
            assertTrue(sink.toString().startsWith("b="), encoding.name());
            assertArrayEquals(value, bytes.read(sink.substring(2)), encoding.name());
        }
        StringBuilder hex = new StringBuilder();
        atom(BytesType.in(Encoding.BASE16)).write(hex, MAN);
        assertEquals("4d616e", hex.toString());
    }

    @Test
    void aByteArrayPositionBindsTheNaturalReadAndWrite() throws Throwable {
        MethodHandle read = TextReads.bind(BASE64,byte[].class);
        assertEquals(MethodType.methodType(byte[].class, CharSequence.class), read.type());
        assertArrayEquals(MAN, (byte[]) read.invokeExact((CharSequence) "TWFu"));
        MethodHandle write = BASE64.bindWriterTo(byte[].class);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, byte[].class), write.type());
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, MAN);
        assertEquals("TWFu", sink.toString());
    }

    @Test
    void anObjectPositionBindsTheNaturalReadAndWrite() throws Throwable {
        RuntimeAtom<BytesType, byte[]> bytes = BASE64;
        assertArrayEquals(MAN, (byte[]) (Object) TextReads.bind(bytes, Object.class).invokeExact((CharSequence) "TWFu"));
        StringBuilder sink = new StringBuilder();
        bytes.bindWriterTo(Object.class).invokeExact(sink, (Object) MAN);
        assertEquals("TWFu", sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        RuntimeAtom<BytesType, byte[]> hex = atom(BytesType.in(Encoding.BASE16));
        MethodHandle read = TextReads.bind(hex, String.class);
        MethodHandle write = hex.bindWriterTo(String.class);
        assertEquals(MethodType.methodType(String.class, CharSequence.class), read.type());
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, String.class), write.type());
        for (String text : List.of("4d616e", "4D616E", "4d616E", "")) {
            String held = (String) read.invokeExact((CharSequence) text);
            assertEquals(text, held);
            StringBuilder sink = new StringBuilder();
            write.invokeExact(sink, held);
            assertEquals(text, sink.toString());
        }
        assertThrows(AtomParseException.class, () -> { String unused = (String) read.invokeExact((CharSequence) "zz"); });
        StringBuilder sink = new StringBuilder("b=");
        assertThrows(AtomParseException.class, () -> { write.invokeExact(sink, "abc"); });
        assertEquals("b=", sink.toString());
    }

    @Test
    void aMalformedTextIsRefusedAlikeByTheReadTheBoundReadAndTheTextWrite() throws Throwable {
        for (Encoding encoding : Encoding.values()) {
            RuntimeAtom<BytesType, byte[]> bytes = atom(BytesType.in(encoding));
            for (String text : List.of("TWE", "TW$=", "T===", "TQ==TWFu", "my======", "MZXW6Y==", "abc", "zz",
                    "TWFuTWFuTWFuTWFuTQ==TWFu")) {
                Optional<RuntimeException> refused = refusal(bytes, text);
                if (refused.isEmpty()) {
                    continue;
                }
                MethodHandle read = TextReads.bind(bytes, byte[].class);
                assertSameRefusal(refused.get(), assertThrows(RuntimeException.class,
                        () -> { byte[] unused = (byte[]) read.invokeExact((CharSequence) text); }));
                MethodHandle write = bytes.bindWriterTo(String.class);
                assertSameRefusal(refused.get(), assertThrows(RuntimeException.class,
                        () -> { write.invokeExact(new StringBuilder(), text); }));
            }
        }
    }

    @Test
    void aSliceInTheMiddleOfALongerTextReadsAsThatTextAlone() {
        assertArrayEquals(MAN, BASE64.read("b=TWFu;", 2, 6));
        List<Object[]> cases = List.of(new Object[] {BytesType.UNCONSTRAINED, "TW$="},
                new Object[] {BytesType.UNCONSTRAINED, "TQ==TWFu"}, new Object[] {BytesType.in(Encoding.BASE16), "4d6z"},
                new Object[] {BytesType.in(Encoding.BASE32), "MZXW6Y=="},
                new Object[] {of(Encoding.BASE16, 2L, null, null), "4d616e"});
        for (Object[] c : cases) {
            RuntimeAtom<BytesType, byte[]> bytes = atom((BytesType) c[0]);
            String text = (String) c[1];
            assertSameRefusal(assertThrows(RuntimeException.class, () -> bytes.read(text)),
                    assertThrows(RuntimeException.class, () -> bytes.read("b=" + text + ";", 2, 2 + text.length())));
        }
    }

    /** A write is handed the octets' count and no text, so it is worded by the count, as a read is by its text. */
    @Test
    void aLengthFacetIsRefusedByTheTextOnReadAndByTheCountOnWriteAndOnValidate() throws Throwable {
        RuntimeAtom<BytesType, byte[]> bytes = atom(of(Encoding.BASE32, 2L, null, null));
        AtomValidationException read = assertThrows(AtomValidationException.class, () -> bytes.read("MY======"));
        assertEquals("\"MY======\" decodes to 1 bytes, not the required 2", read.getMessage());
        AtomValidationException validate = assertThrows(AtomValidationException.class,
                () -> bytes.validate(new byte[] {'f'}));
        assertEquals("the value written is 1 bytes, not the required 2", validate.getMessage());
        assertEquals(read.expected(), validate.expected());
        MethodHandle write = bytes.bindWriterTo(byte[].class);
        StringBuilder sink = new StringBuilder("b=");
        assertSameRefusal(validate, assertThrows(AtomValidationException.class,
                () -> { write.invokeExact(sink, new byte[] {'f'}); }));
        MethodHandle text = bytes.bindWriterTo(String.class);
        assertSameRefusal(validate, assertThrows(AtomValidationException.class,
                () -> { text.invokeExact(sink, "MY======"); }));
        assertEquals("b=", sink.toString());
        assertEquals("the value written is 2 bytes, more than the maximum 1", assertThrows(
                AtomValidationException.class, () -> atom(of(Encoding.BASE16, null, null, 1L))
                        .validate(new byte[] {(byte) 0xAA, (byte) 0xBB})).getMessage());
        assertEquals("the value written is 3 bytes, less than the minimum 4", assertThrows(
                AtomValidationException.class, () -> atom(of(Encoding.BASE64, null, 4L, null)).validate(MAN))
                .getMessage());
    }

    /** The format's own maximum bounds a write as it bounds a read, so a value read can always be written back. */
    @Test
    void theLibrarysMaximumIsARefusalOnReadAndOnWriteAlike() {
        byte[] over = new byte[(16 << 20) + 1];
        String text = Base64.getEncoder().encodeToString(over);
        RuntimeAtom<BytesType, byte[]> bytes = BASE64;
        LimitExceededException read = assertThrows(LimitExceededException.class, () -> bytes.read(text));
        StringBuilder sink = new StringBuilder();
        assertSameRefusal(read, assertThrows(LimitExceededException.class, () -> bytes.write(sink, over)));
        assertEquals(0, sink.length());
    }

    @Test
    void base64ReadsEachPaddingAndTheEmptyText() {
        assertArrayEquals("Ma".getBytes(StandardCharsets.US_ASCII), BASE64.read("TWE="));
        assertArrayEquals("M".getBytes(StandardCharsets.US_ASCII), BASE64.read("TQ=="));
        assertArrayEquals(new byte[0], BASE64.read(""));
        byte[] original = {0, 1, 2, (byte) 0xFF, (byte) 0x80, 127, -128};
        assertArrayEquals(original, BASE64.read(Base64.getEncoder().encodeToString(original)));
    }

    @Test
    void hexReadsEitherCaseAndTheEmptyText() {
        RuntimeAtom<BytesType, byte[]> hex = atom(BytesType.in(Encoding.BASE16));
        byte[] deadbeef = {(byte) 0xDE, (byte) 0xAD, (byte) 0xBE, (byte) 0xEF};
        assertArrayEquals(deadbeef, hex.read("deadbeef"));
        assertArrayEquals(deadbeef, hex.read("DEADBEEF"));
        assertArrayEquals(new byte[0], hex.read(""));
    }

    /** RFC 4648 §10's vectors, both ways: the JDK has no base32 to check against. */
    @ParameterizedTest
    @CsvSource({"'', ''", "f, MY======", "fo, MZXQ====", "foo, MZXW6===", "foob, MZXW6YQ=", "fooba, MZXW6YTB",
            "foobar, MZXW6YTBOI======"})
    void base32ReadsAndWritesTheRfcVectors(String decoded, String encoded) {
        RuntimeAtom<BytesType, byte[]> base32 = atom(BytesType.in(Encoding.BASE32));
        byte[] octets = decoded.getBytes(StandardCharsets.US_ASCII);
        assertArrayEquals(octets, base32.read(encoded));
        StringBuilder sink = new StringBuilder();
        base32.write(sink, octets);
        assertEquals(encoded, sink.toString());
    }

    /** {@code java.util.Base64}'s decoder alone admits a text missing its padding, which the atom refuses. */
    @ParameterizedTest
    @CsvSource({"BASE64, TWE", "BASE64, TWE_-==", "BASE64, !!!!", "BASE64URL, +/==", "BASE64URL, TWE", "BASE16, abc",
            "BASE32, my======", "BASE32, MY=====", "BASE32, MZXW6Y==", "BASE32, ========", "BASE32, MY1=====",
            "BASE32, MZ=W6YTB"})
    void aTextOutsideTheEncodingIsAParseRefusal(Encoding encoding, String text) {
        assertThrows(AtomParseException.class, () -> atom(BytesType.in(encoding)).read(text));
    }

    @Test
    void aLengthFacetBoundsTheDecodedOctets() {
        RuntimeAtom<BytesType, byte[]> min = atom(of(Encoding.BASE16, null, 4L, null));
        assertArrayEquals(new byte[] {(byte) 0xDE, (byte) 0xAD, (byte) 0xBE, (byte) 0xEF}, min.read("deadbeef"));
        assertThrows(AtomValidationException.class, () -> min.read("dead"));
        RuntimeAtom<BytesType, byte[]> max = atom(of(Encoding.BASE16, null, null, 2L));
        assertArrayEquals(new byte[] {(byte) 0xDE, (byte) 0xAD}, max.read("dead"));
        assertThrows(AtomValidationException.class, () -> max.read("deadbeef"));
    }

    @Test
    void eachAlphabetsWriteReadsBack() {
        byte[] value = {0, 1, 2, (byte) 0xFF, (byte) 0x80, 127, -128};
        StringBuilder base64 = new StringBuilder();
        BASE64.write(base64, value);
        assertArrayEquals(value, BASE64.read(base64));
        assertEquals(0, base64.length() % 4);
        byte[] url = {(byte) 0xFB, (byte) 0xFF, (byte) 0xBE};
        RuntimeAtom<BytesType, byte[]> base64url = atom(BytesType.in(Encoding.BASE64URL));
        StringBuilder urlText = new StringBuilder();
        base64url.write(urlText, url);
        assertArrayEquals(url, base64url.read(urlText));
        byte[] deadbeef = {(byte) 0xDE, (byte) 0xAD, (byte) 0xBE, (byte) 0xEF};
        RuntimeAtom<BytesType, byte[]> hex = atom(BytesType.in(Encoding.BASE16));
        StringBuilder hexText = new StringBuilder();
        hex.write(hexText, deadbeef);
        assertArrayEquals(deadbeef, hex.read(hexText));
    }

    @Test
    void aFacetNoOctetsMeetIsAnInvariantBroken() {
        assertThrows(IllegalStateException.class, () -> atom(of(Encoding.BASE16, null, 4L, 2L)));
    }

    @Test
    void missingPaddingIsReadWhereAllowedAndEveryWritePads() {
        for (Encoding encoding : List.of(Encoding.BASE64, Encoding.BASE64URL)) {
            BytesAtom lenient = atom(new BytesType(encoding, Optional.empty(), Optional.empty(), Optional.empty(),
                    true));
            assertArrayEquals("Ma".getBytes(StandardCharsets.US_ASCII), lenient.read("TWE"), encoding.name());
            assertArrayEquals("Ma".getBytes(StandardCharsets.US_ASCII), lenient.read("TWE="), encoding.name());
            StringBuilder sink = new StringBuilder();
            lenient.write(sink, "Ma".getBytes(StandardCharsets.US_ASCII));
            assertEquals("TWE=", sink.toString());
            assertThrows(AtomParseException.class, () -> atom(BytesType.in(encoding)).read("TWE"), encoding.name());
        }
    }

    @Test
    void missingPaddingBesideAnotherAlphabetIsAnInvariantBroken() {
        for (Encoding encoding : List.of(Encoding.BASE32, Encoding.BASE16)) {
            assertThrows(IllegalStateException.class, () -> atom(new BytesType(encoding, Optional.empty(),
                    Optional.empty(), Optional.empty(), true)), encoding.name());
        }
    }

    @Test
    void membershipIsTheFacetsVerdict() {
        RuntimeAtom<BytesType, byte[]> two = atom(of(Encoding.BASE16, 2L, null, null));
        assertTrue(two.contains(new byte[2]));
        assertFalse(two.contains(new byte[3]));
        assertTrue(BASE64.contains(new byte[0]));
    }

    @Test
    void twoSpellingsOfTheSameOctetsAreOneValue() {
        RuntimeAtom<BytesType, byte[]> hex = atom(BytesType.in(Encoding.BASE16));
        assertEquals(hex.identity(hex.read("4d616e")), hex.identity(hex.read("4D616E")));
        assertNotEquals(hex.identity(hex.read("4d616e")), hex.identity(hex.read("4d616f")));
        assertNotEquals(hex.read("4d616e"), hex.read("4D616E"));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        RuntimeAtom<BytesType, byte[]> bytes = BASE64;
        assertEquals(Set.of(byte[].class, String.class), bytes.readTypes());
        assertEquals(Set.of(byte[].class, String.class), bytes.writeTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(bytes, Integer.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(bytes, char[].class));
        assertThrows(AtomBindException.class, () -> bytes.bindWriterTo(java.nio.ByteBuffer.class));
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(bytes, Integer.class)).getMessage();
        assertTrue(refusal.contains("byte[]") && refusal.contains("java.lang.String"), refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        RuntimeAtom<BytesType, byte[]> bytes = BASE64;
        assertEquals(AtomCarriage.STRING, bytes.carriage());
    }

    @Test
    void theNamedAtomCarriesTheRegistrationAndTheLibrarysConstantDoesNot() throws Throwable {
        RuntimeAtom<?, ?> named = DIGESTS.atoms().constructors().instance("bytes");
        assertSame(BytesAtom.class, named.getClass());
        assertSame(BytesType.UNCONSTRAINED, named.definition());
        assertEquals(Set.of(byte[].class, String.class, Digest.class), named.readTypes());
        assertEquals(Set.of(byte[].class, String.class, Digest.class), named.writeTypes());
        Digest digest = (Digest) TextReads.bind(named, Digest.class).invokeExact((CharSequence) "TWFu");
        assertArrayEquals(MAN, digest.octets());
        StringBuilder sink = new StringBuilder();
        named.bindWriterTo(Digest.class).invokeExact(sink, digest);
        assertEquals("TWFu", sink.toString());
        assertEquals(Set.of(byte[].class, String.class), BASE64.readTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(BASE64,Digest.class));
        assertThrows(AtomBindException.class, () -> BASE64.bindWriterTo(Digest.class));
    }
}
