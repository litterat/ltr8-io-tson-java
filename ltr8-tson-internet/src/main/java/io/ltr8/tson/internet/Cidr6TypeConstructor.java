package io.ltr8.tson.internet;

import io.ltr8.internet.CidrConstraintException.Constraint;
import io.ltr8.internet.CidrInet6Network;
import io.ltr8.internet.Ipv6NetworkFormat;
import io.ltr8.internet.CidrSyntaxException.Reason;
import io.ltr8.internet.Ipv6AddressFormat;
import io.ltr8.internet.InternetTextException;
import io.ltr8.tson.internet.schema.Cidr6Type;
import io.ltr8.tson.schema.atom.AtomMethods;
import io.ltr8.tson.schema.atom.AtomParseException;
import io.ltr8.tson.schema.atom.AtomTypeConstructor;
import io.ltr8.tson.schema.atom.RuntimeAtom;
import io.ltr8.unicode.units.Quote;
import java.util.List;

/**
 * net.tn's {@code cidr6_type} as the atom held in a definition's place: its natural type {@link CidrInet6Network},
 * written as its address in RFC 5952's text and its prefix length, and the text as written. {@code min_prefix},
 * {@code max_prefix}, {@code within} and {@code excluding} are the format's options under their own names, and the
 * host-bits rule is the format's own, so a network with host bits set, which {@link CidrInet6Network}'s constructor
 * admits, is refused on write as its text is on read.
 */
public final class Cidr6TypeConstructor extends AtomTypeConstructor<Cidr6Type, Cidr6TypeConstructor.Cidr6Atom> {

    private static final AtomMethods<Cidr6Atom> METHODS = AtomMethods.stated(Cidr6Atom.class)
            .atom(Cidr6Atom.class, CidrInet6Network.class);

    private Cidr6TypeConstructor(AtomMethods<Cidr6Atom> methods) {
        super(Cidr6Type.class, methods);
    }

    /** A builder of this family's constructor, for a caller's reads and writes; {@code build()} gives it. */
    public static Builder<Cidr6Type, Cidr6Atom> builder() {
        return builder(METHODS, Cidr6TypeConstructor::new)
                .reads(String.class, (atom, text, begin, end) -> atom.format().readString(text, begin, end))
                .writes(String.class, (atom, sink, text) -> atom.format().write(sink, text));
    }

    /** @throws IllegalStateException if a prefix bound lies outside 0-128 or above the other, which coherence refuses */
    @Override
    public Cidr6Atom construct(Cidr6Type definition) {
        Ipv6NetworkFormat.Builder builder = Ipv6NetworkFormat.builder().excluding(definition.excluding())
                .readRefusal(Refusal.INSTANCE).writeRefusal(Refusal.INSTANCE);
        definition.within().ifPresent(builder::within);
        definition.minPrefix().ifPresent(builder::minPrefix);
        definition.maxPrefix().ifPresent(builder::maxPrefix);
        return new Cidr6Atom(definition, NetworkRefusal.build(builder::build), methods());
    }

    /** An IPv6 network's atom: its family's reads and writes, and those registered for its constructor beside them. */
    public static final class Cidr6Atom extends RuntimeAtom<Cidr6Type, CidrInet6Network> {

        private final Ipv6NetworkFormat format;

        private Cidr6Atom(Cidr6Type definition, Ipv6NetworkFormat format, AtomMethods<Cidr6Atom> methods) {
            this.format = format;
            super(definition, methods);
        }

        /** The format this atom reads and writes through, its refusals installed, for a registered read or write. */
        public Ipv6NetworkFormat format() {
            return format;
        }

        @Override
        public CidrInet6Network read(CharSequence text, int begin, int end) {
            return format.readCidrInet6Network(text, begin, end);
        }

        @Override
        public void write(StringBuilder sink, CidrInet6Network value) {
            format.write(sink, value);
        }
    }

    /**
     * The format's refusals as this family's diagnostics, the one exception a refused text builds. A value written is
     * quoted by its text, in the words of a read of that text.
     */
    private enum Refusal implements Ipv6NetworkFormat.ReadRefusal, Ipv6NetworkFormat.WriteRefusal {
        INSTANCE;

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, Ipv6NetworkFormat format,
                Reason reason, int index) {
            if (reason == Reason.PREFIX_ABOVE_WIDTH && Ipv6AddressFormat.STANDARD.isValid(text, from, index - 1)) {
                return NetworkRefusal.prefixAboveWidth(text.subSequence(from, to).toString(), index - from,
                        CidrInet6Network.FAMILY_BITS);
            }
            return new AtomParseException(Quote.of(text, from, to)
                    + " is not a valid IPv6 network -- expected RFC 4632's CIDR notation, an address followed by "
                    + "'/' and a prefix length of 0-128, with zero host bits beyond the prefix (§5.5)",
                    "an IPv6 network in CIDR notation");
        }

        @Override
        public RuntimeException constraint(CharSequence text, int from, int to, Ipv6NetworkFormat format,
                Constraint constraint) {
            return NetworkRefusal.network(text, from, to, constraint, format.within().map(List::size).orElse(0));
        }

        @Override
        public RuntimeException hostBits(CharSequence text, int from, int to, Ipv6NetworkFormat format,
                long prefixLength) {
            return NetworkRefusal.hostBits(text, from, to, prefixLength);
        }

        @Override
        public RuntimeException bound(CharSequence text, int from, int to, Ipv6NetworkFormat format,
                Constraint constraint, long prefixLength, long bound) {
            return NetworkRefusal.prefix(text, from, to, constraint, prefixLength, bound);
        }

        @Override
        public RuntimeException syntax(CharSequence text, Ipv6NetworkFormat format, Reason reason, int index) {
            return syntax(text, 0, text.length(), format, reason, index);
        }

        @Override
        public RuntimeException constraint(CharSequence text, Ipv6NetworkFormat format, Constraint constraint) {
            return constraint(text, 0, text.length(), format, constraint);
        }

        @Override
        public RuntimeException hostBits(CharSequence text, Ipv6NetworkFormat format, long prefixLength) {
            return hostBits(text, 0, text.length(), format, prefixLength);
        }

        @Override
        public RuntimeException bound(CharSequence text, Ipv6NetworkFormat format, Constraint constraint,
                long prefixLength, long bound) {
            return bound(text, 0, text.length(), format, constraint, prefixLength, bound);
        }

        /** A network value always has a prefix length of its family, so only a write by parts, unoffered, reaches this. */
        @Override
        public RuntimeException unwritable(Ipv6NetworkFormat format, InternetTextException.Reason reason) {
            return new IllegalStateException("a network of no text reached a write of a value: " + reason);
        }
    }
}
