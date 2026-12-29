package io.ltr8.tson.internet;

import io.ltr8.internet.Host;
import io.ltr8.internet.HostFormat;
import io.ltr8.internet.HostSyntaxException.Reason;
import io.ltr8.internet.InternetTextException;
import io.ltr8.tson.base.diagnostics.HostDiagnostics;
import io.ltr8.tson.internet.schema.HostType;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.units.Quote;

/**
 * net.tn's {@code host_type} as the atom held in a definition's place: its natural type {@link Host}, written as its
 * member's canonical text, and the text as written. A {@link Host.Address}, which no read states, is written by the
 * write of the {@link Host} it is a case of. An IPv6 address with a scope has no text in the type, and is refused as
 * a text with a zone is read: a parse error. The type has no facet, so every atom holds the one format.
 */
public final class HostTypeConstructor extends AtomTypeConstructor<HostType, HostTypeConstructor.HostAtom> {

    private static final HostFormat HOST = HostFormat.builder().readRefusal(Refusal.INSTANCE)
            .writeRefusal(Refusal.INSTANCE).build();

    private static final AtomMethods<HostAtom> METHODS = AtomMethods.stated(HostAtom.class)
            .atom(HostAtom.class, Host.class);

    private HostTypeConstructor(AtomMethods<HostAtom> methods) {
        super(HostType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<HostType, HostAtom> builder() {
        return builder(METHODS, HostTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(Host.Address.class, (atom, sink, address) -> atom.format().write(sink, address))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    @Override
    public HostAtom construct(HostType definition) {
        return new HostAtom(definition, HOST, methods());
    }

    /** A host's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class HostAtom extends RuntimeAtom<HostType, Host> {

        private final HostFormat format;

        private HostAtom(HostType definition, HostFormat format, AtomMethods<HostAtom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public HostFormat format() {
            return format;
        }

        @Override
        public Host read(CharSequence text, int begin, int end) {
            return format.readHost(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, Host value) {
            format.write(sink, value);
        }
    }

    /** The format's refusals as this family's diagnostics, the one exception a refused text builds. */
    private enum Refusal implements HostFormat.ReadRefusal, HostFormat.WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, HostFormat format, Reason reason,
                int index) {
            return new AtomParseException(Quote.of(text, from, to) + " is not a host: it "
                    + HostDiagnostics.detail(text, from, to, reason, index),
                    "a host name, an IPv4 address or an IPv6 address");
        }

        @Override
        public RuntimeException syntax(CharSequence text, HostFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        /** A scoped address is worded as the zone a read of its text would be refused for. */
        @Override
        public RuntimeException unwritable(HostFormat format, InternetTextException.Reason reason) {
            return switch (reason) {
                case SCOPED_ADDRESS -> new AtomParseException("the value is not a host: it "
                        + HostDiagnostics.detail("", 0, 0, Reason.ZONE_IDENTIFIER, -1),
                        "a host name, an IPv4 address or an IPv6 address");
                default -> new IllegalStateException("a host of no text, for " + reason);
            };
        }
    }
}
