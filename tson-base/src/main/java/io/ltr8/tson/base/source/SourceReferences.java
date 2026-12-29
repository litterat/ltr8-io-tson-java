package io.ltr8.tson.base.source;

import io.ltr8.internet.Host;
import io.ltr8.internet.HostFormat;
import io.ltr8.internet.HostName;
import io.ltr8.internet.HostSyntaxException;
import io.ltr8.tson.base.LimitExceededException;
import io.ltr8.tson.base.SchemaFetchException;
import io.ltr8.tson.base.SchemaReference;
import io.ltr8.tson.base.SchemaValidationException;
import io.ltr8.tson.base.diagnostics.HostDiagnostics;

import java.net.Inet6Address;
import java.net.URI;

/**
 * What a fetching {@code SchemaSource} asks of a {@link SchemaReference} beyond its being one, shared by both.
 *
 * <p><b>Identity is not location</b>, and the value is the split: what a reference <em>names</em> is settled by
 * {@link SchemaReference#parse}, once, and where a given source goes to get it is that source's own business -- an
 * HTTPS origin, a directory on disk. A source's own host keys are put into the identity's host form
 * ({@link #hostKey}), so a host is allowed by name in either spelling.
 *
 * <p><b>Shared because it is a security check.</b> The reference reaching a source came out of a document, which
 * in a server came out of a request body; two sources enforcing the rules separately is two places for one of them
 * to drift lenient. Everything refused here is refused before any location is opened.
 *
 * <p>The pin is not verified here, nor the fetched document's embedded {@code !!id}: the loader does both after a
 * source returns. Requiring that a pin be <em>present</em> is the one thing the loader cannot express, since it
 * only verifies one that is there -- so that is here.
 */
final class SourceReferences {

    private SourceReferences() {
    }

    /**
     * {@code reference} as a reference a fetching source may look for: a schema reference with a host, pinned where
     * {@code requireContentHashPin} demands it; otherwise a {@link SchemaFetchException.Reason#NOT_PERMITTED}
     * failure.
     */
    static SchemaReference fetchable(String reference, boolean requireContentHashPin) {
        SchemaReference value;
        try {
            value = SchemaReference.parse(reference);
        } catch (SchemaValidationException e) {
            throw notPermitted(reference, "names no identity: " + e.getMessage(), e);
        } catch (LimitExceededException e) {
            throw notPermitted(reference, "is longer than this processor reads (" + e.limit() + " code points)", e);
        }
        if (!value.isHosted()) {
            throw notPermitted(reference, "names no host, and a fetching source looks a document up by its host");
        }
        if (requireContentHashPin && value.pin().isEmpty()) {
            throw notPermitted(reference, "carries no ?sha256= content-hash pin, and this source requires one");
        }
        return value;
    }

    /** The path of {@code reference}'s URI spelling, for a location that carries US-ASCII only. */
    static String uriPath(SchemaReference reference) {
        return URI.create(reference.uri()).getRawPath();
    }

    /**
     * A source's own host key in the form an identity's host takes -- a host name's lowercase U-labels, a
     * dotted-quad, an IPv6 address in brackets -- so {@code allowHost("xn--bcher-kva.example")} and an identity
     * written {@code bücher.example} meet.
     *
     * @throws IllegalArgumentException if {@code host} is not a host
     */
    static String hostKey(String host) {
        Host value = parseHost(host);
        return value instanceof Host.Address address && address.address() instanceof Inet6Address
                ? "[" + value.text() + "]" : value.text();
    }

    /** {@code host}'s ASCII form, for a location: a host name's A-labels, an IPv6 address in brackets. */
    static String asciiHost(String host) {
        Host value = parseHost(host);
        return value instanceof HostName name ? name.ascii() : hostKey(host);
    }

    private static Host parseHost(String host) {
        try {
            return HostFormat.STANDARD.readHost(host);
        } catch (HostSyntaxException e) {
            throw new IllegalArgumentException("'" + host + "' is not a host: it "
                    + HostDiagnostics.detail(host, 0, host.length(), e.reason(), e.index()), e);
        }
    }

    static SchemaFetchException notPermitted(String reference, String message) {
        return notPermitted(reference, message, null);
    }

    static SchemaFetchException notPermitted(String reference, String message, Throwable cause) {
        return new SchemaFetchException(reference, SchemaFetchException.Reason.NOT_PERMITTED, message, cause);
    }
}
