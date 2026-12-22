package io.ltr8.tson.base;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchemaReferenceTest {

    private static final String SHA_ABC = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    private static final String ZEROS = "0".repeat(64);

    private static String identity(String text) {
        return SchemaReference.parse(text).identity();
    }

    private static void refused(String text) {
        assertThrows(SchemaValidationException.class, () -> SchemaReference.parse(text), text);
    }

    @Test
    void theIdentityIsTheHostPlusThePath() {
        SchemaReference reference = SchemaReference.parse("https://tson.io/2027/41/m/meta.tn");
        assertEquals("tson.io/2027/41/m/meta.tn", reference.identity());
        assertEquals(Optional.of("tson.io"), reference.host());
        assertEquals("/2027/41/m/meta.tn", reference.path());
        assertTrue(reference.isHosted());
        assertEquals(Optional.empty(), reference.pin());
    }

    @Test
    void theSchemeIsNoPartOfTheValue() {
        assertEquals(SchemaReference.parse("https://tson.io/2027/41/m/meta.tn"),
                SchemaReference.parse("HTTP://tson.io/2027/41/m/meta.tn"));
        assertEquals("https://tson.io/m/meta.tn", SchemaReference.parse("http://tson.io/m/meta.tn").toString());
    }

    /** Two spellings of one identity name one document; they are one value only when their pins agree too. */
    @Test
    void thePinIsPartOfTheValueAndNotOfTheIdentity() {
        SchemaReference plain = SchemaReference.parse("https://example.test/x.tn");
        SchemaReference pinned = SchemaReference.parse("http://example.test/x.tn?sha256=" + SHA_ABC);
        assertTrue(plain.sameDocument(pinned));
        assertNotEquals(plain, pinned);
        assertEquals(Optional.of(SHA_ABC), pinned.pin());
        assertEquals(pinned, SchemaReference.parse("https://Example.TEST/x.tn?sha256=" + SHA_ABC));
        assertEquals(pinned.hashCode(), SchemaReference.parse("https://Example.TEST/x.tn?sha256=" + SHA_ABC)
                .hashCode());
        assertFalse(plain.sameDocument(SchemaReference.parse("https://example.test/y.tn")));
    }

    @Test
    void theCanonicalTextReadsBackAsTheSameValue() {
        for (String text : new String[] {
                "HTTP://Example.COM/sch%c3%a9mas/a%2fb.tn?sha256=" + SHA_ABC,
                "file:///local/orders.tn",
                "https://[2001:DB8:0:0:0:0:0:1]/x.tn",
        }) {
            SchemaReference value = SchemaReference.parse(text);
            assertEquals(value, SchemaReference.parse(value.toString()), text);
        }
        assertEquals("https://example.com/sch\u00E9mas/a%2Fb.tn?sha256=" + SHA_ABC,
                SchemaReference.parse("HTTP://Example.COM/sch%c3%a9mas/a%2fb.tn?sha256=" + SHA_ABC).toString());
        assertEquals("/local/orders.tn", SchemaReference.parse("file:///local/orders.tn").toString());
    }

    /** A host is a host-name value, so every spelling of one is one identity, in an !!id as in an !!import. */
    @Test
    void anyHostSpellingNamesOneIdentity() {
        assertEquals("tson.io/2027/41/m/meta.tn", identity("https://Tson.IO/2027/41/m/meta.tn"));
        assertEquals("b\u00FCcher.example/x.tn", identity("https://xn--bcher-kva.example/x.tn"));
        assertEquals("[2001:db8::1]/x.tn", identity("https://[2001:db8:0:0:0:0:0:1]/x.tn"));
        assertEquals("192.0.2.1/x.tn", identity("https://192.0.2.1/x.tn"));
    }

    @Test
    void aReferenceLongerThanTheLibraryReadsIsALimitAndNoVerdict() {
        String prefix = "https://tson.io/";
        String longest = prefix + "a".repeat(8_192 - prefix.length());
        assertEquals("tson.io/" + "a".repeat(8_192 - prefix.length()), identity(longest));
        LimitExceededException refused = assertThrows(LimitExceededException.class,
                () -> SchemaReference.parse(longest + "a"));
        assertEquals(8_192, refused.limit());
    }

    @Test
    void aReservedEncodingIsKeptInUppercaseHex() {
        assertEquals("tson.io/2026%2F32/m/meta.tn", identity("https://tson.io/2026%2F32/m/meta.tn"));
        assertEquals("example.com/a%2Fb.tn", identity("https://example.com/a%2fb.tn"));
    }

    /** The reference's URI spelling -- A-labels, percent-encoded UTF-8 in either hex case -- names the same one. */
    @Test
    void theUriSpellingNamesTheSameIdentity() {
        assertEquals("\u4F8B\u3048.test/\u6CE8\u6587.tn", identity("https://\u4F8B\u3048.test/\u6CE8\u6587.tn"));
        assertEquals("example.test/\u6CE8.tn", identity("https://example.test/%E6%B3%A8.tn"));
        assertEquals("example.test/\u6CE8.tn", identity("https://example.test/%e6%b3%a8.tn"));
    }

    @Test
    void theUriSpellingIsTheOtherDirection() {
        assertEquals("https://xn--bcher-kva.example/sch%C3%A9mas/x.tn?sha256=" + SHA_ABC,
                SchemaReference.parse("http://b\u00FCcher.example/sch\u00E9mas/x.tn?sha256=" + SHA_ABC).uri());
        assertEquals("https://[2001:db8::1]/x.tn", SchemaReference.parse("https://[2001:DB8:0:0:0:0:0:1]/x.tn").uri());
        assertEquals("/local/orders.tn", SchemaReference.parse("file:/local/orders.tn").uri());
    }

    /**
     * A reference with no host names a library entry by its path (§2.2.1), which must be absolute so that it is never
     * an identity a host and path also spell.
     */
    @Test
    void aLocalReferenceIsItsAbsolutePath() {
        SchemaReference local = SchemaReference.parse("/local/orders.tn?sha256=" + SHA_ABC);
        assertFalse(local.isHosted());
        assertEquals(Optional.empty(), local.host());
        assertEquals("/local/orders.tn", local.identity());
        assertEquals("/local/orders.tn", identity("file:/local/orders.tn"));
        assertEquals("/local/orders.tn", identity("file:///local/orders.tn"));
        assertEquals("/local/orders.tn?sha256=" + SHA_ABC, local.toString());
    }

    @Test
    void whatHasNoIriFormIsRefused() {
        for (String text : new String[] {
                "https://example.com/%FF.tn",                    // not UTF-8
                "https://example.com/%E2%80%8F.tn",              // an encoded bidi control
                "https://example.com/sche\u0301mas/x.tn",        // not NFC
                "https://example.com/sche%CC%81mas/x.tn",        // not NFC, encoded
                "https://_x.example/x.tn",                       // not a host name
                "https://b%C3%BCcher.example/x.tn",              // a percent-encoded host
                "https://B\u00DCCHER.example/x.tn",              // uppercase beyond ASCII
                "https://[v1.x]/x.tn",                           // IPvFuture
                "https://[fe80::1%25eth0]/x.tn",                 // a zone: not even an IRI-reference
                "https://example.com/%41.tn",                    // an encoded unreserved character
                "https://tson.io/2026/../m/meta.tn",             // a dot-segment
                "not a uri",                                     // not an IRI-reference
        }) {
            refused(text);
        }
    }

    /** The constraints on the IRI reference: what a schema reference is not, though an IRI reference may be. */
    @Test
    void theIriReferenceIsConstrained() {
        for (String text : new String[] {
                "ftp://example.com/x.tn",                        // another scheme
                "urn:/x.tn",                                     // another scheme, no authority
                "mailto:someone@example.com",                    // another scheme, no path
                "file://example.com/x.tn",                       // a file: reference with a host
                "//example.com/x.tn",                            // a network-path reference
                "https:///x.tn",                                 // a hosted scheme with no host
                "https://example.com",                           // an empty path
                "",                                              // an empty reference
                "orders.tn",                                     // a relative path
                "tson.io/2027/41/m/meta.tn",                     // a relative path that looks like an identity
                "https://user@example.com/x.tn",                 // userinfo
                "https://example.com:443/x.tn",                  // a port
                "https://example.com/x.tn#section",              // a fragment
                "/local/orders.tn#x",                            // a fragment on a local reference
        }) {
            refused(text);
        }
    }

    /** The one query a schema reference takes is its pin, judged when the reference is read. */
    @Test
    void theQueryIsThePinAndNothingElse() {
        for (String text : new String[] {
                "https://example.com/x.tn?v=1",
                "https://example.com/x.tn?",
                "https://example.com/x.tn?sha256=" + SHA_ABC + "&",
                "https://example.com/x.tn?sha256=" + SHA_ABC + "&sha256=" + ZEROS,
                "https://example.com/x.tn?sha256=" + SHA_ABC + "&v=1",
                "https://example.com/x.tn?sha256=" + SHA_ABC.toUpperCase(),
                "https://example.com/x.tn?sha256=" + SHA_ABC.substring(1),
                "https://example.com/x.tn?sha256=",
                "https://example.com/x.tn?sha256",
                "https://example.com/x.tn?md5=abc",
                "/local/orders.tn?sha256=abc",
        }) {
            refused(text);
        }
    }

    @Test
    void aRefusalNamesTheTextAndTheRule() {
        SchemaValidationException e = assertThrows(SchemaValidationException.class,
                () -> SchemaReference.parse("ftp://example.com/x.tn"));
        assertEquals("'ftp://example.com/x.tn' has the scheme 'ftp'; a schema reference is written with http, https "
                + "or file, or with none -- it is no schema reference ([TSON-DATA] §2.2.1)", e.getMessage());
    }

    @Test
    void verifyPassesAMatchingPinOrNoPinAndRefusesAnotherHash() {
        SchemaReference.parse("https://x/s.tn?sha256=" + SHA_ABC).verify(Optional.of(SHA_ABC));
        SchemaReference.parse("https://x/s.tn").verify(Optional.empty());
        assertThrows(ContentHashMismatchException.class,
                () -> SchemaReference.parse("https://x/s.tn?sha256=" + ZEROS).verify(Optional.of(SHA_ABC)));
    }

    /** A pin with nothing to verify it against is refused: left unverified, it would read as verified. */
    @Test
    void verifyRefusesAPinWhereThereIsNoHash() {
        ContentHashMismatchException e = assertThrows(ContentHashMismatchException.class,
                () -> SchemaReference.parse("https://x/s.tn?sha256=" + SHA_ABC).verify(Optional.empty()));
        assertTrue(e.getMessage().contains("no content hash"), e.getMessage());
    }
}
