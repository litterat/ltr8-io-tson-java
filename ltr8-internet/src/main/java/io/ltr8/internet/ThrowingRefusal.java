package io.ltr8.internet;

import io.ltr8.internet.InternetAddressConstraintException.Constraint;
import io.ltr8.internet.InternetAddressSyntaxException.Reason;

/**
 * Each format's {@code throwing()}: the one place the library's exceptions are built from a refusal, so that their
 * constructors stay out of the public surface and a caller wanting them passes this refusal. One per family, since a
 * refusal's arguments do not name the family its message does.
 */
final class ThrowingRefusal {

    static final Inet4AddressRefusal<Object> INET4 = new Inet4AddressRefusal<>() {
        @Override
        public Object syntax(CharSequence text, int from, int to, Reason reason, int index) {
            throw new InternetAddressSyntaxException(AddressFamily.IPV4, reason, index, text, from, to);
        }

        @Override
        public Object constraint(CharSequence text, int from, int to, Constraint constraint, int address) {
            throw new InternetAddressConstraintException(constraint, InternetAddress.inet4Address(address), text,
                    from, to);
        }
    };

    static final Inet6AddressRefusal<Object> INET6 = new Inet6AddressRefusal<>() {
        @Override
        public Object syntax(CharSequence text, int from, int to, Reason reason, int index) {
            throw new InternetAddressSyntaxException(AddressFamily.IPV6, reason, index, text, from, to);
        }

        @Override
        public Object constraint(CharSequence text, int from, int to, Constraint constraint, long high, long low) {
            throw new InternetAddressConstraintException(constraint, InternetAddress.inet6Address(high, low), text,
                    from, to);
        }
    };

    static final CidrInet4NetworkRefusal<Object> CIDR4 = new CidrInet4NetworkRefusal<>() {
        @Override
        public Object syntax(CharSequence text, int from, int to, CidrSyntaxException.Reason reason, int index) {
            throw new CidrSyntaxException(AddressFamily.IPV4, reason, index, text, from, to);
        }

        @Override
        public Object constraint(CharSequence text, int from, int to, CidrConstraintException.Constraint constraint,
                int address, int prefixLength) {
            throw new CidrConstraintException(constraint, CidrInet4Network.of(address, prefixLength), text, from,
                    to);
        }
    };

    static final CidrInet6NetworkRefusal<Object> CIDR6 = new CidrInet6NetworkRefusal<>() {
        @Override
        public Object syntax(CharSequence text, int from, int to, CidrSyntaxException.Reason reason, int index) {
            throw new CidrSyntaxException(AddressFamily.IPV6, reason, index, text, from, to);
        }

        @Override
        public Object constraint(CharSequence text, int from, int to, CidrConstraintException.Constraint constraint,
                long high, long low, int prefixLength) {
            throw new CidrConstraintException(constraint, CidrInet6Network.of(high, low, prefixLength), text, from,
                    to);
        }
    };

    static final MacAddressRefusal<Object> MAC = (text, from, to, bits, reason, index) -> {
        throw new MacAddressSyntaxException(reason, index, bits / 8, text, from, to);
    };

    /** Serves {@link Host} too, whose refusals are a host name's and three of its own, all worded by the reason. */
    static final HostNameRefusal<Object> HOST_NAME = new HostNameRefusal<>() {
        @Override
        public Object syntax(CharSequence text, int from, int to, HostSyntaxException.Reason reason, int index) {
            throw HostSyntaxException.of(text, from, to, reason, index);
        }

        @Override
        public Object constraint(CharSequence text, int from, int to,
                HostNameConstraintException.Constraint constraint) {
            throw new HostNameConstraintException(constraint, HostName.NEW.of(text, from, to, true),
                    Octets.string(Octets.source(text), from, to));
        }
    };

    static final IriRefusal<Object> URI = iri(Iri.Grammar.URI);
    static final IriRefusal<Object> IRI = iri(Iri.Grammar.IRI);

    private static IriRefusal<Object> iri(Iri.Grammar grammar) {
        return new IriRefusal<>() {
            @Override
            public Object syntax(CharSequence text, int from, int to, IriSyntaxException.Reason reason, int index) {
                throw IriSyntaxException.of(text, from, to, grammar, reason, index);
            }

            @Override
            public Object constraint(CharSequence text, int from, int to, IriConstraintException.Constraint constraint,
                    int schemeEnd) {
                throw new IriConstraintException(constraint, IriGrammar.read(Octets.source(text), from, to,
                        IriReferenceParser.IRI_REFERENCE, Iri.NEW, this));
            }
        };
    }

    static final MailboxRefusal<Object> MAILBOX = (text, from, to, reason, index) -> {
        throw new MailboxSyntaxException(reason, index, Octets.string(Octets.source(text), from, to));
    };

    static final HostPortRefusal<Object> HOST_PORT = new HostPortRefusal<>() {
        @Override
        public Object syntax(CharSequence text, int from, int to, HostPortSyntaxException.Reason reason, int index) {
            throw HostPortSyntaxException.of(text, from, to, reason, index);
        }

        @Override
        public Object constraint(CharSequence text, int from, int to,
                HostPortConstraintException.Constraint constraint) {
            Object source = Octets.source(text);
            throw new HostPortConstraintException(constraint, HostPortParser.ANY.read(source, from, to, HostPort.NEW,
                    this), Octets.string(source, from, to));
        }
    };

    private ThrowingRefusal() {
    }
}
