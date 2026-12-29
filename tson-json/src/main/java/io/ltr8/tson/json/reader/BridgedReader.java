package io.ltr8.tson.json.reader;

import io.ltr8.bind.DataClassBridge;
import io.ltr8.tson.base.Diagnostic;
import io.ltr8.tson.json.JsonReadContext;
import io.ltr8.tson.json.JsonTypeReader;
import io.ltr8.tson.schema.atom.AtomVocabulary;

/**
 * A bound component whose class is reached through a {@link DataClassBridge}: the position reads its wire value,
 * and the bridge makes the component's own class of it -- a registered third-party type, an enum constant, a
 * value class, or a wrapper over a record ({@code ToData}, {@code @Transparent}).
 *
 * <p>The bridge refusing is the class's own rule refusing the content. Over an atom that is a constraint on the
 * value, reported as one -- the same answer the schemaless bind read gives; over a record it is the class
 * rejecting what was read for it, the answer a bound record's own constructor gets.
 */
final class BridgedReader implements JsonTypeReader<Object> {

    private final JsonTypeReader<?> wire;
    private final DataClassBridge bridge;
    private final Class<?> type;
    private final boolean atom;

    /** Whether the bridged object is handed on beside what was read ({@link ValueIdentity.Carried}). */
    private final boolean identifies;

    private BridgedReader(JsonTypeReader<?> wire, DataClassBridge bridge, Class<?> type, boolean atom,
                          boolean identifies) {
        this.wire = wire;
        this.bridge = bridge;
        this.type = type;
        this.atom = atom;
        this.identifies = identifies;
    }

    static BridgedReader ofAtom(JsonTypeReader<?> wire, DataClassBridge bridge, Class<?> type) {
        return new BridgedReader(wire, bridge, type, true, false);
    }

    static BridgedReader ofRecord(JsonTypeReader<?> wire, DataClassBridge bridge, Class<?> type) {
        return new BridgedReader(wire, bridge, type, false, false);
    }

    JsonTypeReader<?> wire() {
        return wire;
    }

    /**
     * This bridge at a position judging identity ([TSON-SCHEMA] §7.5): each object beside the value it was made of,
     * which compares as the schema's type does, whatever the bridge's class says of equality.
     */
    BridgedReader identifying(AtomVocabulary atoms) {
        return new BridgedReader(ValueIdentity.identifying(wire, atoms), bridge, type, atom, true);
    }

    @Override
    public Object read(JsonReadContext ctx) {
        Object read = wire.read(ctx);
        if (read == null) {
            return null;
        }
        Object value = ValueIdentity.value(read);
        try {
            Object bridged = bridge.toObject().invoke(value);
            return identifies ? new ValueIdentity.Carried(bridged, read) : bridged;
        } catch (Throwable e) {
            if (atom) {
                ctx.report(Diagnostic.Code.ATOM_CONSTRAINT_VIOLATION, "'%s' is not a %s: %s"
                        .formatted(value, type.getSimpleName(), e.getMessage()), "a " + type.getSimpleName(),
                        String.valueOf(value));
            } else {
                BindRecordBuilder.rejected(ctx, type, e);
            }
            return null;
        }
    }
}
