package io.ltr8.tson.atom.parser;

import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import org.junit.jupiter.api.Test;
import java.util.Optional;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UuidParserTest {

    private static String token(String text) {
        return text;
    }

    @Test
    void acceptsCanonicalLowercaseForm() {
        UUID expected = UUID.fromString("9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09");
        assertEquals(expected, UuidParser.UNCONSTRAINED.read(token("9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09")));
    }

    @Test
    void acceptsUppercaseHexDigits() {
        UUID expected = UUID.fromString("9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09");
        assertEquals(expected, UuidParser.UNCONSTRAINED.read(token("9F1C8E2A-4B7D-4E6F-9A3B-2C5D8E7F1A09")));
    }

    @Test
    void allZerosIsValid() {
        UUID expected = UUID.fromString("00000000-0000-0000-0000-000000000000");
        assertEquals(expected, UuidParser.UNCONSTRAINED.read(token("00000000-0000-0000-0000-000000000000")));
    }

    // ── UUID.fromString is more lenient than RFC 9562's canonical grouping -- confirm we reject
    // what it would silently accept (empirically verified before writing UuidParser at all). ──

    @Test
    void unpaddedGroupsAreRejectedEvenThoughUuidFromStringAcceptsThem() {
        assertThrows(AtomParseException.class, () -> UuidParser.UNCONSTRAINED.read(token("1-2-3-4-5")));
    }

    @Test
    void shortGroupIsRejectedEvenThoughUuidFromStringAcceptsIt() {
        // One hex digit short in the last group -- UUID.fromString silently reinterprets group
        // boundaries and still succeeds; the canonical-shape check must not.
        assertThrows(AtomParseException.class,
                () -> UuidParser.UNCONSTRAINED.read(token("9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a0")));
    }

    @Test
    void noHyphensAtAllIsRejected() {
        assertThrows(AtomParseException.class, () -> UuidParser.UNCONSTRAINED.read(token("9f1c8e2a4b7d4e6f9a3b2c5d8e7f1a09")));
    }

    @Test
    void nonHexCharacterIsRejected() {
        assertThrows(AtomParseException.class,
                () -> UuidParser.UNCONSTRAINED.read(token("9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7fzz09")));
    }

    @Test
    void nonUuidTokenIsAParseError() {
        assertThrows(AtomParseException.class, () -> UuidParser.UNCONSTRAINED.read(token("not-a-uuid")));
    }

    // ── version constraint (unexercised by the built-in instance, but implemented) ─────────

    @Test
    void versionConstraintAcceptsMatchingVersion() {
        // A real version-4 (random) UUID: the version nibble (13th hex digit) is '4'.
        String v4 = "9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09";
        UuidParser type = new UuidParser(Optional.of(4L));
        assertEquals(UUID.fromString(v4), type.read(token(v4)));
    }

    @Test
    void versionConstraintRejectsMismatchedVersion() {
        String v4 = "9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09";
        UuidParser type = new UuidParser(Optional.of(1L));
        assertThrows(AtomValidationException.class, () -> type.read(token(v4)));
    }

    // ── read(token, target) via AtomType's default ──────────────────────────────────────────

    @Test
    void readWithMatchingTargetReturnsTheValue() {
        String text = "9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09";
        assertEquals(UUID.fromString(text), UuidParser.UNCONSTRAINED.boundTo(UUID.class).orElseThrow().read(token(text)));
    }

    @Test
    void aTargetTheFamilyDoesNotReachIsRefusedBeforeAnyValue() {
        // Empty rather than a thrown refusal: the answer does not depend on a value, so it is available
        // where the reader is built. A text target is admitted -- this family's wire form is text.
        assertTrue(UuidParser.UNCONSTRAINED.boundTo(Integer.class).isEmpty());
        assertTrue(UuidParser.UNCONSTRAINED.boundTo(UUID.class).isPresent());
        assertTrue(UuidParser.UNCONSTRAINED.boundTo(String.class).isPresent());
    }

    @Test
    void writeRoundTripsThroughRead() {
        String text = "9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09";
        assertEquals(text, UuidParser.UNCONSTRAINED.write(UuidParser.UNCONSTRAINED.read(token(text))));
    }

    // ── the refusals, stated exactly ───────────────────────────────────────────────────────

    @Test
    void aMalformedUuidIsRefusedInTheFamilysOwnWords() {
        AtomParseException refusal = assertThrows(AtomParseException.class,
                () -> UuidParser.UNCONSTRAINED.read(token("1-2-3-4-5")));
        assertEquals("\"1-2-3-4-5\" is not a valid UUID -- expected RFC 9562's 8-4-4-4-12 hex-and-hyphen form (§5.5)",
                refusal.getMessage());
        assertEquals("a UUID", refusal.expected());
    }

    @Test
    void aVersionMismatchIsRefusedInTheFamilysOwnWords() {
        UuidParser type = new UuidParser(Optional.of(1L));
        AtomValidationException refusal = assertThrows(AtomValidationException.class,
                () -> type.read(token("9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09")));
        assertEquals("\"9f1c8e2a-4b7d-4e6f-9a3b-2c5d8e7f1a09\" is version 4, expected version 1", refusal.getMessage());
        assertEquals("version 1", refusal.expected());
    }

    // ── the version facet and the variant ──────────────────────────────────────────────────

    @Test
    void aUuidOfAnotherVariantHasNoVersionAndIsRefusedInTheFamilysOwnWords() {
        // The fourth group's first digit is 1: the variant is not RFC 9562's, though the version digit reads 4.
        String ncs = "9f1c8e2a-4b7d-4e6f-1a3b-2c5d8e7f1a09";
        UuidParser type = new UuidParser(Optional.of(4L));
        AtomValidationException refusal = assertThrows(AtomValidationException.class, () -> type.read(token(ncs)));
        assertEquals("\"" + ncs + "\" is not of RFC 9562's variant and has no version, expected version 4",
                refusal.getMessage());
        assertEquals("version 4", refusal.expected());
    }

    @Test
    void theVersionFacetAdmitsEveryVariantDigitOfRfc9562AndNoOther() {
        UuidParser type = new UuidParser(Optional.of(4L));
        for (char variant : "0123456789abcdef".toCharArray()) {
            String text = "9f1c8e2a-4b7d-4e6f-" + variant + "a3b-2c5d8e7f1a09";
            if ("89ab".indexOf(variant) >= 0) {
                assertEquals(UUID.fromString(text), type.read(token(text)), text);
            } else {
                assertThrows(AtomValidationException.class, () -> type.read(token(text)), text);
            }
        }
    }

    @Test
    void aVersionNoUuidCanHaveIsAnInvariantBrokenWhenItReachesAReader() {
        // UuidType's coherence refuses it at schema load, so a reader never sees one.
        for (long version : new long[] {-1, 16, 99, Long.MAX_VALUE}) {
            assertThrows(IllegalStateException.class, () -> new UuidParser(Optional.of(version)), "" + version);
        }
        new UuidParser(Optional.of(0L));
        new UuidParser(Optional.of(15L));
    }

    @Test
    void theNilAndMaxUuidsHaveNoVersionUnderAnyFacet() {
        String nil = "00000000-0000-0000-0000-000000000000";
        String max = "ffffffff-ffff-ffff-ffff-ffffffffffff";
        assertThrows(AtomValidationException.class, () -> new UuidParser(Optional.of(0L)).read(token(nil)));
        assertThrows(AtomValidationException.class, () -> new UuidParser(Optional.of(15L)).read(token(max)));
        assertEquals(UUID.fromString(nil), UuidParser.UNCONSTRAINED.read(token(nil)));
        assertEquals(UUID.fromString(max), UuidParser.UNCONSTRAINED.read(token(max)));
    }
}
