package io.ltr8.tson.compiler;

import io.ltr8.tson.base.SchemaFetchException;

import java.util.Optional;

/**
 * The cause a locked registry's refusal carries ([TSON-SCHEMA] §10.1): the deployer's hint, kept off the {@link
 * SchemaFetchException}'s message, which is for whoever sent the document. A read reports it as the diagnostic's
 * {@code expected} ({@link SchemaFailure}), so a server answering a remote client can leave it out. Never thrown.
 */
final class LockedRegistryException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    static final String HINT = "a schema loaded before the registry was locked (Tson.resolve before Tson.lock())";

    LockedRegistryException() {
        super(HINT, null, false, false);
    }

    /** {@link #HINT}, where {@code e}'s causes hold a locked registry's refusal. */
    static Optional<String> hintOf(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof LockedRegistryException) {
                return Optional.of(HINT);
            }
        }
        return Optional.empty();
    }
}
