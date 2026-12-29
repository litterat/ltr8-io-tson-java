package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.tson.schema.atom.AtomConstructors;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.tson.internet.schema.HostnameType;
import io.ltr8.tson.internet.schema.IriType;
import io.ltr8.tson.internet.schema.UriType;
import io.ltr8.unicode.identifier.Normalization;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Each refusal of the host name, host, URI, IRI and MAC families, by its exception class, its message and its
 * {@code expected}: one per sentence the library words and one per facet. Characters beyond ASCII are escapes.
 */
class HostUriMacRefusalTextTest {

    private static final AtomConstructors ATOMS = TsonInternet.LIBRARY.atoms().constructors();
    private static final RuntimeAtom<?, ?> HOSTNAME = ATOMS.instance("hostname");
    private static final RuntimeAtom<?, ?> ASCII_HOSTNAME = ATOMS.construct(new HostnameType(HostnameType.SPEC, true));
    private static final RuntimeAtom<?, ?> HOST = ATOMS.instance("host");
    private static final RuntimeAtom<?, ?> URI = ATOMS.instance("uri");
    private static final RuntimeAtom<?, ?> URI_REFERENCE = ATOMS.instance("uri_reference");
    private static final RuntimeAtom<?, ?> IRI = ATOMS.instance("iri");
    private static final RuntimeAtom<?, ?> IRI_REFERENCE = ATOMS.instance("iri_reference");
    private static final RuntimeAtom<?, ?> MAC = ATOMS.instance("mac");
    private static final RuntimeAtom<?, ?> EUI64 = ATOMS.instance("eui64");

    private static final String LONG_LABEL = "a".repeat(64);
    private static final String LONG_NAME = ("a".repeat(63) + ".").repeat(3) + "a".repeat(62);

    private record Refusal(RuntimeAtom<?, ?> type, String text, Class<? extends AtomTypeException> kind, String message,
            String expected) {
    }

    private static Refusal refusal(RuntimeAtom<?, ?> type, String text, Class<? extends AtomTypeException> kind,
            String message, String expected) {
        return new Refusal(type, text, kind, message, expected);
    }

    private static void refuses(Class<? extends AtomTypeException> kind, String message, String expected,
            Executable read) {
        AtomTypeException thrown = assertThrows(kind, read);
        assertEquals(message, thrown.getMessage());
        assertEquals(expected, thrown.expected());
    }

