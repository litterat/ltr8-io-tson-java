package io.ltr8.internet;

import static io.ltr8.internet.AllocationProbe.sink;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What a parse of a host name, a host or a reference allocates: on success, beyond the value it returns; on a
 * refusal, by the throwing form and by the forms that do not throw. The README's table states these figures, and
 * this test holds each.
 *
 * <p>These formats read the text in place, so another {@link CharSequence} adds only the one copy of the text that a
 * reference keeps as its value's text and a host name already in its one form as its name; each is measured. Read
 * from octets, a function is handed them as a {@link CharSequence}, which is the one allocation of that read.
 */
class NameParseAllocationTest {

    /** A host name's value as the parse builds it: its constructor is private, so it is reached by a handle. */
    private static final MethodHandle HOST_NAME;

    static {
        try {
            HOST_NAME = MethodHandles.privateLookupIn(HostName.class, MethodHandles.lookup()).findConstructor(
                    HostName.class, MethodType.methodType(void.class, String.class, String.class, boolean.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static final String NAME = "www.example.com";
    /** A fresh copy of the name per call, as a parse holds of a sequence that is not a {@code String}: a substring. */
    private static final String NAME_COPIED = "_" + NAME;
    private static final StringBuilder NAME_BUILDER = new StringBuilder(NAME);
    private static final String IDN = "b\u00FCcher.example";
    private static final String IDN_COPIED = "_" + IDN;
    private static final String IDN_ASCII_COPIED = "_xn--bcher-kva.example";
    private static final String NAME_REFUSED = "www..example.com";
    private static final HostNameParser NO_IDN = HostName.parser().allowIdn(false).build();
    private static final byte[] NAME_BYTES = NAME.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    private static final HostNameReader<Object> NAME_READER = HostNameParser.ANY.reader(
            (text, from, to, idn) -> Boolean.TRUE, (text, from, to, reason, index) -> Boolean.FALSE);
    private static final HostReader<Object> HOST_READER = Host.reader(HostValue.of(
            (text, from, to, idn) -> Boolean.TRUE, address -> Boolean.TRUE, (high, low) -> Boolean.TRUE),
            (text, from, to, reason, index) -> Boolean.FALSE);

    private static final String V4 = "192.0.2.1";
    private static final byte[] V4_OCTETS = {(byte) 192, 0, 2, 1};
    private static final String V6 = "[2001:db8::1]";
    private static final byte[] V6_OCTETS = {0x20, 0x01, 0x0d, (byte) 0xb8, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1};
    private static final String V4_REFUSED = "192.0.2.256";

    private static final String URI = "https://user@example.com:8443/a/b?q=1#frag";
    private static final StringBuilder URI_BUILDER = new StringBuilder(URI);
    private static final String URI_REFUSED = "https://example.com/a b";
    private static final String IRI = "https://\u4F8B\u3048.jp/\u30D1\u30B9?q=\u5024#\u7BC0";
    private static final String IRI_REFUSED = "https://\u4F8B\u3048.jp/\u30D1 \u30B9";
    private static final IriReferenceParser HTTPS_ONLY = Iri.uriParser().schemes(List.of("https"))
            .allowRelative(false).allowFragment(false).build();
    private static final String HTTPS = "https://example.com/a?q=1";
    private static final String HTTP = "http://example.com/a?q=1";
    private static final Iri IRI_VALUE = Iri.parse(IRI, Iri.Grammar.IRI);
    /** {@code java.net.URI} refuses U+3000, which an IRI may hold: the conversion percent-encodes it. */
    private static final Iri SPACED = Iri.parse("https://\u4F8B\u3048.jp/a\u3000b", Iri.Grammar.IRI);
    private static final String SPACED_ENCODED_COPIED = "_https://\u4F8B\u3048.jp/a%E3%80%80b";
    private static final byte[] URI_BYTES = URI.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    private static final IriReader<Object> URI_READER = IriReferenceParser.URI_REFERENCE.reader(
            (text, from, to, schemeEnd, userinfoEnd, hostFrom, hostTo, kind, portAt, pathFrom, queryAt, fragmentAt)
                    -> Boolean.TRUE, (text, from, to, reason, index) -> Boolean.FALSE);
    private static final URI JAVA_URI = javaUri(URI);
    private static final URI JAVA_IRI = javaUri(IRI);

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    @BeforeAll
    static void eachValueIsBuiltAsTheParseBuildsIt() {
        HostName name = hostName(NAME, NAME, false);
        assertEquals(List.of(name.unicode(), name.ascii(), name.isIdn()), parts(HostName.parse(NAME)));
        HostName idn = hostName(IDN_COPIED.substring(1), IDN_ASCII_COPIED.substring(1), true);
        assertEquals(List.of(idn.unicode(), idn.ascii(), idn.isIdn()), parts(HostName.parse(IDN)));
        for (String text : List.of(URI, IRI, HTTPS)) {
            assertEquals(parts(Iri.parse(text, Iri.Grammar.IRI)), parts(reference(text)), text);
        }
        assertEquals(IRI, IRI_VALUE.toJavaUri().toString());
        assertEquals(SPACED_ENCODED_COPIED.substring(1), SPACED.toJavaUri().toString());
    }

    private static List<Object> parts(HostName name) {
        return List.of(name.unicode(), name.ascii(), name.isIdn());
    }

    private static List<Object> parts(Iri iri) {
        return List.of(iri.text(), iri.scheme(), iri.authority(), iri.path(), iri.query(), iri.fragment());
    }

    private static HostName hostName(String unicode, String ascii, boolean idn) {
        try {
            return (HostName) HOST_NAME.invokeExact(unicode, ascii, idn);
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    /** {@code text}'s reference, from the same substrings the grammar takes: a scheme, a host, a path and a query. */
    private static Iri reference(String text) {
        int colon = text.indexOf(':');
        int authorityFrom = colon + 3;
        int pathFrom = text.indexOf('/', authorityFrom);
        int queryAt = text.indexOf('?');
        int fragmentAt = text.indexOf('#');
        int queryTo = fragmentAt < 0 ? text.length() : fragmentAt;
        int at = text.indexOf('@', authorityFrom);
        int hostFrom = at < 0 || at > pathFrom ? authorityFrom : at + 1;
        int portAt = text.indexOf(':', hostFrom);
        int hostTo = portAt < 0 || portAt > pathFrom ? pathFrom : portAt;
        Optional<String> userinfo = hostFrom == authorityFrom ? Optional.empty()
                : Optional.of(text.substring(authorityFrom, at));
        Iri.Host host = new Iri.Host(Iri.Host.Kind.REG_NAME, text.substring(hostFrom, hostTo));
        Optional<String> port = hostTo == pathFrom ? Optional.empty() : Optional.of(text.substring(portAt + 1, pathFrom));
        return new Iri(text, Optional.of(text.substring(0, colon)), Optional.of(new Iri.Authority(userinfo, host, port)),
                text.substring(pathFrom, queryAt), Optional.of(text.substring(queryAt + 1, queryTo)),
                fragmentAt < 0 ? Optional.empty() : Optional.of(text.substring(fragmentAt + 1)));
    }

    private static URI javaUri(String text) {
        try {
            return new URI(text);
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Inet4Address inet4(byte[] octets) {
        try {
            return (Inet4Address) InetAddress.getByAddress(octets);
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Inet6Address inet6(byte[] octets) {
        try {
            return Inet6Address.getByAddress(null, octets, -1);
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void hostName() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("Host name");
        Runnable value = () -> sink = hostName(NAME, NAME, false);
        Runnable copied = () -> {
            String name = NAME_COPIED.substring(1);
            sink = hostName(name, name, false);
        };
        ledger.noneBeyond("HostName.parse \"" + NAME + "\"", () -> sink = HostName.parse(NAME), value);
        ledger.noneBeyond("HostName.parse StringBuilder", () -> sink = HostName.parse(NAME_BUILDER), copied);
        ledger.beyondAtMost("HostName.tryParse", () -> sink = HostName.tryParse(NAME), value, 24);
        ledger.none("HostName.isValid", () -> sink = HostName.isValid(NAME));
        Runnable idn = () -> sink = hostName(IDN_COPIED.substring(1), IDN_ASCII_COPIED.substring(1), true);
        ledger.beyondAtMost("HostName.parse \"" + IDN + "\"", () -> sink = HostName.parse(IDN), idn, 2480);
        ledger.throwsAtMost("HostName.parse refused \"" + NAME_REFUSED + "\"", HostSyntaxException.class,
                () -> sink = HostName.parse(NAME_REFUSED), 3736);
        ledger.none("HostName.tryParse refused", () -> sink = HostName.tryParse(NAME_REFUSED));
        ledger.none("HostName.isValid refused", () -> sink = HostName.isValid(NAME_REFUSED));

        ledger.noneBeyond("HostNameParser.ANY.parse", () -> sink = HostNameParser.ANY.parse(NAME), value);
        ledger.beyondAtMost("HostNameParser.ANY.tryParse", () -> sink = HostNameParser.ANY.tryParse(NAME), value, 24);
        ledger.none("HostNameParser.ANY.isValid", () -> sink = HostNameParser.ANY.isValid(NAME));
        ledger.throwsAtMost("HostNameParser.ANY.parse refused", HostSyntaxException.class,
                () -> sink = HostNameParser.ANY.parse(NAME_REFUSED), 3736);
        ledger.none("HostNameParser.ANY.tryParse refused", () -> sink = HostNameParser.ANY.tryParse(NAME_REFUSED));
        ledger.none("HostNameParser.ANY.isValid refused", () -> sink = HostNameParser.ANY.isValid(NAME_REFUSED));
        ledger.none("its reader, .read", () -> sink = NAME_READER.read(NAME));
        ledger.none("its reader, .read refused", () -> sink = NAME_READER.read(NAME_REFUSED));
        ledger.atMost("its reader, .read of octets", () -> sink = NAME_READER.read(NAME_BYTES, 0, NAME_BYTES.length),
                24);
        ledger.noneBeyond("allowIdn(false) parser .parse", () -> sink = NO_IDN.parse(NAME), value);
        ledger.beyondAtMost("allowIdn(false) parser .tryParse", () -> sink = NO_IDN.tryParse(NAME), value, 24);
        ledger.none("allowIdn(false) parser .isValid", () -> sink = NO_IDN.isValid(NAME));
        ledger.throwsAtMost("allowIdn(false) parser .parse refused \"" + IDN + "\"",
                HostNameConstraintException.class, () -> sink = NO_IDN.parse(IDN), 9232);
        ledger.atMost("allowIdn(false) parser .tryParse refused", () -> sink = NO_IDN.tryParse(IDN), 2000);
        ledger.atMost("allowIdn(false) parser .isValid refused", () -> sink = NO_IDN.isValid(IDN), 2000);
    }

    @Test
    void host() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("Host");
        Runnable name = () -> sink = hostName(NAME, NAME, false);
        ledger.noneBeyond("Host.parse \"" + NAME + "\"", () -> sink = Host.parse(NAME), name);
        ledger.beyondAtMost("Host.tryParse", () -> sink = Host.tryParse(NAME), name, 24);
        ledger.none("Host.isValid", () -> sink = Host.isValid(NAME));
        // An address's value is built from its octets, which the InetAddress copies.
        Runnable v4 = () -> sink = new Host.Address(inet4(V4_OCTETS));
        ledger.beyondAtMost("Host.parse \"" + V4 + "\"", () -> sink = Host.parse(V4), v4, 32);
        ledger.beyondAtMost("Host.tryParse", () -> sink = Host.tryParse(V4), v4, 56);
        ledger.none("Host.isValid", () -> sink = Host.isValid(V4));
        Runnable v6 = () -> sink = new Host.Address(inet6(V6_OCTETS));
        ledger.beyondAtMost("Host.parse \"" + V6 + "\"", () -> sink = Host.parse(V6), v6, 40);
        ledger.beyondAtMost("Host.tryParse", () -> sink = Host.tryParse(V6), v6, 64);
        ledger.none("Host.isValid", () -> sink = Host.isValid(V6));
        ledger.throwsAtMost("Host.parse refused \"" + NAME_REFUSED + "\"", HostSyntaxException.class,
                () -> sink = Host.parse(NAME_REFUSED), 3736);
        ledger.none("Host.tryParse refused", () -> sink = Host.tryParse(NAME_REFUSED));
        ledger.none("Host.isValid refused", () -> sink = Host.isValid(NAME_REFUSED));
        ledger.throwsAtMost("Host.parse refused \"" + V4_REFUSED + "\"", HostSyntaxException.class,
                () -> sink = Host.parse(V4_REFUSED), 3712);
        ledger.none("Host.tryParse refused", () -> sink = Host.tryParse(V4_REFUSED));
        ledger.none("Host.isValid refused", () -> sink = Host.isValid(V4_REFUSED));
        ledger.none("its reader, .read \"" + V6 + "\"", () -> sink = HOST_READER.read(V6));
        ledger.none("its reader, .read refused", () -> sink = HOST_READER.read(V4_REFUSED));
    }

    @Test
    void reference() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("URI and IRI reference");
        Runnable uri = () -> sink = reference(URI);
        ledger.noneBeyond("Iri.parse URI \"" + URI + "\"", () -> sink = Iri.parse(URI, Iri.Grammar.URI), uri);
        ledger.noneBeyond("Iri.parse URI StringBuilder", () -> sink = Iri.parse(URI_BUILDER, Iri.Grammar.URI),
                () -> sink = reference(URI_BUILDER.toString()));
        ledger.beyondAtMost("Iri.tryParse URI", () -> sink = Iri.tryParse(URI, Iri.Grammar.URI), uri, 32);
        ledger.none("Iri.isValid URI", () -> sink = Iri.isValid(URI, Iri.Grammar.URI));
        ledger.throwsAtMost("Iri.parse URI refused \"" + URI_REFUSED + "\"", IriSyntaxException.class,
                () -> sink = Iri.parse(URI_REFUSED, Iri.Grammar.URI), 3976);
        ledger.none("Iri.tryParse URI refused", () -> sink = Iri.tryParse(URI_REFUSED, Iri.Grammar.URI));
        ledger.none("Iri.isValid URI refused", () -> sink = Iri.isValid(URI_REFUSED, Iri.Grammar.URI));
        Runnable iri = () -> sink = reference(IRI);
        ledger.noneBeyond("Iri.parse IRI \"" + IRI + "\"", () -> sink = Iri.parse(IRI, Iri.Grammar.IRI), iri);
        ledger.beyondAtMost("Iri.tryParse IRI", () -> sink = Iri.tryParse(IRI, Iri.Grammar.IRI), iri, 32);
        ledger.none("Iri.isValid IRI", () -> sink = Iri.isValid(IRI, Iri.Grammar.IRI));
        ledger.throwsAtMost("Iri.parse IRI refused \"" + IRI_REFUSED + "\"", IriSyntaxException.class,
                () -> sink = Iri.parse(IRI_REFUSED, Iri.Grammar.IRI), 4064);
        ledger.none("Iri.tryParse IRI refused", () -> sink = Iri.tryParse(IRI_REFUSED, Iri.Grammar.IRI));
        ledger.none("Iri.isValid IRI refused", () -> sink = Iri.isValid(IRI_REFUSED, Iri.Grammar.IRI));

        ledger.noneBeyond("IriReferenceParser.URI_REFERENCE.parse", () -> sink = IriReferenceParser.URI_REFERENCE
                .parse(URI), uri);
        ledger.noneBeyond("IriReferenceParser.URI_REFERENCE.parse StringBuilder", () -> sink = IriReferenceParser
                .URI_REFERENCE.parse(URI_BUILDER), () -> sink = reference(URI_BUILDER.toString()));
        ledger.beyondAtMost("IriReferenceParser.URI_REFERENCE.tryParse", () -> sink = IriReferenceParser.URI_REFERENCE
                .tryParse(URI), uri, 24);
        ledger.none("IriReferenceParser.URI_REFERENCE.isValid", () -> sink = IriReferenceParser.URI_REFERENCE
                .isValid(URI));
        ledger.throwsAtMost("IriReferenceParser.URI_REFERENCE.parse refused", IriSyntaxException.class,
                () -> sink = IriReferenceParser.URI_REFERENCE.parse(URI_REFUSED), 3976);
        ledger.none("IriReferenceParser.URI_REFERENCE.tryParse refused", () -> sink = IriReferenceParser
                .URI_REFERENCE.tryParse(URI_REFUSED));
        ledger.none("IriReferenceParser.URI_REFERENCE.isValid refused", () -> sink = IriReferenceParser
                .URI_REFERENCE.isValid(URI_REFUSED));
        ledger.noneBeyond("IriReferenceParser.IRI_REFERENCE.parse", () -> sink = IriReferenceParser.IRI_REFERENCE
                .parse(IRI), iri);
        ledger.beyondAtMost("IriReferenceParser.IRI_REFERENCE.tryParse", () -> sink = IriReferenceParser.IRI_REFERENCE
                .tryParse(IRI), iri, 24);
        ledger.none("IriReferenceParser.IRI_REFERENCE.isValid", () -> sink = IriReferenceParser.IRI_REFERENCE
                .isValid(IRI));
        ledger.none("its reader, .read", () -> sink = URI_READER.read(URI));
        ledger.none("its reader, .read refused", () -> sink = URI_READER.read(URI_REFUSED));
        ledger.atMost("its reader, .read of octets", () -> sink = URI_READER.read(URI_BYTES, 0, URI_BYTES.length),
                24);

        Runnable https = () -> sink = reference(HTTPS);
        ledger.noneBeyond("schemes(https), no relative, no fragment .parse \"" + HTTPS + "\"",
                () -> sink = HTTPS_ONLY.parse(HTTPS), https);
        ledger.beyondAtMost("schemes(https), no relative, no fragment .tryParse", () -> sink = HTTPS_ONLY.tryParse(
                HTTPS), https, 24);
        ledger.none("schemes(https), no relative, no fragment .isValid", () -> sink = HTTPS_ONLY.isValid(HTTPS));
        ledger.throwsAtMost("schemes(https), no relative, no fragment .parse refused \"" + HTTP + "\"",
                IriConstraintException.class, () -> sink = HTTPS_ONLY.parse(HTTP), 4240);
        ledger.none("schemes(https), no relative, no fragment .tryParse refused", () -> sink = HTTPS_ONLY.tryParse(
                HTTP));
        ledger.none("schemes(https), no relative, no fragment .isValid refused", () -> sink = HTTPS_ONLY.isValid(
                HTTP));
    }

    /**
     * A conversion and not a parse: beyond the value is what it adds to {@code java.net.URI}'s own reading, which is
     * of the reference's own text where nothing is encoded and of a new one where something is.
     */
    @Test
    void javaUri() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("Iri to java.net.URI");
        Runnable plain = () -> sink = javaUri(IRI);
        ledger.noneBeyond("Iri.toJavaUri \"" + IRI + "\"", () -> sink = IRI_VALUE.toJavaUri(), plain);
        ledger.beyondAtMost("Iri.tryToJavaUri", () -> sink = IRI_VALUE.tryToJavaUri(), plain, 24);
        Runnable encoded = () -> sink = javaUri(SPACED_ENCODED_COPIED.substring(1));
        ledger.beyondAtMost("Iri.toJavaUri of a U+3000", () -> sink = SPACED.toJavaUri(), encoded, 240);
        ledger.beyondAtMost("Iri.tryToJavaUri of a U+3000", () -> sink = SPACED.tryToJavaUri(), encoded, 264);
    }

    /** A {@code URI} read from text holds that text, which the conversion reads under the grammar as it stands. */
    @Test
    void fromJavaUri() {
        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("java.net.URI to Iri");
        Runnable uri = () -> sink = reference(URI);
        Runnable iri = () -> sink = reference(IRI);
        // The refusal function fromJavaUri passes captures the URI and the grammar.
        ledger.beyondAtMost("Iri.fromJavaUri URI \"" + URI + "\"", () -> sink = Iri.fromJavaUri(JAVA_URI,
                Iri.Grammar.URI), uri, 32);
        ledger.beyondAtMost("Iri.fromJavaUri IRI \"" + IRI + "\"", () -> sink = Iri.fromJavaUri(JAVA_IRI,
                Iri.Grammar.IRI), iri, 32);
        ledger.beyondAtMost("Iri.tryFromJavaUri URI", () -> sink = Iri.tryFromJavaUri(JAVA_URI, Iri.Grammar.URI),
                uri, 24);
        ledger.beyondAtMost("Iri.tryFromJavaUri IRI", () -> sink = Iri.tryFromJavaUri(JAVA_IRI, Iri.Grammar.IRI),
                iri, 24);
        ledger.throwsAtMost("Iri.fromJavaUri URI refused, the IRI", IriConversionException.class,
                () -> sink = Iri.fromJavaUri(JAVA_IRI, Iri.Grammar.URI), 12544);
        ledger.none("Iri.tryFromJavaUri URI refused, the IRI", () -> sink = Iri.tryFromJavaUri(JAVA_IRI,
                Iri.Grammar.URI));
    }
}
