package io.ltr8.internet;

/**
 * Makes the value of an IPv4 address a parse admits, from its 32 bits: given to a parse in place of the JDK's factory,
 * so that the caller decides what is built.
 *
 * <p>A parse calls it once for a text it admits, after the text is read and the parser's options are judged, and
 * never for a text it refuses. A function that captures nothing and builds nothing makes a parse that allocates
 * nothing.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface Inet4AddressValue<T> {

    /**
     * The value of the address whose four octets are {@code address}, the first the most significant, as
     * {@code 192.0.2.1} is {@code 0xC0000201}. What it returns, null included, is the parse's result.
     */
    T of(int address);
}