    private static final List<Refusal> FORMAT = List.of(
            refusal(HOSTNAME, "", AtomParseException.class,
                    "\"\" is not a host name: it is empty, and a host name has at least one label",
                    "a host name"),
            refusal(HOSTNAME, "b%C3%BCcher.example", AtomParseException.class,
                    "\"b%C3%BCcher.example\" is not a host name: it is percent-encoded, which is URI syntax rather than a "
                    + "host name -- write the characters themselves",
                    "a host name"),
            refusal(HOSTNAME, "example.com.", AtomParseException.class,
                    "\"example.com.\" is not a host name: it ends with a dot, and a host name carries no trailing dot -- "
                    + "write \"example.com\"",
                    "a host name"),
            refusal(HOSTNAME, "a..b", AtomParseException.class,
                    "\"a..b\" is not a host name: it has an empty label -- two dots together, or a leading dot",
                    "a host name"),
            refusal(HOSTNAME, ".a", AtomParseException.class,
                    "\".a\" is not a host name: it has an empty label -- two dots together, or a leading dot",
                    "a host name"),
            refusal(HOSTNAME, "xn--abc.example", AtomParseException.class,
                    "\"xn--abc.example\" is not a host name: it has the A-label \"xn--abc\", whose U-label "
                    + "\"\\u0082\\u0081\\u0080\" holds U+0082, which IDNA2008 does not permit in a host name (RFC 5892)",
                    "a host name"),
            refusal(HOSTNAME, "xn--example-.example", AtomParseException.class,
                    "\"xn--example-.example\" is not a host name: it has the label \"xn--example-\", which begins "
                    + "'xn--' and "
                    + "is not an A-label: its rest does not decode to an internationalized label",
                    "a host name"),
            refusal(HOSTNAME, "xn--wca.example", AtomParseException.class,
                    "\"xn--wca.example\" is not a host name: it has the A-label \"xn--wca\", whose U-label \"\u00DC\" holds "
                    + "the uppercase U+00DC, and a host name has no uppercase beyond ASCII",
                    "a host name"),
            refusal(HOSTNAME, "_dmarc.example.com", AtomParseException.class,
                    "\"_dmarc.example.com\" is not a host name: it has the label \"_dmarc\", which holds '_', a DNS name "
                    + "character and not a host name one: a label is letters, digits and hyphens",
                    "a host name"),
            refusal(HOSTNAME, "a b.example", AtomParseException.class,
                    "\"a b.example\" is not a host name: it has the label \"a b\", which holds \" \", and a label is "
                    + "letters, "
                    + "digits and hyphens",
                    "a host name"),
            refusal(HOSTNAME, "-a.example", AtomParseException.class,
                    "\"-a.example\" is not a host name: it has the label \"-a\", which begins or ends with a hyphen",
                    "a host name"),
            refusal(HOSTNAME, "a-.example", AtomParseException.class,
                    "\"a-.example\" is not a host name: it has the label \"a-\", which begins or ends with a hyphen",
                    "a host name"),
            refusal(HOSTNAME, "ab--cd.example", AtomParseException.class,
                    "\"ab--cd.example\" is not a host name: it has the label \"ab--cd\", which has hyphens in its third and "
                    + "fourth places, which are reserved for A-labels (RFC 5890 \u00A72.3.1)",
                    "a host name"),
            refusal(HOSTNAME, "bu\u0308cher.example", AtomParseException.class,
                    "\"bu\u0308cher.example\" is not a host name: it has the label \"bu\u0308cher\", which is not in "
                    + "Normalization Form C -- write \"b\u00FCcher.example\"",
                    "a host name"),
            refusal(HOSTNAME, "ab--\u00E9.example", AtomParseException.class,
                    "\"ab--\u00E9.example\" is not a host name: it has the label \"ab--\u00E9\", which has hyphens in its "
                    + "third and fourth places (RFC 5891 \u00A74.2.3.1)",
                    "a host name"),
            refusal(HOSTNAME, "\u00E9-.example", AtomParseException.class,
                    "\"\u00E9-.example\" is not a host name: it has the label \"\u00E9-\", which begins or ends with a "
                    + "hyphen",
                    "a host name"),
            refusal(HOSTNAME, "\u0308a.example", AtomParseException.class,
                    "\"\u0308a.example\" is not a host name: it has the label \"\u0308a\", which begins with a "
                    + "combining mark "
                    + "(RFC 5891 \u00A74.2.3.2)",
                    "a host name"),
            refusal(HOSTNAME, "a\u200Db.example", AtomParseException.class,
                    "\"a\\u200Db.example\" is not a host name: it has the label \"a\\u200Db\", which holds U+200D where RFC "
                    + "5892's contextual rule for it does not hold",
                    "a host name"),
            refusal(HOSTNAME, "a\u0378.example", AtomParseException.class,
                    "\"a\u0378.example\" is not a host name: it has the label \"a\u0378\", which holds U+0378, which is not "
                    + "assigned in Unicode 16.0, this processor's version",
                    "a host name"),
            refusal(HOSTNAME, "B\u00DCCHER.example", AtomParseException.class,
                    "\"B\u00DCCHER.example\" is not a host name: it has the label \"B\u00DCCHER\", which holds the "
                    + "uppercase "
                    + "U+00DC, and a host name has no uppercase beyond ASCII -- write \"b\u00FCcher.example\"",
                    "a host name"),
            refusal(HOSTNAME, "\uFF45xample.com", AtomParseException.class,
                    "\"\uFF45xample.com\" is not a host name: it has the label \"\uFF45xample\", which holds U+FF45, which "
                    + "IDNA2008 does not permit in a host name (RFC 5892)",
                    "a host name"),
            refusal(HOSTNAME, LONG_LABEL + ".example", AtomParseException.class,
                    "\"" + "a".repeat(40) + "...\" is not a host name: it has the label \""
                    + LONG_LABEL.substring(0, 40) + "...\", which is 64 octets as an A-label, and a label is at most 63",
                    "a host name"),
            refusal(HOSTNAME, "192.0.2.1", AtomParseException.class,
                    "\"192.0.2.1\" is not a host name: it ends in a label beginning with a digit, and a host name's last "
                    + "label begins with a letter -- a dotted-quad is an IPv4 address, not a host name",
                    "a host name"),
            refusal(HOSTNAME, "1abc.\u0645\u062B\u0627\u0644", AtomParseException.class,
                    "\"1abc.\u0645\u062B\u0627\u0644\" is not a host name: it holds right-to-left text, and its label "
                    + "\"1abc\" breaks the Bidi rule: its first character is neither left-to-right nor right-to-left, "
                    + "which a label of a name holding right-to-left text must begin with (RFC 5893 \u00A72 rule 1)",
                    "a host name"),
            refusal(HOSTNAME, LONG_NAME, AtomParseException.class,
                    "\"" + "a".repeat(40) + "...\" is not a host name: it is 254 octets as A-labels, and a host name "
                    + "is at most 253",
                    "a host name"),
            refusal(ASCII_HOSTNAME, "b\u00FCcher.example", AtomValidationException.class,
                    "\"b\u00FCcher.example\" is an internationalized host name, and this type admits only names of ASCII "
                    + "labels (refuse_idn: true)",
                    "a host name with no internationalized label"),
            refusal(ASCII_HOSTNAME, "xn--bcher-kva.example", AtomValidationException.class,
                    "\"xn--bcher-kva.example\" is an internationalized host name, and this type admits only names of ASCII "
                    + "labels (refuse_idn: true)",
                    "a host name with no internationalized label"),
            refusal(HOST, "fe80::1%eth0", AtomParseException.class,
                    "\"fe80::1%eth0\" is not a host: it carries a zone identifier, which is local to one machine and not "
                    + "part of a host",
                    "a host name, an IPv4 address or an IPv6 address"),
            refusal(HOST, "[fe80::1%25eth0]", AtomParseException.class,
                    "\"[fe80::1%25eth0]\" is not a host: it carries a zone identifier, which is local to one machine "
                    + "and not "
                    + "part of a host",
                    "a host name, an IPv4 address or an IPv6 address"),
            refusal(HOST, "[::1", AtomParseException.class,
                    "\"[::1\" is not a host: it is not an IPv6 address, and a host holding ':' or '[' must be one",
                    "a host name, an IPv4 address or an IPv6 address"),
            refusal(HOST, "[::1]x", AtomParseException.class,
                    "\"[::1]x\" is not a host: it is not an IPv6 address, and a host holding ':' or '[' must be one",
                    "a host name, an IPv4 address or an IPv6 address"),
            refusal(HOST, "1::2::3", AtomParseException.class,
                    "\"1::2::3\" is not a host: it is not an IPv6 address, and a host holding ':' or '[' must be one",
                    "a host name, an IPv4 address or an IPv6 address"),
            refusal(HOST, "256.0.0.1", AtomParseException.class,
                    "\"256.0.0.1\" is not a host: it is not an IPv4 address, and a host name's last label begins with a "
                    + "letter",
                    "a host name, an IPv4 address or an IPv6 address"),
            refusal(HOST, "1.2.3", AtomParseException.class,
                    "\"1.2.3\" is not a host: it is not an IPv4 address, and a host name's last label begins with a letter",
                    "a host name, an IPv4 address or an IPv6 address"),
            refusal(HOST, "_bad.example", AtomParseException.class,
                    "\"_bad.example\" is not a host: it has the label \"_bad\", which holds '_', a DNS name character "
                    + "and not "
                    + "a host name one: a label is letters, digits and hyphens",
                    "a host name, an IPv4 address or an IPv6 address"),
            refusal(HOST, "", AtomParseException.class,
                    "\"\" is not a host: it is empty, and a host name has at least one label",
                    "a host name, an IPv4 address or an IPv6 address"),
            refusal(HOST, "example.com.", AtomParseException.class,
                    "\"example.com.\" is not a host: it ends with a dot, and a host name carries no trailing dot -- write "
                    + "\"example.com\"",
                    "a host name, an IPv4 address or an IPv6 address"),
            refusal(HOST, "::1]", AtomParseException.class,
                    "\"::1]\" is not a host: it is not an IPv6 address, and a host holding ':' or '[' must be one",
                    "a host name, an IPv4 address or an IPv6 address"),
            refusal(URI_REFERENCE, "https://example.com/caf\u00E9", AtomParseException.class,
                    "\"https://example.com/caf\u00E9\" has U+00E9 at index 23, beyond the US-ASCII of a URI (RFC 3986 "
                    + "\u00A72); an IRI is written !iri",
                    "a URI"),
            refusal(URI_REFERENCE, "a b\u00E9", AtomParseException.class,
                    "\"a b\u00E9\" has U+00E9 at index 3, beyond the US-ASCII of a URI (RFC 3986 \u00A72); an IRI is "
                    + "written "
                    + "!iri",
                    "a URI"),
            refusal(URI_REFERENCE, "a\u00E9:x", AtomParseException.class,
                    "\"a\u00E9:x\" has U+00E9 at index 1, beyond the US-ASCII of a URI (RFC 3986 \u00A72); an IRI is "
                    + "written "
                    + "!iri",
                    "a URI"),
            refusal(URI_REFERENCE, "//[::1]\u00E9", AtomParseException.class,
                    "\"//[::1]\u00E9\" has U+00E9 at index 7, beyond the US-ASCII of a URI (RFC 3986 \u00A72); an IRI is "
                    + "written !iri",
                    "a URI"),
            refusal(URI_REFERENCE, "//[\u00E9]", AtomParseException.class,
                    "\"//[\u00E9]\" has U+00E9 at index 3, beyond the US-ASCII of a URI (RFC 3986 \u00A72); an IRI is "
                    + "written !iri",
                    "a URI"),
            refusal(URI_REFERENCE, "//a:\u00E9", AtomParseException.class,
                    "\"//a:\u00E9\" has U+00E9 at index 4, beyond the US-ASCII of a URI (RFC 3986 \u00A72); an IRI is "
                    + "written !iri",
                    "a URI"),
            refusal(URI_REFERENCE, "http://a:b/", AtomParseException.class,
                    "\"http://a:b/\" is not a valid URI (RFC 3986): it has \"b\" at index 9 in the port, which is "
                    + "digits only",
                    "a URI"),
            refusal(URI_REFERENCE, "http://[::1/", AtomParseException.class,
                    "\"http://[::1/\" is not a valid URI (RFC 3986): it has an IP literal opened at index 7 and never "
                    + "closed",
                    "a URI"),
            refusal(URI_REFERENCE, "http://[::1]x/", AtomParseException.class,
                    "\"http://[::1]x/\" is not a valid URI (RFC 3986): it has \"x\" at index 12, where only a port may "
                    + "follow "
                    + "an IP literal",
                    "a URI"),
            refusal(URI_REFERENCE, "http://[1::2::3]/", AtomParseException.class,
                    "\"http://[1::2::3]/\" is not a valid URI (RFC 3986): it has \"[1::2::3]\", which is not an IPv6 "
                    + "address "
                    + "(RFC 3986 \u00A73.2.2)",
                    "a URI"),
            refusal(URI_REFERENCE, "http://[v1]/", AtomParseException.class,
                    "\"http://[v1]/\" is not a valid URI (RFC 3986): it has \"[v1]\", which is not an IPvFuture "
                    + "literal (RFC "
                    + "3986 \u00A73.2.2)",
                    "a URI"),
            refusal(URI_REFERENCE, "a:b/%4", AtomParseException.class,
                    "\"a:b/%4\" is not a valid URI (RFC 3986): it has a '%' at index 4 not followed by two hex digits",
                    "a URI"),
            refusal(URI_REFERENCE, "http://example.com/a b", AtomParseException.class,
                    "\"http://example.com/a b\" is not a valid URI (RFC 3986): it has \" \" at index 20, which a URI "
                    + "may not "
                    + "hold in the path",
                    "a URI"),
            refusal(URI_REFERENCE, "1a:b", AtomParseException.class,
                    "\"1a:b\" is not a valid URI (RFC 3986): it has ':' at index 2 in its first segment, which a relative "
                    + "reference may not hold (RFC 3986 \u00A74.2) and a scheme may not precede",
                    "a URI"),
            refusal(URI_REFERENCE, "http://u^@h/", AtomParseException.class,
                    "\"http://u^@h/\" is not a valid URI (RFC 3986): it has \"^\" at index 8, which a URI may not hold "
                    + "in the "
                    + "userinfo",
                    "a URI"),
            refusal(URI_REFERENCE, "a:b?q^", AtomParseException.class,
                    "\"a:b?q^\" is not a valid URI (RFC 3986): it has \"^\" at index 5, which a URI may not hold in "
                    + "the query",
                    "a URI"),
            refusal(URI_REFERENCE, "a:b#f#", AtomParseException.class,
                    "\"a:b#f#\" is not a valid URI (RFC 3986): it has \"#\" at index 5, which a URI may not hold in the "
                    + "fragment",
                    "a URI"),
            refusal(URI_REFERENCE, "http://h^/", AtomParseException.class,
                    "\"http://h^/\" is not a valid URI (RFC 3986): it has \"^\" at index 8, which a URI may not hold in the "
                    + "host",
                    "a URI"),
            refusal(URI, "foo/bar", AtomValidationException.class,
                    "\"foo/bar\" is a relative reference, and the type requires a scheme",
                    "an RFC 3986 URI"),
            refusal(IRI_REFERENCE, "https://example.com/\uE000", AtomParseException.class,
                    "\"https://example.com/\uE000\" is not a valid IRI (RFC 3987): it has U+E000 at index 20, a private-use "
                    + "character RFC 3987 admits only in the query",
                    "an IRI"),
            refusal(IRI_REFERENCE, "https://example.com/a#\uE000", AtomParseException.class,
                    "\"https://example.com/a#\uE000\" is not a valid IRI (RFC 3987): it has U+E000 at index 22, a "
                    + "private-use character RFC 3987 admits only in the query",
                    "an IRI"),
            refusal(IRI_REFERENCE, "https://example.com/\uFDD0", AtomParseException.class,
                    "\"https://example.com/\uFDD0\" is not a valid IRI (RFC 3987): it has U+FDD0 at index 20, which "
                    + "RFC 3987 "
                    + "admits nowhere in an IRI",
                    "an IRI"),
            refusal(IRI_REFERENCE, "https://example.com/a b", AtomParseException.class,
                    "\"https://example.com/a b\" is not a valid IRI (RFC 3987): it has \" \" at index 21, which an IRI "
                    + "may not "
                    + "hold in the path",
                    "an IRI"),
            refusal(IRI_REFERENCE, "http://[v1.\u00E9]/", AtomParseException.class,
                    "\"http://[v1.\u00E9]/\" is not a valid IRI (RFC 3987): it has \"[v1.\u00E9]\", which is not an "
                    + "IPvFuture "
                    + "literal (RFC 3986 \u00A73.2.2)",
                    "an IRI"),
            refusal(IRI_REFERENCE, "http://[::1]/\uD800", AtomParseException.class,
                    "\"http://[::1]/\\uD800\" is not a valid IRI (RFC 3987): it has U+D800 at index 13, which RFC 3987 "
                    + "admits "
                    + "nowhere in an IRI",
                    "an IRI"),
            refusal(IRI, "caf\u00E9/men\u00FC", AtomValidationException.class,
                    "\"caf\u00E9/men\u00FC\" is a relative reference, and the type requires a scheme",
                    "an RFC 3987 IRI"),
            refusal(MAC, "nope", AtomParseException.class,
                    "\"nope\" is not a valid MAC address -- expected RFC 9542's EUI-48 form, six hex octets separated "
                    + "consistently by ':' or by '-' (\u00A75.5)",
                    "an EUI-48 MAC address"),
            refusal(MAC, "00-1B:63-84:45-E6", AtomParseException.class,
                    "\"00-1B:63-84:45-E6\" is not a valid MAC address -- expected RFC 9542's EUI-48 form, six hex octets "
                    + "separated consistently by ':' or by '-' (\u00A75.5)",
                    "an EUI-48 MAC address"),
            refusal(EUI64, "00-1B-63-84-45-E6", AtomParseException.class,
                    "\"00-1B-63-84-45-E6\" is not a valid MAC address -- expected RFC 9542's EUI-64 form, eight hex "
                    + "octets separated consistently by ':' or by '-' (\u00A75.5)",
                    "an EUI-64 MAC address"));
    @Test
    void eachFormatRefusal() {
        assertAll(FORMAT.stream().map(refusal -> () -> refuses(refusal.kind(), refusal.message(), refusal.expected(),
                () -> refusal.type().read(refusal.text()))));
    }

