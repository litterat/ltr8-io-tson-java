package io.ltr8.internet;

/**
 * Thrown by {@link CidrNetworkParser#parse} when the text is a network and the parser refuses it: a different type
 * from {@link CidrSyntaxException} so that text not of the format and a value outside the options are told apart.
 * {@link #constraint()} names what refused it and {@link #network()} is the network refused; the message is for
 * reading, and may change.
 */
public final class CidrConstraintException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** What refused the network, in the order a parser judges them. */
    public enum Constraint {

        /** A bit past the prefix is set, so the value is an address inside a network rather than the network. */
        ZERO_HOST_BITS,

        /** The prefix length is below {@code minPrefix}. */
        MIN_PREFIX,

        /** The prefix length is above {@code maxPrefix}. */
        MAX_PREFIX,

        /** The network is a subnet of none of the {@code within} networks, a list that is not empty. */
        WITHIN,

        /** The network overlaps one of the {@code excluding} networks: lies inside it, or holds it. */
        EXCLUDING
    }

    private final Constraint constraint;
    private final transient CidrNetwork network;

    CidrConstraintException(Constraint constraint, CidrNetwork network, CharSequence text, int from, int to) {
        super(AddressGrammar.quote(text, from, to) + switch (constraint) {
            case ZERO_HOST_BITS -> " has a bit set past its prefix";
            case MIN_PREFIX -> " has a prefix length below the minimum";
            case MAX_PREFIX -> " has a prefix length above the maximum";
            case WITHIN -> " is a subnet of none of the networks it must lie within";
            case EXCLUDING -> " overlaps an excluded network";
        });
        this.constraint = constraint;
        this.network = network;
    }

    /** What refused the network. */
    public Constraint constraint() {
        return constraint;
    }

    /** The network the text names, host bits as written. */
    public CidrNetwork network() {
        return network;
    }
}
