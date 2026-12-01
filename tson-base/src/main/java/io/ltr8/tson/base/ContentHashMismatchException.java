package io.ltr8.tson.base;

/**
 * A hash-pinned reference's content did not match its declared {@code ?sha256=} digest, or has no content hash to
 * match ([TSON-DATA] §2.2.1) -- an integrity failure, never a fallback. Thrown by {@link
 * CanonicalIdentity#verifyPin} wherever a pinned reference resolves, in every encoding.
 */
public final class ContentHashMismatchException extends RuntimeException {

    public ContentHashMismatchException(String message) {
        super(message);
    }
}
