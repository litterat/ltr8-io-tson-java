package io.ltr8.tson.internet;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.internet.CidrInet4Network;
import io.ltr8.internet.CidrInet6Network;
import io.ltr8.internet.Iri;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeException;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.AtomVocabulary;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * net.tn's names read with no schema ([TSON-DATA] §5.5): each token as a reader hands it over, after escape
 * processing, read by name through the library alone, and the value it reads to or the refusal that turns it away.
 */
class InternetValueFormsTest {

    private static final AtomVocabulary ALONE = AtomVocabulary.of(List.of(TsonInternet.LIBRARY.atoms()));

    /** A token outside the atom's grammar is a resolver error, a value outside its value space a validation one (§5.2). */
    private static final Class<AtomParseException> FORM = AtomParseException.class;
    private static final Class<AtomValidationException> CONSTRAINT = AtomValidationException.class;

    static Stream<Arguments> accepted() {
        return Stream.of(
                accepts("cidr4", "192.0.2.0/24", CidrInet4Network.parse("192.0.2.0/24")),
                accepts("cidr4", "203.0.113.5/32", CidrInet4Network.parse("203.0.113.5/32")),
                accepts("cidr4", "0.0.0.0/0", CidrInet4Network.parse("0.0.0.0/0")),
                accepts("cidr6", "2001:db8::/32", CidrInet6Network.parse("2001:db8::/32")),
                accepts("cidr6", "2001:db8:8000::/33", CidrInet6Network.parse("2001:db8:8000::/33")),
                accepts("cidr6", "2001:0db8:0000:0000:0000:0000:0000:0000/32", CidrInet6Network.parse("2001:db8::/32")),
                accepts("host", "192.0.2.1", "192.0.2.1"),
                accepts("host", "localhost", "localhost"),
                accepts("host", "[2001:DB8::1]", "[2001:DB8::1]"),
                accepts("host", "0:0:0:0:0:0:0:1", "0:0:0:0:0:0:0:1"),
                accepts("hostname", "xn--bcher-kva.example", "xn--bcher-kva.example"),
                accepts("hostname", "XN--BCHER-KVA.Example", "XN--BCHER-KVA.Example"),
                accepts("hostname", "Api.Example.COM", "Api.Example.COM"),
                accepts("hostname", "3com.example", "3com.example"),
                accepts("hostname", "example.com", "example.com"),
                accepts("hostname", "localhost", "localhost"),
                accepts("hostname", "\u0E15\u0E31\u0E27\u0E2D\u0E22\u0E48\u0E32\u0E07.\u0E44\u0E17\u0E22",
                        "\u0E15\u0E31\u0E27\u0E2D\u0E22\u0E48\u0E32\u0E07.\u0E44\u0E17\u0E22"),
                accepts("hostname", "b\u00FCcher.example", "b\u00FCcher.example"),
                accepts("ipv4", "255.255.255.255", InetAddress.ofLiteral("255.255.255.255")),
                accepts("ipv4", "192.168.0.1", InetAddress.ofLiteral("192.168.0.1")),
                accepts("ipv4", "0.0.0.0", InetAddress.ofLiteral("0.0.0.0")),
                accepts("ipv6", "2001:db8::1", HexFormat.of().parseHex("20010db8000000000000000000000001")),
                accepts("ipv6", "1:2:3:4:5:6:7:8", HexFormat.of().parseHex("00010002000300040005000600070008")),
                accepts("ipv6", "::ffff:192.0.2.1", HexFormat.of().parseHex("00000000000000000000ffffc0000201")),
                accepts("ipv6", "::", HexFormat.of().parseHex("00000000000000000000000000000000")),
                accepts("iri", "https://\u4F8B\u3048.jp/\u30D1\u30B9?q=\u00E9",
                        "https://\u4F8B\u3048.jp/\u30D1\u30B9?q=\u00E9"),
                accepts("iri", "https://example.com/a?k=\uE000", "https://example.com/a?k=\uE000"),
                accepts("iri_reference", "caf\u00E9/men\u00FC", "caf\u00E9/men\u00FC"),
                accepts("uri", "https://example.com/a/b?x=1#frag", "https://example.com/a/b?x=1#frag"),
                accepts("uri", "https://", "https://"),
                accepts("uri", "https://?q=1", "https://?q=1"),
                accepts("uri", "a:", "a:"),
                accepts("uri", "http://[v7.abc]/", "http://[v7.abc]/"),
                accepts("uri", "urn:isbn:0451450523", "urn:isbn:0451450523"),
                accepts("uri_reference", "urn:isbn:0451450523", "urn:isbn:0451450523"),
                accepts("uri_reference", "foo/bar?x=1", "foo/bar?x=1"),
                accepts("host_port", "Example.COM:080", "Example.COM:080"),
                accepts("host_port", "[2001:DB8::1]:443", "[2001:DB8::1]:443"),
                accepts("host_port", "192.0.2.1", "192.0.2.1"),
                accepts("host_port", "b\u00FCcher.example:", "b\u00FCcher.example:"),
                accepts("uri_template", "https://example.com/{/path*}{?q,lang}", "https://example.com/{/path*}{?q,lang}"),
                accepts("uri_template", "/caf\u00E9/{x}", "/caf\u00E9/{x}"),
                accepts("mac", "00:1b:63:84:45:E6", "00:1b:63:84:45:E6"),
                accepts("eui64", "00-1B-63-FF-FE-84-45-E6", "00-1B-63-FF-FE-84-45-E6"),
                accepts("eui64", "00:1b:63:ff:fe:84:45:e6", "00:1b:63:ff:fe:84:45:e6"));
    }

