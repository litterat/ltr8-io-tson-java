package io.ltr8.tson.schema.atom;

/**
 * A class too narrow for every value an atom's type holds, refused where it is bound and never per value: a type
 * that says {@code int32} binds a {@code long}, which is wider, and an unconstrained {@code integer} binds neither
 * an {@code int} nor a {@code long}. The natural class is the narrowest holding the type's range, so a narrower
 * target is decided from the two classes alone. The message names the two fixes; a binding prefixes the position.
 */
public final class AtomRangeException extends AtomBindException {

    private static final long serialVersionUID = 1L;

    AtomRangeException(Class<?> target, Class<?> natural) {
        super("reads as " + natural.getTypeName() + ", which " + target.getTypeName() + " cannot hold: declare a type "
                + "whose range fits " + target.getTypeName() + ", or bind " + natural.getTypeName());
    }
}
