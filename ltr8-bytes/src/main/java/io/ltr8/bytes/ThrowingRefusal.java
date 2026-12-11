package io.ltr8.bytes;

import io.ltr8.bytes.BytesSyntaxException.Reason;

/**
 * {@link BytesRefusal#throwing()}: where the library's syntax exceptions are built, so that their constructors stay
 * out of the public surface and a caller wanting them passes this refusal.
 */
final class ThrowingRefusal implements BytesRefusal {

    static final ThrowingRefusal INSTANCE = new ThrowingRefusal();

    private ThrowingRefusal() {
    }

    @Override
    public int syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index) {
        throw new BytesSyntaxException(encoding, reason, index, text, from, to);
    }

    @Override
    public int decoder(CharSequence text, int from, int to, BytesEncoding encoding,
            IllegalArgumentException refused) {
        throw new BytesSyntaxException(encoding, refused, text, from, to);
    }
}
