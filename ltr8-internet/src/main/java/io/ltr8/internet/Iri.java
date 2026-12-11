package io.ltr8.internet;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Optional;

/**
 * A URI-reference (RFC 3986 §4.1) or IRI-reference (RFC 3987 §2.2), held as the text it was written as and split into
 * its components, each the substring the text holds. Every instance a parse returns is a reference the grammar it was
 * read under admits; the canonical constructor, which a record cannot hide, checks only that no component is null,
 * so a value from elsewhere is judged by parsing its text.
 *
 * <p>Two values are equal exactly when their texts are: the components are a function of the text, and the
 * comparison RFC 3986 §6.2.1 calls simple string comparison is the one every rule built on this needs. A
 * component is absent when the text has no delimiter for it, and present but empty when it has the delimiter and
 * nothing after it -- {@code a:?} has an empty query and {@code a:} none, which RFC 3986 §5.3 says are different.
 *
 * <p>Text to parse is any {@link CharSequence}, read in place; {@link IriReferenceParser} also reads a range of one
 * or of octets. It must not change during a call, and only the value, which holds the text as a {@code String},
 * outlives the call: a whole {@code String} is held as itself.
 *
 * @param text      the reference as written
 * @param scheme    the scheme, without its {@code :}
 * @param authority the authority, present exactly when the text has {@code //} where the hierarchical part begins
 * @param path      the path, which every reference has and which may be empty
 * @param query     the query, without its {@code ?}
 * @param fragment  the fragment, without its {@code #}
 */
