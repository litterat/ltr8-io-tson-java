package io.ltr8.internet;

import java.net.URI;

/**
 * Thrown by {@link Iri#fromJavaUri} when the reference a {@code java.net.URI} holds is not one the grammar admits.
 * The {@code URI} is valid, and RFC 2396 admits what RFC 3986 does not: a host's zone identifier, a port that is not
 * digits, a bracket in the query, and, under {@link Iri.Grammar#URI}, a character beyond US-ASCII held as itself.
 * {@link #javaUri()} is the {@code URI} refused and {@link #grammar()} the grammar that refused it; the message is for
 * reading, and may change.
 *
 * <p>{@link #getCause()} is the grammar's refusal of the {@code URI}'s {@link URI#toString()}, its
 * {@link IriSyntaxException#reason()} and {@link IriSyntaxException#index()} saying what and where.
 */
public final class IriConversionException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    private final URI javaUri;
    private final Iri.Grammar grammar;

    IriConversionException(URI javaUri, Iri.Grammar grammar, IriSyntaxException cause) {
        super(AddressGrammar.quote(javaUri.toString()) + " is not " + (grammar == Iri.Grammar.URI
                ? "a URI (RFC 3986)" : "an IRI (RFC 3987)") + ": it " + cause.detail(), cause);
        this.javaUri = javaUri;
        this.grammar = grammar;
    }

    public URI javaUri() {
        return javaUri;
    }

    public Iri.Grammar grammar() {
        return grammar;
    }

    @Override
    public IriSyntaxException getCause() {
        return (IriSyntaxException) super.getCause();
    }
}
