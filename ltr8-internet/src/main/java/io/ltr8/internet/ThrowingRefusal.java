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

    private ThrowingRefusal() {
    }
}