public record Iri(String text, Optional<String> scheme, Optional<Authority> authority, String path,
                      Optional<String> query, Optional<String> fragment) {

    /** Which RFC's grammar a reference is read under. */
    public enum Grammar {
        /** RFC 3986's {@code URI-reference}: US-ASCII throughout. */
        URI,
        /**
         * RFC 3987's {@code IRI-reference}: {@code ucschar} wherever {@code unreserved} stands, {@code iprivate} in
         * the query.
         */
        IRI
    }

    private static final String HEX_DIGITS = "0123456789ABCDEF";

    /** The value function of {@link IriReferenceParser#parse(CharSequence)}, which a read builds directly. */
    static final IriValue<Iri> NEW = Iri::of;

    public Iri {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(scheme, "scheme");
        Objects.requireNonNull(authority, "authority");
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(fragment, "fragment");
    }

    /**
     * {@code text} as a reference under {@code grammar}.
     *
     * @throws IriSyntaxException if the grammar does not admit it
     * @throws NullPointerException if {@code text} or {@code grammar} is null
     */
    public static Iri parse(CharSequence text, Grammar grammar) {
        return parser(grammar).parse(text);
    }

    public static Optional<Iri> tryParse(CharSequence text, Grammar grammar) {
        return parser(grammar).tryParse(text);
    }

    /** Whether {@link #parse} would return a reference; allocates nothing. */
    public static boolean isValid(CharSequence text, Grammar grammar) {
        return parser(grammar).isValid(text);
    }

    /**
     * The reference {@code text} is over {@code [from, to)}, split at the boundaries {@link IriValue#of} receives:
     * the value function a caller hands a parse to build an {@code Iri}. Like the canonical constructor it trusts
     * what it is given, so the boundaries must be ones a parse found.
     *
     * @throws IndexOutOfBoundsException if a component's range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public static Iri of(CharSequence text, int from, int to, int schemeEnd, int userinfoEnd, int hostFrom,
            int hostTo, Host.Kind hostKind, int portAt, int pathFrom, int queryAt, int fragmentAt) {
        return build(Octets.source(Objects.requireNonNull(text, "text")), from, to, schemeEnd, userinfoEnd, hostFrom,
                hostTo, hostKind, portAt, pathFrom, queryAt, fragmentAt);
    }

    static Iri build(Object text, int from, int to, int schemeEnd, int userinfoEnd, int hostFrom, int hostTo,
            Host.Kind hostKind, int portAt, int pathFrom, int queryAt, int fragmentAt) {
        int pathEnd = queryAt >= 0 ? queryAt : fragmentAt >= 0 ? fragmentAt : to;
        Optional<Authority> authority = Optional.empty();
        if (hostFrom >= 0) {
            int authorityFrom = (schemeEnd >= 0 ? schemeEnd + 1 : from) + 2;
            authority = Optional.of(new Authority(
                    userinfoEnd >= 0 ? Optional.of(Octets.string(text, authorityFrom, userinfoEnd)) : Optional.empty(),
                    new Host(hostKind, Octets.string(text, hostFrom, hostTo)),
                    portAt >= 0 ? Optional.of(Octets.string(text, portAt + 1, pathFrom)) : Optional.empty()));
        }
        return new Iri(Octets.string(text, from, to),
                schemeEnd >= 0 ? Optional.of(Octets.string(text, from, schemeEnd)) : Optional.empty(), authority,
                Octets.string(text, pathFrom, pathEnd),
                queryAt >= 0 ? Optional.of(Octets.string(text, queryAt + 1, fragmentAt >= 0 ? fragmentAt : to))
                        : Optional.empty(),
                fragmentAt >= 0 ? Optional.of(Octets.string(text, fragmentAt + 1, to)) : Optional.empty());
    }

    /** A builder of a parser of URI-references (RFC 3986) that may refuse a relative one, a scheme or a fragment. */
    public static IriReferenceParser.Builder uriParser() {
        return new IriReferenceParser.Builder(Grammar.URI);
    }

    /** A builder of a parser of IRI-references (RFC 3987) that may refuse a relative one, a scheme or a fragment. */
    public static IriReferenceParser.Builder iriParser() {
        return new IriReferenceParser.Builder(Grammar.IRI);
    }

    private static IriReferenceParser parser(Grammar grammar) {
        return Objects.requireNonNull(grammar, "grammar") == Grammar.IRI ? IriReferenceParser.IRI_REFERENCE
                : IriReferenceParser.URI_REFERENCE;
    }

    /** Whether this is a relative reference (RFC 3986 §4.2): one with no scheme. */
    public boolean isRelative() {
        return scheme.isEmpty();
    }

    /**
     * This reference as a {@code java.net.URI}, for an API that takes one. {@code URI} implements RFC 2396, which
     * cannot hold some references RFC 3986 admits ({@code https://}, {@code a:}, an IPvFuture literal), and refuses
     * the characters {@link Character#isSpaceChar} names, a few of which are {@code ucschar} (U+00A0, U+2000 to
     * U+200A, U+2028, U+3000 and their kin): those are percent-encoded as UTF-8, and the {@code URI}'s
     * {@link URI#toString()} is otherwise this text. A reference read under {@link Grammar#URI} is US-ASCII, so its
     * text is given to {@code URI} unchanged.
     *
     * @throws JavaUriConversionException if {@code java.net.URI} cannot hold this reference
     */
    public URI toJavaUri() {
        try {
            return new URI(javaUriText(text));
        } catch (URISyntaxException e) {
            throw new JavaUriConversionException(this, e);
        }
    }

    /**
     * {@link #toJavaUri()}, empty where {@code java.net.URI} cannot hold this reference. {@code java.net.URI} judges
     * that alone and answers only by throwing, so this catches its {@code URISyntaxException}, though it builds no
     * exception of its own.
     */
    public Optional<URI> tryToJavaUri() {
        try {
            return Optional.of(new URI(javaUriText(text)));
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }

    /**
     * The reference {@code uri} holds, under {@code grammar}: the {@code Iri} whose text is {@code uri}'s
     * {@link URI#toString()}, whose {@link #toJavaUri()} is a {@code URI} equal to {@code uri}.
     *
     * <p>{@code URI.equals} holds a character beyond US-ASCII and its escaped octets apart, so the percent-encoding
     * {@link URI#toASCIIString()} gives reads back to another {@code URI}: one holding such a character has no text
     * under {@link Grammar#URI}, and is refused there. For the same reason an escaped octet stays escaped, and is not
     * escaped again.
     *
     * @throws IriConversionException if {@code grammar} does not admit the reference: under {@link Grammar#URI} one
     *         with a character beyond US-ASCII, and under either one RFC 3986 does not write, as a zone identifier
     *         ({@code http://[fe80::1%eth0]/}), a port that is not digits ({@code http://a:b/}) or a bracket in the
     *         query
     * @throws NullPointerException if {@code uri} or {@code grammar} is null
     */
    public static Iri fromJavaUri(URI uri, Grammar grammar) {
        return parser(grammar).parse(Objects.requireNonNull(uri, "uri").toString(), NEW,
                (text, from, to, reason, index) -> {
                    throw new IriConversionException(uri, grammar, IriSyntaxException.of(text, from, to, grammar,
                            reason, index));
                });
    }

    /** {@link #fromJavaUri}, empty where {@code grammar} does not admit the reference {@code uri} holds. */
    public static Optional<Iri> tryFromJavaUri(URI uri, Grammar grammar) {
        return parser(grammar).tryParse(Objects.requireNonNull(uri, "uri").toString());
    }

    private static String javaUriText(String text) {
        StringBuilder out = null;
        int copied = 0;
        int i = 0;
        while (i < text.length()) {
            int c = text.codePointAt(i);
            int next = i + Character.charCount(c);
            if (c > 0x7F && Character.isSpaceChar(c)) {
                if (out == null) {
                    out = new StringBuilder(text.length() + 16);
                }
                out.append(text, copied, i);
                for (byte b : Character.toString(c).getBytes(StandardCharsets.UTF_8)) {
                    out.append('%').append(HEX_DIGITS.charAt((b >> 4) & 0xF)).append(HEX_DIGITS.charAt(b & 0xF));
                }
                copied = next;
            }
            i = next;
        }
        return out == null ? text : out.append(text, copied, text.length()).toString();
    }

    /**
     * Whether {@code codePoint} is RFC 3987 §2.2's {@code ucschar}: a character beyond US-ASCII an IRI may hold as
     * itself outside its query.
     */
    public static boolean isUcschar(int codePoint) {
        return IriGrammar.isUcschar(codePoint);
    }

    /** The text as written. */
    @Override
    public String toString() {
        return text;
    }

    /** Equal exactly when the texts are, the components being a function of the text. */
    @Override
    public boolean equals(Object other) {
        return other instanceof Iri iri && text.equals(iri.text);
    }

    @Override
    public int hashCode() {
        return text.hashCode();
    }

    /**
     * RFC 3986 §3.2's authority, each part as written.
     *
     * @param userinfo the userinfo, without its {@code @}
     * @param host     the host, which may be an empty registered name
     * @param port     the port, without its {@code :}; present and empty for {@code http://a:/}, which RFC 3986
     *                 admits
     */
    public record Authority(Optional<String> userinfo, Host host, Optional<String> port) {

        public Authority {
            Objects.requireNonNull(userinfo, "userinfo");
            Objects.requireNonNull(host, "host");
            Objects.requireNonNull(port, "port");
        }
    }

    /**
     * RFC 3986 §3.2.2's host.
     *
     * @param kind which of the four forms it is
     * @param text the host as written, an IP literal without its brackets
     */
    public record Host(Kind kind, String text) {

        /** The forms of §3.2.2, tried in its order: an IP literal, then IPv4, then a registered name. */
        public enum Kind {
            /** A registered name -- RFC 3987's {@code ireg-name} under the IRI grammar. */
            REG_NAME,
            /** A dotted-decimal IPv4 address. */
            IPV4,
            /** An IPv6 address in brackets. */
            IPV6,
            /** An IPvFuture literal in brackets. */
            IP_FUTURE
        }

        public Host {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(text, "text");
        }
    }
}
