package io.ltr8.internet;

/**
 * Makes the value of an IPv6 address a parse admits, from its two 64-bit halves: given to a parse in place of the
 * JDK's factory, so that the caller decides what is built.
 *
 * <p>A parse calls it once for a text it admits, after the text is read and the parser's options are judged, and
 * never for a text it refuses. A function that captures nothing and builds nothing makes a parse that allocates
 * nothing.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface Inet6AddressValue<T> {

    /**
     * The value of the address whose first eight octets are {@code high} and last eight {@code low}, the first octet
     * of each the most significant, as {@code 2001:db8::1} is {@code 0x20010DB800000000} and {@code 1}. What it
     * returns, null included, is the parse's result.
     */
    T of(long high, long low);
}
