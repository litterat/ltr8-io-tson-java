package io.ltr8.internet;

import io.ltr8.internet.InternetAddressConstraintException.Constraint;
import io.ltr8.internet.InternetAddressSyntaxException.Reason;
import java.util.Optional;

/**
 * The answer of a {@code tryParse} or a test to every refusal, a constant, so that neither allocates nor catches. A
 * read given one returns it without asking the judge why, since the answer is the same whatever the reason.
 */
record Answer<T>(T answer) implements Inet4AddressRefusal<T>, Inet6AddressRefusal<T>, CidrInet4NetworkRefusal<T>,
        CidrInet6NetworkRefusal<T>, MacAddressRefusal<T>, HostNameRefusal<T>,
        IriRefusal<T>, MailboxRefusal<T>, HostPortRefusal<T> {

    static final Answer<Optional<?>> EMPTY = new Answer<>(Optional.empty());
    static final Answer<Boolean> REFUSED = new Answer<>(Boolean.FALSE);

    @SuppressWarnings("unchecked")
    static <V> Answer<Optional<V>> empty() {
        return (Answer<Optional<V>>) (Answer<?>) EMPTY;
    }

    @Override
    public T syntax(CharSequence text, int from, int to, Reason reason, int index) {
        return answer;
    }

    @Override
    public T constraint(CharSequence text, int from, int to, Constraint constraint, int address) {
        return answer;
    }

    @Override
    public T constraint(CharSequence text, int from, int to, Constraint constraint, long high, long low) {
        return answer;
    }

    @Override
    public T syntax(CharSequence text, int from, int to, CidrSyntaxException.Reason reason, int index) {
        return answer;
    }

    @Override
    public T constraint(CharSequence text, int from, int to, CidrConstraintException.Constraint constraint,
            int address, int prefixLength) {
        return answer;
    }

    @Override
    public T constraint(CharSequence text, int from, int to, CidrConstraintException.Constraint constraint,
            long high, long low, int prefixLength) {
        return answer;
    }

    @Override
    public T syntax(CharSequence text, int from, int to, int bits, MacAddressSyntaxException.Reason reason,
            int index) {
        return answer;
    }

    @Override
    public T syntax(CharSequence text, int from, int to, HostSyntaxException.Reason reason, int index) {
        return answer;
    }

    @Override
    public T constraint(CharSequence text, int from, int to, HostNameConstraintException.Constraint constraint) {
        return answer;
    }

    @Override
    public T syntax(CharSequence text, int from, int to, IriSyntaxException.Reason reason, int index) {
        return answer;
    }

    @Override
    public T constraint(CharSequence text, int from, int to, IriConstraintException.Constraint constraint,
            int schemeEnd) {
        return answer;
    }

    @Override
    public T syntax(CharSequence text, int from, int to, MailboxSyntaxException.Reason reason, int index) {
        return answer;
    }

    @Override
    public T syntax(CharSequence text, int from, int to, HostPortSyntaxException.Reason reason, int index) {
        return answer;
    }

    @Override
    public T constraint(CharSequence text, int from, int to, HostPortConstraintException.Constraint constraint) {
        return answer;
    }
}