    static Stream<Arguments> refused() {
        return Stream.of(
                refuses("cidr4", "10.0.0.0/08", FORM),
                refuses("cidr4", "10.0.0.0", FORM),
                refuses("cidr4", "10.1.0.0/8", CONSTRAINT),
                refuses("cidr4", "999.0.0.0/33", FORM),
                refuses("cidr4", "10.0.0.0/33", CONSTRAINT),
                refuses("cidr6", "2001:db8:1::/32", CONSTRAINT),
                refuses("cidr6", "zz::/200", FORM),
                refuses("cidr6", "2001:db8::/129", CONSTRAINT),
                refuses("cidr6", "fe80::1%eth0/64", FORM),
                refuses("host", "fe80::1%eth0", FORM),
                refuses("hostname", "\uFF45xample.com", FORM),
                refuses("hostname", "1abc.\u0645\u062B\u0627\u0644", FORM),
                refuses("hostname", "192.0.2.1", FORM),
                refuses("hostname", "example-.com", FORM),
                refuses("hostname", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.example", FORM),
                refuses("hostname", "xn--example-.example", FORM),
                refuses("hostname", "bu\u0308cher.example", FORM),
                refuses("hostname", "b%C3%BCcher.example", FORM),
                refuses("hostname", "example.com.", FORM),
                refuses("hostname", "_dmarc.example.com", FORM),
                refuses("hostname", "B\u00DCCHER.example", FORM),
                refuses("ipv4", "3232235521", FORM),
                refuses("ipv4", "010.0.0.1", FORM),
                refuses("ipv4", "1.2.3", FORM),
                refuses("ipv6", "[::1]", FORM),
                refuses("ipv6", "1::2::3", FORM),
                refuses("ipv6", "fe80::1%eth0", FORM),
                refuses("iri", "https://example.com/\uE000", FORM),
                refuses("iri", "caf\u00E9/men\u00FC", CONSTRAINT),
                refuses("uri", "https://example.com/caf\u00E9", FORM),
                refuses("uri", "http://a:b/", FORM),
                refuses("uri", "foo/bar?x=1", CONSTRAINT),
                refuses("uri", "http://example.com/a b", FORM),
                refuses("host_port", "2001:db8::1", FORM),
                refuses("host_port", "example.com:http", FORM),
                refuses("host_port", "[fe80::1%25eth0]:80", FORM),
                refuses("uri_template", "/{a", FORM),
                refuses("uri_template", "/{|a}", FORM),
                refuses("mac", "00-1B-63-FF-FE-84-45-E6", FORM),
                refuses("eui64", "00-1B-63-84-45-E6", FORM),
                refuses("eui64", "00-1B-63-FF-FE-84-45:E6", FORM));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("accepted")
    void readsTheValue(String name, String token, Object value) throws Throwable {
        RuntimeAtom<?, ?> atom = atom(name);
        switch (name) {
            // An IPv4-mapped address held as an InetAddress collapses to an Inet4Address, so the octets are the oracle.
            case "ipv6" ->
                    assertArrayEquals((byte[]) value, ((Inet6Address) read(atom, Inet6Address.class, token)).getAddress());
            // A URI or IRI is its text as written, which java.net.URI cannot hold for every reference RFC 3986 admits.
            case "uri", "uri_reference", "iri", "iri_reference" ->
                    assertEquals(value, ((Iri) read(atom, Iri.class, token)).text());
            // A String target receives the text as written, once judged.
            case "host", "hostname", "host_port", "uri_template" -> assertEquals(value, read(atom, String.class, token));
            default -> assertEquals(value, read(atom, value.getClass(), token));
        }
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("refused")
    void refusesTheToken(String name, String token, Class<? extends AtomTypeException> refusal) {
        assertThrows(refusal, () -> atom(name).read(token));
    }

    private static Arguments accepts(String name, String token, Object value) {
        return Arguments.of(name, token, value);
    }

    private static Arguments refuses(String name, String token, Class<? extends AtomTypeException> refusal) {
        return Arguments.of(name, token, refusal);
    }

    private static RuntimeAtom<?, ?> atom(String name) {
        return ALONE.instance(name).orElseThrow(() -> new AssertionError("the library names no atom '" + name + "'"));
    }

    private static Object read(RuntimeAtom<?, ?> atom, Class<?> target, String token) throws Throwable {
        return TextReads.bind(atom, target).invoke((CharSequence) token);
    }
}
