package io.ltr8.tson.internet;

import io.ltr8.internet.Ipv4AddressFormat;
import io.ltr8.internet.InternetAddressConstraintException.Constraint;
import io.ltr8.internet.InternetAddressSyntaxException.Reason;
import io.ltr8.tson.internet.schema.Ipv4Type;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.units.Quote;
import java.net.Inet4Address;
import java.util.List;

/**
 * net.tn's {@code ipv4_type} as the atom held in a definition's place: its natural type {@link Inet4Address}, and the
 * text as written. {@code within} and {@code excluding} are the format's options under their own names.
 */
public final class Ipv4TypeConstructor extends AtomTypeConstructor<Ipv4Type, Ipv4TypeConstructor.Ipv4Atom> {

    private static final AtomMethods<Ipv4Atom> METHODS = AtomMethods.stated(Ipv4Atom.class)
            .atom(Ipv4Atom.class, Inet4Address.class);

    private Ipv4TypeConstructor(AtomMethods<Ipv4Atom> methods) {
        super(Ipv4Type.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<Ipv4Type, Ipv4Atom> builder() {
        return builder(METHODS, Ipv4TypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    /** @throws IllegalStateException if {@code within} is empty, which coherence refuses */
    @Override
    public Ipv4Atom construct(Ipv4Type definition) {
        Ipv4AddressFormat.Builder builder = Ipv4AddressFormat.builder().excluding(definition.excluding())
                .readRefusal(Refusal.INSTANCE).writeRefusal(Refusal.INSTANCE);
        definition.within().ifPresent(builder::within);
        return new Ipv4Atom(definition, NetworkRefusal.build(builder::build), methods());
    }

    /** An IPv4 address's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class Ipv4Atom extends RuntimeAtom<Ipv4Type, Inet4Address> {

        private final Ipv4AddressFormat format;

        private Ipv4Atom(Ipv4Type definition, Ipv4AddressFormat format, AtomMethods<Ipv4Atom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public Ipv4AddressFormat format() {
            return format;
        }

        @Override
        public Inet4Address read(CharSequence text, int begin, int end) {
            return format.readInet4Address(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, Inet4Address value) {
            format.write(sink, value);
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds. A value written is
     * quoted by its dotted quad, in the words of a read of that text.
     */
    private enum Refusal implements Ipv4AddressFormat.ReadRefusal, Ipv4AddressFormat.WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, Ipv4AddressFormat format, Reason reason,
                int index) {
            return new AtomParseException(Quote.of(text, from, to) + " is not a valid IPv4 address -- expected RFC "
                    + "3986's dotted-quad IPv4address production, no leading zeros or non-canonical forms (§5.5)",
                    "an IPv4 address");
        }

        @Override
        public RuntimeException constraint(CharSequence text, int from, int to, Ipv4AddressFormat format,
                Constraint constraint) {
            return NetworkRefusal.address(text, from, to, constraint, format.within().map(List::size).orElse(0));
        }

        @Override
        public RuntimeException syntax(CharSequence text, Ipv4AddressFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException constraint(CharSequence text, Ipv4AddressFormat format, Constraint constraint) {
            return constraint(text, 0, text.length(), format, constraint);
        }
    }
}
