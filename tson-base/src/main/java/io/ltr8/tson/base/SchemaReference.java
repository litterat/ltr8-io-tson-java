package io.ltr8.tson.base;

import io.ltr8.internet.Host;
import io.ltr8.internet.HostFormat;
import io.ltr8.internet.HostName;
import io.ltr8.internet.HostSyntaxException;
import io.ltr8.internet.Iri;
import io.ltr8.internet.IriConstraintException;
import io.ltr8.internet.IriFormat;
import io.ltr8.internet.IriReferenceParserException;
import io.ltr8.internet.IriSyntaxException;
import io.ltr8.tson.base.diagnostics.HostDiagnostics;
import io.ltr8.tson.base.diagnostics.IriDiagnostics;
import io.ltr8.unicode.identifier.Unicode;
import io.ltr8.unicode.units.Utf8;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * A schema reference ([TSON-DATA] §2.2.1): the identity a document is named by, and an optional content-hash pin.
 * Every {@code !!id}, every {@code !!import}, an extern's {@code schema}, a source's key and the CLI's arguments are
 * read by {@link #parse}, so a reference means one thing wherever it is written.
 *
 * <p><b>The identity is the host's canonical text plus the path</b>, compared byte for byte. The host is a
 * {@link Host} value -- lowercase U-labels, a dotted-quad, RFC 5952 text in brackets -- so {@code Example.COM} and
 * {@code example.com}, {@code xn--bcher-kva.example} and {@code bücher.example} are one identity. The path is NFC,
 * read back from its URI spelling: a percent-encoded character beyond US-ASCII is that character, and a
 * percent-encoded reserved character ({@code %2F}) is kept, in uppercase hex. The scheme is a transport hint and is
 * not part of the value. A reference with no host names a library entry by an absolute path, so the two kinds of
 * identity are disjoint by their first character.
 *
 * <p><b>The pin is part of the value, not of the identity.</b> Two references {@linkplain #sameDocument name one
 * document} when their identities are equal, and are {@linkplain #equals one value} when their pins are equal too.
 *
 * <p><b>The syntax is an IRI reference, constrained.</b> A hosted reference is {@code http} or {@code https} with a
 * host; a local one is an absolute path, written bare or after {@code file:} (with an empty authority or none).
 * Refused: any other scheme, {@code file://host/…}, a network-path reference, a relative or empty path, userinfo, a
 * port, a fragment, a dot-segment, and a query that is anything but one {@code sha256=} of 64 lowercase hex
 * digits. The query is judged when the reference is read, never later.
 */
public final class SchemaReference {

    private static final String UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~";

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private static final String PIN_PARAMETER = "sha256=";

    private final String host;
    private final String asciiHost;
    private final String path;
    private final String pin;

    private SchemaReference(String host, String asciiHost, String path, String pin) {
        this.host = host;
        this.asciiHost = asciiHost;
        this.path = path;
        this.pin = pin;
    }

    /**
     * {@code text} read as a schema reference, in any spelling of its identity.
     *
     * @throws SchemaValidationException if {@code text} is no schema reference; the message names the text and the
     *     rule it breaks
     * @throws LimitExceededException if {@code text} is longer than this processor reads a reference, which is a
     *     refusal under [TSON-DATA] §9.1 and no verdict on the text
     */
    public static SchemaReference parse(String text) {
        Objects.requireNonNull(text, "text");
        Iri iri;
        try {
            iri = IriFormat.STANDARD.readIri(text);
        } catch (IriReferenceParserException e) {
            throw switch (e) {
                case IriSyntaxException syntax -> refused(text, "is not a valid IRI-reference (RFC 3987): it "
                        + IriDiagnostics.detail(text, 0, text.length(), Iri.Grammar.IRI, syntax.reason(),
                                syntax.index()));
                case IriConstraintException length -> new LimitExceededException("a schema reference longer than "
                        + "this processor reads (" + length.bound() + " code points); the document is not being "
                        + "judged", Math.toIntExact(length.bound()), "at most " + length.bound() + " code points",
                        "more than " + length.bound() + " code points", null);
            };
        }
        if (iri.fragment().isPresent()) {
            throw refused(text, "carries a fragment");
        }
        Iri.Authority authority = iri.authority().orElse(null);
        if (authority != null) {
            if (authority.userinfo().isPresent()) {
                throw refused(text, "carries userinfo");
            }
            if (authority.port().isPresent()) {
                throw refused(text, "carries a port");
            }
        }
        boolean hostWritten = authority != null && !authority.host().text().isEmpty();
        String scheme = iri.scheme().map(written -> written.toLowerCase(Locale.ROOT)).orElse("");
        switch (scheme) {
            case "http", "https" -> {
                if (!hostWritten) {
                    throw refused(text, "has the scheme '" + iri.scheme().get() + "' and no host");
                }
                if (iri.path().isEmpty()) {
                    throw refused(text, "names a host and no path");
                }
            }
            case "file" -> {
                if (hostWritten) {
                    throw refused(text, "is a file: reference with a host; a local reference is its absolute "
                            + "path alone");
                }
            }
            case "" -> {
                if (authority != null) {
                    throw refused(text, "is a network-path reference; a hosted reference writes its scheme, "
                            + "http or https");
                }
            }
            default -> throw refused(text, "has the scheme '" + iri.scheme().get() + "'; a schema reference is "
                    + "written with http, https or file, or with none");
        }
        if (!hostWritten && !iri.path().startsWith("/")) {
            throw refused(text, "has no host and a path that is not absolute: a reference without a host names a "
                    + "library entry by an absolute path, so that it can never be one a host and path also spell");
        }
        String host = "";
        String asciiHost = "";
        if (hostWritten) {
            Host value = host(text, authority.host());
            host = identityText(value);
            asciiHost = value instanceof HostName name ? name.ascii() : host;
        }
        String path = path(text, iri.path());
        String pin = iri.query().map(query -> pin(text, query)).orElse(null);
        return new SchemaReference(host, asciiHost, path, pin);
    }

    /** Whether the reference names a host; one that does not names a library entry by its path. */
    public boolean isHosted() {
        return !host.isEmpty();
    }

    /** The host's canonical text, an IPv6 address in brackets; empty for a local reference. */
    public Optional<String> host() {
        return host.isEmpty() ? Optional.empty() : Optional.of(host);
    }

    /** The canonical path, beginning with {@code /}. */
    public String path() {
        return path;
    }

    /** The identity: the host's canonical text plus the path, the key a schema is registered and looked up by. */
    public String identity() {
        return host + path;
    }

    /** The {@code sha256} content-hash pin, 64 lowercase hex digits, or empty if the reference carries none. */
    public Optional<String> pin() {
        return Optional.ofNullable(pin);
    }

    /** Whether {@code other} names the document this does: the identities are equal, whatever the pins. */
    public boolean sameDocument(SchemaReference other) {
        return identity().equals(other.identity());
    }

    /**
     * Verifies the pin, if any, against {@code contentHash}, the content hash of the document the reference
     * resolves to: a consumer holding a pinned reference MUST verify before use and MUST NOT use mismatched
     * content ([TSON-DATA] §2.2.1, [TSON-SCHEMA] §10.2). A reference with no pin passes.
     *
     * <p>An empty {@code contentHash} refuses every pin: a pin left unverified would read exactly like one verified.
     *
     * @throws ContentHashMismatchException if a pin is carried and {@code contentHash} is empty or differs from it
     */
    public void verify(Optional<String> contentHash) {
        if (pin == null) {
            return;
        }
        if (contentHash.isEmpty()) {
            throw new ContentHashMismatchException("the pinned reference \"" + this + "\" names a document with no "
                    + "content hash to verify against: it has no line terminator after its !!id line, or it was "
                    + "read from no document at all -- the target of a pinned reference must carry an id line "
                    + "([TSON-DATA] §2.2.1)");
        }
        if (!pin.equals(contentHash.get())) {
            throw new ContentHashMismatchException("content hash mismatch for \"" + this + "\": the reference pins "
                    + "sha256=" + pin + " but the content for identity \"" + identity() + "\" hashes to "
                    + contentHash.get() + " -- refusing to use mismatched content ([TSON-DATA] §2.2.1, "
                    + "[TSON-SCHEMA] §10.2)");
        }
    }

    /**
     * The reference's URI spelling (RFC 3987 §3.1), for a wire carrying US-ASCII only ([TSON-JSON] §3.5): the host
     * by ToASCII, each character of the path beyond US-ASCII as its percent-encoded UTF-8, and the pin.
     */
    public String uri() {
        StringBuilder uri = new StringBuilder();
        if (isHosted()) {
            uri.append("https://").append(asciiHost);
        }
        for (int i = 0; i < path.length(); ) {
            int cp = path.codePointAt(i);
            if (cp < 0x80) {
                uri.append((char) cp);
            } else {
                for (byte b : Character.toString(cp).getBytes(StandardCharsets.UTF_8)) {
                    uri.append('%').append(HEX[(b >> 4) & 0xF]).append(HEX[b & 0xF]);
                }
            }
            i += Character.charCount(cp);
        }
        appendPin(uri);
        return uri.toString();
    }

    /**
     * The canonical text: {@code https://} plus the identity for a hosted reference, the path for a local one, then
     * {@code ?sha256=} and the pin where there is one. Read back by {@link #parse} as an equal value.
     */
    @Override
    public String toString() {
        StringBuilder text = new StringBuilder();
        if (isHosted()) {
            text.append("https://");
        }
        text.append(identity());
        appendPin(text);
        return text.toString();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SchemaReference that && host.equals(that.host) && path.equals(that.path)
                && Objects.equals(pin, that.pin);
    }

    @Override
    public int hashCode() {
        return Objects.hash(host, path, pin);
    }

    private void appendPin(StringBuilder text) {
        if (pin != null) {
            text.append('?').append(PIN_PARAMETER).append(pin);
        }
    }

    private static SchemaValidationException refused(String text, String reason) {
        return new SchemaValidationException("'" + text + "' " + reason + " -- it is no schema reference "
                + "([TSON-DATA] §2.2.1)");
    }

    private static String pin(String text, String query) {
        if (!query.startsWith(PIN_PARAMETER)) {
            throw refused(text, "carries the query '" + query + "'; the one query a schema reference takes is its "
                    + "content-hash pin, sha256= and 64 lowercase hex digits");
        }
        String digest = query.substring(PIN_PARAMETER.length());
        boolean lowercaseHex = digest.chars().allMatch(c -> (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'));
        if (digest.length() != 64 || !lowercaseHex) {
            throw refused(text, "carries the pin '" + query + "'; a pin is sha256= and 64 lowercase hex digits, "
                    + "and nothing after them");
        }
        return digest;
    }

    private static Host host(String text, Iri.Host written) {
        if (written.kind() == Iri.Host.Kind.IP_FUTURE) {
            throw refused(text, "has an IPvFuture host; a schema reference's host is a host name or an IPv4 or "
                    + "IPv6 address");
        }
        String host = written.kind() == Iri.Host.Kind.IPV6 ? "[" + written.text() + "]" : written.text();
        try {
            return HostFormat.STANDARD.readHost(host);
        } catch (HostSyntaxException e) {
            throw refused(text, "has the host '" + host + "', which "
                    + HostDiagnostics.detail(host, 0, host.length(), e.reason(), e.index()));
        }
    }

    /** The host's canonical text as an identity spells it: an IPv6 address in the brackets the IRI grammar needs. */
    private static String identityText(Host host) {
        return host instanceof Host.Address address && address.address() instanceof java.net.Inet6Address
                ? "[" + host.text() + "]" : host.text();
    }

    /**
     * The path read back from its URI spelling: each percent-encoded UTF-8 sequence of an IRI character beyond
     * US-ASCII decoded, every other encoding kept in uppercase hex, and the result required NFC.
     */
    private static String path(String text, String written) {
        for (String segment : written.split("/", -1)) {
            if (segment.equals(".") || segment.equals("..")) {
                throw refused(text, "contains a dot-segment in its path");
            }
        }
        StringBuilder path = new StringBuilder(written.length());
        for (int i = 0; i < written.length(); ) {
            char c = written.charAt(i);
            if (c != '%') {
                path.append(c);
                i++;
                continue;
            }
            int octet = octet(text, written, i);
            if (octet < 0x80) {
                if (UNRESERVED.indexOf((char) octet) >= 0) {
                    throw refused(text, "percent-encodes the unreserved character '" + (char) octet + "'");
                }
                path.append('%').append(HEX[octet >> 4]).append(HEX[octet & 0xF]);
                i += 3;
                continue;
            }
            int end = i;
            byte[] bytes = new byte[(written.length() - i) / 3];
            int length = 0;
            while (end < written.length() && written.charAt(end) == '%' && octet(text, written, end) >= 0x80) {
                bytes[length++] = (byte) octet(text, written, end);
                end += 3;
            }
            if (!Utf8.isValid(bytes, 0, length)) {
                throw refused(text, "percent-encodes '" + written.substring(i, end) + "', which is not the UTF-8 "
                        + "of any character, so the reference has no IRI form");
            }
            String decoded = new String(bytes, 0, length, StandardCharsets.UTF_8);
            decoded.codePoints().forEach(cp -> {
                if (!Iri.isUcschar(cp) || isBidiFormatting(cp)) {
                    throw refused(text, "percent-encodes U+%04X, which an IRI cannot hold as itself, so the "
                            .formatted(cp) + "reference has no IRI form");
                }
            });
            path.append(decoded);
            i = end;
        }
        String result = path.toString();
        if (!Unicode.nfc(result).equals(result)) {
            throw refused(text, "has a path not in Normalization Form C -- the path is '" + Unicode.nfc(result) + "'");
        }
        return result;
    }

    /** The octet a {@code %XX} triplet at {@code at} encodes, hex digits in either case. */
    private static int octet(String reference, String text, int at) {
        if (at + 2 >= text.length()) {
            throw refused(reference, "has a malformed percent-encoding");
        }
        int high = Character.digit(text.charAt(at + 1), 16);
        int low = Character.digit(text.charAt(at + 2), 16);
        if (high < 0 || low < 0) {
            throw refused(reference, "has a malformed percent-encoding");
        }
        return (high << 4) | low;
    }

    /** RFC 3987 §4.1's bidi formatting characters, which an IRI MUST NOT hold. */
    private static boolean isBidiFormatting(int cp) {
        return cp == 0x200E || cp == 0x200F || (cp >= 0x202A && cp <= 0x202E) || (cp >= 0x2066 && cp <= 0x2069)
                || cp == 0x061C;
    }
}
