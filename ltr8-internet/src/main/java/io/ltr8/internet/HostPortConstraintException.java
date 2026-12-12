package io.ltr8.internet;

/**
 * Thrown by {@link HostPortParser#parse} when the text is a host and port and the parser's options refuse it: a
 * different type from {@link HostPortSyntaxException} so that text not of the format and a value outside the options
 * are told apart. {@link #constraint()} names the option and {@link #hostPort()} is the value refused; the message is
 * for reading, and may change.
 */
public final class HostPortConstraintException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The option that refused the value, in the order a parser judges them. */
    public enum Constraint {

        /** The host is a name holding an internationalized label, and {@code allowIdn} is false. */
        ALLOW_IDN,

        /** The text has no port, or an empty one, and {@code allowNoPort} is false. */
        ALLOW_NO_PORT,

        /** The port is below {@code minPort}. */
        MIN_PORT,

        /** The port is above {@code maxPort}. */
        MAX_PORT
    }

    private final Constraint constraint;
    private final transient HostPort hostPort;

    HostPortConstraintException(Constraint constraint, HostPort hostPort, String text) {
        super(Quoting.quote(text) + switch (constraint) {
            case ALLOW_IDN -> " has an internationalized host name, and only ASCII labels are admitted";
            case ALLOW_NO_PORT -> " has no port, and a port is required";
            case MIN_PORT -> " has a port below the minimum";
            case MAX_PORT -> " has a port above the maximum";
        });
        this.constraint = constraint;
        this.hostPort = hostPort;
    }

    /** The option that refused the value. */
    public Constraint constraint() {
        return constraint;
    }

    public HostPort hostPort() {
        return hostPort;
    }
}
