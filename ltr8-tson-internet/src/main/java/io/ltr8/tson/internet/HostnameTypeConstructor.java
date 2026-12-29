package io.ltr8.tson.internet;

import io.ltr8.internet.HostName;
import io.ltr8.internet.HostNameConstraintException.Constraint;
import io.ltr8.internet.HostNameFormat;
import io.ltr8.internet.HostSyntaxException.Reason;
import io.ltr8.tson.base.diagnostics.HostDiagnostics;
import io.ltr8.tson.internet.schema.HostnameType;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.AtomValidationException;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.units.Quote;

/**
 * net.tn's {@code hostname_type} as the atom held in a definition's place: its natural type {@link HostName}, written
 * as its canonical text, the U-labels, and the text as written. {@code allow_idn} is the format's option under its
 * own name, and both default to true.
 */
public final class HostnameTypeConstructor
        extends AtomTypeConstructor<HostnameType, HostnameTypeConstructor.HostnameAtom> {

    private static final AtomMethods<HostnameAtom> METHODS = AtomMethods.stated(HostnameAtom.class)
            .atom(HostnameAtom.class, HostName.class);

    private HostnameTypeConstructor(AtomMethods<HostnameAtom> methods) {
        super(HostnameType.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<HostnameType, HostnameAtom> builder() {
        return builder(METHODS, HostnameTypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    @Override
    public HostnameAtom construct(HostnameType definition) {
        HostNameFormat format = HostNameFormat.builder().allowIdn(definition.allowIdn()).readRefusal(Refusal.INSTANCE)
                .writeRefusal(Refusal.INSTANCE).build();
        return new HostnameAtom(definition, format, methods());
    }

    /** A host name's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class HostnameAtom extends RuntimeAtom<HostnameType, HostName> {

        private final HostNameFormat format;

        private HostnameAtom(HostnameType definition, HostNameFormat format, AtomMethods<HostnameAtom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public HostNameFormat format() {
            return format;
        }

        @Override
        public HostName read(CharSequence text, int begin, int end) {
            return format.readHostName(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, HostName value) {
            format.write(sink, value);
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds. A name written is
     * quoted by its canonical text, in the words of a read of that text.
     */
    private enum Refusal implements HostNameFormat.ReadRefusal, HostNameFormat.WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, HostNameFormat format, Reason reason,
                int index) {
            return new AtomParseException(Quote.of(text, from, to) + " is not a host name: it "
                    + HostDiagnostics.detail(text, from, to, reason, index), "a host name");
        }

        @Override
        public RuntimeException constraint(CharSequence text, int from, int to, HostNameFormat format,
                Constraint constraint) {
            return switch (constraint) {
                case ALLOW_IDN -> new AtomValidationException(Quote.of(text, from, to)
                        + " is an internationalized host name, and this type admits only names of ASCII labels "
                        + "(allow_idn: false)", "a host name with no internationalized label");
            };
        }

        @Override
        public RuntimeException syntax(CharSequence text, HostNameFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException constraint(CharSequence text, HostNameFormat format, Constraint constraint) {
            return constraint(text, 0, text.length(), format, constraint);
        }
    }
}
