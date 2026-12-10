package io.ltr8.internet;

import java.net.InetAddress;

/**
 * Thrown by {@link InternetAddressParser#parse} when the text is an address and the parser's options refuse it:
 * a different type from {@link InternetAddressSyntaxException} so that text not of the format and a value outside
 * the options are told apart. {@link #constraint()} names the option and {@link #address()} is the address refused;
 * the message is for reading, and may change.
 */
public final class InternetAddressConstraintException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The option that refused the address. */
    public enum Constraint {

        /** The address lies inside none of the {@code within} networks, a list that is not empty. */
        WITHIN,

        /** The address lies inside one of the {@code excluding} networks. */
        EXCLUDING
    }

    private final Constraint constraint;
    private final InetAddress address;

    InternetAddressConstraintException(Constraint constraint, InetAddress address, CharSequence text, int from,
            int to) {
        super(AddressGrammar.quote(text, from, to) + (constraint == Constraint.WITHIN
                ? " lies inside none of the networks it must lie within"
                : " lies inside an excluded network"));
        this.constraint = constraint;
        this.address = address;
    }

    /** The option that refused the address. */
    public Constraint constraint() {
        return constraint;
    }

    public InetAddress address() {
        return address;
    }
}
