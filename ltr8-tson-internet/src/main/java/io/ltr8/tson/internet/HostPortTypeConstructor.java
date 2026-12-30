package io.ltr8.tson.internet;

import io.ltr8.internet.HostPort;
import io.ltr8.internet.HostPortConstraintException.Constraint;
import io.ltr8.internet.HostPortFormat;
import io.ltr8.internet.HostPortSyntaxException;
import io.ltr8.internet.HostPortSyntaxException.Reason;
import io.ltr8.internet.HostSyntaxException;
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
 * as its canonical text, and the text as written. The facets are the format's options under their own names. A host
 * that is an IPv6 address with a scope has no text in the type, and is refused as a text with a zone is read: a parse
 * error.
 */
public final class HostPortTypeConstructor
        extends AtomTypeConstructor<HostPortType, HostPortTypeConstructor.HostPortAtom> {

    private static final String EXPECTED = "a host and an optional port";

    /** Throws the library's own exception, whose cause says which of a host's faults {@code HOST} stands for. */
    private static final HostPortFormat REFUSING_IDN = HostPortFormat.builder().refuseIdn(true).build();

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
            HostPortFormat.Builder builder = HostPortFormat.builder().refuseIdn(definition.refuseIdn())
                    .refuseNoPort(definition.refuseNoPort())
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
            String quoted = Quote.of(text, from, to);
            // A facet's refusal, and not the grammar's, is the type excluding a value that is one.
            if (reason == Reason.MISSING_PORT) {
                return new AtomValidationException(quoted + " has no port, and this type requires one "
                        + "(refuse_no_port: true)", "a host and a port");
            }
            if (reason == Reason.HOST && format.refuseIdn() && internationalized(text, from, to)) {
                return new AtomValidationException(quoted + " has a host with an internationalized label, and this "
                        + "type admits only names of ASCII labels (refuse_idn: true)",
                        "a host with no internationalized label");
            }
            // The library's words count an index from the sequence's start, and a token's from its own. A refusal
            // of the whole host has no character, and its index is negative wherever the token lies.
            int within = index < 0 ? index : index - from;
            return new AtomParseException(quoted + " is not a host and port: it " + HostPortSyntaxException.detail(
                    text.subSequence(from, to), 0, to - from, format.refuseIdn(), reason, within), EXPECTED);
        }

        /** Whether the host is refused for the label {@code refuse_idn} excludes: the refusal is handed no cause. */
        private static boolean internationalized(CharSequence text, int from, int to) {
            try {
                REFUSING_IDN.readString(text, from, to);
                return false;
            } catch (HostPortSyntaxException refused) {
                return refused.getCause() instanceof HostSyntaxException host
                        && host.reason() == HostSyntaxException.Reason.INTERNATIONALIZED_LABEL;
            }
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
