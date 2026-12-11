package io.ltr8.internet;

import java.util.Objects;

/**
 * A reader of EUI-48 or EUI-64 addresses with a value function and a refusal function bound to it once, from
 * {@link MacAddress#eui48Reader} or {@link MacAddress#eui64Reader}: each read is {@link MacAddress}'s
 * {@code parseEui48} or {@code parseEui64} with those two functions. Immutable, and safe to share between threads
 * where the two functions are.
 *
 * @param <T> the value a read returns
 */
public final class MacAddressReader<T> {

    private final int octets;
    private final MacAddressValue<T> value;
    private final MacAddressRefusal<T> refusal;

    MacAddressReader(int octets, MacAddressValue<T> value, MacAddressRefusal<T> refusal) {
        this.octets = octets;
        this.value = Objects.requireNonNull(value, "value");
        this.refusal = Objects.requireNonNull(refusal, "refusal");
    }

    /**
     * What the value function makes of the address {@code text} names, and otherwise what the refusal function
     * answers.
     *
     * @throws NullPointerException if {@code text} is null
     */
    public T read(CharSequence text) {
        return read(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * {@link #read(CharSequence)} of the text {@code text} holds over {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public T read(CharSequence text, int from, int to) {
        return MacAddress.read(text, from, to, octets, value, refusal);
    }

    /**
     * {@link #read(CharSequence)} of the octets of {@code text} over {@code [from, to)}, read as
     * {@link MacAddress#parseEui48(byte[], int, int, MacAddressValue, MacAddressRefusal)} reads them.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public T read(byte[] text, int from, int to) {
        return MacAddress.read(text, from, to, octets, value, refusal);
    }
}
