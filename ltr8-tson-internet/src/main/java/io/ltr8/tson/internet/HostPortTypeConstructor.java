package io.ltr8.tson.internet;

import io.ltr8.internet.HostPort;
import io.ltr8.internet.HostPortConstraintException.Constraint;
import io.ltr8.internet.HostPortFormat;
import io.ltr8.internet.HostPortSyntaxException;
import io.ltr8.internet.HostPortSyntaxException.Reason;
import io.ltr8.internet.InternetTextException;
import io.ltr8.tson.internet.schema.HostPortType;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.units.Quote;

/**
 * net.tn's {@code host_port_type} as the atom held in a definition's place: its natural type {@link HostPort}, written
 * as its canonical text, and the text as written. {@code refuse_idn} and {@code refuse_no_port} are the format's
 * {@code allowIdn} and {@code allowNoPort} negated, and {@code min_port} and {@code max_port} its own bounds. A host
 * that is an IPv6 address with a scope has no text in the type, and is refused as a text with a zone is read: a parse
 * error.
 */
public final class HostPortTypeConstructor
        extends AtomTypeConstructor<HostPortType, HostPortTypeConstructor.HostPortAtom> {

    private static final String EXPECTED = "a host and an optional port";

    private static final AtomMethods<HostPortAtom> METHODS = AtomMethods.stated(HostPortAtom.class)
            .atom(HostPortAtom.class, HostPort.class);

    private HostPortTypeConstructor(AtomMethods<HostPortAtom> methods) {
        super(HostPortType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<HostPortType, HostPortAtom> builder() {
        return builder(METHODS, HostPortTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    /** @throws IllegalStateException if a port bound lies outside 0-65535 or above the other, which coherence refuses */
    @Override
    public HostPortAtom construct(HostPortType definition) {
        HostPortFormat format;
        try {
            HostPortFormat.Builder builder = HostPortFormat.builder().allowIdn(!definition.refuseIdn())
                    .allowNoPort(!definition.refuseNoPort())
                    .readRefusal(Refusal.INSTANCE).writeRefusal(Refusal.INSTANCE);
            definition.minPort().ifPresent(port -> builder.minPort(Math.toIntExact(port)));
            definition.maxPort().ifPresent(port -> builder.maxPort(Math.toIntExact(port)));
            format = builder.build();
        } catch (IllegalArgumentException | ArithmeticException e) {
            throw new IllegalStateException("a port bound reached a reader without its coherence check", e);
        }
        return new HostPortAtom(definition, format, methods());
    }

    /** A host and port's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class HostPortAtom extends RuntimeAtom<HostPortType, HostPort> {

        private final HostPortFormat format;

        private HostPortAtom(HostPortType definition, HostPortFormat format, AtomMethods<HostPortAtom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public HostPortFormat format() {
            return format;
        }

        @Override
        public HostPort read(CharSequence text, int begin, int end) {
            return format.readHostPort(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, HostPort value) {
            format.write(sink, value);
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds. A value written is
     * quoted by its canonical text, in the words of a read of that text.
     */
    private enum Refusal implements HostPortFormat.ReadRefusal, HostPortFormat.WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, HostPortFormat format, Reason reason,
                int index) {
            // The library's words count an index from the sequence's start, and a token's from its own. A refusal
            // of the whole host has no character, and its index is negative wherever the token lies.
            int within = index < 0 ? index : index - from;
            return new AtomParseException(Quote.of(text, from, to) + " is not a host and port: it "
                    + HostPortSyntaxException.detail(text.subSequence(from, to), 0, to - from, reason, within),
                    EXPECTED);
        }

        @Override
        public RuntimeException constraint(CharSequence text, int from, int to, HostPortFormat format,
                Constraint constraint) {
            String quoted = Quote.of(text, from, to);
            return switch (constraint) {
                case ALLOW_IDN -> new AtomValidationException(quoted + " has an internationalized host name, and this "
                        + "type admits only names of ASCII labels (refuse_idn: true)",
                        "a host with no internationalized label");
                case ALLOW_NO_PORT -> new AtomValidationException(quoted + " has no port, and this type requires one "
                        + "(refuse_no_port: true)", "a host and a port");
                case MIN_PORT, MAX_PORT -> new IllegalStateException(constraint + " reached a host and port's "
                        + "constraint refusal, which the library answers through bound");
            };
        }

        @Override
        public RuntimeException bound(CharSequence text, int from, int to, HostPortFormat format,
                Constraint constraint, int port, int bound) {
            String quoted = Quote.of(text, from, to);
            return constraint == Constraint.MIN_PORT
                    ? new AtomValidationException(quoted + " has port " + port + ", less than the minimum " + bound,
                            "a port >= " + bound)
                    : new AtomValidationException(quoted + " has port " + port + ", more than the maximum " + bound,
                            "a port <= " + bound);
        }

        @Override
        public RuntimeException syntax(CharSequence text, HostPortFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException constraint(CharSequence text, HostPortFormat format, Constraint constraint) {
            return constraint(text, 0, text.length(), format, constraint);
        }

        @Override
        public RuntimeException bound(CharSequence text, HostPortFormat format, Constraint constraint, int port,
                int bound) {
            return bound(text, 0, text.length(), format, constraint, port, bound);
        }

        /** A scoped host is worded as the zone a read of its text would be refused for; no write by parts is offered. */
        @Override
        public RuntimeException unwritable(HostPortFormat format, InternetTextException.Reason reason) {
            return switch (reason) {
                case SCOPED_ADDRESS -> new AtomParseException("the value is not a host and port: its host carries a "
                        + "zone identifier, which is local to one machine and not part of a host", EXPECTED);
                default -> new IllegalStateException("a host and port of no text, for " + reason);
            };
        }
    }
}
