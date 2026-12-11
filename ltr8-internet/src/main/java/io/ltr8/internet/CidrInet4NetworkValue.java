package io.ltr8.internet;

/**
 * Makes the value of an IPv4 network a parse admits, from its address and prefix length: given to a parse in place of
 * {@link CidrInet4Network}'s constructor, so that the caller decides what is built. A parse calls it once for a text
 * it admits, after the options are judged, and never for one it refuses.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface CidrInet4NetworkValue<T> {

    /**
     * The value of the network whose address is {@code address}, as {@link Inet4AddressValue#of} receives one, its
     * bits past the prefix as written, and whose prefix length is {@code prefixLength}, 0 to 32. What it returns,
     * null included, is the parse's result.
     */
    T of(int address, int prefixLength);
}
