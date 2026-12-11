package io.ltr8.internet;

import io.ltr8.internet.CidrConstraintException.Constraint;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Reads a network of one family and judges it against the options: from {@link CidrInet4Network#parser()} or
 * {@link CidrInet6Network#parser()}. Immutable, and safe to share between threads.
 *
 * <p>A network is judged in the order {@link Constraint} declares: its host bits must be zero, always; its prefix
 * length must lie within {@code minPrefix} and {@code maxPrefix} where they are set; it must be a subnet of at least
 * one {@code within} network where that list is set; and it must overlap none of the {@code excluding}
 * networks. Overlap and not containment, so that a network wider than an excluded one cannot carry it in.
 *
 * <p>The caller decides what a parse builds: {@code parse(text, value, refusal)} takes the function that makes the
 * value from the network's address and prefix length and the one that answers a refusal, each of the parser's family,
 * and {@code reader} binds the two once. {@link #parse(CharSequence)} is that form with the network's constructor and
 * the family's {@code throwing()} refusal. {@code tryParse}, {@code isValid} and {@link #violation} consult no
 * caller's function: they state what the options admit. The network is judged as numbers, so a refused one is never
 * built.
 *
 * <p>Text is any {@link CharSequence}, read in place as {@link InternetAddress} reads it: copied only to build a
 * refusal, and taken whole or as a range {@code [from, to)}, or a range of octets in a {@code byte[]}. It must not
 * change during a call, and nothing retains it after the call returns.
 *
 * @param <N> the family's network type, {@link CidrInet4Network} or {@link CidrInet6Network}
 */
public final class CidrNetworkParser<N extends CidrNetwork> {

    /** The parser of every IPv4 network: no option set, so only its host bits are judged. */
    public static final CidrNetworkParser<CidrInet4Network> IPV4 = CidrInet4Network.parser().build();

    /** The parser of every IPv6 network: no option set, so only its host bits are judged. */
    public static final CidrNetworkParser<CidrInet6Network> IPV6 = CidrInet6Network.parser().build();

    /** {@link CidrInet4Network#parse}'s reading, which judges nothing, its host bits included. */
    static final CidrNetworkParser<CidrInet4Network> WELL_FORMED_IPV4 =
            new CidrNetworkParser<>(CidrInet4Network.parser(), false);

    /** {@link CidrInet6Network#parse}'s reading, which judges nothing, its host bits included. */
    static final CidrNetworkParser<CidrInet6Network> WELL_FORMED_IPV6 =
            new CidrNetworkParser<>(CidrInet6Network.parser(), false);

    private static final CidrInet4NetworkValue<CidrInet4Network> NEW_CIDR4 = CidrInet4Network::of;
    private static final CidrInet6NetworkValue<CidrInet6Network> NEW_CIDR6 = CidrInet6Network::of;
    private static final CidrInet4NetworkValue<Optional<CidrInet4Network>> PRESENT_CIDR4 =
            (address, prefixLength) -> Optional.of(NEW_CIDR4.of(address, prefixLength));
    private static final CidrInet6NetworkValue<Optional<CidrInet6Network>> PRESENT_CIDR6 =
            (high, low, prefixLength) -> Optional.of(NEW_CIDR6.of(high, low, prefixLength));
    private static final CidrInet4NetworkValue<Boolean> ADMITTED_CIDR4 = (address, prefixLength) -> Boolean.TRUE;
    private static final CidrInet6NetworkValue<Boolean> ADMITTED_CIDR6 = (high, low, prefixLength) -> Boolean.TRUE;

    private final AddressFamily family;
    private final boolean judged;
    private final OptionalInt minPrefix;
    private final OptionalInt maxPrefix;
    private final List<N> within;
    private final List<N> excluding;
    private final Networks withinNetworks;
    private final Networks excludingNetworks;
    private final AddressGrammar.Ipv6Reading reading = new Reading();

    private CidrNetworkParser(Builder<N> builder, boolean judged) {
        this.family = builder.family;
        this.judged = judged;
        this.minPrefix = builder.minPrefix;
        this.maxPrefix = builder.maxPrefix;
        this.within = builder.within == null ? List.of() : builder.within;
        this.excluding = builder.excluding;
        this.withinNetworks = new Networks(family, within);
        this.excludingNetworks = new Networks(family, excluding);
    }

    /**
     * The network {@code text} names, if the options admit it.
     *
     * @throws CidrSyntaxException if the text is not a network of the family
     * @throws CidrConstraintException if it is one and is refused, its host bits included
     * @throws NullPointerException if {@code text} is null
     */
    public N parse(CharSequence text) {
        return parse(text, 0, AddressGrammar.length(text));
    }

    /**
     * The network {@code text} names over {@code [from, to)}, if the options admit it.
     *
     * @throws CidrSyntaxException if the text is not a network of the family
     * @throws CidrConstraintException if it is one and is refused, its host bits included
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    @SuppressWarnings("unchecked") // the family's network class is N
    public N parse(CharSequence text, int from, int to) {
        return (N) (family == AddressFamily.IPV4 ? read(text, from, to, NEW_CIDR4, CidrInet4NetworkRefusal.throwing())
                : read(text, from, to, NEW_CIDR6, CidrInet6NetworkRefusal.throwing()));
    }

    /** The network {@code text} names, or empty where it is not one or is refused. */
    public Optional<N> tryParse(CharSequence text) {
        return tryParse(text, 0, AddressGrammar.length(text));
    }

    /** The network {@code text} names over {@code [from, to)}, or empty where it is not one or is refused. */
    @SuppressWarnings("unchecked")
    public Optional<N> tryParse(CharSequence text, int from, int to) {
        return (Optional<N>) (family == AddressFamily.IPV4 ? read(text, from, to, PRESENT_CIDR4, Answer.empty())
                : read(text, from, to, PRESENT_CIDR6, Answer.empty()));
    }

    /** Whether {@link #parse} would return a network. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, AddressGrammar.length(text));
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a network. */
    public boolean isValid(CharSequence text, int from, int to) {
        return family == AddressFamily.IPV4 ? read(text, from, to, ADMITTED_CIDR4, Answer.REFUSED)
                : read(text, from, to, ADMITTED_CIDR6, Answer.REFUSED);
    }

    /**
     * What {@code value} makes of the IPv4 network {@code text} names, if the parser admits it, and otherwise what
     * {@code refusal} answers: {@link #parse(CharSequence)} with the caller deciding what is built. The network is
     * judged before {@code value} is called, so a refused network is never made, and whatever either function returns
     * or throws is the parse's.
     *
     * @throws IllegalArgumentException if this is a parser of IPv6 networks
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, CidrInet4NetworkValue<T> value, CidrInet4NetworkRefusal<T> refusal) {
        return parse(text, 0, AddressGrammar.length(text), value, refusal);
    }

    /**
     * {@link #parse(CharSequence, CidrInet4NetworkValue, CidrInet4NetworkRefusal)} of the text {@code text} holds
     * over {@code [from, to)}.
     *
     * @throws IllegalArgumentException if this is a parser of IPv6 networks
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, int from, int to, CidrInet4NetworkValue<T> value,
            CidrInet4NetworkRefusal<T> refusal) {
        return read(text, from, to, of(AddressFamily.IPV4, value), Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * {@link #parse(CharSequence, CidrInet4NetworkValue, CidrInet4NetworkRefusal)} of the octets of {@code text} over
     * {@code [from, to)}, as ASCII or UTF-8, read in place. A refusal's index counts octets into {@code text}. A
     * refusal function is handed the octets as a {@link CharSequence} whose every character is the octet of its
     * value.
     *
     * @throws IllegalArgumentException if this is a parser of IPv6 networks
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(byte[] text, int from, int to, CidrInet4NetworkValue<T> value,
            CidrInet4NetworkRefusal<T> refusal) {
        return read(text, from, to, of(AddressFamily.IPV4, value), Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * This parser of IPv4 networks with {@code value} and {@code refusal} bound to it, for a caller that reads many
     * texts with the same two functions.
     *
     * @throws IllegalArgumentException if this is a parser of IPv6 networks
     * @throws NullPointerException if an argument is null
     */
    public <T> CidrNetworkReader<T> reader(CidrInet4NetworkValue<T> value, CidrInet4NetworkRefusal<T> refusal) {
        return new CidrNetworkReader<>(this, of(AddressFamily.IPV4, value), refusal);
    }

    /**
     * What {@code value} makes of the IPv6 network {@code text} names, if the parser admits it, and otherwise what
     * {@code refusal} answers, as {@link #parse(CharSequence, CidrInet4NetworkValue, CidrInet4NetworkRefusal)} reads
     * an IPv4 network.
     *
     * @throws IllegalArgumentException if this is a parser of IPv4 networks
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, CidrInet6NetworkValue<T> value, CidrInet6NetworkRefusal<T> refusal) {
        return parse(text, 0, AddressGrammar.length(text), value, refusal);
    }

    /**
     * {@link #parse(CharSequence, CidrInet6NetworkValue, CidrInet6NetworkRefusal)} of the text {@code text} holds
     * over {@code [from, to)}.
     *
     * @throws IllegalArgumentException if this is a parser of IPv4 networks
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, int from, int to, CidrInet6NetworkValue<T> value,
            CidrInet6NetworkRefusal<T> refusal) {
        return read(text, from, to, of(AddressFamily.IPV6, value), Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * {@link #parse(CharSequence, CidrInet6NetworkValue, CidrInet6NetworkRefusal)} of the octets of {@code text} over
     * {@code [from, to)}, read as
     * {@link #parse(byte[], int, int, CidrInet4NetworkValue, CidrInet4NetworkRefusal)} reads them.
     *
     * @throws IllegalArgumentException if this is a parser of IPv4 networks
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(byte[] text, int from, int to, CidrInet6NetworkValue<T> value,
            CidrInet6NetworkRefusal<T> refusal) {
        return read(text, from, to, of(AddressFamily.IPV6, value), Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * This parser of IPv6 networks with {@code value} and {@code refusal} bound to it.
     *
     * @throws IllegalArgumentException if this is a parser of IPv4 networks
     * @throws NullPointerException if an argument is null
     */
    public <T> CidrNetworkReader<T> reader(CidrInet6NetworkValue<T> value, CidrInet6NetworkRefusal<T> refusal) {
        return new CidrNetworkReader<>(this, of(AddressFamily.IPV6, value), refusal);
    }

    /** The first constraint {@code network} breaks, or empty where it breaks none. */
    public Optional<Constraint> violation(N network) {
        CidrNetwork value = family.networkClass.cast(Objects.requireNonNull(network));
        byte[] prefix = value.prefix();
        return Optional.ofNullable(judge(Networks.high(prefix), Networks.low(prefix), value.prefixLength()));
    }

    public OptionalInt minPrefix() {
        return minPrefix;
    }

    public OptionalInt maxPrefix() {
        return maxPrefix;
    }

    /** The networks given for {@code within}; empty where it is unset, no parser holding an empty list. */
    public List<N> within() {
        return within;
    }

    public List<N> excluding() {
        return excluding;
    }

    /** {@code value}, refused unless this parser reads {@code family}: a function receives one family's bits. */
    private <V> V of(AddressFamily family, V value) {
        Objects.requireNonNull(value, "value");
        if (this.family != family) {
            throw new IllegalArgumentException("a parser of " + this.family.label + " networks reads no "
                    + family.label + " network");
        }
        return value;
    }

    /**
     * The read behind every form, of a {@link CharSequence} or a {@code byte[]}, with the family's functions.
     * {@code tryParse} and {@code isValid} pass an {@link Answer}, which builds no refusal, so that they catch nothing.
     *
     * <p>The prefix length and the address are read in one pass that only admits: anything it does not admit goes to
     * {@link AddressGrammar#cidr}, which alone says why, so a refusal's reason and index are its own.
     */
    @SuppressWarnings("unchecked")
    <T> T read(Object text, int from, int to, Object value, Object refusal) {
        Octets.checkRange(text, from, to);
        int slash = AddressGrammar.slash(text, from, to);
        int prefixLength = slash == to ? -1 : AddressGrammar.admitPrefixLength(text, slash + 1, to, family.bits());
        if (prefixLength < 0) {
            return refuse(text, from, to, refusal);
        }
        if (family == AddressFamily.IPV6) {
            return AddressGrammar.admitIpv6(text, from, slash, to, prefixLength, reading, value, refusal);
        }
        long address = AddressGrammar.admitIpv4(text, from, slash);
        if (address < 0) {
            return refuse(text, from, to, refusal);
        }
        Constraint broken = judge(0, address, prefixLength);
        return broken == null ? ((CidrInet4NetworkValue<T>) value).of((int) address, prefixLength)
                : ((CidrInet4NetworkRefusal<T>) refusal).constraint(Octets.of(text), from, to, broken, (int) address,
                        prefixLength);
    }

    /** Text the read did not admit, refused with the reason and index {@link AddressGrammar#cidr} finds. */
    @SuppressWarnings("unchecked")
    private <T> T refuse(Object text, int from, int to, Object refusal) {
        if (refusal instanceof Answer<?> answer) {
            return (T) answer.answer();
        }
        CharSequence sequence = Octets.of(text);
        long refused = AddressGrammar.cidr(sequence, from, to, family);
        if (refused >= 0) {
            throw new IllegalStateException("the read refused a network its scan accepts");
        }
        CidrSyntaxException.Reason reason = AddressGrammar.cidrReason(refused);
        int index = AddressGrammar.index(refused);
        return family == AddressFamily.IPV4
                ? ((CidrInet4NetworkRefusal<T>) refusal).syntax(sequence, from, to, reason, index)
                : ((CidrInet6NetworkRefusal<T>) refusal).syntax(sequence, from, to, reason, index);
    }

    /** Judged on the network's numbers, so that a network the options refuse is never built to be judged. */
    private Constraint judge(long high, long low, int prefixLength) {
        if (!judged) {
            return null;
        }
        if (Networks.hasHostBits(high, low, prefixLength, family.bits())) {
            return Constraint.ZERO_HOST_BITS;
        }
        if (minPrefix.isPresent() && prefixLength < minPrefix.getAsInt()) {
            return Constraint.MIN_PREFIX;
        }
        if (maxPrefix.isPresent() && prefixLength > maxPrefix.getAsInt()) {
            return Constraint.MAX_PREFIX;
        }
        if (!withinNetworks.isEmpty() && !withinNetworks.anyContains(high, low, prefixLength)) {
            return Constraint.WITHIN;
        }
        return excludingNetworks.anyOverlaps(high, low, prefixLength) ? Constraint.EXCLUDING : null;
    }

    /** Where {@link AddressGrammar#admitIpv6} hands a network's IPv6 address: this parser's judgement and functions. */
    private final class Reading implements AddressGrammar.Ipv6Reading {

        @Override
        @SuppressWarnings("unchecked")
        public <T> T admit(Object text, int from, int to, long high, long low, int prefixLength, Object value,
                Object refusal) {
            Constraint broken = judge(high, low, prefixLength);
            return broken == null ? ((CidrInet6NetworkValue<T>) value).of(high, low, prefixLength)
                    : ((CidrInet6NetworkRefusal<T>) refusal).constraint(Octets.of(text), from, to, broken, high, low,
                            prefixLength);
        }

        @Override
        public <T> T refuse(Object text, int from, int to, int prefixLength, Object value, Object refusal) {
            return CidrNetworkParser.this.refuse(text, from, to, refusal);
        }
    }

    /** {@code within} is null where unset, and empty admits nothing, which no parser is built to do. */
    static void checkWithin(AddressFamily family, List<? extends CidrNetwork> within) {
        if (within == null) {
            return;
        }
        if (within.isEmpty()) {
            throw new IllegalArgumentException("within is empty, so the parser would admit nothing");
        }
        checkFamily(family, "within", within);
    }

    static void checkFamily(AddressFamily family, String option, List<? extends CidrNetwork> networks) {
        for (CidrNetwork network : networks) {
            if (!family.networkClass.isInstance(network)) {
                throw new IllegalArgumentException(option + " holds " + network + ", which is not an "
                        + family.label + " network");
            }
        }
    }

    /**
     * The options of a {@link CidrNetworkParser}, each unset until given; an option given twice is the second.
     *
     * @param <N> the family's network type
     */
    public static final class Builder<N extends CidrNetwork> {

        private final AddressFamily family;
        private OptionalInt minPrefix = OptionalInt.empty();
        private OptionalInt maxPrefix = OptionalInt.empty();
        /** Null where unset. */
        private List<N> within;
        private List<N> excluding = List.of();

        Builder(AddressFamily family) {
            this.family = family;
        }

        /** The shortest prefix length admitted: the widest network. */
        public Builder<N> minPrefix(int prefixLength) {
            minPrefix = OptionalInt.of(prefixLength);
            return this;
        }

        /** The longest prefix length admitted: the narrowest network. */
        public Builder<N> maxPrefix(int prefixLength) {
            maxPrefix = OptionalInt.of(prefixLength);
            return this;
        }

        /** The networks a network must be a subnet of one of; unset, every network is admitted. */
        public Builder<N> within(List<N> networks) {
            within = List.copyOf(networks);
            return this;
        }

        /** The networks a network must overlap none of. */
        public Builder<N> excluding(List<N> networks) {
            excluding = List.copyOf(networks);
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the option, where a prefix bound is outside 0 to the family's
         *         width, {@code minPrefix} is above {@code maxPrefix}, {@code within} is empty, or a list holds a
         *         network of the other family
         */
        public CidrNetworkParser<N> build() {
            checkBound("minPrefix", minPrefix);
            checkBound("maxPrefix", maxPrefix);
            if (minPrefix.isPresent() && maxPrefix.isPresent() && minPrefix.getAsInt() > maxPrefix.getAsInt()) {
                throw new IllegalArgumentException("minPrefix " + minPrefix.getAsInt() + " is above maxPrefix "
                        + maxPrefix.getAsInt());
            }
            checkWithin(family, within);
            checkFamily(family, "excluding", excluding);
            return new CidrNetworkParser<>(this, true);
        }

        private void checkBound(String option, OptionalInt bound) {
            if (bound.isPresent() && (bound.getAsInt() < 0 || bound.getAsInt() > family.bits())) {
                throw new IllegalArgumentException(option + " " + bound.getAsInt() + " is outside 0-" + family.bits()
                        + ", the prefix lengths of an " + family.label + " network");
            }
        }
    }
}
