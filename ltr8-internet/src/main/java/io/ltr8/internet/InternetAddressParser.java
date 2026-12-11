package io.ltr8.internet;

import io.ltr8.internet.InternetAddressConstraintException.Constraint;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads an address of one family and judges it against the networks it must lie within and those it must not:
 * from {@link InternetAddress#ipv4Parser()} or {@link InternetAddress#ipv6Parser()}. Immutable, and safe to share
 * between threads.
 *
 * <p>An address must lie inside at least one {@code within} network where that list is set, and inside none
 * of the {@code excluding} networks, which carve holes out of {@code within}. {@code within} is judged first.
 *
 * <p>The caller decides what a parse builds: {@code parse(text, value, refusal)} takes the function that makes the
 * value from the address's bits and the one that answers a refusal, each of the parser's family, and {@code reader}
 * binds the two once. {@link #parse(CharSequence)} is that form with the JDK's factory and the family's
 * {@code throwing()} refusal. {@code tryParse}, {@code isValid} and {@link #violation} consult no caller's function:
 * they state what the options admit. The address is judged as bits, so a refused one is never built.
 *
 * <p>Text is any {@link CharSequence}, read in place as {@link InternetAddress} reads it: copied only to build a
 * refusal, and taken whole or as a range {@code [from, to)}, or a range of octets in a {@code byte[]}. It must not
 * change during a call, and nothing retains it after the call returns.
 *
 * @param <A> the family's address type, {@link Inet4Address} or {@link Inet6Address}
 * @param <N> the family's network type, {@link CidrInet4Network} or {@link CidrInet6Network}
 */
public final class InternetAddressParser<A extends InetAddress, N extends CidrNetwork> {

    /** The parser of every IPv4 address: no option set. */
    public static final InternetAddressParser<Inet4Address, CidrInet4Network> IPV4 =
            InternetAddress.ipv4Parser().build();

    /** The parser of every IPv6 address: no option set. */
    public static final InternetAddressParser<Inet6Address, CidrInet6Network> IPV6 =
            InternetAddress.ipv6Parser().build();

    /** Read once: {@code values()} copies the array on every call. */
    private static final InternetAddressSyntaxException.Reason[] REASONS = InternetAddressSyntaxException.Reason.values();

    private static final Inet4AddressValue<Inet4Address> NEW_INET4 = InternetAddress::inet4Address;
    private static final Inet6AddressValue<Inet6Address> NEW_INET6 = InternetAddress::inet6Address;
    private static final Inet4AddressValue<Optional<Inet4Address>> PRESENT_INET4 =
            address -> Optional.of(NEW_INET4.of(address));
    private static final Inet6AddressValue<Optional<Inet6Address>> PRESENT_INET6 =
            (high, low) -> Optional.of(NEW_INET6.of(high, low));
    private static final Inet4AddressValue<Boolean> ADMITTED_INET4 = address -> Boolean.TRUE;
    private static final Inet6AddressValue<Boolean> ADMITTED_INET6 = (high, low) -> Boolean.TRUE;

    private final AddressFamily family;
    private final List<N> within;
    private final List<N> excluding;
    private final Networks withinNetworks;
    private final Networks excludingNetworks;
    private final AddressGrammar.Ipv6Reading reading = new Reading();

    private InternetAddressParser(Builder<A, N> builder) {
        this.family = builder.family;
        this.within = builder.within == null ? List.of() : builder.within;
        this.excluding = builder.excluding;
        this.withinNetworks = new Networks(family, within);
        this.excludingNetworks = new Networks(family, excluding);
    }

    /**
     * The address {@code text} names, if the options admit it.
     *
     * @throws InternetAddressSyntaxException if the text is not an address of the family
     * @throws InternetAddressConstraintException if it is one and an option refuses it
     * @throws NullPointerException if {@code text} is null
     */
    public A parse(CharSequence text) {
        return parse(text, 0, AddressGrammar.length(text));
    }

    /**
     * The address {@code text} names over {@code [from, to)}, if the options admit it.
     *
     * @throws InternetAddressSyntaxException if the text is not an address of the family
     * @throws InternetAddressConstraintException if it is one and an option refuses it
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    @SuppressWarnings("unchecked") // the family's address class is A
    public A parse(CharSequence text, int from, int to) {
        return (A) (family == AddressFamily.IPV4 ? read(text, from, to, NEW_INET4, Inet4AddressRefusal.throwing())
                : inet6(text, from, to, Inet6AddressRefusal.throwing()));
    }

    /**
     * The JDK's value of an IPv6 address, read by the scan that writes its octets as it goes: it builds the value
     * sooner than {@link AddressGrammar#admitIpv6}'s two halves do, and it is the judge of a refusal besides.
     */
    private Inet6Address inet6(CharSequence text, int from, int to, Inet6AddressRefusal<Inet6Address> refusal) {
        AddressGrammar.checkRange(text, from, to);
        byte[] octets = new byte[16];
        long scanned = AddressGrammar.ipv6(text, from, to, octets);
        if (scanned != AddressGrammar.ACCEPTED) {
            return refusal.syntax(text, from, to, REASONS[AddressGrammar.reason(scanned)],
                    AddressGrammar.index(scanned));
        }
        long high = Networks.high(octets);
        long low = Networks.low(octets);
        Constraint broken = judge(high, low);
        return broken == null ? (Inet6Address) family.address(octets)
                : refusal.constraint(text, from, to, broken, high, low);
    }

    /** The address {@code text} names, or empty where it is not one or an option refuses it. */
    public Optional<A> tryParse(CharSequence text) {
        return tryParse(text, 0, AddressGrammar.length(text));
    }

    /** The address {@code text} names over {@code [from, to)}, or empty where it is not one or is refused. */
    @SuppressWarnings("unchecked")
    public Optional<A> tryParse(CharSequence text, int from, int to) {
        return (Optional<A>) (family == AddressFamily.IPV4 ? read(text, from, to, PRESENT_INET4, Answer.empty())
                : read(text, from, to, PRESENT_INET6, Answer.empty()));
    }

    /** Whether {@link #parse} would return an address. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, AddressGrammar.length(text));
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return an address. */
    public boolean isValid(CharSequence text, int from, int to) {
        return family == AddressFamily.IPV4 ? read(text, from, to, ADMITTED_INET4, Answer.REFUSED)
                : read(text, from, to, ADMITTED_INET6, Answer.REFUSED);
    }

    /**
     * What {@code value} makes of the IPv4 address {@code text} names, if the options admit it, and otherwise what
     * {@code refusal} answers: {@link #parse(CharSequence)} with the caller deciding what is built. The options are
     * judged before {@code value} is called, so a refused address is never made, and whatever either function returns
     * or throws is the parse's.
     *
     * @throws IllegalArgumentException if this is a parser of IPv6 addresses
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, Inet4AddressValue<T> value, Inet4AddressRefusal<T> refusal) {
        return parse(text, 0, AddressGrammar.length(text), value, refusal);
    }

    /**
     * {@link #parse(CharSequence, Inet4AddressValue, Inet4AddressRefusal)} of the text {@code text} holds over
     * {@code [from, to)}.
     *
     * @throws IllegalArgumentException if this is a parser of IPv6 addresses
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, int from, int to, Inet4AddressValue<T> value,
            Inet4AddressRefusal<T> refusal) {
        return read(text, from, to, of(AddressFamily.IPV4, value), Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * {@link #parse(CharSequence, Inet4AddressValue, Inet4AddressRefusal)} of the octets of {@code text} over
     * {@code [from, to)}, as ASCII or UTF-8, read in place. A refusal's index counts octets into {@code text}; every
     * octet before it is an ASCII character, so it counts characters too. A refusal function is handed the octets as
     * a {@link CharSequence} whose every character is the octet of its value.
     *
     * @throws IllegalArgumentException if this is a parser of IPv6 addresses
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(byte[] text, int from, int to, Inet4AddressValue<T> value, Inet4AddressRefusal<T> refusal) {
        return read(text, from, to, of(AddressFamily.IPV4, value), Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * This parser of IPv4 addresses with {@code value} and {@code refusal} bound to it, for a caller that reads many
     * texts with the same two functions.
     *
     * @throws IllegalArgumentException if this is a parser of IPv6 addresses
     * @throws NullPointerException if an argument is null
     */
    public <T> InternetAddressReader<T> reader(Inet4AddressValue<T> value, Inet4AddressRefusal<T> refusal) {
        return new InternetAddressReader<>(this, of(AddressFamily.IPV4, value), refusal);
    }

    /**
     * What {@code value} makes of the IPv6 address {@code text} names, if the options admit it, and otherwise what
     * {@code refusal} answers, as {@link #parse(CharSequence, Inet4AddressValue, Inet4AddressRefusal)} reads an IPv4
     * address.
     *
     * @throws IllegalArgumentException if this is a parser of IPv4 addresses
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, Inet6AddressValue<T> value, Inet6AddressRefusal<T> refusal) {
        return parse(text, 0, AddressGrammar.length(text), value, refusal);
    }

    /**
     * {@link #parse(CharSequence, Inet6AddressValue, Inet6AddressRefusal)} of the text {@code text} holds over
     * {@code [from, to)}.
     *
     * @throws IllegalArgumentException if this is a parser of IPv4 addresses
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(CharSequence text, int from, int to, Inet6AddressValue<T> value,
            Inet6AddressRefusal<T> refusal) {
        return read(text, from, to, of(AddressFamily.IPV6, value), Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * {@link #parse(CharSequence, Inet6AddressValue, Inet6AddressRefusal)} of the octets of {@code text} over
     * {@code [from, to)}, read as {@link #parse(byte[], int, int, Inet4AddressValue, Inet4AddressRefusal)} reads them.
     *
     * @throws IllegalArgumentException if this is a parser of IPv4 addresses
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if an argument is null
     */
    public <T> T parse(byte[] text, int from, int to, Inet6AddressValue<T> value, Inet6AddressRefusal<T> refusal) {
        return read(text, from, to, of(AddressFamily.IPV6, value), Objects.requireNonNull(refusal, "refusal"));
    }

    /**
     * This parser of IPv6 addresses with {@code value} and {@code refusal} bound to it.
     *
     * @throws IllegalArgumentException if this is a parser of IPv4 addresses
     * @throws NullPointerException if an argument is null
     */
    public <T> InternetAddressReader<T> reader(Inet6AddressValue<T> value, Inet6AddressRefusal<T> refusal) {
        return new InternetAddressReader<>(this, of(AddressFamily.IPV6, value), refusal);
    }

    /** The first option {@code address} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(A address) {
        byte[] octets = family.addressClass.cast(Objects.requireNonNull(address)).getAddress();
        return Optional.ofNullable(judge(Networks.high(octets), Networks.low(octets)));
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
            throw new IllegalArgumentException("a parser of " + this.family.label + " addresses reads no "
                    + family.label + " address");
        }
        return value;
    }

    /**
     * The read behind every form, of a {@link CharSequence} or a {@code byte[]}, with the family's functions.
     * {@code tryParse} and {@code isValid} pass an {@link Answer}, which builds no refusal, so that they catch nothing.
     *
     * <p>{@link AddressGrammar#admitIpv4} and {@link AddressGrammar#admitIpv6} read in one pass and only admit:
     * anything they do not admit goes to the family's scan, which alone says why, so a refusal's reason and index are
     * the scan's.
     */
    @SuppressWarnings("unchecked")
    <T> T read(Object text, int from, int to, Object value, Object refusal) {
        Octets.checkRange(text, from, to);
        if (family == AddressFamily.IPV6) {
            return AddressGrammar.admitIpv6(text, from, to, to, -1, reading, value, refusal);
        }
        long address = AddressGrammar.admitIpv4(text, from, to);
        Inet4AddressRefusal<T> refusal4 = (Inet4AddressRefusal<T>) refusal;
        if (address < 0) {
            return refusal4 instanceof Answer<T> answer ? answer.answer() : refuse(text, from, to, refusal4);
        }
        Constraint broken = judge(0, address);
        return broken == null ? ((Inet4AddressValue<T>) value).of((int) address)
                : refusal4.constraint(Octets.of(text), from, to, broken, (int) address);
    }

    private <T> T refuse(Object text, int from, int to, Inet4AddressRefusal<T> refusal) {
        CharSequence sequence = Octets.of(text);
        long refused = AddressGrammar.ipv4(sequence, from, to, null, 0);
        return refusal.syntax(sequence, from, to, reason(refused), AddressGrammar.index(refused));
    }

    /** The judge's reason for text the read did not admit, which it refuses: the two are proved to agree. */
    private static InternetAddressSyntaxException.Reason reason(long refused) {
        if (refused == AddressGrammar.ACCEPTED) {
            throw new IllegalStateException("the read refused an address its scan accepts");
        }
        return REASONS[AddressGrammar.reason(refused)];
    }

    /** Judged on the address's bits, so that an address the options refuse is never built to be judged. */
    private Constraint judge(long high, long low) {
        if (!withinNetworks.isEmpty() && !withinNetworks.anyContains(high, low)) {
            return Constraint.WITHIN;
        }
        return excludingNetworks.anyContains(high, low) ? Constraint.EXCLUDING : null;
    }

    /** Where {@link AddressGrammar#admitIpv6} hands an IPv6 address: this parser's judgement and functions. */
    private final class Reading implements AddressGrammar.Ipv6Reading {

        @Override
        @SuppressWarnings("unchecked")
        public <T> T admit(Object text, int from, int to, long high, long low, int prefixLength, Object value,
                Object refusal) {
            Constraint broken = judge(high, low);
            return broken == null ? ((Inet6AddressValue<T>) value).of(high, low)
                    : ((Inet6AddressRefusal<T>) refusal).constraint(Octets.of(text), from, to, broken, high, low);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T refuse(Object text, int from, int to, int prefixLength, Object value, Object refusal) {
            if (refusal instanceof Answer<?> answer) {
                return (T) answer.answer();
            }
            CharSequence sequence = Octets.of(text);
            long refused = AddressGrammar.ipv6(sequence, from, to, null);
            return ((Inet6AddressRefusal<T>) refusal).syntax(sequence, from, to, reason(refused),
                    AddressGrammar.index(refused));
        }
    }

    /**
     * The options of an {@link InternetAddressParser}, each unset until given; a list given twice is the second. A
     * list is the set it holds: an empty {@code within} admits no address and is refused, and an empty
     * {@code excluding} excludes none.
     *
     * @param <A> the family's address type
     * @param <N> the family's network type
     */
    public static final class Builder<A extends InetAddress, N extends CidrNetwork> {

        private final AddressFamily family;
        /** Null where unset. */
        private List<N> within;
        private List<N> excluding = List.of();

        Builder(AddressFamily family) {
            this.family = family;
        }

        /** The networks an address must lie inside one of; unset, every address is admitted. */
        public Builder<A, N> within(List<N> networks) {
            within = List.copyOf(networks);
            return this;
        }

        /** The networks an address must lie inside none of. */
        public Builder<A, N> excluding(List<N> networks) {
            excluding = List.copyOf(networks);
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the option, where {@code within} is empty or a list holds a network
         *         of the other family
         */
        public InternetAddressParser<A, N> build() {
            CidrNetworkParser.checkWithin(family, within);
            CidrNetworkParser.checkFamily(family, "excluding", excluding);
            return new InternetAddressParser<>(this);
        }
    }
}