    private static RuntimeAtom<?, ?> uri(Optional<Long> minLength, Optional<Long> maxLength, Optional<Long> length,
            Optional<String> pattern, Optional<List<String>> schemes, boolean refuseRelative, boolean refuseFragment) {
        return ATOMS.construct(new UriType(UriType.SPEC, minLength, maxLength, length, pattern, Optional.empty(),
                schemes, refuseRelative, refuseFragment, Normalization.NONE));
    }

    private static RuntimeAtom<?, ?> iri(Optional<List<String>> schemes, boolean refuseRelative, boolean refuseFragment,
            Normalization normalization) {
        return ATOMS.construct(new IriType(IriType.SPEC, Optional.of(2L), Optional.of(40L), Optional.empty(),
                Optional.of("[^z]*"), Optional.empty(), schemes, refuseRelative, refuseFragment, normalization));
    }

    @Test
    void eachUriFacet() {
        Optional<Long> none = Optional.empty();
        refuses(AtomValidationException.class, "\"urn:x\" is 5 characters, less than the minimum 20",
                "at least 20 characters", () -> uri(Optional.of(20L), none, none, Optional.empty(), Optional.empty(),
                        false, false).read("urn:x"));
        refuses(AtomValidationException.class, "\"https://example.com/\" is 20 characters, more than the maximum 6",
                "at most 6 characters", () -> uri(none, Optional.of(6L), none, Optional.empty(), Optional.empty(),
                        false, false).read("https://example.com/"));
        refuses(AtomValidationException.class, "\"https://example.com/a\" is 21 characters, expected exactly 19",
                "exactly 19 characters", () -> uri(none, none, Optional.of(19L), Optional.empty(), Optional.empty(),
                        false, false).read("https://example.com/a"));
        refuses(AtomValidationException.class,
                "\"http://example.com/\" does not match the required pattern https://.*", "matching https://.*",
                () -> uri(none, none, none, Optional.of("https://.*"), Optional.empty(), false, false)
                        .read("http://example.com/"));
        RuntimeAtom<?, ?> web = uri(none, none, none, Optional.empty(), Optional.of(List.of("http", "https")), false,
                false);
        refuses(AtomValidationException.class,
                "\"ftp://example.com/\" has scheme \"ftp\", and the type admits scheme one of (http, https)",
                "scheme one of (http, https)", () -> web.read("ftp://example.com/"));
        refuses(AtomValidationException.class,
                "\"foo/bar\" has no scheme, and the type admits scheme one of (http, https)",
                "scheme one of (http, https)", () -> web.read("foo/bar"));
        refuses(AtomValidationException.class, "\"https://example.com/a#top\" has a fragment, which the type refuses",
                "no fragment", () -> uri(none, none, none, Optional.empty(), Optional.empty(), false, true)
                        .read("https://example.com/a#top"));
        refuses(AtomValidationException.class, "\"foo/bar\" is a relative reference, and the type requires a scheme",
                "an RFC 3986 URI", () -> uri(none, none, none, Optional.empty(), Optional.empty(), true, false)
                        .read("foo/bar"));
    }

