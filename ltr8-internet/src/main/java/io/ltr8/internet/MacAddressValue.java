package io.ltr8.internet;

/**
 * Makes the value of an EUI-48 or EUI-64 address a parse admits, from its octets as a number: given to a parse in place
 * of the array {@link MacAddress} returns, so that the caller decides what is built. A parse calls it once for a text
 * it admits and never for one it refuses.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface MacAddressValue<T> {

    /**
     * The value of the address whose six or eight octets are {@code address}, the first the most significant, as
     * {@code 00-00-5E-00-53-01} is {@code 0x00005E005301}. What it returns, null included, is the parse's result.
     */
    T of(long address);
}
