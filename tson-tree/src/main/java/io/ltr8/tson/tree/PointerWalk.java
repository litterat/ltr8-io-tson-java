package io.ltr8.tson.tree;

import io.ltr8.jsonpointer.JsonPointer;
import io.ltr8.jsonpointer.JsonPointerFormat;
import io.ltr8.jsonpointer.JsonPointerValue;

/**
 * {@link TsonValue#at}'s walk of one pointer: the node reached so far, and where in the pointer's text the token just
 * stepped ends, since a token is handed decoded, with a range into the text only where it needed no decoding. The
 * walk is the read's start and its fold's value, so one format, holding no state, serves every lookup.
 */
final class PointerWalk {

    private static final JsonPointerValue<PointerWalk> STEP = JsonPointerValue.of(() -> {
        throw new IllegalStateException("a walk is always given the node it starts from");
    }, PointerWalk::step);

    private final String pointer;
    private TsonValue node;
    private int end;

    private PointerWalk(TsonValue node, String pointer) {
        this.node = node;
        this.pointer = pointer;
    }

    /** The node {@code pointer} names from {@code node}, or the missing node of the step that failed. */
    static TsonValue walk(TsonValue node, String pointer) {
        return JsonPointerFormat.STANDARD.readValue(pointer, new PointerWalk(node, pointer), STEP).node;
    }

    private PointerWalk step(CharSequence token, int from, int to) {
        if (node.isMissing()) {
            return this;
        }
        // The read judged the whole text first, so a '/' in it only ever begins a token.
        int slash = pointer.indexOf('/', end + 1);
        end = slash < 0 ? pointer.length() : slash;
        TsonValue next;
        if (node.isArray() || node.isTuple()) {
            long index = JsonPointer.arrayIndex(token, from, to);
            next = index < 0 || index > Integer.MAX_VALUE ? null : node.get((int) index);
        } else {
            next = node.get(token.subSequence(from, to).toString());
        }
        node = next == null || next.isMissing() ? new TsonMissing(pointer.substring(0, end)) : next;
        return this;
    }
}
