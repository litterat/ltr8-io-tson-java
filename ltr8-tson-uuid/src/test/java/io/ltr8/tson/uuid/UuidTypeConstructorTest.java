package io.ltr8.tson.uuid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.tson.schema.atom.AtomBindException;
import io.ltr8.tson.schema.TsonLibrary;
import io.ltr8.tson.schema.atom.AtomCarriage;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.uuid.UuidTypeConstructor.UuidAtom;
import io.ltr8.tson.uuid.schema.UuidType;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UuidTypeConstructorTest {

    /** {@code uuid}, the library's named atom. */
    private static final UuidAtom UNCONSTRAINED =
            (UuidAtom) TsonUuid.LIBRARY.atoms().constructors().instance("uuid");

    private static final String V4 = "9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09";
    private static final String V4_UPPER = "9F1C8E2A-4B7D-4E6F-9A3B-2C5D8E7F1A09";

    /** A caller's own value class, read and written through the atom's format. */
    record Bits(long most, long least) {
    }

    /** uuid.tn's library, its UUID constructor registering the caller's {@link Bits} both ways. */
    private static final TsonLibrary BITS = bits();

    private static TsonLibrary bits() {
        var uuid = TsonUuid.builder();
        uuid.constructor(UuidTypeConstructor.class)
                .reads(Bits.class, (atom, text, begin, end) -> {
                    UUID read = atom.format().readUuid(text, begin, end);
                    return new Bits(read.getMostSignificantBits(), read.getLeastSignificantBits());
                })
                .writes(Bits.class, (atom, sink, bits) -> atom.format().write(sink, bits.most(), bits.least()));
        return uuid.build();
    }

    private static UuidAtom version(long... versions) {
        return atom(UuidType.ofVersions(versions));
    }

    private static UuidAtom atom(UuidType definition) {
        return (UuidAtom) TsonUuid.LIBRARY.atoms().constructors().construct(definition);
    }

    private static UuidType variants(UuidType.Variant... variants) {
        return new UuidType(Optional.of(List.of(variants)), Optional.empty(), UuidType.Form.HYPHENATED);
    }

    private static void assertSameRefusal(AtomTypeException expected, AtomTypeException actual) {
        assertSame(expected.getClass(), actual.getClass());
        assertEquals(expected.getMessage(), actual.getMessage());
        assertEquals(expected.expected(), actual.expected());
    }

    @Test
    void uuidIsFoundByNameAndItsConstructorByItsRecord() {
        assertSame(UuidAtom.class, UNCONSTRAINED.getClass());
        assertSame(UuidType.UNCONSTRAINED, UNCONSTRAINED.definition());
        assertSame(UuidType.class, UuidTypeConstructor.builder().build().definitionClass());
    }

    @Test
    void theNaturalReadIsAUuidInEitherCase() {
        assertEquals(UUID.fromString(V4), UNCONSTRAINED.read(V4));
        assertEquals(UUID.fromString(V4), UNCONSTRAINED.read(V4_UPPER));
        assertSame(UUID.class, UNCONSTRAINED.naturalType());
    }

    @Test
    void theNaturalWriteAppendsLowerCase() {
        StringBuilder sink = new StringBuilder("id=");
        UNCONSTRAINED.write(sink, UUID.fromString(V4_UPPER));
        assertEquals("id=" + V4, sink.toString());
    }

    @Test
    void aUuidPositionBindsTheNaturalReadAndWrite() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, UUID.class);
        assertEquals(MethodType.methodType(UUID.class, CharSequence.class), read.type());
        assertEquals(UUID.fromString(V4), (UUID) read.invokeExact((CharSequence) V4_UPPER));
        assertEquals(UUID.fromString(V4), (UUID) read.invokeExact((CharSequence) V4));
        MethodHandle write = UNCONSTRAINED.bindWriterTo(UUID.class);
        assertEquals(MethodType.methodType(void.class, StringBuilder.class, UUID.class), write.type());
        StringBuilder sink = new StringBuilder();
        write.invokeExact(sink, UUID.fromString(V4));
        assertEquals(V4, sink.toString());
    }

    @Test
    void anObjectPositionBindsTheNaturalReadAndWrite() throws Throwable {
        RuntimeAtom<UuidType, UUID> uuid = UNCONSTRAINED;
        assertEquals(UUID.fromString(V4), (Object) TextReads.bind(uuid, Object.class).invokeExact((CharSequence) V4));
        StringBuilder sink = new StringBuilder();
        uuid.bindWriterTo(Object.class).invokeExact(sink, (Object) UUID.fromString(V4));
        assertEquals(V4, sink.toString());
    }

    @Test
    void aTextIsReadAndWrittenAsItIsWrittenOnceJudged() throws Throwable {
        MethodHandle read = TextReads.bind(UNCONSTRAINED, String.class);
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        assertEquals(MethodType.methodType(String.class, CharSequence.class), read.type());
        for (String text : List.of(V4, V4_UPPER, "9f1C8e2A-4b7d-4e6f-9a3b-2c5d8e7f1a09")) {
            String held = (String) read.invokeExact((CharSequence) text);
            assertEquals(text, held);
            StringBuilder sink = new StringBuilder();
            write.invokeExact(sink, held);
            assertEquals(text, sink.toString());
        }
        assertThrows(AtomParseException.class,
                () -> { String unused = (String) read.invokeExact((CharSequence) "1-2-3-4-5"); });
        StringBuilder sink = new StringBuilder("v=");
        assertThrows(AtomParseException.class, () -> { write.invokeExact(sink, "1-2-3-4-5"); });
        assertEquals("v=", sink.toString());
    }

    @Test
    void aMalformedTextIsRefusedInTheFamilysOwnWordsOnEveryReadAndOnTheTextWrite() throws Throwable {
        AtomParseException refused = assertThrows(AtomParseException.class, () -> UNCONSTRAINED.read("1-2-3-4-5"));
        assertEquals("\"1-2-3-4-5\" is not a valid UUID -- expected RFC 9562's 8-4-4-4-12 hex-and-hyphen form (§5.5)",
                refused.getMessage());
        assertEquals("a UUID", refused.expected());
        MethodHandle read = TextReads.bind(UNCONSTRAINED, UUID.class);
        assertSameRefusal(refused, assertThrows(AtomParseException.class,
                () -> { UUID unused = (UUID) read.invokeExact((CharSequence) "1-2-3-4-5"); }));
        MethodHandle write = UNCONSTRAINED.bindWriterTo(String.class);
        assertSameRefusal(refused, assertThrows(AtomParseException.class,
                () -> { write.invokeExact(new StringBuilder(), "1-2-3-4-5"); }));
    }

    @Test
    void aSliceInTheMiddleOfALongerTextReadsAsThatTextAlone() {
        assertEquals(UNCONSTRAINED.read(V4), UNCONSTRAINED.read("id=" + V4 + ";", 3, 3 + V4.length()));
        assertSameRefusal(assertThrows(AtomParseException.class, () -> UNCONSTRAINED.read("1-2-3-4-5")),
                assertThrows(AtomParseException.class, () -> UNCONSTRAINED.read("id=1-2-3-4-5;", 3, 12)));
        RuntimeAtom<UuidType, UUID> v1 = version(1);
        assertSameRefusal(assertThrows(AtomValidationException.class, () -> v1.read(V4)),
                assertThrows(AtomValidationException.class, () -> v1.read("id=" + V4 + ";", 3, 3 + V4.length())));
    }

    /** {@code UUID.fromString} admits each of these, which RFC 9562's canonical grouping does not. */
    @Test
    void aTextOutsideTheCanonicalFormIsAParseRefusal() {
        for (String text : List.of("9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a0", "9f1c8e2a4b7d4e6f9a3b2c5d8e7f1a09",
                "9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7fzz09", "not-a-uuid")) {
            assertThrows(AtomParseException.class, () -> UNCONSTRAINED.read(text), text);
        }
    }

    @Test
    void aVersionIsRefusedInTheFamilysOwnWordsOnReadAndOnWrite() throws Throwable {
        RuntimeAtom<UuidType, UUID> v1 = version(1);
        AtomValidationException refused = assertThrows(AtomValidationException.class, () -> v1.read(V4));
        assertEquals("\"" + V4 + "\" is version 4, expected version 1", refused.getMessage());
        assertEquals("version 1", refused.expected());
        MethodHandle write = v1.bindWriterTo(UUID.class);
        StringBuilder sink = new StringBuilder("v=");
        assertSameRefusal(refused, assertThrows(AtomValidationException.class,
                () -> { write.invokeExact(sink, UUID.fromString(V4)); }));
        assertEquals("v=", sink.toString());
        assertEquals(UUID.fromString(V4), version(4).read(V4));
    }

    /** The fourth group's first digit is 1: the variant is not RFC 9562's, though the version digit reads 4. */
    @Test
    void anotherVariantHasNoVersionAndIsRefusedInTheFamilysOwnWords() {
        String ncs = "9f1c8e2a-4b7d-4e6f-1a3b-2c5d8e7f1a09";
        AtomValidationException refused = assertThrows(AtomValidationException.class, () -> version(4).read(ncs));
        assertEquals("\"" + ncs + "\" is not of RFC 9562's variant and has no version, expected version 4",
                refused.getMessage());
        assertEquals("version 4", refused.expected());
    }

    @Test
    void theVersionFacetAdmitsEveryVariantDigitOfRfc9562AndNoOther() {
        RuntimeAtom<UuidType, UUID> v4 = version(4);
        for (char variant : "0123456789abcdef".toCharArray()) {
            String text = "9f1c8e2a-4b7d-4e6f-" + variant + "a3b-2c5d8e7f1a09";
            if ("89ab".indexOf(variant) >= 0) {
                assertEquals(UUID.fromString(text), v4.read(text), text);
            } else {
                assertThrows(AtomValidationException.class, () -> v4.read(text), text);
            }
        }
    }

    @Test
    void theNilAndMaxUuidsHaveNoVersionUnderAnyFacet() {
        String nil = "00000000-0000-0000-0000-000000000000";
        String max = "ffffffff-ffff-ffff-ffff-ffffffffffff";
        assertThrows(AtomValidationException.class, () -> version(0).read(nil));
        assertThrows(AtomValidationException.class, () -> version(15).read(max));
        assertEquals(UUID.fromString(nil), UNCONSTRAINED.read(nil));
        assertEquals(UUID.fromString(max), UNCONSTRAINED.read(max));
    }

    /** {@code UuidType}'s coherence refuses each at schema load, so an atom is never built from one. */
    @Test
    void aVersionNoUuidCanHaveIsAnInvariantBroken() {
        for (long version : new long[] {-1, 16, 99, Long.MAX_VALUE}) {
            assertThrows(IllegalStateException.class, () -> version(version), "" + version);
        }
        assertThrows(IllegalStateException.class, () -> atom(new UuidType(
                Optional.of(List.of(UuidType.Variant.NCS_COMPATIBLE)), Optional.of(List.of(4L)),
                UuidType.Form.HYPHENATED)));
        version(0);
        version(15);
    }

    @Test
    void versionsAdmitsAnyMemberAndRefusesTheRestNamingThemAll() {
        RuntimeAtom<UuidType, UUID> v4v7 = version(4, 7);
        String v7 = "017f22e2-79b0-7cc3-98c4-dc0c0c07398f";
        assertEquals(UUID.fromString(V4), v4v7.read(V4));
        assertEquals(UUID.fromString(v7), v4v7.read(v7));
        String v1 = "c232ab00-9414-11ec-b3c8-9f6bdeced846";
        AtomValidationException refused = assertThrows(AtomValidationException.class, () -> v4v7.read(v1));
        assertEquals("\"" + v1 + "\" is version 1, expected version 4 or 7", refused.getMessage());
        assertEquals("version 4 or 7", refused.expected());
        assertEquals("version 1, 4 or 7", assertThrows(AtomValidationException.class,
                () -> version(1, 4, 7).read("00000000-0000-6000-8000-000000000000")).expected());
    }

    @Test
    void variantsAdmitsAnyMemberAndRefusesTheRestInTheFamilysOwnWords() {
        String ncs = "9f1c8e2a-4b7d-4e6f-1a3b-2c5d8e7f1a09";
        RuntimeAtom<UuidType, UUID> ietf = atom(variants(UuidType.Variant.IETF));
        assertEquals(UUID.fromString(V4), ietf.read(V4));
        AtomValidationException refused = assertThrows(AtomValidationException.class, () -> ietf.read(ncs));
        assertEquals("\"" + ncs + "\" is of variant NCS_COMPATIBLE, expected variant IETF", refused.getMessage());
        assertEquals("variant IETF", refused.expected());
        RuntimeAtom<UuidType, UUID> either = atom(variants(UuidType.Variant.NCS_COMPATIBLE, UuidType.Variant.IETF));
        assertEquals(UUID.fromString(ncs), either.read(ncs));
        assertEquals("variant MICROSOFT_COMPATIBLE or RESERVED_FUTURE", assertThrows(AtomValidationException.class,
                () -> atom(variants(UuidType.Variant.MICROSOFT_COMPATIBLE, UuidType.Variant.RESERVED_FUTURE)).read(V4))
                .expected());
    }

    @Test
    void aFormReadsAndWritesItsOwnTextOfOneValue() {
        UUID value = UUID.fromString(V4);
        Map<UuidType.Form, String> texts = Map.of(UuidType.Form.HYPHENATED, V4,
                UuidType.Form.COMPACT, V4.replace("-", ""), UuidType.Form.BRACED, "{" + V4 + "}");
        for (UuidType.Form form : UuidType.Form.values()) {
            UuidAtom atom = atom(new UuidType(Optional.empty(), Optional.empty(), form));
            String own = texts.get(form);
            assertEquals(value, atom.read(own), form.name());
            assertEquals(value, atom.read(own.toUpperCase(Locale.ROOT)), form.name());
            StringBuilder sink = new StringBuilder();
            atom.write(sink, value);
            assertEquals(own, sink.toString(), form.name());
            for (UuidType.Form other : UuidType.Form.values()) {
                if (other != form) {
                    AtomParseException refused = assertThrows(AtomParseException.class,
                            () -> atom.read(texts.get(other)), form + " reading " + other);
                    assertTrue(form == UuidType.Form.HYPHENATED || refused.getMessage().contains("form: " + form),
                            refused.getMessage());
                }
            }
        }
    }

    @Test
    void aFormsFacetStillJudgesTheValue() {
        UuidAtom braced = atom(new UuidType(Optional.empty(), Optional.of(List.of(7L)), UuidType.Form.BRACED));
        assertEquals("version 7", assertThrows(AtomValidationException.class, () -> braced.read("{" + V4 + "}"))
                .expected());
    }

    @Test
    void membershipIsTheFormatsVerdictWithTheDiagnosticOfARead() {
        RuntimeAtom<UuidType, UUID> v1 = version(1);
        UUID v4 = UUID.fromString(V4);
        assertFalse(v1.contains(v4));
        assertTrue(version(4).contains(v4));
        assertTrue(UNCONSTRAINED.contains(new UUID(0, 0)));
        assertFalse(version(0).contains(new UUID(0, 0)));
        AtomValidationException value = assertThrows(AtomValidationException.class, () -> v1.validate(v4));
        assertSameRefusal(assertThrows(AtomValidationException.class, () -> v1.read(V4)), value);
    }

    @Test
    void twoSpellingsOfOneUuidAreOneValue() {
        RuntimeAtom<UuidType, UUID> uuid = UNCONSTRAINED;
        assertEquals(uuid.identity(uuid.read(V4)), uuid.identity(uuid.read(V4_UPPER)));
        assertNotEquals(uuid.identity(uuid.read(V4)), uuid.identity(uuid.read("00000000-0000-0000-0000-000000000000")));
    }

    @Test
    void anUnofferedTypeIsRefusedNamingTheOffered() {
        RuntimeAtom<UuidType, UUID> uuid = UNCONSTRAINED;
        assertEquals(Set.of(UUID.class, String.class), uuid.readTypes());
        assertEquals(Set.of(UUID.class, String.class), uuid.writeTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(uuid, Integer.class));
        assertThrows(AtomBindException.class, () -> TextReads.bind(uuid, long.class));
        assertThrows(AtomBindException.class, () -> uuid.bindWriterTo(byte[].class));
        String refusal = assertThrows(AtomBindException.class, () -> TextReads.bind(uuid, Integer.class)).getMessage();
        assertTrue(refusal.contains("java.util.UUID") && refusal.contains("java.lang.String"), refusal);
    }

    @Test
    void theFactsFollowTheDefinition() {
        RuntimeAtom<UuidType, UUID> uuid = UNCONSTRAINED;
        assertEquals(AtomCarriage.STRING, uuid.carriage());
    }

    @Test
    void theNamedAtomCarriesTheRegistrationAndTheLibrarysConstantDoesNot() throws Throwable {
        RuntimeAtom<?, ?> named = BITS.atoms().constructors().instance("uuid");
        assertSame(UuidAtom.class, named.getClass());
        assertSame(UuidType.UNCONSTRAINED, named.definition());
        assertEquals(Set.of(UUID.class, String.class, Bits.class), named.readTypes());
        assertEquals(Set.of(UUID.class, String.class, Bits.class), named.writeTypes());
        Bits bits = (Bits) TextReads.bind(named, Bits.class).invokeExact((CharSequence) V4_UPPER);
        assertEquals(UUID.fromString(V4), new UUID(bits.most(), bits.least()));
        StringBuilder sink = new StringBuilder();
        named.bindWriterTo(Bits.class).invokeExact(sink, bits);
        assertEquals(V4, sink.toString());
        RuntimeAtom<?, ?> constant = TsonUuid.LIBRARY.atoms().constructors().instance("uuid");
        assertSame(UuidType.UNCONSTRAINED, constant.definition());
        assertEquals(Set.of(UUID.class, String.class), constant.readTypes());
        assertThrows(AtomBindException.class, () -> TextReads.bind(constant, Bits.class));
        assertThrows(AtomBindException.class, () -> constant.bindWriterTo(Bits.class));
    }
}
