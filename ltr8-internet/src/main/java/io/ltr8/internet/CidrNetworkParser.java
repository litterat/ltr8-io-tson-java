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
 * one {@code within} network where that list is not empty; and it must overlap none of the {@code excluding}
 * networks. Overlap and not containment, so that a network wider than an excluded one cannot carry it in.
 *
 * <p>Text is any {@link CharSequence}, read in place as {@link InternetAddress} reads it: copied only to build a
 * refusal, and taken whole or as a range {@code [from, to)}. It must not change during a call, and nothing retains
 * it after the call returns.
 *
 * @param <N> the family's network type, {@link CidrInet4Network} or {@link CidrInet6Network}
 */
public final class CidrNetworkParser<N extends CidrNetwork> {

    /** The parser of every IPv4 network: no option set, so only its host bits are judged. */
    public static final CidrNetworkParser<CidrInet4Network> IPV4 = CidrInet4Network.parser().build();

    /** The parser of every IPv6 network: no option set, so only its host bits are judged. */
    public static final CidrNetworkParser<CidrInet6Network> IPV6 = CidrInet6Network.parser().build();

    private final AddressFamily family;
    private final OptionalInt minPrefix;
    private final OptionalInt maxPrefix;
    private final List<N> within;
    private final List<N> excluding;

    private CidrNetworkParser(Builder<N> builder) {
        this.family = builder.family;
        this.minPrefix = builder.minPrefix;
        this.maxPrefix = builder.maxPrefix;
        this.within = builder.within;
        this.excluding = builder.excluding;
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
    public N parse(CharSequence text, int from, int to) {
        N network = cast(family.network(text, from, to));
        Constraint broken = judge(network);
        if (broken != null) {
            throw new CidrConstraintException(broken, network, text, from, to);
        }
        return network;
    }

    /** The network {@code text} names, or empty where it is not one or is refused. */
    public Optional<N> tryParse(CharSequence text) {
        return tryParse(text, 0, AddressGrammar.length(text));
    }

    /** The network {@code text} names over {@code [from, to)}, or empty where it is not one or is refused. */
    public Optional<N> tryParse(CharSequence text, int from, int to) {
        CidrNetwork network = family.tryNetwork(text, from, to);
        return network == null || judge(network) != null ? Optional.empty() : Optional.of(cast(network));
    }

    /** Whether {@link #parse} would return a network. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, AddressGrammar.length(text));
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return a network. */
    public boolean isValid(CharSequence text, int from, int to) {
        CidrNetwork network = family.tryNetwork(text, from, to);
        return network != null && judge(network) == null;
    }

    /** The first constraint {@code network} breaks, or empty where it breaks none. */
    public Optional<Constraint> violation(N network) {
        return Optional.ofNullable(judge(family.networkClass.cast(Objects.requireNonNull(network))));
    }

    public OptionalInt minPrefix() {
        return minPrefix;
    }

    public OptionalInt maxPrefix() {
        return maxPrefix;
    }

    public List<N> within() {
        return within;
    }

    public List<N> excluding() {
        return excluding;
    }

    private Constraint judge(CidrNetwork network) {
        if (!network.hostBitsAreZero()) {
            return Constraint.HOST_BITS;
        }
        int prefixLength = network.prefixLength();
        if (minPrefix.isPresent() && prefixLength < minPrefix.getAsInt()) {
            return Constraint.MIN_PREFIX;
        }
        if (maxPrefix.isPresent() && prefixLength > maxPrefix.getAsInt()) {
            return Constraint.MAX_PREFIX;
        }
        if (!within.isEmpty() && !anyContains(within, network)) {
            return Constraint.WITHIN;
        }
        return anyOverlaps(excluding, network) ? Constraint.EXCLUDING : null;
    }

    private static boolean anyContains(List<? extends CidrNetwork> networks, CidrNetwork network) {
        for (int i = 0; i < networks.size(); i++) {
            if (networks.get(i).contains(network)) {
                return true;
            }
        }
        return false;
    }

    private static boolean anyOverlaps(List<? extends CidrNetwork> networks, CidrNetwork network) {
        for (int i = 0; i < networks.size(); i++) {
            if (networks.get(i).overlaps(network)) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked") // the family's network class is N
    private N cast(CidrNetwork network) {
        return (N) network;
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
        private List<N> within = List.of();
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

        /** The networks a network must be a subnet of one of; empty, the default, admits every network. */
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
         *         width, {@code minPrefix} is above {@code maxPrefix}, or a list holds a network of the other family
         */
        public CidrNetworkParser<N> build() {
            checkBound("minPrefix", minPrefix);
            checkBound("maxPrefix", maxPrefix);
            if (minPrefix.isPresent() && maxPrefix.isPresent() && minPrefix.getAsInt() > maxPrefix.getAsInt()) {
                throw new IllegalArgumentException("minPrefix " + minPrefix.getAsInt() + " is above maxPrefix "
                        + maxPrefix.getAsInt());
            }
            checkFamily(family, "within", within);
            checkFamily(family, "excluding", excluding);
            return new CidrNetworkParser<>(this);
        }

        private void checkBound(String option, OptionalInt bound) {
            if (bound.isPresent() && (bound.getAsInt() < 0 || bound.getAsInt() > family.bits())) {
                throw new IllegalArgumentException(option + " " + bound.getAsInt() + " is outside 0-" + family.bits()
                        + ", the prefix lengths of an " + family.label + " network");
            }
        }
    }
}
