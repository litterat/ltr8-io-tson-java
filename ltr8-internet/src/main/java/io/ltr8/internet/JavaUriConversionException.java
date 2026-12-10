package io.ltr8.internet;

import java.net.URISyntaxException;

/**
 * Thrown by {@link Iri#toJavaUri} when {@code java.net.URI}, which implements RFC 2396, cannot hold a reference that
 * RFC 3986 or RFC 3987 admits -- {@code https://} with its empty host, {@code a:} with its empty path, an IPvFuture
 * literal. The reference is valid: this is the target type's refusal, not an {@link IriSyntaxException}.
 * {@link #iri()} is the reference refused and {@link #reason()} what {@code java.net.URI} objected to; the message is
 * for reading, and may change.
 *
 * <p>{@link #getCause()} is {@code java.net.URI}'s own exception. Its index counts into its input, the text
 * {@link Iri#toJavaUri} gave {@code java.net.URI}, which is longer than {@code iri().text()} where a space-like
 * {@code ucschar} was percent-encoded.
 */
public final class JavaUriConversionException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    private final transient Iri iri;

    JavaUriConversionException(Iri iri, URISyntaxException cause) {
        super(AddressGrammar.quote(iri.text()) + " cannot be held by java.net.URI: " + cause.getReason(), cause);
        this.iri = iri;
    }

    public Iri iri() {
        return iri;
    }

    /** {@link URISyntaxException#getReason()}: what {@code java.net.URI} objected to, in the JDK's words. */
    public String reason() {
        return getCause().getReason();
    }

    @Override
    public URISyntaxException getCause() {
        return (URISyntaxException) super.getCause();
    }
}
