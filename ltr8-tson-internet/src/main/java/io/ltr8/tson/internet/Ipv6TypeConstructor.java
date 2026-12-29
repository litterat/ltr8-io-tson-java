package io.ltr8.tson.internet;

import io.ltr8.internet.Ipv6AddressFormat;
import io.ltr8.internet.InternetAddressConstraintException.Constraint;
import io.ltr8.internet.InternetAddressSyntaxException.Reason;
import io.ltr8.internet.InternetTextException;
import io.ltr8.tson.internet.schema.Ipv6Type;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.units.Quote;
import java.net.Inet6Address;
import java.util.List;

/**
 * net.tn's {@code ipv6_type} as the atom held in a definition's place: its natural type {@link Inet6Address}, written
 * in RFC 5952's text, and the text as written. {@code within} and {@code excluding} are the format's options under
 * their own names. An address with a scope has no text in the type (net.tn: "RFC 4291 §2.2 text, with no zone
 * identifier"), and is refused as a text with a zone is read: a parse error. A value is its own identity, since
 * {@link Inet6Address#equals} compares the 128 bits and not the scope.
 */
public final class Ipv6TypeConstructor extends AtomTypeConstructor<Ipv6Type, Ipv6TypeConstructor.Ipv6Atom> {

    private static final AtomMethods<Ipv6Atom> METHODS = AtomMethods.stated(Ipv6Atom.class)
            .atom(Ipv6Atom.class, Inet6Address.class);

    private Ipv6TypeConstructor(AtomMethods<Ipv6Atom> methods) {
        super(Ipv6Type.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<Ipv6Type, Ipv6Atom> builder() {
        return builder(METHODS, Ipv6TypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    /** @throws IllegalStateException if {@code within} is empty, which coherence refuses */
    @Override
    public Ipv6Atom construct(Ipv6Type definition) {
        Ipv6AddressFormat.Builder builder = Ipv6AddressFormat.builder().excluding(definition.excluding())
                .readRefusal(Refusal.INSTANCE).writeRefusal(Refusal.INSTANCE);
        definition.within().ifPresent(builder::within);
        return new Ipv6Atom(definition, NetworkRefusal.build(builder::build), methods());
    }

    /** An IPv6 address's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class Ipv6Atom extends RuntimeAtom<Ipv6Type, Inet6Address> {

        private final Ipv6AddressFormat format;

        private Ipv6Atom(Ipv6Type definition, Ipv6AddressFormat format, AtomMethods<Ipv6Atom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public Ipv6AddressFormat format() {
            return format;
        }

        @Override
        public Inet6Address read(CharSequence text, int begin, int end) {
            return format.readInet6Address(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, Inet6Address value) {
            format.write(sink, value);
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds. A value written is
     * quoted by its RFC 5952 text, in the words of a read of that text.
     */
    private enum Refusal implements Ipv6AddressFormat.ReadRefusal, Ipv6AddressFormat.WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, Ipv6AddressFormat format, Reason reason,
                int index) {
            return new AtomParseException(Quote.of(text, from, to) + " is not a valid IPv6 address -- expected RFC "
                    + "4291 §2.2's text representation (§5.5)", "an IPv6 address");
        }

        @Override
        public RuntimeException constraint(CharSequence text, int from, int to, Ipv6AddressFormat format,
                Constraint constraint) {
            return NetworkRefusal.address(text, from, to, constraint, format.within().map(List::size).orElse(0));
        }

        @Override
        public RuntimeException syntax(CharSequence text, Ipv6AddressFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException constraint(CharSequence text, Ipv6AddressFormat format, Constraint constraint) {
            return constraint(text, 0, text.length(), format, constraint);
        }

        @Override
        public RuntimeException unwritable(Ipv6AddressFormat format, InternetTextException.Reason reason) {
            return switch (reason) {
                case SCOPED_ADDRESS -> new AtomParseException("the value is not a valid IPv6 address -- it has "
                        + "a zone identifier, which RFC 4291 §2.2's text representation has none of (§5.5)",
                        "an IPv6 address");
                default -> new IllegalStateException("an IPv6 address of no text, for " + reason);
            };
        }
    }
}
