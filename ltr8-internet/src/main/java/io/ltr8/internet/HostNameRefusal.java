package io.ltr8.internet;

import io.ltr8.internet.HostNameConstraintException.Constraint;

/**
 * A {@link HostRefusal} that also answers a host name a {@link HostNameParser}'s options refuse. A parser with no
 * option set refuses no name, so its refusal can be a lambda of {@link #syntax} alone.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface HostNameRefusal<T> extends HostRefusal<T> {

    /**
     * Answers a host name the parser's options refuse: the text over {@code [from, to)} of {@code text} is a name, as
     * {@link HostNameValue#of} receives it, and it breaks {@code constraint}. Unless overridden, throws the
     * {@link HostNameConstraintException} {@link #throwing()} throws.
     *
     * @return the parse's result
     */
    default T constraint(CharSequence text, int from, int to, Constraint constraint) {
        return HostNameRefusal.<T>throwing().constraint(text, from, to, constraint);
    }

    /**
     * The refusal {@link HostNameParser#parse(CharSequence)} uses: it throws a {@link HostSyntaxException} for text
     * that is not a host name and a {@link HostNameConstraintException} for one the options refuse, each with the
     * reason, index, constraint, name and message {@code parse} gives, and returns nothing, so it serves a parse of
     * any value.
     */
    @SuppressWarnings("unchecked")
    static <T> HostNameRefusal<T> throwing() {
        return (HostNameRefusal<T>) ThrowingRefusal.HOST_NAME;
    }
}
