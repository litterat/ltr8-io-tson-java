package io.ltr8.internet;

import io.ltr8.internet.HostSyntaxException.Reason;

/** {@link Host}'s reading, kept out of the interface, whose every member is public. */
final class HostGrammar {

    static final Ipv6Host IPV6 = new Ipv6Host();

    private HostGrammar() {
    }

    /**
     * The read behind every form: the value of the host {@code text} names over {@code [from, to)}, or the refusal's
     * answer. Given {@link HostJudgement#WORDS} for its refusal it answers a refusal's {@link HostJudgement}, and null
     * for a host.
     */
    @SuppressWarnings("unchecked")
    static <T> T read(Object text, int from, int to, Object value, Object refusal) {
        Octets.checkRange(text, from, to);
        // A plain name holds no '[' or ':' and its last label begins with a letter: no address reads it, and the
        // judgement below reaches this same name, so the library's own value is built from the one pass. A text
        // ending in a digit, as every IPv4 address does, goes the long way rather than be scanned twice.
        boolean own = value instanceof HostValues<?> values && values.name() == HostName.NEW;
        char last = to > from ? Octets.at(text, to - 1) : 0;
        if (own && (last < '0' || last > '9')) {
            int plain = HostName.plainLdh(text, from, to);
            if (plain != HostName.NOT_PLAIN) {
                return (T) HostName.plain(text, from, to, plain);
            }
        }
        boolean bracketed = to > from && Octets.at(text, from) == '[';
        if (bracketed || HostName.indexOf(text, ':', from, to) >= 0) {
            int percent = HostName.indexOf(text, '%', from, to);
            if (percent >= 0) {
                return refuse(text, from, to, Reason.ZONE_IDENTIFIER, percent, refusal, "carries a zone identifier, "
                        + "which is local to one machine and not part of a host");
            }
            if (bracketed && (to - from < 2 || Octets.at(text, to - 1) != ']')) {
                return IPV6.refuse(text, from + 1, to, 1, value, refusal);
            }
            return bracketed ? AddressGrammar.admitIpv6(text, from + 1, to - 1, to, 1, IPV6, value, refusal)
                    : AddressGrammar.admitIpv6(text, from, to, to, 0, IPV6, value, refusal);
        }
        long ipv4 = AddressGrammar.admitIpv4(text, from, to);
        if (ipv4 >= 0) {
            return refusal == HostJudgement.WORDS ? null : ((HostValue<T>) value).ipv4((int) ipv4);
        }
        if (isDottedDigits(text, from, to)) {
            return refuse(text, from, to, Reason.NOT_IPV4, AddressGrammar.index(AddressGrammar.ipv4(Octets.of(text),
                    from, to, null, 0)), refusal, "is not an IPv4 address, and a host name's last label begins with a "
                    + "letter");
        }
        if (refusal == HostJudgement.WORDS) {
            HostJudgement[] words = new HostJudgement[1];
            return HostName.judgeAny(text, from, to, words) >= 0 ? (T) words[0] : null;
        }
        long judged = HostName.judgeAny(text, from, to, null);
        if (judged >= 0) {
            return refusal instanceof Answer<?> answer ? (T) answer.answer() : ((HostRefusal<T>) refusal).syntax(
                    Octets.of(text), from, to, HostName.REASONS[HostName.reason(judged)], HostName.index(judged));
        }
        boolean idn = judged == HostName.IDN;
        return own ? (T) HostName.build(text, from, to, idn)
                : ((HostValue<T>) value).name(Octets.of(text), from, to, idn);
    }

    @SuppressWarnings("unchecked")
    static <T> T refuse(Object text, int from, int to, Reason reason, int index, Object refusal,
            String detail) {
        if (refusal == HostJudgement.WORDS) {
            return (T) new HostJudgement(reason, index, detail, null, false);
        }
        return refusal instanceof Answer<?> answer ? (T) answer.answer()
                : ((HostRefusal<T>) refusal).syntax(Octets.of(text), from, to, reason, index);
    }

    private static boolean isDottedDigits(Object text, int from, int to) {
        for (int i = from; i < to; i++) {
            char c = Octets.at(text, i);
            if (!(c == '.' || (c >= '0' && c <= '9'))) {
                return false;
            }
        }
        return to > from;
    }

    /**
     * Where {@link AddressGrammar#admitIpv6} hands an IPv6 host. Its prefix length stands for whether the text is
     * bracketed, 1 where it is, the address then beginning after the {@code [}; the range ends where the text does.
     */
    static final class Ipv6Host implements AddressGrammar.Ipv6Reading {

        @Override
        @SuppressWarnings("unchecked")
        public <T> T admit(Object text, int from, int to, long high, long low, int bracketed, Object value,
                Object refusal) {
            return refusal == HostJudgement.WORDS ? null : ((HostValue<T>) value).ipv6(high, low);
        }

        /**
         * {@link Reason#NOT_IPV6}'s index: where the address's own scan refuses it, or where brackets that hold an
         * address do not close at the end -- after the first {@code ]}, or at the end where there is none.
         */
        @Override
        public <T> T refuse(Object text, int from, int to, int bracketed, Object value, Object refusal) {
            CharSequence sequence = Octets.of(text);
            int index;
            if (bracketed == 0) {
                index = AddressGrammar.index(AddressGrammar.ipv6(sequence, from, to, null));
            } else {
                int close = HostName.indexOf(text, ']', from, to);
                long scanned = AddressGrammar.ipv6(sequence, from, close < 0 ? to : close, null);
                index = scanned != AddressGrammar.ACCEPTED ? AddressGrammar.index(scanned) : close < 0 ? to : close + 1;
            }
            return HostGrammar.refuse(text, from - bracketed, to, Reason.NOT_IPV6, index, refusal, "is not an IPv6 address, "
                    + "and a host holding ':' or '[' must be one");
        }
    }
}
