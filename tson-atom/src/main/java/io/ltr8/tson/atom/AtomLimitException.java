package io.ltr8.tson.atom;

/**
 * A token the atom admits whose value this processor cannot hold -- [TSON-DATA] §8.1's <em>refused</em>, under a
 * limit of this processor's (§9.1), and neither a parse nor a validation error: a processor holding more reads the
 * same token. {@code expected} is the range enforced, as an ordering bound.
 */
public final class AtomLimitException extends AtomTypeException {

    private static final long serialVersionUID = 1L;

    public AtomLimitException(String message, String expected) {
        super(message, expected);
    }
}
