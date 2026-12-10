package io.ltr8.http;

import io.ltr8.http.MediaTypeSyntaxException.Reason;

/**
 * {@link MediaTypeRefusal#throwing()}: the one place a {@link MediaTypeSyntaxException} is built, so that its
 * constructor stays out of the public surface and a caller wanting it passes this refusal.
 */
final class ThrowingRefusal implements MediaTypeRefusal<Object> {

    static final ThrowingRefusal INSTANCE = new ThrowingRefusal();

    private ThrowingRefusal() {
    }

    @Override
    public Object syntax(CharSequence text, int from, int to, Reason reason, int index) {
        throw new MediaTypeSyntaxException(text, from, to, reason, index);
    }
}
