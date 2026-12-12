package io.ltr8.tson.tree;

import io.ltr8.jsonpointer.JsonPointer;
import io.ltr8.jsonpointer.JsonPointerValue;

/**
 * {@link TsonValue#at}'s steps, one per reference token. A walk serves one pointer and follows where in its text each
 * token ends, since a token is handed decoded, with a range into the text only where it needed no decoding.
 */
final class PointerWalk implements JsonPointerValue<TsonValue> {

    private final String pointer;
    private int end;

    PointerWalk(String pointer) {
        this.pointer = pointer;
    }

    @Override
    public TsonValue token(TsonValue value, CharSequence token, int from, int to) {
        if (value.isMissing()) {
            return value;
        }
        // The parse judged the whole text first, so a '/' in it only ever begins a token.
        int slash = pointer.indexOf('/', end + 1);
        end = slash < 0 ? pointer.length() : slash;
        TsonValue next;
        if (value.isArray() || value.isTuple()) {
            long index = JsonPointer.arrayIndex(token, from, to);
            next = index < 0 || index > Integer.MAX_VALUE ? null : value.get((int) index);
        } else {
            next = value.get(token.subSequence(from, to).toString());
        }
        return next == null || next.isMissing() ? new TsonMissing(pointer.substring(0, end)) : next;
    }
}