    @Test
    void eachIriFacetNamesTheTextAsRead() {
        RuntimeAtom<?, ?> web = iri(Optional.of(List.of("https")), true, true, Normalization.NFC);
        String decomposed = "https://a.example/bü";
        refuses(AtomValidationException.class, "\"b\" is 1 characters, less than the minimum 2", "at least 2 characters",
                () -> iri(Optional.empty(), false, false, Normalization.NONE).read("b"));
        refuses(AtomValidationException.class, "\"https://a.example/z\" does not match the required pattern [^z]*",
                "matching [^z]*", () -> web.read("https://a.example/z"));
        refuses(AtomValidationException.class, "\"" + decomposed + "#x\" (read as \"https://a.example/bü#x\" under "
                + "NFC) has a fragment, which the type refuses", "no fragment", () -> web.read(decomposed + "#x"));
        refuses(AtomValidationException.class, "\"bü\" (read as \"bü\" under NFC) is a relative reference, "
                + "and the type requires a scheme", "an RFC 3987 IRI", () -> web.read("bü"));
        refuses(AtomValidationException.class, "\"http://a.example/\" has scheme \"http\", and the type admits scheme "
                + "one of (https)", "scheme one of (https)", () -> web.read("http://a.example/"));
    }

    /**
     * {@code schemes}, {@code refuse_relative} and {@code refuse_fragment} are the library format's options, judged
     * before the {@code text_type} facets, which the atom judges itself.
     */
    @Test
    void theReferenceFacetsAreJudgedBeforeTheTextFacets() {
        Optional<Long> none = Optional.empty();
        RuntimeAtom<?, ?> shortWeb = uri(none, Optional.of(10L), none, Optional.of("x.*"), Optional.of(List.of("https")),
                false, true);
        refuses(AtomValidationException.class, "\"ftp://example.com/\" has scheme \"ftp\", and the type admits scheme "
                + "one of (https)", "scheme one of (https)", () -> shortWeb.read("ftp://example.com/"));
        refuses(AtomValidationException.class, "\"https://example.com/#a\" has a fragment, which the type refuses",
                "no fragment", () -> shortWeb.read("https://example.com/#a"));
        refuses(AtomValidationException.class, "\"https://example.com/\" is 20 characters, more than the maximum 10",
                "at most 10 characters", () -> shortWeb.read("https://example.com/"));
    }
}
