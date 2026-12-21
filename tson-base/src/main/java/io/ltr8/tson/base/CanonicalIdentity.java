package io.ltr8.tson.base;

import io.ltr8.internet.Host;
import io.ltr8.internet.HostName;
import io.ltr8.internet.HostSyntaxException;
import io.ltr8.internet.Iri;
import io.ltr8.internet.IriConstraintException;
import io.ltr8.internet.IriReferenceParserException;
import io.ltr8.internet.IriSyntaxException;
import io.ltr8.tson.base.diagnostics.HostDiagnostics;
import io.ltr8.tson.base.diagnostics.IriDiagnostics;
import io.ltr8.unicode.identifier.Unicode;
import io.ltr8.unicode.units.Utf8;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * [TSON-DATA] §2.2.1's canonical identity: how a schema is named. An identity is an IRI, split into a host and a
 * path; the scheme is a transport hint and the query verification metadata, so both are removed, and what remains
 * -- the host's canonical text plus the path -- is the identity, compared byte for byte.
 *
 * <p><b>The host is a {@link Host} value</b> ([TSON-DATA] §2.2.1, §5.5): RFC 3987's {@code ihost} with a DNS name.
 * A registered name must be a {@link HostName}, an IP literal an IPv6 address (no IPvFuture, no zone), and the
 * host's canonical text is the value's -- lowercase U-labels, a dotted-quad, RFC 5952 text in brackets -- so
 * {@code Example.COM} and {@code example.com} are one identity, as are {@code xn--bcher-kva.example} and
 * {@code bücher.example}, and {@code [::1]} and {@code [0:0:0:0:0:0:0:1]}.
 *
 * <p><b>The path is NFC</b>, and its URI spelling is read back: each percent-encoded UTF-8 sequence of a character
 * beyond US-ASCII is that character, and hex case is not significant, so {@code sch%c3%a9mas} and {@code schémas}
 * are one path. What has no IRI form stays an error -- a percent-encoding that is not the UTF-8 of an IRI
 * character ({@code %FF}, an encoded bidi control), an encoded character that is not NFC -- as does
 * percent-encoding an unreserved ASCII character, a dot-segment, userinfo, a port and a fragment. A
 * percent-encoded reserved character ({@code %2F}) is part of the identity, written in uppercase hex.
 *
 * <p><b>Two entry points, because a document's own name has one spelling.</b> {@link #canonicalize} reads a
 * <em>reference</em> -- {@code !!import}, a source's key, a request path -- in any spelling of
 * its identity. {@link #validate} judges a document's own {@code !!id}, which must already be written in canonical
 * form: the canonical host, the path with no character beyond US-ASCII percent-encoded, reserved encodings in
 * uppercase hex. Every published document then has one spelling of its name. {@link #toUri} is the other
 * direction, a reference's URI spelling for a wire that carries US-ASCII only -- a fetch, an HTTP field.
 *
 * <p><b>An identity without a host has an absolute path.</b> A path-only or {@code file:}-style reference has the
 * path alone as its identity, resolved only against a library entry. A relative path would then be a string a host
 * and path also spell -- {@code tson.io/2027/41/m/core.tn} written without its scheme is
 * {@code https://tson.io/2027/41/m/core.tn}'s identity -- so the path must begin with {@code /}, and the two kinds
 * of identity are disjoint by their first character. {@code /local/orders.tn}, {@code file:/local/orders.tn} and
 * {@code file:///local/orders.tn} are one identity.
 *
 * <p><b>Public, and part of the contract of every identity-bearing seam.</b> {@code TsonSchemaLoader.load} takes a
 * canonical identity, and a {@code SchemaSource} is asked for a document by one, so anything implementing either
 * derives and compares identities exactly the way the library does -- which is this class. The other half of a
 * reference, the {@code ?sha256=} pin {@link #canonicalize} strips, is read here too ({@link #declaredSha256}) and
 * checked against a schema's content hash ({@link #verifyPin}), so every encoding verifies a pin by one rule. The
 * methods return plain {@code String}s: a canonical identity is a map key throughout the registries.
 */
public final class CanonicalIdentity {

    private static final String UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~";

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private CanonicalIdentity() {
    }

    /**
     * The canonical identity a reference names, in any spelling of it -- scheme and query removed, the host read
     * as a {@link Host} value and the path read back from its URI spelling. {@code http://} and {@code https://}
     * spellings name one identity, and a {@code ?sha256=} pin does not distinguish a pinned reference from a
     * plain one.
     *
     * @throws SchemaValidationException if {@code reference} names no identity
     * @throws LimitExceededException if {@code reference} is longer than this processor reads a reference
     */
    public static String canonicalize(String reference) {
        return read(reference).identity();
    }

    /**
     * Judges a document's own name: {@code id} must name an identity and be written in its canonical form, so a
     * published document has one spelling of its name.
     *
     * @throws SchemaValidationException if {@code id} names no identity, or names one in another spelling
     */
    public static void validate(String id) {
        Reading reading = read(id);
        if (!reading.written().equals(reading.identity())) {
            throw new SchemaValidationException("'" + id + "' is not written in canonical form, which a document's "
                    + "own !!id must be -- write '" + reading.canonicalSpelling(id) + "'");
        }
    }

    /**
     * Whether two references name one identity -- {@link #canonicalize} applied to both, then compared.
     *
     * @throws SchemaValidationException if either names no identity
     */
    public static boolean sameIdentity(String reference, String otherReference) {
        return canonicalize(reference).equals(canonicalize(otherReference));
    }

    /**
     * {@code reference}'s URI spelling (RFC 3987 §3.1), scheme and query kept: the host by ToASCII, each character
     * of the path beyond US-ASCII as its percent-encoded UTF-8. The spelling a wire carrying US-ASCII only needs;
     * it names the identity {@code reference} does.
     *
     * @throws SchemaValidationException if {@code reference} names no identity
     */
    public static String toUri(String reference) {
        Reading reading = read(reference);
        StringBuilder uri = new StringBuilder();
        reading.iri().scheme().ifPresent(scheme -> uri.append(scheme).append(':'));
        if (reading.iri().authority().isPresent()) {
            uri.append("//").append(reading.asciiHost());
        }
        percentEncodeBeyondAscii(uri, reading.path());
        reading.iri().query().ifPresent(query -> uri.append('?').append(query));
        return uri.toString();
    }

    /**
     * The {@code sha256} content-hash pin a reference declares on its query ({@code ?sha256=<hex>}), or empty if it
     * carries no query. A content-address query may contain <em>only</em> recognized hash-algorithm parameters, and
     * the value is full-length (64) lowercase hex ([TSON-DATA] §2.2.1).
     *
     * @throws IllegalArgumentException if the query carries an unrecognized parameter name or a malformed {@code
     *     sha256} value, which is never silently retained
     */
    public static Optional<String> declaredSha256(String reference) {
        int q = reference.indexOf('?');
        if (q < 0 || q == reference.length() - 1) {
            return Optional.empty();
        }
        String sha256 = null;
        for (String param : reference.substring(q + 1).split("&")) {
            int eq = param.indexOf('=');
            String name = eq < 0 ? param : param.substring(0, eq);
            if (!name.equals("sha256")) {
                throw new IllegalArgumentException("unrecognized query parameter '" + name + "' in \"" + reference
                        + "\" -- a content-address query may contain only hash-algorithm parameters ([TSON-DATA] "
                        + "§2.2.1)");
            }
            String value = eq < 0 ? "" : param.substring(eq + 1);
            if (!isFullLowercaseHex(value)) {
                throw new IllegalArgumentException("malformed sha256 pin \"" + value + "\" in \"" + reference
                        + "\" -- expected 64 lowercase hex digits ([TSON-DATA] §2.2.1)");
            }
            sha256 = value;
        }
        return Optional.ofNullable(sha256);
    }

    /**
     * Verifies the pin {@code reference} declares, if any, against {@code contentHash}, the content hash of the
     * schema it resolves to: a consumer holding a hashed reference MUST verify before use and MUST NOT use
     * mismatched content ([TSON-DATA] §2.2.1, [TSON-SCHEMA] §10.2). A reference with no pin passes.
     *
     * <p>An empty {@code contentHash} refuses every pin: there is nothing to verify it against, and a pin left
     * unverified would read exactly like one verified.
     *
     * @throws ContentHashMismatchException if a pin is declared and {@code contentHash} is empty or differs from it
     * @throws IllegalArgumentException as {@link #declaredSha256} does
     */
    public static void verifyPin(String reference, Optional<String> contentHash) {
        declaredSha256(reference).ifPresent(declared -> {
            if (contentHash.isEmpty()) {
                throw new ContentHashMismatchException("the hash-pinned reference \"" + reference + "\" names a "
                        + "schema with no content hash to verify against: its document has no line terminator after "
                        + "its !!id line, or it was read from no document at all -- the target of a hashed reference "
                        + "must carry an id line ([TSON-DATA] §2.2.1)");
            }
            if (!declared.equals(contentHash.get())) {
                throw new ContentHashMismatchException("content hash mismatch for \"" + reference + "\": the "
                        + "reference declares sha256=" + declared + " but the content for identity \""
                        + canonicalize(reference) + "\" hashes to " + contentHash.get()
                        + " -- refusing to use mismatched content ([TSON-DATA] §2.2.1, [TSON-SCHEMA] §10.2)");
            }
        });
    }

    private static boolean isFullLowercaseHex(String value) {
        if (value.length() != 64) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if ((c < '0' || c > '9') && (c < 'a' || c > 'f')) {
                return false;
            }
        }
        return true;
    }

    /**
     * A reference, read: the canonical identity, the same parts as the reference wrote them (so {@link #validate}
     * can tell a canonical spelling from another), the host's ASCII form, and the canonical path.
     */
    private record Reading(Iri iri, String identity, String written, String asciiHost, String path) {

        String canonicalSpelling(String original) {
            StringBuilder spelling = new StringBuilder();
            iri.scheme().ifPresent(scheme -> spelling.append(scheme).append(':'));
            if (iri.authority().isPresent()) {
                spelling.append("//");
            }
            spelling.append(identity);
            iri.query().ifPresent(query -> spelling.append('?').append(query));
            return spelling.toString();
        }
    }

    private static Reading read(String reference) {
        Iri iri;
        try {
            iri = Iri.parse(reference, Iri.Grammar.IRI);
        } catch (IriReferenceParserException e) {
            throw switch (e) {
                case IriSyntaxException syntax -> new SchemaValidationException("'" + reference
                        + "' is not a valid IRI-reference (RFC 3987): it " + IriDiagnostics.detail(reference, 0,
                        reference.length(), Iri.Grammar.IRI, syntax.reason(), syntax.index()));
                // The library's default, which no author moves: §9.1's refusal, not a verdict on the name.
                case IriConstraintException length -> new LimitExceededException("an identity longer than this "
                        + "processor reads (" + length.bound() + " code points); the document is not being judged",
                        length.bound(), "at most " + length.bound() + " code points",
                        "more than " + length.bound() + " code points", null);
            };
        }
        if (iri.fragment().isPresent()) {
            throw new SchemaValidationException(
                    "'" + reference + "' carries a fragment, not permitted in an identifying URI");
        }
        Iri.Authority authority = iri.authority().orElse(null);
        String writtenHost = authority == null ? "" : writtenHost(authority.host());
        if (writtenHost.isEmpty() && !iri.path().startsWith("/")) {
            throw new SchemaValidationException("'" + reference + "' has no host and a path that is not absolute: "
                    + "an identity without a host names a library entry by an absolute path, so that it can never "
                    + "be one a host and path also spell");
        }
        String host = "";
        String asciiHost = "";
        if (authority != null) {
            if (authority.userinfo().isPresent()) {
                throw new SchemaValidationException(
                        "'" + reference + "' carries userinfo, not permitted in an identifying URI");
            }
            if (authority.port().isPresent()) {
                throw new SchemaValidationException(
                        "'" + reference + "' carries a port, not permitted in an identifying URI");
            }
            if (!writtenHost.isEmpty()) {
                Host value = host(reference, authority.host());
                host = identityText(value);
                asciiHost = value instanceof HostName name ? name.ascii() : host;
            }
        }
        String path = path(reference, iri.path());
        return new Reading(iri, host + path, writtenHost + iri.path(), asciiHost, path);
    }

    /** The host as the reference wrote it, an IPv6 literal in its brackets as the IRI grammar has them. */
    private static String writtenHost(Iri.Host host) {
        return host.kind() == Iri.Host.Kind.IPV6 || host.kind() == Iri.Host.Kind.IP_FUTURE
                ? "[" + host.text() + "]" : host.text();
    }

    private static Host host(String reference, Iri.Host written) {
        if (written.kind() == Iri.Host.Kind.IP_FUTURE) {
            throw new SchemaValidationException("'" + reference + "' has an IPvFuture host, which no identity can "
                    + "hold: an identity's host is a host name or an IPv4 or IPv6 address");
        }
        String text = written.kind() == Iri.Host.Kind.IPV6 ? "[" + written.text() + "]" : written.text();
        try {
            return Host.parse(text);
        } catch (HostSyntaxException e) {
            throw new SchemaValidationException("'" + reference + "' has the host '" + text + "', which "
                    + HostDiagnostics.detail(text, 0, text.length(), e.reason(), e.index()));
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
    private static String path(String reference, String written) {
        for (String segment : written.split("/", -1)) {
            if (segment.equals(".") || segment.equals("..")) {
                throw new SchemaValidationException("'" + reference + "' contains a dot-segment in its path");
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
            int octet = octet(reference, written, i);
            if (octet < 0x80) {
                if (UNRESERVED.indexOf((char) octet) >= 0) {
                    throw new SchemaValidationException(
                            "'" + reference + "' percent-encodes the unreserved character '" + (char) octet + "'");
                }
                path.append('%').append(HEX[octet >> 4]).append(HEX[octet & 0xF]);
                i += 3;
                continue;
            }
            int end = i;
            byte[] bytes = new byte[(written.length() - i) / 3];
            int length = 0;
            while (end < written.length() && written.charAt(end) == '%' && octet(reference, written, end) >= 0x80) {
                bytes[length++] = (byte) octet(reference, written, end);
                end += 3;
            }
            if (!Utf8.isValid(bytes, 0, length)) {
                throw new SchemaValidationException("'" + reference + "' percent-encodes '"
                        + written.substring(i, end) + "', which is not the UTF-8 of any character, so the "
                        + "reference has no IRI form");
            }
            String decoded = new String(bytes, 0, length, StandardCharsets.UTF_8);
            decoded.codePoints().forEach(cp -> {
                if (!Iri.isUcschar(cp) || isBidiFormatting(cp)) {
                    throw new SchemaValidationException(("'%s' percent-encodes U+%04X, which an IRI cannot hold as "
                            + "itself, so the reference has no IRI form").formatted(reference, cp));
                }
            });
            path.append(decoded);
            i = end;
        }
        String result = path.toString();
        if (!Unicode.nfc(result).equals(result)) {
            throw new SchemaValidationException("'" + reference + "' has a path not in Normalization Form C -- the "
                    + "path is '" + Unicode.nfc(result) + "'");
        }
        return result;
    }

    /** The octet a {@code %XX} triplet at {@code at} encodes, hex digits in either case. */
    private static int octet(String reference, String text, int at) {
        if (at + 2 >= text.length()) {
            throw new SchemaValidationException("'" + reference + "' has a malformed percent-encoding");
        }
        int high = Character.digit(text.charAt(at + 1), 16);
        int low = Character.digit(text.charAt(at + 2), 16);
        if (high < 0 || low < 0) {
            throw new SchemaValidationException("'" + reference + "' has a malformed percent-encoding");
        }
        return (high << 4) | low;
    }

    /** RFC 3987 §4.1's bidi formatting characters, which an IRI MUST NOT hold. */
    private static boolean isBidiFormatting(int cp) {
        return cp == 0x200E || cp == 0x200F || (cp >= 0x202A && cp <= 0x202E) || (cp >= 0x2066 && cp <= 0x2069)
                || cp == 0x061C;
    }

    private static void percentEncodeBeyondAscii(StringBuilder out, String path) {
        for (int i = 0; i < path.length(); ) {
            int cp = path.codePointAt(i);
            if (cp < 0x80) {
                out.append((char) cp);
            } else {
                for (byte b : Character.toString(cp).getBytes(StandardCharsets.UTF_8)) {
                    out.append('%').append(HEX[(b >> 4) & 0xF]).append(HEX[b & 0xF]);
                }
            }
            i += Character.charCount(cp);
        }
    }
}
