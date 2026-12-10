package io.ltr8.number;

/**
 * {@link NumberRefusal#throwing()}: the one place a {@link NumberSyntaxException} is built, so that its constructor
 * stays out of the public surface and a caller wanting it passes this refusal.
 */
final class ThrowingRefusal implements NumberRefusal<Object> {

    static final ThrowingRefusal INSTANCE = new ThrowingRefusal();

    private ThrowingRefusal() {
    }

    @Override
    public Object syntax(CharSequence text, int begin, int end, NumberSyntaxException.Reason reason, int index) {
        throw new NumberSyntaxException(reason, index, text, begin, end);
    }
}
