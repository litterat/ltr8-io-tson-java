package io.ltr8.tson.schema.atom;

/**
 * An atom's binding to a Java type refused: none of its reads or writes reaches the type asked for, or two or more of
 * the types it offers are equally near. The message names the type asked for, the candidates where they tie, and
 * every type offered.
 */
public class AtomBindException extends Exception {

    private static final long serialVersionUID = 1L;

    public AtomBindException(String message) {
        super(message);
    }
}
