package io.ltr8.tson.tree;

import io.ltr8.jsonpointer.JsonPointer;
import io.ltr8.jsonpointer.JsonPointerParser;
import io.ltr8.jsonpointer.JsonPointerRefusal;
import io.ltr8.jsonpointer.JsonPointerValue;

/**
 * {@link TsonValue#at}'s walk of one pointer: the node reached so far, and where in the pointer's text the token just
 * stepped ends, since a token is handed decoded, with a range into the text only where it needed no decoding. The
 * walk is the parse's seed and its fold's value, so one parser, holding no state, serves every lookup.
 */
final class PointerWalk {

    private static final JsonPointerValue<PointerWalk> STEP = new JsonPointerValue<>() {

        @Override
        public PointerWalk start() {
            throw new IllegalStateException("a walk is always given the node it starts from");
        }

        @Override
        public PointerWalk token(PointerWalk walk, CharSequence token, int from, int to) {
            walk.step(token, from, to);
            return walk;
        }
    };

    private static final JsonPointerParser<PointerWalk> PARSER =
            JsonPointer.parser().reading(STEP, JsonPointerRefusal.throwing()).build();

    private final String pointer;
    private TsonValue node;
    private int end;

    private PointerWalk(TsonValue node, String pointer) {
        this.node = node;
        this.pointer = pointer;
    }

    /** The node {@code pointer} names from {@code node}, or the missing node of the step that failed. */
    static TsonValue walk(TsonValue node, String pointer) {
        return PARSER.parse(pointer, new PointerWalk(node, pointer)).node;
    }

    private void step(CharSequence token, int from, int to) {
        if (node.isMissing()) {
            return;
        }
        // The parse judged the whole text first, so a '/' in it only ever begins a token.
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
    }
}
